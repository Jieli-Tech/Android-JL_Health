package com.jieli.watchtesttool.tool.netproxy.transport;

import android.bluetooth.BluetoothDevice;
import java.util.Collections;
import java.util.List;

/**
 * 网络代理承载通道。
 *
 * <p>传输层只负责“把一条逻辑消息透传出去”，不解析消息内容。
 * 一条消息可能包含一个或多个协议帧，具体如何分片、合并、走哪种底层通道由实现决定：
 * BLE 直连按 MTU 逐帧写，RCSP 大数据合并后一次传输。</p>
 *
 * @author zqjasonZhong
 * @since 2026/10/28
 */
public interface NetProxyTransport {

    /* ==================== ① 常量 ==================== */

    int ERROR_NOT_SUPPORTED = 1;
    int ERROR_NOTIFY_FAILED = 2;
    int ERROR_DISCONNECTED = 3;
    int ERROR_MTU_INVALID = 4;
    int ERROR_SEND_FAILED = 5;
    int ERROR_NOT_CONNECTED = 6;

    /* ==================== ④ 函数 ==================== */

    /**
     * 获取通道名称。
     *
     * @return 名称
     */
    String getName();

    /**
     * 启动通道。
     *
     * <p>GATT 等链路细节由具体实现自行获取，接口层不暴露 BLE 类型，
     * 便于 Phase 2 接入 RCSP。</p>
     *
     * @param device 蓝牙设备
     * @return true 表示启动成功
     */
    boolean start(BluetoothDevice device);

    /**
     * 停止通道。
     */
    void stop();

    /**
     * 是否已启动。
     *
     * @return true 表示已启动
     */
    boolean isStarted();

    /**
     * 获取当前有效载荷 MTU。
     *
     * <p>仅对按包发送的承载有效（BLE）；RCSP 没有 MTU 概念，返回 0。
     * 协议层的分片不再依赖该值。</p>
     *
     * @return MTU
     */
    int getMtu();

    /**
     * 透传发送一条逻辑消息。
     *
     * <p>frames 是组成该消息的完整协议帧，按发送顺序排列。实现只负责发送，
     * 不得在协议帧内部再切分：BLE 直连逐帧写，RCSP 合并后一次大数据传输。</p>
     *
     * @param frames 完整协议帧列表
     * @return true 表示已提交发送
     */
    boolean sendData(List<byte[]> frames);

    /**
     * 透传发送单帧。
     *
     * @param frame 完整协议帧
     * @return true 表示已提交发送
     */
    default boolean sendData(byte[] frame) {
        return frame != null && sendData(Collections.singletonList(frame));
    }

    /**
     * 设置数据接收监听器。
     *
     * @param listener 监听器
     */
    void setListener(OnDataListener listener);

    /* ==================== ⑥ 接口 ==================== */

    /**
     * 数据接收监听器。
     */
    interface OnDataListener {

        /**
         * 收到一段透传数据。
         *
         * <p>BLE 下通常是一个完整协议帧；RCSP 下可能是一次大数据传输的完整消息，
         * 其中包含多个协议帧，由上层负责拆帧。</p>
         *
         * @param data 原始数据
         */
        void onData(byte[] data);

        /**
         * 通道异常。
         *
         * @param code    错误码
         * @param message 错误信息
         */
        void onTransportError(int code, String message);
    }
}
