package com.jieli.watchtesttool.data.bean.device;

import android.bluetooth.BluetoothDevice;

import androidx.annotation.NonNull;

import com.jieli.jl_rcsp.constant.StateCode;
import com.jieli.watchtesttool.util.AppUtil;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 设备连接状态
 * @since 2021/3/10
 */
public class DeviceConnection {
    @NonNull
    private BluetoothDevice device;
    private int status;

    public DeviceConnection(@NonNull BluetoothDevice device, int status) {
        this.device = device;
        this.status = status;
    }

    @NonNull
    public BluetoothDevice getDevice() {
        return device;
    }

    private void setDevice(@NonNull BluetoothDevice device) {
        this.device = device;
    }

    public int getStatus() {
        return status;
    }

    public void setStatus(int status) {
        this.status = status;
    }

    @Override
    public String toString() {
        return "DeviceConnectionData{" +
                "device=" + AppUtil.printBtDeviceInfo(device) +
                ", status=" + StateCode.printConnectionState(status) +
                '}';
    }
}
