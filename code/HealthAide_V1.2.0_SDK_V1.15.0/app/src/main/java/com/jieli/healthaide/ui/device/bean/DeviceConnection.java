package com.jieli.healthaide.ui.device.bean;

import android.bluetooth.BluetoothDevice;

import androidx.annotation.NonNull;

import com.jieli.healthaide.data.constant.Annotations;
import com.jieli.healthaide.util.HealthUtil;
import com.jieli.jl_rcsp.constant.StateCode;

/**
 * DeviceConnection
 *
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 设备状态
 * @since 2021/3/10
 */
public class DeviceConnection {

    /**
     * 设备对象
     */
    @NonNull
    private final BluetoothDevice device;
    /**
     * 连接状态
     */
    @Annotations.ConnectionState
    private int status;

    public DeviceConnection(@NonNull BluetoothDevice device) {
        this(device, StateCode.CONNECTION_DISCONNECT);
    }

    public DeviceConnection(@NonNull BluetoothDevice device,
                            @Annotations.ConnectionState int status) {
        this.device = device;
        this.status = status;
    }

    @NonNull
    public BluetoothDevice getDevice() {
        return device;
    }


    @Annotations.ConnectionState
    public int getStatus() {
        return status;
    }

    public void setStatus(@Annotations.ConnectionState int status) {
        this.status = status;
    }

    public boolean isConnected(){
        return status == StateCode.CONNECTION_OK;
    }

    public boolean isDisconnected(){
        return status == StateCode.CONNECTION_DISCONNECT;
    }

    public boolean isConnecting(){
        return status == StateCode.CONNECTION_CONNECTING;
    }

    @Override
    public String toString() {
        return "DeviceConnection{" +
                "device=" + HealthUtil.printBtDeviceInfo(device) +
                ", status=" + StateCode.printConnectionState(status) +
                '}';
    }
}
