package com.jieli.healthaide.ui.device;

import android.bluetooth.BluetoothDevice;
import android.content.Context;

import androidx.lifecycle.ViewModel;

import com.jieli.bluetooth_connect.bean.history.HistoryRecord;
import com.jieli.bluetooth_connect.impl.BluetoothManager;
import com.jieli.bluetooth_connect.interfaces.callback.OnHistoryRecordCallback;
import com.jieli.bluetooth_connect.util.BluetoothUtil;
import com.jieli.healthaide.HealthApplication;
import com.jieli.healthaide.data.constant.Annotations;
import com.jieli.healthaide.tool.bluetooth.BluetoothHelper;
import com.jieli.healthaide.util.HealthUtil;

/**
 * 蓝牙控制
 *
 * @author zqjasonZhong
 * @since 2021/3/8
 */
public class BluetoothViewModel extends ViewModel {
    protected String tag = getClass().getSimpleName();
    public final BluetoothHelper mBluetoothHelper = BluetoothHelper.getInstance();

    @Annotations.ConnectionState
    public int getDeviceConnection(BluetoothDevice device) {
        return HealthUtil.convertWatchConnectStatus(mBluetoothHelper.getConnectionStatus(device));
    }

    public boolean isConnectedDevice(BluetoothDevice device) {
        return mBluetoothHelper.isConnectedBtDevice(device);
    }

    public boolean isConnectingDevice(BluetoothDevice device) {
        if (null == device) return false;
        BluetoothManager operation = mBluetoothHelper.getBluetoothOp();
        if (null == operation) return false;
        boolean ret = BluetoothUtil.deviceEquals(operation.getConnectingDevice(), device);
        if (!ret) {
            ret = BluetoothUtil.deviceEquals(operation.getConnectingBrEdrDevice(), device);
        }
        return ret;
    }

    public boolean isUsingDevice(BluetoothDevice device) {
        return mBluetoothHelper.isUsedBtDevice(device);
    }

    public boolean isMatchDevice(BluetoothDevice device, BluetoothDevice device1) {
        return mBluetoothHelper.getBluetoothOp().isMatchDevice(device, device1);
    }

    public boolean isConnected() {
        return mBluetoothHelper.isConnectedDevice();
    }

    public BluetoothDevice getConnectedDevice() {
        return mBluetoothHelper.getConnectedBtDevice();
    }

    public void disconnectDevice(BluetoothDevice device) {
        mBluetoothHelper.disconnectDevice(device);
    }

    public void connectHistoryRecord(HistoryRecord record, OnHistoryRecordCallback callback) {
        mBluetoothHelper.connectHistoryRecord(record, callback);
    }

    public Context getContext() {
        return HealthApplication.getAppViewModel().getApplication();
    }
}
