package com.jieli.watchtesttool.tool.netproxy.config;

import java.util.UUID;

/**
 * 网络代理协议配置。
 *
 * <p>Phase 1 使用 BLE 专属 UUID 直连；UUID 暂为占位值，待固件提供后替换。</p>
 *
 * @author zqjasonZhong
 * @since 2026/10/28
 */
public final class NetProxyConfig {
    /* ==================== ① 常量 ==================== */

    /**
     * 占位 Service UUID。
     *
     * <p>TODO 固件提供正式 UUID 后替换。</p>
     */
    public static final UUID UUID_SERVICE = UUID.fromString("0000ff00-0000-1000-8000-00805f9b34fb");
    /**
     * 占位 Write UUID。
     *
     * <p>TODO 固件提供正式 UUID 后替换。</p>
     */
    public static final UUID UUID_WRITE = UUID.fromString("0000ff01-0000-1000-8000-00805f9b34fb");
    /**
     * 占位 Notify UUID。
     *
     * <p>TODO 固件提供正式 UUID 后替换。</p>
     */
    public static final UUID UUID_NOTIFY = UUID.fromString("0000ff02-0000-1000-8000-00805f9b34fb");

    /**
     * 数据通道帧头长度。
     */
    public static final int DATA_HEADER_SIZE = 6;
    /**
     * 数据通道单帧最大载荷。
     *
     * <p>按协议文档：BLE 包总长 247，减去 6 字节帧头，载荷为 241。
     * 若固件口径改为“数据载荷 247”，把该值改为 247，
     * {@link #REQUIRED_MTU} 会自动变为 253。</p>
     */
    public static final int DATA_FRAG_SIZE = 241;
    /**
     * 单帧最大长度（帧头 + 数据载荷）。
     */
    public static final int MAX_FRAME_SIZE = DATA_HEADER_SIZE + DATA_FRAG_SIZE;
    /**
     * 协议要求的最小 BLE 有效载荷 MTU。
     *
     * <p>这是 {@code getBleMtu()} 的返回值，对应一帧的完整长度
     * （6 字节帧头 + 241 字节数据）。</p>
     *
     * <p>MTU 协商由连接层负责：APP 统一请求 ATT MTU 512
     * （连接库参数 509），设备端限制到 247。网络代理只读取
     * {@code getBleMtu()} 的结果，不重复发起 MTU 申请。</p>
     */
    public static final int REQUIRED_MTU = MAX_FRAME_SIZE;
    /**
     * 单条消息允许的最大分片数（total_frags 为 1 字节）。
     */
    public static final int MAX_FRAG_COUNT = 255;
    /**
     * 控制通道帧头长度。
     */
    public static final int CONTROL_HEADER_SIZE = 4;

    /**
     * 默认命令超时。
     */
    public static final int DEFAULT_TIMEOUT_MS = 5000;
    /**
     * TCP 连接超时，需小于设备侧等待的 10 秒。
     */
    public static final int CONNECT_TIMEOUT_MS = 8000;
    /**
     * DNS 解析超时，需小于设备侧等待的 5 秒。
     */
    public static final int DNS_TIMEOUT_MS = 4000;
    /**
     * READ/RECVFROM 最大阻塞时间，需小于设备侧等待的 5 秒。
     */
    public static final int READ_TIMEOUT_MS = 4500;
    /**
     * 未指定超时时的 SELECT 最大阻塞时间。
     */
    public static final int SELECT_MAX_TIMEOUT_MS = 30000;
    /**
     * 数据重组清理超时。
     */
    public static final int REASSEMBLY_TIMEOUT_MS = 15000;

    /**
     * 设备侧返回的 socket 句柄为 1 字节，0 保留。
     */
    public static final int MIN_SOCKET_ID = 1;
    /**
     * socket 句柄上限。
     */
    public static final int MAX_SOCKET_ID = 255;

    /**
     * 日志 TAG。
     */
    public static final String TAG = "NetProxy";

    /* ==================== ② 常量函数 ==================== */

    private NetProxyConfig() {
    }

    /**
     * 根据 BLE 有效载荷 MTU 计算单帧可承载的数据载荷。
     *
     * <p>数据帧有 6 字节帧头，必须留出该开销，避免整帧超过 MTU。</p>
     *
     * @param mtu 有效载荷 MTU
     * @return 单帧最大数据载荷
     */
    public static int getMaxDataPayload(int mtu) {
        return Math.max(0, mtu - DATA_HEADER_SIZE);
    }
}
