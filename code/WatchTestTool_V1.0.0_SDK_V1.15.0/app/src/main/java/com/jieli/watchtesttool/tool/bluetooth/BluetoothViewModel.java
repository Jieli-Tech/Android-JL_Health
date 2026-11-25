package com.jieli.watchtesttool.tool.bluetooth;

import android.bluetooth.BluetoothDevice;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.jieli.jl_rcsp.constant.StateCode;
import com.jieli.jl_rcsp.constant.WatchError;
import com.jieli.jl_rcsp.interfaces.watch.OnWatchCallback;
import com.jieli.jl_rcsp.util.JL_Log;
import com.jieli.watchtesttool.data.bean.device.DeviceConnection;
import com.jieli.watchtesttool.data.bean.result.OpResult;
import com.jieli.watchtesttool.tool.config.ConfigHelper;
import com.jieli.watchtesttool.tool.watch.WatchManager;
import com.jieli.watchtesttool.ui.base.BaseViewModel;
import com.jieli.watchtesttool.util.AppUtil;

/**
 * 蓝牙控制
 *
 * @author zqjasonZhong
 * @since 2021/3/8
 */
public class BluetoothViewModel extends BaseViewModel {
    protected final BluetoothHelper mBluetoothHelper = BluetoothHelper.getInstance();
    protected final WatchManager mWatchManager = WatchManager.getInstance();
    public final MutableLiveData<DeviceConnection> mConnectionDataMLD = new MutableLiveData<>();
    /**
     * 操作结果
     */
    protected final MutableLiveData<OpResult<Object>> opResultMLD = new MutableLiveData<>();

    public BluetoothViewModel() {
        mBluetoothHelper.addBluetoothEventListener(mBluetoothEventListener);
        mWatchManager.registerOnWatchCallback(mWatchCallback);

        if (isConnected()) {
            mConnectionDataMLD.setValue(new DeviceConnection(getConnectedDevice(), StateCode.CONNECTION_OK));
        }
    }

    @Override
    protected void destroy() {
        mBluetoothHelper.removeBluetoothEventListener(mBluetoothEventListener);
        mWatchManager.unregisterOnWatchCallback(mWatchCallback);
    }

    public LiveData<OpResult<Object>> getOpResultMLD() {
        return opResultMLD;
    }

    public int getDeviceConnection(BluetoothDevice device) {
        return mWatchManager.getBluetoothHelper().getConnectionStatus(device);
    }

    public boolean isConnectedDevice(BluetoothDevice device) {
        return mWatchManager.isDeviceConnected(device);
    }

    public boolean isConnected() {
        return isConnectedDevice(getConnectedDevice());
    }

    public BluetoothDevice getConnectedDevice() {
        return mWatchManager.getConnectedDevice();
    }

    private final BluetoothEventListener mBluetoothEventListener = new BluetoothEventListener() {
        @Override
        public void onConnection(BluetoothDevice device, int status) {
            int newState = AppUtil.convertWatchConnectStatus(status);
            if (newState != StateCode.CONNECTION_OK) {
                // BLE→SPP 切换期间 BLE 会先断开约 1 秒，这不是真正的链路断开。
                // 过滤掉这次事件，避免详情页收到 DISCONNECT 后直接 finish。
                if (mBluetoothHelper.isSwitchingToSpp(device)) {
                    JL_Log.d(tag, "onConnection", "BLE->SPP switching, ignore disconnect. device : "
                            + AppUtil.printBtDeviceInfo(device));
                    return;
                }
                mConnectionDataMLD.setValue(new DeviceConnection(device, newState));
            }
        }
    };

    private final OnWatchCallback mWatchCallback = new OnWatchCallback() {

        @Override
        public void onMandatoryUpgrade(BluetoothDevice device) {
            mConnectionDataMLD.setValue(new DeviceConnection(device, StateCode.CONNECTION_OK));
        }

        @Override
        public void onRcspInit(BluetoothDevice device, boolean isInit) {
            boolean isWatchMode = ConfigHelper.getInstance().isWatchMode();
            JL_Log.d(tag, "onRcspInit", "isInit : " + isInit + ", isWatchMode : " + isWatchMode);
            if (isInit && !isWatchMode) {
                mConnectionDataMLD.setValue(new DeviceConnection(device, StateCode.CONNECTION_OK));
            }
        }

        @Override
        public void onWatchSystemInit(int code) {
            if (code == WatchError.ERR_NONE) {
                mConnectionDataMLD.setValue(new DeviceConnection(getConnectedDevice(), StateCode.CONNECTION_OK));
            }
        }
    };
}
