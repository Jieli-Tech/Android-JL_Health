package com.jieli.watchtesttool.tool.netproxy.protocol;

import com.jieli.watchtesttool.tool.netproxy.config.NetProxyConfig;
import java.util.ArrayList;
import java.util.List;

/**
 * 透传数据拆帧。
 *
 * <p>BLE 下每段数据通常是一个完整协议帧；RCSP 大数据一次会交付整条消息，
 * 其中可能包含多个协议帧，需要按帧头拆开后再交给 {@link FrameCodec}。</p>
 *
 * <p>协议帧本身没有统一长度字段，这里按 CMD 的固定参数长度和数据通道的
 * 分片长度推导帧边界。因此要求：同一条消息内，非最后一个数据分片必须为
 * {@link NetProxyConfig#DATA_FRAG_SIZE} 字节。若后续改为一帧承载整段大数据，
 * 或“短数据帧 + 控制帧”混排，需要给协议补长度字段。</p>
 *
 * @author zqjasonZhong
 * @since 2026/11/06
 */
public final class FrameStreamDecoder {
    /* ==================== ② 常量函数 ==================== */

    private FrameStreamDecoder() {
    }

    /**
     * 将一段透传数据拆成协议帧列表。
     *
     * @param data 原始数据
     * @return 协议帧列表
     */
    public static List<byte[]> decode(byte[] data) {
        List<byte[]> frames = new ArrayList<>();
        if (data == null || data.length == 0) return frames;
        int offset = 0;
        while (offset < data.length) {
            int length = getFrameLength(data, offset);
            if (length <= 0 || offset + length > data.length) {
                length = data.length - offset;
            }
            byte[] frame = new byte[length];
            System.arraycopy(data, offset, frame, 0, length);
            frames.add(frame);
            offset += length;
        }
        return frames;
    }

    private static int getFrameLength(byte[] data, int offset) {
        int remain = data.length - offset;
        if (remain < 1) return 0;
        int channel = data[offset] & 0xFF;
        if (channel == NetProxyProtocol.CHANNEL_CONTROL) {
            return getControlFrameLength(data, offset, remain);
        }
        if (channel == NetProxyProtocol.CHANNEL_DATA) {
            return getDataFrameLength(remain);
        }
        return remain;
    }

    private static int getControlFrameLength(byte[] data, int offset, int remain) {
        int header = NetProxyConfig.CONTROL_HEADER_SIZE;
        if (remain < header + 1) return remain;
        int cmd = data[offset + 1] & 0xFF;
        int payloadOffset = offset + header;
        int payloadRemain = remain - header;
        int payloadLength;
        switch (cmd) {
            case NetProxyProtocol.CMD_DNS:
                payloadLength = 1 + (data[payloadOffset] & 0xFF);
                break;
            case NetProxyProtocol.CMD_CREATE:
                payloadLength = 3;
                break;
            case NetProxyProtocol.CMD_CLOSE:
                payloadLength = 1;
                break;
            case NetProxyProtocol.CMD_BIND:
            case NetProxyProtocol.CMD_CONNECT:
                payloadLength = 7;
                break;
            case NetProxyProtocol.CMD_WRITE:
                payloadLength = 3;
                break;
            case NetProxyProtocol.CMD_SENDTO:
                payloadLength = 10;
                break;
            case NetProxyProtocol.CMD_READ:
                payloadLength = 5;
                break;
            case NetProxyProtocol.CMD_RECVFROM:
                payloadLength = 6;
                break;
            case NetProxyProtocol.CMD_SETOPT:
                payloadLength = 4 + (payloadRemain > 3 ? (data[payloadOffset + 3] & 0xFF) : 0);
                break;
            case NetProxyProtocol.CMD_GETOPT:
                payloadLength = 3;
                break;
            case NetProxyProtocol.CMD_SELECT:
                payloadLength = getSelectPayloadLength(data, payloadOffset, payloadRemain);
                break;
            case NetProxyProtocol.CMD_GETTIME:
                payloadLength = 0;
                break;
            default:
                return remain;
        }
        int total = header + payloadLength;
        return total <= remain ? total : remain;
    }

    private static int getSelectPayloadLength(byte[] data, int payloadOffset, int payloadRemain) {
        if (payloadRemain < 1) return payloadRemain;
        int maxFdpPlusOne = data[payloadOffset] & 0xFF;
        int bitmapLength = (maxFdpPlusOne + 7) / 8;
        // maxfdp1(1) + 三个位图(3N) + has_timeout(1) + sec(4) + usec(4)
        return 1 + bitmapLength * 3 + 1 + 4 + 4;
    }

    private static int getDataFrameLength(int remain) {
        int header = NetProxyConfig.DATA_HEADER_SIZE;
        if (remain <= header) return remain;
        int maxFrame = header + NetProxyConfig.DATA_FRAG_SIZE;
        return Math.min(remain, maxFrame);
    }
}
