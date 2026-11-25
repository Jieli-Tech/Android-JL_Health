package com.jieli.watchtesttool.tool.netproxy.command;

import com.jieli.watchtesttool.tool.netproxy.config.NetProxyConfig;
import com.jieli.watchtesttool.tool.netproxy.protocol.FrameCodec;
import com.jieli.watchtesttool.tool.netproxy.protocol.FrameStreamDecoder;
import com.jieli.watchtesttool.tool.netproxy.protocol.NetProxyProtocol;
import com.jieli.watchtesttool.tool.netproxy.socket.ChannelIo;
import com.jieli.watchtesttool.tool.netproxy.socket.SocketHandle;
import com.jieli.watchtesttool.tool.netproxy.socket.SocketRegistry;
import com.jieli.watchtesttool.tool.netproxy.transport.NetProxyTransport;
import com.jieli.watchtesttool.util.WLog;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * 网络代理命令分发与处理。
 *
 * @author zqjasonZhong
 * @since 2026/10/28
 */
public class CmdDispatcher {
    /* ==================== ① 常量 ==================== */

    private static final int WORK_THREAD_COUNT = 4;

    /* ==================== ③ 变量 ==================== */

    private final NetProxyTransport mTransport;
    private final SocketRegistry mSocketRegistry = new SocketRegistry();
    private final ExecutorService mExecutor;
    private final ExecutorService mDnsExecutor;
    private final DataReassembler mReassembler;
    private final FragmentSender mFragmentSender;

    private volatile boolean mRunning;

    /* ==================== ④ 函数 ==================== */

    public CmdDispatcher(NetProxyTransport transport) {
        mTransport = transport;
        mReassembler = new DataReassembler(mReassemblyListener);
        mFragmentSender = new FragmentSender();
        mExecutor = Executors.newFixedThreadPool(WORK_THREAD_COUNT, r -> new Thread(r, "NetProxy-Worker"));
        mDnsExecutor = Executors.newSingleThreadExecutor(r -> new Thread(r, "NetProxy-Dns"));
        mRunning = true;
        if (mTransport != null) {
            mTransport.setListener(mTransportListener);
        }
    }

    /**
     * 处理一段透传数据。
     *
     * <p>BLE 下通常是一个完整协议帧；RCSP 下可能是一次大数据传输的完整消息，
     * 其中包含多个协议帧，需要先拆帧再分发。</p>
     *
     * @param data 原始数据
     */
    public void onData(byte[] data) {
        if (!mRunning || data == null || data.length < 1) return;
        List<byte[]> frames = FrameStreamDecoder.decode(data);
        for (byte[] frame : frames) {
            dispatchFrame(frame);
        }
    }

    /**
     * 停止分发器并释放所有 socket。
     */
    public void stop() {
        mRunning = false;
        if (mTransport != null) {
            mTransport.setListener(null);
        }
        mSocketRegistry.closeAll();
        mReassembler.clear();
        mExecutor.shutdownNow();
        mDnsExecutor.shutdownNow();
    }

    private void dispatchFrame(byte[] raw) {
        if (!mRunning || raw == null || raw.length < 1) return;
        int channel = raw[0] & 0xFF;
        if (channel == NetProxyProtocol.CHANNEL_CONTROL) {
            FrameCodec.ControlFrame frame = FrameCodec.parseControl(raw);
            if (frame != null) {
                mExecutor.execute(() -> {
                    if (mRunning) handleControl(frame);
                });
            }
        } else if (channel == NetProxyProtocol.CHANNEL_DATA) {
            FrameCodec.DataFrame frame = FrameCodec.parseData(raw);
            if (frame != null) {
                mExecutor.execute(() -> {
                    if (mRunning) handleData(frame);
                });
            }
        } else {
            WLog.w(NetProxyConfig.TAG, "dispatchFrame", "unknown channel. channel = " + channel);
        }
    }

