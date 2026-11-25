package com.jieli.watchtesttool.tool.netproxy.transport.ble;

import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import com.jieli.bluetooth_connect.interfaces.listener.OnBtBleListener;
import java.util.UUID;

/**
 * {@link OnBtBleListener} 空实现，便于按需覆写。
 *
 * @author zqjasonZhong
 * @since 2026/10/28
 */
public abstract class SimpleBtBleListener extends OnBtBleListener {

    @Override
    public void onConnectionUpdatedCallback(BluetoothGatt gatt, int interval, int latency, int timeout, int status) {
    }

    @Override
    public void onBleConnection(BluetoothDevice device, int status) {
    }

    @Override
    public void onBleDataNotify(BluetoothDevice device, UUID serviceUuid, UUID characteristicsUuid, byte[] data) {
    }

    @Override
    public void onBleNotificationStatus(BluetoothDevice device, UUID serviceUuid, UUID characteristicUuid, boolean bEnabled) {
    }

    @Override
    public void onBleWriteStatus(BluetoothDevice device, UUID serviceUuid, UUID characteristicsUuid, byte[] data, int status) {
    }

    @Override
    public void onBleMtuChanged(BluetoothDevice device, int block, int status) {
    }

    @Override
    public void onBleBond(BluetoothDevice device, int bondStatus) {
    }

    @Override
    public void onSwitchBleDevice(BluetoothDevice device) {
    }
}
