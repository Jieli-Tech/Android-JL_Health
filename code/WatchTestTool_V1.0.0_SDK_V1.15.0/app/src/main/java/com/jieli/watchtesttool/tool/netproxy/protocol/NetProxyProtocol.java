package com.jieli.watchtesttool.tool.netproxy.protocol;

/**
 * 网络代理协议常量与字节序工具。
 *
 * <p>协议中所有多字节整数均为大端（BE）。</p>
 *
 * @author zqjasonZhong
 * @since 2026/10/28
 */
public final class NetProxyProtocol {
    /* ==================== ① 常量 ==================== */

    /**
     * 控制通道前缀。
     */
    public static final int CHANNEL_CONTROL = 0x00;
    /**
     * 数据通道前缀。
     */
    public static final int CHANNEL_DATA = 0x01;

    /**
     * DNS 解析。
     */
    public static final int CMD_DNS = 0x01;
    /**
     * 创建 socket。
     */
    public static final int CMD_CREATE = 0x02;
    /**
     * 关闭 socket。
     */
    public static final int CMD_CLOSE = 0x03;
    /**
     * UDP bind。
     */
    public static final int CMD_BIND = 0x04;
    /**
     * connect。
     */
    public static final int CMD_CONNECT = 0x05;
    /**
     * TCP 发送。
     */
    public static final int CMD_WRITE = 0x06;
    /**
     * UDP 发送。
     */
    public static final int CMD_SENDTO = 0x07;
    /**
     * TCP 接收。
     */
    public static final int CMD_READ = 0x08;
    /**
     * UDP 接收。
     */
    public static final int CMD_RECVFROM = 0x09;
    /**
     * 设置 socket 选项。
     */
    public static final int CMD_SETOPT = 0x0A;
    /**
     * 读取 socket 选项。
     */
    public static final int CMD_GETOPT = 0x0B;
    /**
     * I/O 多路复用。
     */
    public static final int CMD_SELECT = 0x0C;
    /**
     * 获取 APP 侧 UTC 时间。
     */
    public static final int CMD_GETTIME = 0x0D;

    /**
     * 成功。
     */
    public static final int RESULT_SUCCESS = 0;
    /**
     * 失败。
     */
    public static final int RESULT_FAIL = -1;
    /**
     * 无数据 / 超时。
     */
    public static final int RESULT_NO_DATA = -2;

    /**
     * socket 类型 TCP。
     */
    public static final int SOCKET_TYPE_TCP = 0;
    /**
     * socket 类型 UDP。
     */
    public static final int SOCKET_TYPE_UDP = 1;

    /**
     * 非阻塞选项。
     */
    public static final int OPT_NBIO = 0x04;
    /**
     * TCP_NODELAY。
     */
    public static final int OPT_NODELAY = 0x10;
    /**
     * SO_KEEPALIVE。
     */
    public static final int OPT_KEEPALIVE = 0x20;
    /**
     * SO_RCVBUF。
     */
    public static final int OPT_RCVBUF = 0x40;
    /**
     * SO_SNDBUF。
     */
    public static final int OPT_SNDBUF = 0x80;

    /* ==================== ② 常量函数 ==================== */

    private NetProxyProtocol() {
    }

    /**
     * 命令码转可读字符串。
     *
     * @param cmd 命令码
     * @return 可读名称
     */
    public static String printCmd(int cmd) {
        switch (cmd) {
            case CMD_DNS:
                return "DNS";
            case CMD_CREATE:
                return "CREATE";
            case CMD_CLOSE:
                return "CLOSE";
            case CMD_BIND:
                return "BIND";
            case CMD_CONNECT:
                return "CONNECT";
            case CMD_WRITE:
                return "WRITE";
            case CMD_SENDTO:
                return "SENDTO";
            case CMD_READ:
                return "READ";
            case CMD_RECVFROM:
                return "RECVFROM";
            case CMD_SETOPT:
                return "SETOPT";
            case CMD_GETOPT:
                return "GETOPT";
            case CMD_SELECT:
                return "SELECT";
            case CMD_GETTIME:
                return "GETTIME";
            default:
                return "UNKNOWN(0x" + Integer.toHexString(cmd) + ")";
        }
    }