    private void handleControl(FrameCodec.ControlFrame frame) {
        mReassembler.cleanup();
        switch (frame.cmd) {
            case NetProxyProtocol.CMD_DNS:
                handleDns(frame);
                break;
            case NetProxyProtocol.CMD_CREATE:
                handleCreate(frame);
                break;
            case NetProxyProtocol.CMD_CLOSE:
                handleClose(frame);
                break;
            case NetProxyProtocol.CMD_BIND:
                handleBind(frame);
                break;
            case NetProxyProtocol.CMD_CONNECT:
                handleConnect(frame);
                break;
            case NetProxyProtocol.CMD_WRITE:
                handleWriteControl(frame);
                break;
            case NetProxyProtocol.CMD_SENDTO:
                handleSendToControl(frame);
                break;
            case NetProxyProtocol.CMD_READ:
                handleRead(frame);
                break;
            case NetProxyProtocol.CMD_RECVFROM:
                handleRecvFrom(frame);
                break;
            case NetProxyProtocol.CMD_SETOPT:
                handleSetOpt(frame);
                break;
            case NetProxyProtocol.CMD_GETOPT:
                handleGetOpt(frame);
                break;
            case NetProxyProtocol.CMD_SELECT:
                handleSelect(frame);
                break;
            case NetProxyProtocol.CMD_GETTIME:
                handleGetTime(frame);
                break;
            default:
                WLog.w(NetProxyConfig.TAG, "handleControl", "unknown cmd = "
                        + NetProxyProtocol.printCmd(frame.cmd));
                break;
        }
    }

    private void handleDns(FrameCodec.ControlFrame frame) {
        byte[] payload = frame.payload;
        if (payload == null || payload.length < 1) {
            sendByteResult(NetProxyProtocol.CMD_DNS, frame.seqId, NetProxyProtocol.RESULT_FAIL);
            return;
        }
        int hostLength = payload[0] & 0xFF;
        if (hostLength <= 0 || 1 + hostLength > payload.length) {
            sendByteResult(NetProxyProtocol.CMD_DNS, frame.seqId, NetProxyProtocol.RESULT_FAIL);
            return;
        }
        String host = new String(payload, 1, hostLength, StandardCharsets.US_ASCII);
        Future<byte[]> future;
        try {
            future = mDnsExecutor.submit(() -> resolveIpv4(host));
        } catch (Exception e) {
            sendByteResult(NetProxyProtocol.CMD_DNS, frame.seqId, NetProxyProtocol.RESULT_FAIL);
            return;
        }
        try {
            byte[] ip = future.get(NetProxyConfig.DNS_TIMEOUT_MS, TimeUnit.MILLISECONDS);
            if (ip == null || ip.length != 4) {
                sendByteResult(NetProxyProtocol.CMD_DNS, frame.seqId, NetProxyProtocol.RESULT_FAIL);
            } else {
                sendControl(NetProxyProtocol.CMD_DNS, frame.seqId,
                        NetProxyProtocol.resultWithData(NetProxyProtocol.RESULT_SUCCESS, ip));
            }
        } catch (TimeoutException e) {
            future.cancel(true);
            WLog.w(NetProxyConfig.TAG, "handleDns", "dns timeout. host = " + host);
            sendByteResult(NetProxyProtocol.CMD_DNS, frame.seqId, NetProxyProtocol.RESULT_FAIL);
        } catch (Exception e) {
            sendByteResult(NetProxyProtocol.CMD_DNS, frame.seqId, NetProxyProtocol.RESULT_FAIL);
        }
    }

    private void handleCreate(FrameCodec.ControlFrame frame) {
        byte[] payload = frame.payload;
        if (payload == null || payload.length < 3) {
            sendByteResult(NetProxyProtocol.CMD_CREATE, frame.seqId, NetProxyProtocol.RESULT_FAIL);
            return;
        }
        int type = payload[1] & 0xFF;
        SocketHandle handle = null;
        if (type == NetProxyProtocol.SOCKET_TYPE_TCP) {
            handle = mSocketRegistry.createTcp();
        } else if (type == NetProxyProtocol.SOCKET_TYPE_UDP) {
            handle = mSocketRegistry.createUdp();
        }
        if (handle == null) {
            sendByteResult(NetProxyProtocol.CMD_CREATE, frame.seqId, NetProxyProtocol.RESULT_FAIL);
            return;
        }
        sendControl(NetProxyProtocol.CMD_CREATE, frame.seqId,
                NetProxyProtocol.resultWithData(NetProxyProtocol.RESULT_SUCCESS,
                        new byte[]{(byte) handle.getId()}));
    }

    private void handleClose(FrameCodec.ControlFrame frame) {
        byte[] payload = frame.payload;
        if (payload == null || payload.length < 1) {
            sendByteResult(NetProxyProtocol.CMD_CLOSE, frame.seqId, NetProxyProtocol.RESULT_FAIL);
            return;
        }
        boolean ret = mSocketRegistry.close(payload[0] & 0xFF);
        sendByteResult(NetProxyProtocol.CMD_CLOSE, frame.seqId,
                ret ? NetProxyProtocol.RESULT_SUCCESS : NetProxyProtocol.RESULT_FAIL);
    }

