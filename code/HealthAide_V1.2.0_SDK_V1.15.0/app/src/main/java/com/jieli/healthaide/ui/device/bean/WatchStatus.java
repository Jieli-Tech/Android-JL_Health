package com.jieli.healthaide.ui.device.bean;

import android.bluetooth.BluetoothDevice;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 手表状态
 * @since 2021/3/11
 */
public class WatchStatus {
    private BluetoothDevice device;
    private int exception;

    public WatchStatus(BluetoothDevice device) {
        setDevice(device);
    }

    public BluetoothDevice getDevice() {
        return device;
    }

    public WatchStatus setDevice(BluetoothDevice device) {
        this.device = device;
        return this;
    }

    public int getException() {
        return exception;
    }

    public WatchStatus setException(int exception) {
        this.exception = exception;
        return this;
    }

    @Override
    public String toString() {
        return "WatchStatus{" +
                "device=" + device +
                ", exception=" + exception +
                '}';
    }
}
