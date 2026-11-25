package com.jieli.watchtesttool.tool.netproxy.transport.ble;

import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattService;
import com.jieli.watchtesttool.tool.netproxy.config.NetProxyConfig;

/**
 * 网络代理能力探测。
 *
 * <p>Phase 1 通过 GATT 服务发现判断是否存在专属 UUID。</p>
 *
 * @author zqjasonZhong
 * @since 2026/10/28
 */
public final class NetProxyCapabilityChecker {
    /* ==================== ① 常量 ==================== */

    /* ==================== ② 常量函数 ==================== */

    private NetProxyCapabilityChecker() {
    }

    /**
     * 检查设备是否支持网络代理。
     *
     * @param gatt GATT 对象
     * @return 能力描述
     */
    public static NetProxyCapability check(BluetoothGatt gatt) {
        if (gatt == null) return NetProxyCapability.unsupported();
        BluetoothGattService service = gatt.getService(NetProxyConfig.UUID_SERVICE);
        if (service == null) return NetProxyCapability.unsupported();
        BluetoothGattCharacteristic writeCharacteristic =
                service.getCharacteristic(NetProxyConfig.UUID_WRITE);
        BluetoothGattCharacteristic notifyCharacteristic =
                service.getCharacteristic(NetProxyConfig.UUID_NOTIFY);
        if (writeCharacteristic == null || notifyCharacteristic == null) {
            return NetProxyCapability.unsupported();
        }
        int writeProperties = writeCharacteristic.getProperties();
        int writeFlag = BluetoothGattCharacteristic.PROPERTY_WRITE
                | BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE;
        if ((writeProperties & writeFlag) == 0) return NetProxyCapability.unsupported();
        int notifyProperties = notifyCharacteristic.getProperties();
        int notifyFlag = BluetoothGattCharacteristic.PROPERTY_NOTIFY
                | BluetoothGattCharacteristic.PROPERTY_INDICATE;
        if ((notifyProperties & notifyFlag) == 0) return NetProxyCapability.unsupported();
        return new NetProxyCapability(true, NetProxyConfig.UUID_SERVICE,
                NetProxyConfig.UUID_WRITE, NetProxyConfig.UUID_NOTIFY);
    }
}