    private void handleBind(FrameCodec.ControlFrame frame) {
        byte[] payload = frame.payload;
        if (payload == null || payload.length < 7) {
            sendByteResult(NetProxyProtocol.CMD_BIND, frame.seqId, NetProxyProtocol.RESULT_FAIL);
            return;
        }
        int socketId = payload[0] & 0xFF;
        SocketHandle handle = mSocketRegistry.get(socketId);
        if (handle == null) {
            sendByteResult(NetProxyProtocol.CMD_BIND, frame.seqId, NetProxyProtocol.RESULT_FAIL);
            return;
        }
        byte[] ip = Arrays.copyOfRange(payload, 1, 5);
        int port = NetProxyProtocol.readUInt16(payload, 5);
        boolean ret = false;
        try {
            InetSocketAddress address = new InetSocketAddress(InetAddress.getByAddress(ip), port);
            synchronized (handle.getLock()) {
                if (handle.isTcp()) {
                    handle.getTcpChannel().bind(address);
                } else {
                    handle.getUdpChannel().bind(address);
                }
            }
            ret = true;
        } catch (Exception e) {
            WLog.w(NetProxyConfig.TAG, "handleBind", "bind failed : " + e.getMessage());
        }
        sendByteResult(NetProxyProtocol.CMD_BIND, frame.seqId,
                ret ? NetProxyProtocol.RESULT_SUCCESS : NetProxyProtocol.RESULT_FAIL);
    }

    private void handleConnect(FrameCodec.ControlFrame frame) {
        byte[] payload = frame.payload;
        if (payload == null || payload.length < 7) {
            sendByteResult(NetProxyProtocol.CMD_CONNECT, frame.seqId, NetProxyProtocol.RESULT_FAIL);
            return;
        }
        int socketId = payload[0] & 0xFF;
        SocketHandle handle = mSocketRegistry.get(socketId);
        if (handle == null) {
            sendByteResult(NetProxyProtocol.CMD_CONNECT, frame.seqId, NetProxyProtocol.RESULT_FAIL);
            return;
        }
        byte[] ip = Arrays.copyOfRange(payload, 1, 5);
        int port = NetProxyProtocol.readUInt16(payload, 5);
        boolean ret = false;
        try {
            InetSocketAddress address = new InetSocketAddress(InetAddress.getByAddress(ip), port);
            synchronized (handle.getLock()) {
                if (handle.isTcp()) {
                    ret = ChannelIo.connect(handle.getTcpChannel(), address,
                            NetProxyConfig.CONNECT_TIMEOUT_MS);
                } else {
                    handle.getUdpChannel().connect(address);
                    handle.setDefaultPeer(address);
                    ret = true;
                }
            }
        } catch (Exception e) {
            WLog.w(NetProxyConfig.TAG, "handleConnect", "connect failed : " + e.getMessage());
        }
        sendByteResult(NetProxyProtocol.CMD_CONNECT, frame.seqId,
                ret ? NetProxyProtocol.RESULT_SUCCESS : NetProxyProtocol.RESULT_FAIL);
    }

    private void handleWriteControl(FrameCodec.ControlFrame frame) {
        byte[] payload = frame.payload;
        if (payload == null || payload.length < 3) {
            sendShortResult(NetProxyProtocol.CMD_WRITE, frame.seqId, NetProxyProtocol.RESULT_FAIL);
            return;
        }
        int socketId = payload[0] & 0xFF;
        int dataLength = NetProxyProtocol.readUInt16(payload, 1);
        if (dataLength > Short.MAX_VALUE) {
            sendShortResult(NetProxyProtocol.CMD_WRITE, frame.seqId, NetProxyProtocol.RESULT_FAIL);
            return;
        }
        if (mSocketRegistry.get(socketId) == null) {
            sendShortResult(NetProxyProtocol.CMD_WRITE, frame.seqId, NetProxyProtocol.RESULT_FAIL);
            return;
        }
        mReassembler.onWriteControl(frame.seqId, socketId, dataLength);
    }

