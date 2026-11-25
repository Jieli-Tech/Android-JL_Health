package com.jieli.healthaide.ui.device.add;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothDevice;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelUuid;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.lifecycle.MutableLiveData;

import com.jieli.bluetooth_connect.bean.ble.BleScanMessage;
import com.jieli.bluetooth_connect.constant.BluetoothConstant;
import com.jieli.bluetooth_connect.constant.JL_DeviceType;
import com.jieli.bluetooth_connect.util.BluetoothUtil;
import com.jieli.bluetooth_connect.util.ConnectUtil;
import com.jieli.healthaide.data.constant.Config;
import com.jieli.healthaide.tool.bluetooth.BluetoothEventListener;
import com.jieli.healthaide.tool.watch.WatchManager;
import com.jieli.healthaide.ui.device.BluetoothViewModel;
import com.jieli.healthaide.ui.device.bean.DeviceConnection;
import com.jieli.healthaide.ui.device.bean.ScanDevice;
import com.jieli.jl_rcsp.constant.StateCode;
import com.jieli.jl_rcsp.interfaces.watch.OnWatchCallback;
import com.jieli.jl_rcsp.util.JL_Log;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class DeviceConnectViewModel extends BluetoothViewModel {
    private final WatchManager mWatchManager = WatchManager.getInstance();
    public final MutableLiveData<Boolean> mBtAdapterStatusMLD = new MutableLiveData<>();
    public final MutableLiveData<Boolean> mScanStatusMLD = new MutableLiveData<>();
    public final MutableLiveData<ScanDevice> mScanDeviceMLD = new MutableLiveData<>();
    public final MutableLiveData<DeviceConnection> mConnectionDataMLD = new MutableLiveData<>();

    private final List<ScanDevice> foundDeviceList = new ArrayList<>();

    public final static int SCAN_DEVICE_TIMEOUT = 30 * 1000;

    private final Handler uiHandler = new Handler(Looper.getMainLooper());


    public DeviceConnectViewModel() {
        super();
        mBluetoothHelper.addBluetoothEventListener(mEventCallback);
        mWatchManager.registerOnWatchCallback(mWatchCallback);
        if (isScanning()) {
            mScanStatusMLD.setValue(true);
        }
    }

    @Override
    protected void onCleared() {
        super.onCleared();
        release();
    }

    private void release() {
        mBluetoothHelper.removeBluetoothEventListener(mEventCallback);
        mWatchManager.unregisterOnWatchCallback(mWatchCallback);
        stopScan();
        uiHandler.removeCallbacksAndMessages(null);
    }

    public boolean isSkipDevice(BluetoothDevice device) {
        return mWatchManager.isBleChangeSpp() && mBluetoothHelper.isBleChangeSpp(device);
    }

    public boolean isScanning() {
        return mBluetoothHelper.getBluetoothOp().isScanning();
    }

    public boolean scanDevice() {
        boolean ret;
        if (Config.DEFAULT_CONNECT_WAY == BluetoothConstant.PROTOCOL_TYPE_SPP) {
            ret = mBluetoothHelper.getBluetoothOp().startDeviceScan(SCAN_DEVICE_TIMEOUT);
        } else {
            ret = mBluetoothHelper.getBluetoothOp().startBLEScan(SCAN_DEVICE_TIMEOUT);
        }
        JL_Log.i(tag, "scanDevice", "" + ret);
        return ret;
    }

    public boolean stopScan() {
//        isAutoScan = false;
        if (mBluetoothHelper.getBluetoothOp().getScanType() == BluetoothConstant.SCAN_TYPE_BLE) {
            return mBluetoothHelper.getBluetoothOp().stopBLEScan();
        } else {
            return mBluetoothHelper.getBluetoothOp().stopDeviceScan();
        }
    }

    public void connectDevice(BluetoothDevice device, BleScanMessage bleScanMessage) {
        mBluetoothHelper.connectDevice(device, bleScanMessage);
    }

    public void disconnectDevice(BluetoothDevice device) {
        mBluetoothHelper.disconnectDevice(device);
    }

    private boolean hasScanDevice(BluetoothDevice device) {
        if (device == null) return false;
        return mBluetoothHelper.getBluetoothOp().getDiscoveredBluetoothDevices().contains(device);
    }

    private boolean isHasScanBtDevice(@NonNull ScanDevice scanDevice) {
        if (foundDeviceList.isEmpty()) {
            foundDeviceList.add(scanDevice);
            return false;
        }
        String deviceAddress = scanDevice.getDevice().getAddress();
        BleScanMessage bleScanMessage = scanDevice.getBleScanMessage();
        String edrAddress = null == bleScanMessage ? null : bleScanMessage.getEdrAddr();
        int deleteItemPos = -1;
        for (int i = 0; i < foundDeviceList.size(); i++) {
            ScanDevice cache = foundDeviceList.get(i);
            String cacheAddress = cache.getDevice().getAddress();
            BleScanMessage cacheAdvMsg = cache.getBleScanMessage();
            String advEdrAddress = null == cacheAdvMsg ? null : cacheAdvMsg.getEdrAddr();
            if (TextUtils.equals(deviceAddress, cacheAddress) || TextUtils.equals(deviceAddress, advEdrAddress)
                    || TextUtils.equals(edrAddress, cacheAddress) || TextUtils.equals(edrAddress, advEdrAddress)) {
                if (cacheAdvMsg == null && bleScanMessage != null) { //优先有广播包的
                    deleteItemPos = i;
                    break;
                }
                return true;
            }
        }
        if (deleteItemPos != -1) {
            foundDeviceList.remove(deleteItemPos);
            foundDeviceList.add(deleteItemPos, scanDevice);
        } else {
            foundDeviceList.add(scanDevice);
        }
        return false;
    }

    private void postFoundDevice(@NonNull ScanDevice scanDevice) {
        BluetoothDevice device = scanDevice.getDevice();
        BleScanMessage bleScanMessage = scanDevice.getBleScanMessage();
        //过滤手表设备的广播包
        if (bleScanMessage != null && bleScanMessage.getDeviceType() != JL_DeviceType.JL_DEVICE_TYPE_WATCH) {
            JL_Log.d(tag, "postFoundDevice", "filter other device...");
            return;
        }
        if (isConnectedDevice(device)) {
            JL_Log.d(tag, "postFoundDevice", "Device is connected.");
            return;
        }
        boolean ret = isHasScanBtDevice(scanDevice);
        JL_Log.d(tag, "postFoundDevice", ret + ", foundDeviceList size : " + foundDeviceList.size() + "\n" + scanDevice);
        if (ret) return; //有重复记录
        mScanDeviceMLD.setValue(scanDevice);
    }

    @SuppressLint("MissingPermission")
    private void syncSystemBtDevice() {
        if (!ConnectUtil.isHasConnectPermission(getContext())) return;
        List<BluetoothDevice> sysConnectedBtDeviceList = BluetoothUtil.getSystemConnectedBtDeviceList(getContext());
        if (sysConnectedBtDeviceList.isEmpty()) return;
        for (BluetoothDevice device : sysConnectedBtDeviceList) {
            if (!isConnectedDevice(device) && !isConnectingDevice(device)) {
                final ParcelUuid[] uuids = device.getUuids();
                if (null == uuids || uuids.length == 0) continue;
                boolean isTargetDevice = false;
                for (ParcelUuid parcelUuid : uuids) {
                    UUID uuid = parcelUuid.getUuid();
                    if (BluetoothConstant.UUID_SPP.equals(uuid) || BluetoothConstant.UUID_JIE_LI_SPP.equals(uuid)) {
                        isTargetDevice = true;
                        break;
                    }
                }
                if (isTargetDevice) {
                    postFoundDevice(new ScanDevice(device, null));
                }
            }
        }
    }

    private final BluetoothEventListener mEventCallback = new BluetoothEventListener() {
        @Override
        public void onAdapterStatus(boolean bEnabled) {
            mBtAdapterStatusMLD.postValue(bEnabled);
        }

        @Override
        public void onBtDiscovery(BluetoothDevice device, BleScanMessage bleScanMessage) {
            if (null == device) return;
            postFoundDevice(new ScanDevice(device, bleScanMessage));
        }

        @Override
        public void onBtDiscoveryStatus(boolean bBle, boolean bStart) {
            JL_Log.i(tag, "onBtDiscoveryStatus", "bStart = " + bStart);
            if (bStart) {
                foundDeviceList.clear();
            }
            mScanStatusMLD.setValue(bStart);
            if (bStart) {
                syncSystemBtDevice();
            }
        }
    };

    //回调设备初始化成功
    private final Runnable cbDeviceConnected = () -> {
        boolean isBleChangeSpp = mWatchManager.isBleChangeSpp();
        JL_Log.w(tag, "cbDeviceConnected", "isBleChangeSpp = " + isBleChangeSpp);
        if (isBleChangeSpp) return;
        mConnectionDataMLD.setValue(new DeviceConnection(getConnectedDevice(), StateCode.CONNECTION_OK));
    };

    private final OnWatchCallback mWatchCallback = new OnWatchCallback() {
        @Override
        public void onWatchSystemInit(int code) {
            if (code == 0) {
                uiHandler.removeCallbacks(cbDeviceConnected);
                uiHandler.postDelayed(cbDeviceConnected, 500L);
            }
        }

        @Override
        public void onConnectStateChange(BluetoothDevice device, int status) {
            boolean isSkipCallback = mWatchManager.isBleChangeSpp(); /*&& status == StateCode.CONNECTION_DISCONNECT*/
            JL_Log.i(tag, "onConnectStateChange", "device = " + device + ", isSkipCallback = " + isSkipCallback
                    + ", status = " + status);
            if (status == StateCode.CONNECTION_DISCONNECT) {
                uiHandler.removeCallbacks(cbDeviceConnected);
            }
            if (isSkipCallback) {
                JL_Log.w(tag, "onConnectStateChange", "skip callback.");
                return;
            }
            if (status != StateCode.CONNECTION_OK) {
                mConnectionDataMLD.setValue(new DeviceConnection(device, status));
            }
        }

        @Override
        public void onMandatoryUpgrade(BluetoothDevice device) {
            mConnectionDataMLD.setValue(new DeviceConnection(device, StateCode.CONNECTION_OK));
        }
    };

}