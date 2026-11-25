package com.jieli.watchtesttool.tool.netproxy.command;

import com.jieli.watchtesttool.tool.netproxy.config.NetProxyConfig;
import com.jieli.watchtesttool.tool.netproxy.protocol.NetProxyProtocol;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * 数据通道分片重组。
 *
 * <p>用于 WRITE / SENDTO：控制帧携带 data_len，数据帧按 frag_index 到达。</p>
 *
 * @author zqjasonZhong
 * @since 2026/10/28
 */
public class DataReassembler {
    /* ==================== ③ 变量 ==================== */

    private final Map<Integer, PendingMessage> mPending = new HashMap<>();
    private final OnMessageListener mListener;

    private long mLastCleanupTime;

    /* ==================== ④ 函数 ==================== */

    public DataReassembler(OnMessageListener listener) {
        mListener = listener;
    }

    /**
     * 处理 WRITE 控制帧。
     *
     * @param seqId    序列号
     * @param socketId socket 句柄
     * @param dataLen  数据长度
     */
    public synchronized void onWriteControl(int seqId, int socketId, int dataLen) {
        PendingMessage message = getOrCreate(NetProxyProtocol.CMD_WRITE, seqId);
        message.socketId = socketId;
        message.dataLen = dataLen;
        message.lastTime = System.currentTimeMillis();
        if (dataLen == 0) {
            complete(message);
        } else {
            checkComplete(message);
        }
    }

    /**
     * 处理 SENDTO 控制帧。
     *
     * @param seqId    序列号
     * @param socketId socket 句柄
     * @param ip       目标 IP
     * @param port     目标端口
     * @param dataLen  数据长度
     */
    public synchronized void onSendToControl(int seqId, int socketId, byte[] ip, int port, int dataLen) {
        PendingMessage message = getOrCreate(NetProxyProtocol.CMD_SENDTO, seqId);
        message.socketId = socketId;
        message.ip = ip;
        message.port = port;
        message.dataLen = dataLen;
        message.lastTime = System.currentTimeMillis();
        if (dataLen == 0) {
            complete(message);
        } else {
            checkComplete(message);
        }
    }

    /**
     * 处理数据帧。
     *
     * @param cmd        命令码
     * @param seqId      序列号
     * @param fragIndex  分片序号
     * @param totalFrags 总分片数
     * @param payload    分片数据
     */
    public synchronized void onData(int cmd, int seqId, int fragIndex, int totalFrags, byte[] payload) {
        if (!NetProxyProtocol.isDataChannelCmd(cmd) || payload == null) return;
        PendingMessage message = getOrCreate(cmd, seqId);
        message.totalFrags = totalFrags;
        message.lastTime = System.currentTimeMillis();
        if (!message.fragments.containsKey(fragIndex)) {
            message.fragments.put(fragIndex, payload);
            message.receivedBytes += payload.length;
        }
        checkComplete(message);
    }

    /**
     * 清理超时消息。
     */
    public synchronized void cleanup() {
        long now = System.currentTimeMillis();
        if (now - mLastCleanupTime < 5000) return;
        mLastCleanupTime = now;
        Iterator<Map.Entry<Integer, PendingMessage>> iterator = mPending.entrySet().iterator();
        while (iterator.hasNext()) {
            PendingMessage message = iterator.next().getValue();
            if (now - message.lastTime > NetProxyConfig.REASSEMBLY_TIMEOUT_MS) {
                iterator.remove();
                if (mListener != null) {
                    mListener.onDiscarded(message.cmd, message.seqId, "Reassembly timeout.");
                }
            }
        }
    }

    /**
     * 清空所有待重组消息。
     */
    public synchronized void clear() {
        mPending.clear();
    }

    private PendingMessage getOrCreate(int cmd, int seqId) {
        PendingMessage message = mPending.get(seqId);
        if (message == null) {
            message = new PendingMessage(cmd, seqId);
            mPending.put(seqId, message);
        }
        return message;
    }

    private void checkComplete(PendingMessage message) {
        if (message.dataLen >= 0 && message.receivedBytes >= message.dataLen) {
            complete(message);
        }
    }

    private void complete(PendingMessage message) {
        mPending.remove(message.seqId);
        int totalLength = Math.max(0, message.dataLen);
        byte[] data = new byte[totalLength];
        for (Map.Entry<Integer, byte[]> entry : message.fragments.entrySet()) {
            int offset = entry.getKey() * NetProxyConfig.DATA_FRAG_SIZE;
            byte[] fragment = entry.getValue();
            int length = Math.min(fragment.length, totalLength - offset);
            if (offset >= 0 && length > 0) {
                System.arraycopy(fragment, 0, data, offset, length);
            }
        }
        if (mListener == null) return;
        if (message.cmd == NetProxyProtocol.CMD_WRITE) {
            mListener.onWriteComplete(message.seqId, message.socketId, data);
        } else if (message.cmd == NetProxyProtocol.CMD_SENDTO) {
            mListener.onSendToComplete(message.seqId, message.socketId, message.ip, message.port, data);
        }
    }

    /* ==================== ⑤ 接口 ==================== */

    /**
     * 重组结果回调。
     */
    public interface OnMessageListener {

        /**
         * WRITE 数据重组完成。
         *
         * @param seqId    序列号
         * @param socketId socket 句柄
         * @param data     完整数据
         */
        void onWriteComplete(int seqId, int socketId, byte[] data);

        /**
         * SENDTO 数据重组完成。
         *
         * @param seqId    序列号
         * @param socketId socket 句柄
         * @param ip       目标 IP
         * @param port     目标端口
         * @param data     完整数据
         */
        void onSendToComplete(int seqId, int socketId, byte[] ip, int port, byte[] data);

        /**
         * 消息被丢弃。
         *
         * @param cmd     命令码
         * @param seqId   序列号
         * @param reason  原因
         */
        void onDiscarded(int cmd, int seqId, String reason);
    }

    /* ==================== ⑦ 内部类 ==================== */

    private static final class PendingMessage {
        final int cmd;
        final int seqId;
        final Map<Integer, byte[]> fragments = new HashMap<>();

        int socketId;
        int dataLen = -1;
        int totalFrags;
        int receivedBytes;
        long lastTime;
        byte[] ip;
        int port;

        PendingMessage(int cmd, int seqId) {
            this.cmd = cmd;
            this.seqId = seqId;
            this.lastTime = System.currentTimeMillis();
        }
    }
}