    private void handleSendToControl(FrameCodec.ControlFrame frame) {
        byte[] payload = frame.payload;
        if (payload == null || payload.length < 10) {
            sendShortResult(NetProxyProtocol.CMD_SENDTO, frame.seqId, NetProxyProtocol.RESULT_FAIL);
            return;
        }
        int socketId = payload[0] & 0xFF;
        byte[] ip = Arrays.copyOfRange(payload, 2, 6);
        int port = NetProxyProtocol.readUInt16(payload, 6);
        int dataLength = NetProxyProtocol.readUInt16(payload, 8);
        if (dataLength > Short.MAX_VALUE) {
            sendShortResult(NetProxyProtocol.CMD_SENDTO, frame.seqId, NetProxyProtocol.RESULT_FAIL);
            return;
        }
        if (mSocketRegistry.get(socketId) == null) {
            sendShortResult(NetProxyProtocol.CMD_SENDTO, frame.seqId, NetProxyProtocol.RESULT_FAIL);
            return;
        }
        mReassembler.onSendToControl(frame.seqId, socketId, ip, port, dataLength);
    }

    private void handleRead(FrameCodec.ControlFrame frame) {
        byte[] payload = frame.payload;
        if (payload == null || payload.length < 5) {
            sendShortResult(NetProxyProtocol.CMD_READ, frame.seqId, NetProxyProtocol.RESULT_FAIL);
            return;
        }
        int socketId = payload[0] & 0xFF;
        int maxLength = NetProxyProtocol.readUInt16(payload, 1);
        int timeoutMs = NetProxyProtocol.readUInt16(payload, 3);
        if (maxLength <= 0) {
            sendShortResult(NetProxyProtocol.CMD_READ, frame.seqId, NetProxyProtocol.RESULT_NO_DATA);
            return;
        }
        maxLength = Math.min(maxLength, Short.MAX_VALUE);
        SocketHandle handle = mSocketRegistry.get(socketId);
        if (handle == null) {
            sendShortResult(NetProxyProtocol.CMD_READ, frame.seqId, NetProxyProtocol.RESULT_FAIL);
            return;
        }
        int waitMs = timeoutMs <= 0 ? 0 : Math.min(timeoutMs, NetProxyConfig.READ_TIMEOUT_MS);
        int read;
        ByteBuffer buffer = ByteBuffer.allocate(maxLength);
        synchronized (handle.getLock()) {
            if (handle.isTcp()) {
                read = ChannelIo.read(handle.getTcpChannel(), buffer, waitMs);
            } else {
                InetSocketAddress[] source = new InetSocketAddress[1];
                read = ChannelIo.receive(handle.getUdpChannel(), buffer, waitMs, source);
            }
        }
        sendReadResult(frame.seqId, read, buffer);
    }

    private void handleRecvFrom(FrameCodec.ControlFrame frame) {
        byte[] payload = frame.payload;
        if (payload == null || payload.length < 6) {
            sendRecvFromResult(frame.seqId, NetProxyProtocol.RESULT_FAIL, null);
            return;
        }
        int socketId = payload[0] & 0xFF;
        int maxLength = NetProxyProtocol.readUInt16(payload, 1);
        int timeoutMs = NetProxyProtocol.readUInt16(payload, 4);
        if (maxLength <= 0) {
            sendRecvFromResult(frame.seqId, NetProxyProtocol.RESULT_NO_DATA, null);
            return;
        }
        maxLength = Math.min(maxLength, Short.MAX_VALUE);
        SocketHandle handle = mSocketRegistry.get(socketId);
        if (handle == null || !handle.isUdp()) {
            sendRecvFromResult(frame.seqId, NetProxyProtocol.RESULT_FAIL, null);
            return;
        }
        int waitMs = timeoutMs <= 0 ? 0 : Math.min(timeoutMs, NetProxyConfig.READ_TIMEOUT_MS);
        ByteBuffer buffer = ByteBuffer.allocate(maxLength);
        InetSocketAddress[] source = new InetSocketAddress[1];
        int read;
        synchronized (handle.getLock()) {
            read = ChannelIo.receive(handle.getUdpChannel(), buffer, waitMs, source);
        }
        if (read > 0) {
            byte[] data = Arrays.copyOf(buffer.array(), read);
            List<byte[]> frames = mFragmentSender.buildDataFrames(
                    NetProxyProtocol.CMD_RECVFROM, frame.seqId, data);
            if (frames == null) {
                sendRecvFromResult(frame.seqId, NetProxyProtocol.RESULT_FAIL, null);
                return;
            }
            // 数据帧与控制帧属于同一条消息，一次透传，顺序天然保证。
            frames.add(FrameCodec.buildControl(NetProxyProtocol.CMD_RECVFROM, frame.seqId,
                    buildRecvFromResultPayload(read, source[0])));
            if (!sendFrames(frames)) {
                WLog.w(NetProxyConfig.TAG, "handleRecvFrom", "send failed. seq = " + frame.seqId);
            }
        } else {
            sendRecvFromResult(frame.seqId, read, source[0]);
        }
    }

