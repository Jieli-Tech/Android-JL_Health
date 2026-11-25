package com.jieli.watchtesttool.tool.netproxy.command;

import com.jieli.watchtesttool.tool.netproxy.config.NetProxyConfig;
import com.jieli.watchtesttool.tool.netproxy.protocol.FrameCodec;
import com.jieli.watchtesttool.util.WLog;
import java.util.ArrayList;
import java.util.List;

/**
 * 数据通道分片构建。
 *
 * <p>帧格式与承载无关，统一按 {@link NetProxyConfig#DATA_FRAG_SIZE} 切片：
 * BLE 直连由传输层逐帧写，RCSP 由传输层合并成一次大数据传输。</p>
 *
 * @author zqjasonZhong
 * @since 2026/10/28
 */
public class FragmentSender {
    /* ==================== ④ 函数 ==================== */

    /**
     * 构建数据帧列表。
     *
     * @param cmd   命令码
     * @param seqId 序列号
     * @param data  数据
     * @return 数据帧列表；数据非法或分片数超限返回 null
     */
    public List<byte[]> buildDataFrames(int cmd, int seqId, byte[] data) {
        if (data == null || data.length == 0) return new ArrayList<>();
        int totalFrags = (data.length + NetProxyConfig.DATA_FRAG_SIZE - 1)
                / NetProxyConfig.DATA_FRAG_SIZE;
        if (totalFrags <= 0 || totalFrags > NetProxyConfig.MAX_FRAG_COUNT) {
            WLog.e(NetProxyConfig.TAG, "buildDataFrames", "invalid frag count. len = "
                    + data.length + ", totalFrags = " + totalFrags);
            return null;
        }
        List<byte[]> frames = new ArrayList<>(totalFrags);
        int offset = 0;
        for (int i = 0; i < totalFrags; i++) {
            int length = Math.min(NetProxyConfig.DATA_FRAG_SIZE, data.length - offset);
            frames.add(FrameCodec.buildData(cmd, seqId, i, totalFrags, data, offset, length));
            offset += length;
        }
        return frames;
    }
}
