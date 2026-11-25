package com.jieli.watchtesttool.tool.netproxy.transport.rcsp;

import android.bluetooth.BluetoothDevice;
import com.jieli.watchtesttool.tool.netproxy.config.NetProxyConfig;
import com.jieli.watchtesttool.tool.netproxy.transport.NetProxyTransport;
import com.jieli.watchtesttool.util.WLog;
import java.util.List;

/**
 * RCSP 大数据承载（Phase 2，待实现）。
 *
 * <p>传输层按“一条逻辑消息”透传，而不是按 241B 分片建会话：</p>
 * <ul>
 *     <li>发送：把一组完整协议帧合并成一条消息，调用一次
 *     {@code WatchManager.sendLargeData(new SendParams(TYPE_NET_PROXY_DATA,
 *     DATA_TRANSFER_VERSION, 4096, 4096, payload), callback)}；</li>
 *     <li>{@code sendLimit/receiveLimit = 4096} 是 SDK 内部分包上限，不是会话上限，
 *     4KB/8KB 消息都可以一次传输完成；</li>
 *     <li>接收：{@code onReceiveBigData(device, type, data)} 交付完整消息，
 *     可能包含多个协议帧，由上层拆帧；</li>
 *     <li>与文件传输/OTA/图传共用 RCSP，必须串行排队；</li>
 *     <li>保留 {@code [0x01]} 分片，与 BLE 直连保持一致。</li>
 * </ul>
 *
 * @author zqjasonZhong
 * @since 2026/10/28
 */
public class RcspDataTransport implements NetProxyTransport {
    /* ==================== ① 常量 ==================== */

    /**
     * 网络代理在 RCSP 中的数据类型。
     */
    public static final int TYPE_NET_PROXY_DATA = 9;
    /**
     * RCSP 单包收发上限，仅用于 SDK 内部分包，不是单次会话上限。
     */
    public static final int PACKET_LIMIT = 4096;

    /* ==================== ③ 变量 ==================== */

    private OnDataListener mListener;
    private volatile boolean mStarted;

    /* ==================== ④ 函数 ==================== */

    @Override
    public String getName() {
        return "RCSP-Data";
    }

    @Override
    public boolean start(BluetoothDevice device) {
        WLog.w(NetProxyConfig.TAG, "start", "RcspDataTransport is not implemented yet.");
        return false;
    }

    @Override
    public void stop() {
        mStarted = false;
    }

    @Override
    public boolean isStarted() {
        return mStarted;
    }

    @Override
    public int getMtu() {
        // RCSP 没有 MTU 概念，分片由 RCSP 大数据层负责。
        return 0;
    }

    @Override
    public boolean sendData(List<byte[]> frames) {
        if (!mStarted || frames == null || frames.isEmpty()) return false;
        // TODO Phase 2: 合并 frames 为一条消息，通过 sendLargeData 一次发送，
        //  并等待 onStop/onError 后再发下一条消息（RCSP 大数据传输不能并发）。
        return false;
    }

    @Override
    public void setListener(OnDataListener listener) {
        mListener = listener;
    }
}