    private void handleSetOpt(FrameCodec.ControlFrame frame) {
        byte[] payload = frame.payload;
        if (payload == null || payload.length < 5) {
            sendByteResult(NetProxyProtocol.CMD_SETOPT, frame.seqId, NetProxyProtocol.RESULT_FAIL);
            return;
        }
        int socketId = payload[0] & 0xFF;
        int optName = payload[2] & 0xFF;
        int optLength = payload[3] & 0xFF;
        if (optLength < 0 || 5 + optLength > payload.length) {
            sendByteResult(NetProxyProtocol.CMD_SETOPT, frame.seqId, NetProxyProtocol.RESULT_FAIL);
            return;
        }
        long optValue = 0;
        if (optLength >= 4) {
            optValue = NetProxyProtocol.readUInt32(payload, 4);
        } else if (optLength >= 1) {
            optValue = payload[4] & 0xFF;
        }
        SocketHandle handle = mSocketRegistry.get(socketId);
        if (handle == null) {
            sendByteResult(NetProxyProtocol.CMD_SETOPT, frame.seqId, NetProxyProtocol.RESULT_FAIL);
            return;
        }
        boolean ret = false;
        try {
            synchronized (handle.getLock()) {
                ret = applySocketOption(handle, optName, (int) optValue);
            }
        } catch (Exception e) {
            WLog.w(NetProxyConfig.TAG, "handleSetOpt", "set opt failed : " + e.getMessage());
        }
        sendByteResult(NetProxyProtocol.CMD_SETOPT, frame.seqId,
                ret ? NetProxyProtocol.RESULT_SUCCESS : NetProxyProtocol.RESULT_FAIL);
    }

    private void handleGetOpt(FrameCodec.ControlFrame frame) {
        byte[] payload = frame.payload;
        if (payload == null || payload.length < 3) {
            sendByteResult(NetProxyProtocol.CMD_GETOPT, frame.seqId, NetProxyProtocol.RESULT_FAIL);
            return;
        }
        int socketId = payload[0] & 0xFF;
        int optName = payload[2] & 0xFF;
        SocketHandle handle = mSocketRegistry.get(socketId);
        if (handle == null) {
            sendByteResult(NetProxyProtocol.CMD_GETOPT, frame.seqId, NetProxyProtocol.RESULT_FAIL);
            return;
        }
        byte[] value;
        try {
            value = readSocketOption(handle, optName);
        } catch (Exception e) {
            value = null;
        }
        if (value == null) {
            sendByteResult(NetProxyProtocol.CMD_GETOPT, frame.seqId, NetProxyProtocol.RESULT_FAIL);
            return;
        }
        byte[] result = new byte[2 + value.length];
        result[0] = (byte) NetProxyProtocol.RESULT_SUCCESS;
        result[1] = (byte) value.length;
        System.arraycopy(value, 0, result, 2, value.length);
        sendControl(NetProxyProtocol.CMD_GETOPT, frame.seqId, result);
    }

    private void handleSelect(FrameCodec.ControlFrame frame) {
        byte[] payload = frame.payload;
        if (payload == null || payload.length < 10) {
            sendByteResult(NetProxyProtocol.CMD_SELECT, frame.seqId, NetProxyProtocol.RESULT_FAIL);
            return;
        }
        int maxFdPlusOne = payload[0] & 0xFF;
        int bitmapLength = (maxFdPlusOne + 7) / 8;
        int timeoutOffset = 1 + bitmapLength * 3;
        if (payload.length < timeoutOffset + 9) {
            sendByteResult(NetProxyProtocol.CMD_SELECT, frame.seqId, NetProxyProtocol.RESULT_FAIL);
            return;
        }
        int readOffset = 1;
        int writeOffset = 1 + bitmapLength;
        boolean hasTimeout = payload[timeoutOffset] != 0;
        long seconds = NetProxyProtocol.readUInt32(payload, timeoutOffset + 1);
        long micros = NetProxyProtocol.readUInt32(payload, timeoutOffset + 5);
        int timeoutMs = NetProxyConfig.SELECT_MAX_TIMEOUT_MS;
        if (hasTimeout) {
            long timeout = seconds * 1000L + micros / 1000L;
            timeoutMs = (int) Math.min(timeout, NetProxyConfig.SELECT_MAX_TIMEOUT_MS);
        }
        Set<Integer> readIds = new HashSet<>();
        Set<Integer> writeIds = new HashSet<>();
        for (int id = 1; id < maxFdPlusOne; id++) {
            if (isBitSet(payload, readOffset, id)) readIds.add(id);
            if (isBitSet(payload, writeOffset, id)) writeIds.add(id);
        }
        Set<Integer> readyRead = new HashSet<>();
        Set<Integer> readyWrite = new HashSet<>();
        int count = ChannelIo.select(mSocketRegistry.getSocketMap(), readIds, writeIds,
                timeoutMs, readyRead, readyWrite);
        if (count < 0) {
            sendControl(NetProxyProtocol.CMD_SELECT, frame.seqId,
                    buildSelectPayload(NetProxyProtocol.RESULT_FAIL, bitmapLength,
                            null, null));
            return;
        }
        int result = Math.min(count, 0x7F);
        sendControl(NetProxyProtocol.CMD_SELECT, frame.seqId,
                buildSelectPayload(result, bitmapLength, readyRead, readyWrite));
    }

