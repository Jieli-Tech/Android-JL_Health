package com.jieli.watchtesttool.data.bean.device;

import android.bluetooth.BluetoothDevice;

import androidx.annotation.NonNull;

import com.jieli.bluetooth_connect.bean.ble.BleScanMessage;
import com.jieli.bluetooth_connect.constant.BluetoothConstant;
import com.jieli.jl_rcsp.constant.StateCode;
import com.jieli.watchtesttool.util.AppUtil;

/**
 * 发现设备信息
 *
 * @author zqjasonZhong
 * @since 2021/3/10
 */
public class ScanDevice {
    private int connectStatus = BluetoothConstant.CONNECT_STATE_DISCONNECT;

    @NonNull
    private final BluetoothDevice mDevice;
    private BleScanMessage mBleScanMessage;

    public ScanDevice(@NonNull BluetoothDevice device, BleScanMessage scanMessage) {
        this.mDevice = device;
        this.mBleScanMessage = scanMessage;
    }

    @NonNull
    public BluetoothDevice getDevice() {
        return mDevice;
    }

    public BleScanMessage getBleScanMessage() {
        return mBleScanMessage;
    }

    public ScanDevice setBleScanMessage(BleScanMessage bleScanMessage) {
        mBleScanMessage = bleScanMessage;
        return this;
    }

    public int getConnectStatus() {
        return connectStatus;
    }

    public ScanDevice setConnectStatus(int connectStatus) {
        this.connectStatus = connectStatus;
        return this;
    }

    @Override
    public String toString() {
        return "ScanDevice{" +
                "mDevice=" + AppUtil.printBtDeviceInfo(mDevice) +
                ", connectStatus=" + StateCode.printConnectionState(connectStatus) +
                ", mBleScanMessage=" + mBleScanMessage +
                '}';
    }
}
