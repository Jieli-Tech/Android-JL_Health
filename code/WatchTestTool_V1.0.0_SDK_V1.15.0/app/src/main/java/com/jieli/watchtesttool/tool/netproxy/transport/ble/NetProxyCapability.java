package com.jieli.watchtesttool.tool.netproxy.transport.ble;

import java.util.UUID;

/**
 * 网络代理能力描述。
 *
 * @author zqjasonZhong
 * @since 2026/10/28
 */
public class NetProxyCapability {
    /* ==================== ① 常量 ==================== */

    /* ==================== ② 常量函数 ==================== */

    /**
     * 不支持网络代理的能力对象。
     *
     * @return 能力对象
     */
    public static NetProxyCapability unsupported() {
        return new NetProxyCapability(false, null, null, null);
    }

    /* ==================== ③ 变量 ==================== */

    private final boolean supported;
    private final UUID serviceUuid;
    private final UUID writeUuid;
    private final UUID notifyUuid;

    /* ==================== ④ 函数 ==================== */

    public NetProxyCapability(boolean supported, UUID serviceUuid, UUID writeUuid, UUID notifyUuid) {
        this.supported = supported;
        this.serviceUuid = serviceUuid;
        this.writeUuid = writeUuid;
        this.notifyUuid = notifyUuid;
    }

    public boolean isSupported() {
        return supported;
    }

    public UUID getServiceUuid() {
        return serviceUuid;
    }

    public UUID getWriteUuid() {
        return writeUuid;
    }

    public UUID getNotifyUuid() {
        return notifyUuid;
    }

    @Override
    public String toString() {
        return "NetProxyCapability{" +
                "supported=" + supported +
                ", serviceUuid=" + serviceUuid +
                ", writeUuid=" + writeUuid +
                ", notifyUuid=" + notifyUuid +
                '}';
    }
}