    private void handleGetTime(FrameCodec.ControlFrame frame) {
        long now = System.currentTimeMillis();
        byte[] payload = new byte[8];
        NetProxyProtocol.writeUInt32(payload, 0, now / 1000L);
        NetProxyProtocol.writeUInt32(payload, 4, (now % 1000L) * 1000L);
        sendControl(NetProxyProtocol.CMD_GETTIME, frame.seqId, payload);
    }

    private void handleData(FrameCodec.DataFrame frame) {
        if (!NetProxyProtocol.isDataChannelCmd(frame.cmd)) return;
        mReassembler.onData(frame.cmd, frame.seqId, frame.fragIndex, frame.totalFrags, frame.payload);
        mReassembler.cleanup();
    }

    private boolean applySocketOption(SocketHandle handle, int optName, int value) throws Exception {
        switch (optName) {
            case NetProxyProtocol.OPT_NBIO:
                // 通道始终使用非阻塞模式，直接返回成功。
                return true;
            case NetProxyProtocol.OPT_NODELAY:
                if (!handle.isTcp()) return false;
                handle.getTcpChannel().socket().setTcpNoDelay(value != 0);
                return true;
            case NetProxyProtocol.OPT_KEEPALIVE:
                if (!handle.isTcp()) return false;
                handle.getTcpChannel().socket().setKeepAlive(value != 0);
                return true;
            case NetProxyProtocol.OPT_RCVBUF:
                if (value <= 0) return false;
                if (handle.isTcp()) {
                    handle.getTcpChannel().socket().setReceiveBufferSize(value);
                } else {
                    handle.getUdpChannel().socket().setReceiveBufferSize(value);
                }
                return true;
            case NetProxyProtocol.OPT_SNDBUF:
                if (value <= 0) return false;
                if (handle.isTcp()) {
                    handle.getTcpChannel().socket().setSendBufferSize(value);
                } else {
                    handle.getUdpChannel().socket().setSendBufferSize(value);
                }
                return true;
            default:
                return false;
        }
    }

    private byte[] readSocketOption(SocketHandle handle, int optName) throws Exception {
        switch (optName) {
            case NetProxyProtocol.OPT_NBIO:
                return new byte[]{1};
            case NetProxyProtocol.OPT_NODELAY:
                if (!handle.isTcp()) return null;
                return new byte[]{(byte) (handle.getTcpChannel().socket().getTcpNoDelay() ? 1 : 0)};
            case NetProxyProtocol.OPT_KEEPALIVE:
                if (!handle.isTcp()) return null;
                return new byte[]{(byte) (handle.getTcpChannel().socket().getKeepAlive() ? 1 : 0)};
            case NetProxyProtocol.OPT_RCVBUF: {
                int value = handle.isTcp()
                        ? handle.getTcpChannel().socket().getReceiveBufferSize()
                        : handle.getUdpChannel().socket().getReceiveBufferSize();
                byte[] data = new byte[4];
                NetProxyProtocol.writeUInt32(data, 0, value);
                return data;
            }
            case NetProxyProtocol.OPT_SNDBUF: {
                int value = handle.isTcp()
                        ? handle.getTcpChannel().socket().getSendBufferSize()
                        : handle.getUdpChannel().socket().getSendBufferSize();
                byte[] data = new byte[4];
                NetProxyProtocol.writeUInt32(data, 0, value);
                return data;
            }
            default:
                return null;
        }
    }

