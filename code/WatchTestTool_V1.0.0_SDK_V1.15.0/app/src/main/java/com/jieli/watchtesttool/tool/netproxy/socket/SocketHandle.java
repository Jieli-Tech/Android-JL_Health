package com.jieli.watchtesttool.tool.netproxy.socket;

import com.jieli.watchtesttool.tool.netproxy.protocol.NetProxyProtocol;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.channels.DatagramChannel;
import java.nio.channels.SelectableChannel;
import java.nio.channels.SocketChannel;

/**
 * socket 句柄。
 *
 * <p>TCP 使用 {@link SocketChannel}，UDP 使用 {@link DatagramChannel}。</p>
 *
 * @author zqjasonZhong
 * @since 2026/10/28
 */
public class SocketHandle {
    /* ==================== ① 常量 ==================== */

    public static final int TYPE_TCP = NetProxyProtocol.SOCKET_TYPE_TCP;
    public static final int TYPE_UDP = NetProxyProtocol.SOCKET_TYPE_UDP;

    /* ==================== ③ 变量 ==================== */

    private final int id;
    private final int type;
    private final SocketChannel tcpChannel;
    private final DatagramChannel udpChannel;
    private final Object lock = new Object();

    private volatile InetSocketAddress defaultPeer;

    /* ==================== ④ 函数 ==================== */

    public SocketHandle(int id, SocketChannel channel) {
        this.id = id;
        this.type = TYPE_TCP;
        this.tcpChannel = channel;
        this.udpChannel = null;
    }

    public SocketHandle(int id, DatagramChannel channel) {
        this.id = id;
        this.type = TYPE_UDP;
        this.tcpChannel = null;
        this.udpChannel = channel;
    }

    public int getId() {
        return id;
    }

    public int getType() {
        return type;
    }

    public boolean isTcp() {
        return type == TYPE_TCP;
    }

    public boolean isUdp() {
        return type == TYPE_UDP;
    }

    public SocketChannel getTcpChannel() {
        return tcpChannel;
    }

    public DatagramChannel getUdpChannel() {
        return udpChannel;
    }

    public SelectableChannel getChannel() {
        return isTcp() ? tcpChannel : udpChannel;
    }

    public Object getLock() {
        return lock;
    }

    public InetSocketAddress getDefaultPeer() {
        return defaultPeer;
    }

    public void setDefaultPeer(InetSocketAddress defaultPeer) {
        this.defaultPeer = defaultPeer;
    }

    public boolean isOpen() {
        SelectableChannel channel = getChannel();
        return channel != null && channel.isOpen();
    }

    public void close() {
        SelectableChannel channel = getChannel();
        if (channel == null) return;
        try {
            channel.close();
        } catch (IOException e) {
            // ignore
        }
    }
}