    /**
     * 是否为需要数据通道的命令。
     *
     * @param cmd 命令码
     * @return true 表示载荷走数据通道
     */
    public static boolean isDataChannelCmd(int cmd) {
        return cmd == CMD_WRITE || cmd == CMD_SENDTO;
    }

    /**
     * 读取无符号 16 位大端整数。
     *
     * @param data   数据
     * @param offset 偏移
     * @return 无符号值
     */
    public static int readUInt16(byte[] data, int offset) {
        if (data == null || offset < 0 || offset + 2 > data.length) return 0;
        return ((data[offset] & 0xFF) << 8) | (data[offset + 1] & 0xFF);
    }

    /**
     * 读取有符号 16 位大端整数。
     *
     * @param data   数据
     * @param offset 偏移
     * @return 有符号值
     */
    public static int readInt16(byte[] data, int offset) {
        return (short) readUInt16(data, offset);
    }

    /**
     * 读取无符号 32 位大端整数。
     *
     * @param data   数据
     * @param offset 偏移
     * @return 无符号值
     */
    public static long readUInt32(byte[] data, int offset) {
        if (data == null || offset < 0 || offset + 4 > data.length) return 0;
        return ((long) (data[offset] & 0xFF) << 24)
                | ((long) (data[offset + 1] & 0xFF) << 16)
                | ((long) (data[offset + 2] & 0xFF) << 8)
                | (data[offset + 3] & 0xFF);
    }

    /**
     * 写入 16 位大端整数。
     *
     * @param data   目标数组
     * @param offset 偏移
     * @param value  值
     */
    public static void writeUInt16(byte[] data, int offset, int value) {
        if (data == null || offset < 0 || offset + 2 > data.length) return;
        data[offset] = (byte) ((value >> 8) & 0xFF);
        data[offset + 1] = (byte) (value & 0xFF);
    }

    /**
     * 写入 32 位大端整数。
     *
     * @param data   目标数组
     * @param offset 偏移
     * @param value  值
     */
    public static void writeUInt32(byte[] data, int offset, long value) {
        if (data == null || offset < 0 || offset + 4 > data.length) return;
        data[offset] = (byte) ((value >> 24) & 0xFF);
        data[offset + 1] = (byte) ((value >> 16) & 0xFF);
        data[offset + 2] = (byte) ((value >> 8) & 0xFF);
        data[offset + 3] = (byte) (value & 0xFF);
    }

    /**
     * 1 字节结果。
     *
     * @param result 结果
     * @return 结果数组
     */
    public static byte[] byteResult(int result) {
        return new byte[]{(byte) result};
    }

    /**
     * 2 字节大端结果。
     *
     * @param result 结果
     * @return 结果数组
     */
    public static byte[] shortResult(int result) {
        byte[] data = new byte[2];
        writeUInt16(data, 0, result);
        return data;
    }

    /**
     * 将 1 字节结果与附加数据拼接。
     *
     * @param result 结果
     * @param extra  附加数据
     * @return 拼接后的数组
     */
    public static byte[] resultWithData(int result, byte[] extra) {
        int extraLen = extra == null ? 0 : extra.length;
        byte[] data = new byte[1 + extraLen];
        data[0] = (byte) result;
        if (extraLen > 0) {
            System.arraycopy(extra, 0, data, 1, extraLen);
        }
        return data;
    }

    /**
     * 将 2 字节结果与附加数据拼接。
     *
     * @param result 结果
     * @param extra  附加数据
     * @return 拼接后的数组
     */
    public static byte[] shortResultWithData(int result, byte[] extra) {
        int extraLen = extra == null ? 0 : extra.length;
        byte[] data = new byte[2 + extraLen];
        writeUInt16(data, 0, result);
        if (extraLen > 0) {
            System.arraycopy(extra, 0, data, 2, extraLen);
        }
        return data;
    }
}