    private void doWrite(int seqId, int socketId, byte[] data) {
        SocketHandle handle = mSocketRegistry.get(socketId);
        if (handle == null) {
            sendShortResult(NetProxyProtocol.CMD_WRITE, seqId, NetProxyProtocol.RESULT_FAIL);
            return;
        }
        int result;
        try {
            byte[] safeData = data == null ? new byte[0] : data;
            synchronized (handle.getLock()) {
                if (handle.isTcp()) {
                    result = ChannelIo.write(handle.getTcpChannel(), ByteBuffer.wrap(safeData),
                            NetProxyConfig.DEFAULT_TIMEOUT_MS);
                } else {
                    InetSocketAddress peer = handle.getDefaultPeer();
                    if (peer == null) {
                        result = NetProxyProtocol.RESULT_FAIL;
                    } else {
                        result = ChannelIo.send(handle.getUdpChannel(), ByteBuffer.wrap(safeData),
                                peer, NetProxyConfig.DEFAULT_TIMEOUT_MS);
                    }
                }
            }
        } catch (Exception e) {
            result = NetProxyProtocol.RESULT_FAIL;
        }
        sendShortResult(NetProxyProtocol.CMD_WRITE, seqId, result);
    }

    private void doSendTo(int seqId, int socketId, byte[] ip, int port, byte[] data) {
        SocketHandle handle = mSocketRegistry.get(socketId);
        if (handle == null || !handle.isUdp()) {
            sendShortResult(NetProxyProtocol.CMD_SENDTO, seqId, NetProxyProtocol.RESULT_FAIL);
            return;
        }
        int result;
        try {
            byte[] safeData = data == null ? new byte[0] : data;
            InetSocketAddress target = new InetSocketAddress(InetAddress.getByAddress(ip), port);
            synchronized (handle.getLock()) {
                if (handle.getUdpChannel().isConnected()) {
                    InetSocketAddress peer = handle.getDefaultPeer();
                    if (peer != null && !peer.equals(target)) {
                        result = NetProxyProtocol.RESULT_FAIL;
                    } else {
                        result = ChannelIo.send(handle.getUdpChannel(), ByteBuffer.wrap(safeData),
                                target, NetProxyConfig.DEFAULT_TIMEOUT_MS);
                    }
                } else {
                    result = ChannelIo.send(handle.getUdpChannel(), ByteBuffer.wrap(safeData),
                            target, NetProxyConfig.DEFAULT_TIMEOUT_MS);
                }
            }
        } catch (Exception e) {
            result = NetProxyProtocol.RESULT_FAIL;
        }
        sendShortResult(NetProxyProtocol.CMD_SENDTO, seqId, result);
    }

    private void sendReadResult(int seqId, int read, ByteBuffer buffer) {
        if (read > 0) {
            byte[] data = Arrays.copyOf(buffer.array(), read);
            List<byte[]> frames = mFragmentSender.buildDataFrames(
                    NetProxyProtocol.CMD_READ, seqId, data);
            if (frames == null) {
                sendShortResult(NetProxyProtocol.CMD_READ, seqId, NetProxyProtocol.RESULT_FAIL);
                return;
            }
            // 先数据后控制：两段属于同一条消息，一次透传，顺序天然保证。
            frames.add(FrameCodec.buildControl(NetProxyProtocol.CMD_READ, seqId,
                    NetProxyProtocol.shortResult(read)));
            if (!sendFrames(frames)) {
                WLog.w(NetProxyConfig.TAG, "sendReadResult", "send failed. seq = " + seqId);
            }
        } else if (read == 0) {
            sendShortResult(NetProxyProtocol.CMD_READ, seqId, 0);
        } else if (read == ChannelIo.IO_TIMEOUT) {
            sendShortResult(NetProxyProtocol.CMD_READ, seqId, NetProxyProtocol.RESULT_NO_DATA);
        } else {
            sendShortResult(NetProxyProtocol.CMD_READ, seqId, NetProxyProtocol.RESULT_FAIL);
        }
    }

    private void sendRecvFromResult(int seqId, int result, InetSocketAddress source) {
        sendControl(NetProxyProtocol.CMD_RECVFROM, seqId,
                buildRecvFromResultPayload(result, source));
    }

    private byte[] buildRecvFromResultPayload(int result, InetSocketAddress source) {
        byte[] extra = new byte[6];
        if (source != null) {
            InetAddress address = source.getAddress();
            if (address != null) {
                byte[] ip = address.getAddress();
                if (ip != null && ip.length == 4) {
                    System.arraycopy(ip, 0, extra, 0, 4);
                }
            }
            NetProxyProtocol.writeUInt16(extra, 4, source.getPort());
        }
        return NetProxyProtocol.shortResultWithData(result, extra);
    }

