package com.jieli.watchtesttool.tool.netproxy.protocol;

/**
 * 网络代理帧编解码。
 *
 * <pre>
 * 控制帧: [0x00][CMD 1B][seq_id 2B BE][payload...]
 * 数据帧: [0x01][CMD 1B][seq_id 2B BE][frag_index 1B][total_frags 1B][payload...]
 * </pre>
 *
 * @author zqjasonZhong
 * @since 2026/10/28
 */
public final class FrameCodec {
    /* ==================== ① 常量 ==================== */

    private static final int CONTROL_MIN_LENGTH = 4;
    private static final int DATA_MIN_LENGTH = 6;

    /* ==================== ② 常量函数 ==================== */

    private FrameCodec() {
    }

    /**
     * 解析控制帧。
     *
     * @param raw 原始数据
     * @return 控制帧，格式非法返回 null
     */
    public static ControlFrame parseControl(byte[] raw) {
        if (raw == null || raw.length < CONTROL_MIN_LENGTH) return null;
        if ((raw[0] & 0xFF) != NetProxyProtocol.CHANNEL_CONTROL) return null;
        int cmd = raw[1] & 0xFF;
        int seqId = NetProxyProtocol.readUInt16(raw, 2);
        int payloadLen = raw.length - CONTROL_MIN_LENGTH;
        byte[] payload = new byte[payloadLen];
        if (payloadLen > 0) {
            System.arraycopy(raw, CONTROL_MIN_LENGTH, payload, 0, payloadLen);
        }
        return new ControlFrame(cmd, seqId, payload);
    }

    /**
     * 解析数据帧。
     *
     * @param raw 原始数据
     * @return 数据帧，格式非法返回 null
     */
    public static DataFrame parseData(byte[] raw) {
        if (raw == null || raw.length < DATA_MIN_LENGTH) return null;
        if ((raw[0] & 0xFF) != NetProxyProtocol.CHANNEL_DATA) return null;
        int cmd = raw[1] & 0xFF;
        int seqId = NetProxyProtocol.readUInt16(raw, 2);
        int fragIndex = raw[4] & 0xFF;
        int totalFrags = raw[5] & 0xFF;
        if (totalFrags <= 0 || fragIndex >= totalFrags) return null;
        int payloadLen = raw.length - DATA_MIN_LENGTH;
        byte[] payload = new byte[payloadLen];
        if (payloadLen > 0) {
            System.arraycopy(raw, DATA_MIN_LENGTH, payload, 0, payloadLen);
        }
        return new DataFrame(cmd, seqId, fragIndex, totalFrags, payload);
    }

    /**
     * 构建控制帧。
     *
     * @param cmd     命令码
     * @param seqId   序列号
     * @param payload 载荷
     * @return 控制帧
     */
    public static byte[] buildControl(int cmd, int seqId, byte[] payload) {
        int payloadLen = payload == null ? 0 : payload.length;
        byte[] frame = new byte[CONTROL_MIN_LENGTH + payloadLen];
        frame[0] = (byte) NetProxyProtocol.CHANNEL_CONTROL;
        frame[1] = (byte) cmd;
        NetProxyProtocol.writeUInt16(frame, 2, seqId);
        if (payloadLen > 0) {
            System.arraycopy(payload, 0, frame, CONTROL_MIN_LENGTH, payloadLen);
        }
        return frame;
    }

    /**
     * 构建数据帧。
     *
     * @param cmd        命令码
     * @param seqId      序列号
     * @param fragIndex  分片序号
     * @param totalFrags 总分片数
     * @param data       数据
     * @param offset     数据偏移
     * @param length     数据长度
     * @return 数据帧
     */
    public static byte[] buildData(int cmd, int seqId, int fragIndex, int totalFrags,
                                   byte[] data, int offset, int length) {
        int safeLength = length;
        if (data == null) {
            safeLength = 0;
        } else if (offset < 0 || offset > data.length) {
            safeLength = 0;
        } else if (length < 0 || offset + length > data.length) {
            safeLength = data.length - offset;
        }
        byte[] frame = new byte[DATA_MIN_LENGTH + safeLength];
        frame[0] = (byte) NetProxyProtocol.CHANNEL_DATA;
        frame[1] = (byte) cmd;
        NetProxyProtocol.writeUInt16(frame, 2, seqId);
        frame[4] = (byte) fragIndex;
        frame[5] = (byte) totalFrags;
        if (safeLength > 0) {
            System.arraycopy(data, offset, frame, DATA_MIN_LENGTH, safeLength);
        }
        return frame;
    }

    /* ==================== ⑦ 内部类 ==================== */

    /**
     * 控制帧。
     */
    public static final class ControlFrame {
        public final int cmd;
        public final int seqId;
        public final byte[] payload;

        ControlFrame(int cmd, int seqId, byte[] payload) {
            this.cmd = cmd;
            this.seqId = seqId;
            this.payload = payload;
        }
    }

    /**
     * 数据帧。
     */
    public static final class DataFrame {
        public final int cmd;
        public final int seqId;
        public final int fragIndex;
        public final int totalFrags;
        public final byte[] payload;

        DataFrame(int cmd, int seqId, int fragIndex, int totalFrags, byte[] payload) {
            this.cmd = cmd;
            this.seqId = seqId;
            this.fragIndex = fragIndex;
            this.totalFrags = totalFrags;
            this.payload = payload;
        }
    }
}
