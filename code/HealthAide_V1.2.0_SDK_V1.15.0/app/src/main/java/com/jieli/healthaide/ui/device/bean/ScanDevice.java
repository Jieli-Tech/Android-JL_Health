package com.jieli.healthaide.ui.device.bean;

import android.bluetooth.BluetoothDevice;

import androidx.annotation.NonNull;

import com.jieli.bluetooth_connect.bean.ble.BleScanMessage;
import com.jieli.healthaide.data.constant.Annotations;
import com.jieli.healthaide.util.HealthUtil;
import com.jieli.jl_rcsp.constant.StateCode;

/**
 * 发现设备信息
 *
 * @author zqjasonZhong
 * @since 2021/3/10
 */
public class ScanDevice {
    /**
     * 设备对象
     */
    @NonNull
    private final BluetoothDevice device;
    /**
     * BLE广播信息
     */
    private final BleScanMessage bleScanMessage;
    /**
     * 连接状态
     */
    @Annotations.ConnectionState
    private int connectStatus = StateCode.CONNECTION_DISCONNECT;


    public ScanDevice(@NonNull BluetoothDevice device, BleScanMessage scanMessage) {
       this.device = device;
       this.bleScanMessage = scanMessage;
    }

    @NonNull
    public BluetoothDevice getDevice() {
        return device;
    }

    public BleScanMessage getBleScanMessage() {
        return bleScanMessage;
    }

    @Annotations.ConnectionState
    public int getConnectStatus() {
        return connectStatus;
    }

    public ScanDevice setConnectStatus(@Annotations.ConnectionState int connectStatus) {
        this.connectStatus = connectStatus;
        return this;
    }

    public boolean isConnected(){
        return connectStatus == StateCode.CONNECTION_OK;
    }

    public boolean isDisconnected(){
        return connectStatus == StateCode.CONNECTION_DISCONNECT;
    }

    @Override
    public String toString() {
        return "ScanDevice{" +
                "device=" + HealthUtil.printBtDeviceInfo(device) +
                ", connectStatus=" + StateCode.printConnectionState(connectStatus) +
                ",\nbleScanMessage=" + bleScanMessage +
                '}';
    }
}