    private byte[] buildSelectPayload(int result, int bitmapLength, Set<Integer> readIds,
                                      Set<Integer> writeIds) {
        byte[] payload = new byte[1 + bitmapLength * 3];
        payload[0] = (byte) result;
        if (readIds != null) {
            for (Integer id : readIds) {
                setBit(payload, 1, id);
            }
        }
        if (writeIds != null) {
            for (Integer id : writeIds) {
                setBit(payload, 1 + bitmapLength, id);
            }
        }
        return payload;
    }

    private byte[] resolveIpv4(String host) {
        try {
            InetAddress[] addresses = InetAddress.getAllByName(host);
            if (addresses != null) {
                for (InetAddress address : addresses) {
                    if (address instanceof Inet4Address) {
                        return address.getAddress();
                    }
                }
            }
        } catch (Exception e) {
            WLog.w(NetProxyConfig.TAG, "resolveIpv4", "resolve failed : " + e.getMessage());
        }
        return null;
    }

    private void sendByteResult(int cmd, int seqId, int result) {
        sendControl(cmd, seqId, NetProxyProtocol.byteResult(result));
    }

    private void sendShortResult(int cmd, int seqId, int result) {
        sendControl(cmd, seqId, NetProxyProtocol.shortResult(result));
    }

    private void sendControl(int cmd, int seqId, byte[] payload) {
        boolean ret = sendFrames(
                Collections.singletonList(FrameCodec.buildControl(cmd, seqId, payload)));
        if (!ret) {
            WLog.w(NetProxyConfig.TAG, "sendControl", "send failed. cmd = "
                    + NetProxyProtocol.printCmd(cmd) + ", seq = " + seqId);
        }
    }

    private boolean sendFrames(List<byte[]> frames) {
        if (!mRunning || mTransport == null || frames == null || frames.isEmpty()) return false;
        return mTransport.sendData(frames);
    }

    private static boolean isBitSet(byte[] data, int offset, int id) {
        int index = offset + (id >> 3);
        if (index < 0 || index >= data.length) return false;
        return (data[index] & (1 << (id & 7))) != 0;
    }

    private static void setBit(byte[] data, int offset, int id) {
        int index = offset + (id >> 3);
        if (index < 0 || index >= data.length) return;
        data[index] |= (byte) (1 << (id & 7));
    }

    /* ==================== ⑤ 回调 ==================== */

    private final DataReassembler.OnMessageListener mReassemblyListener =
            new DataReassembler.OnMessageListener() {
                @Override
                public void onWriteComplete(int seqId, int socketId, byte[] data) {
                    try {
                        mExecutor.execute(() -> {
                            if (mRunning) doWrite(seqId, socketId, data);
                        });
                    } catch (Exception e) {
                        WLog.w(NetProxyConfig.TAG, "onWriteComplete", "dispatch failed.");
                    }
                }

                @Override
                public void onSendToComplete(int seqId, int socketId, byte[] ip, int port, byte[] data) {
                    try {
                        mExecutor.execute(() -> {
                            if (mRunning) doSendTo(seqId, socketId, ip, port, data);
                        });
                    } catch (Exception e) {
                        WLog.w(NetProxyConfig.TAG, "onSendToComplete", "dispatch failed.");
                    }
                }

                @Override
                public void onDiscarded(int cmd, int seqId, String reason) {
                    WLog.w(NetProxyConfig.TAG, "onDiscarded", "cmd = "
                            + NetProxyProtocol.printCmd(cmd) + ", seq = " + seqId
                            + ", reason = " + reason);
                    if (cmd == NetProxyProtocol.CMD_WRITE || cmd == NetProxyProtocol.CMD_SENDTO) {
                        sendShortResult(cmd, seqId, NetProxyProtocol.RESULT_FAIL);
                    }
                }
            };

    private final NetProxyTransport.OnDataListener mTransportListener =
            new NetProxyTransport.OnDataListener() {
                @Override
                public void onData(byte[] data) {
                    CmdDispatcher.this.onData(data);
                }

                @Override
                public void onTransportError(int code, String message) {
                    WLog.w(NetProxyConfig.TAG, "onTransportError", "code = " + code
                            + ", message = " + message);
                    if (code == NetProxyTransport.ERROR_DISCONNECTED
                            || code == NetProxyTransport.ERROR_NOTIFY_FAILED) {
                        mSocketRegistry.closeAll();
                        mReassembler.clear();
                    }
                }
            };
}
