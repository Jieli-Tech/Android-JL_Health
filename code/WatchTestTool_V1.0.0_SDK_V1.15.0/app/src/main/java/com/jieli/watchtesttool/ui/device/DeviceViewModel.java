package com.jieli.watchtesttool.ui.device;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothDevice;
import android.os.ParcelUuid;
import android.os.SystemClock;
import android.text.TextUtils;

import androidx.lifecycle.MutableLiveData;

import com.jieli.bluetooth_connect.bean.ble.BleScanMessage;
import com.jieli.bluetooth_connect.bean.history.HistoryRecord;
import com.jieli.bluetooth_connect.constant.BluetoothConstant;
import com.jieli.bluetooth_connect.interfaces.IHistoryRecordOp;
import com.jieli.bluetooth_connect.interfaces.callback.OnHistoryRecordCallback;
import com.jieli.bluetooth_connect.util.BluetoothUtil;
import com.jieli.bluetooth_connect.util.ConnectUtil;
import com.jieli.bluetooth_connect.util.UuidUtil;
import com.jieli.jl_rcsp.constant.StateCode;
import com.jieli.jl_rcsp.constant.WatchError;
import com.jieli.jl_rcsp.interfaces.watch.OnWatchCallback;
import com.jieli.jl_rcsp.util.JL_Log;
import com.jieli.watchtesttool.data.bean.device.DeviceConnection;
import com.jieli.watchtesttool.data.bean.Event;
import com.jieli.watchtesttool.data.bean.HistoryDevice;
import com.jieli.watchtesttool.data.bean.device.ScanDevice;
import com.jieli.watchtesttool.tool.bluetooth.BluetoothEventListener;
import com.jieli.watchtesttool.tool.bluetooth.BluetoothViewModel;
import com.jieli.watchtesttool.tool.config.ConfigHelper;
import com.jieli.watchtesttool.util.AppUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 设备页逻辑
 * @since 2021/3/10
 */
public class DeviceViewModel extends BluetoothViewModel {

    /**
     * 扫描超时时间
     */
    private final static int SCAN_DEVICE_TIMEOUT = 30 * 1000;

    private final ConfigHelper mConfigHelper = ConfigHelper.getInstance();
    private final IHistoryRecordOp mHistoryRecordOp;

    public final MutableLiveData<Boolean> mBtAdapterStatusMLD = new MutableLiveData<>();
    public final MutableLiveData<Boolean> mScanStatusMLD = new MutableLiveData<>();
    public final MutableLiveData<ScanDevice> mScanDeviceMLD = new MutableLiveData<>();
    public final MutableLiveData<DeviceConnection> mDeviceStateMLD = new MutableLiveData<>();
    public final MutableLiveData<Event<BluetoothDevice>> mDeviceReadyMLD = new MutableLiveData<>();
    public final MutableLiveData<List<HistoryDevice>> mHistoryListMLD = new MutableLiveData<>();
    public final MutableLiveData<String> mTipMsgMLD = new MutableLiveData<>();

    /**
     * 已自动进入测试页的设备地址，避免重复跳转
     */
    private String mAutoOpenAddress;

    /**
     * 本次扫描中发现的历史设备地址
     */
    private final Set<String> mNearbyAddresses = ConcurrentHashMap.newKeySet();

    public DeviceViewModel() {
        mHistoryRecordOp = mBluetoothHelper.getBluetoothOp().getHistoryRecordHelper();
        mBluetoothHelper.addBluetoothEventListener(mDeviceEventListener);
        mWatchManager.registerOnWatchCallback(mDeviceWatchCallback);
    }

    @Override
    protected void destroy() {
        super.destroy();
        mBluetoothHelper.removeBluetoothEventListener(mDeviceEventListener);
        mWatchManager.unregisterOnWatchCallback(mDeviceWatchCallback);
        try {
            stopScan();
        } catch (Exception e) {
            JL_Log.e(tag, "onCleared", "stopScan error : " + e.getMessage());
        }
    }

    public boolean isScanning() {
        return mBluetoothHelper.getBluetoothOp().isScanning();
    }

    public boolean isConnecting() {
        return null != mBluetoothHelper.getBluetoothOp().getConnectingDevice();
    }

    public void startScan() {
        if (isScanning()) {
            stopScan();
            SystemClock.sleep(100);
        }
        clearNearbyState();
        boolean ret = mBluetoothHelper.getBluetoothOp().startBLEScan(SCAN_DEVICE_TIMEOUT);
        JL_Log.i(tag, "startScan >> " + ret);
        if (!ret) {
            mScanStatusMLD.postValue(false);
        }
    }

    public void stopScan() {
        mBluetoothHelper.getBluetoothOp().stopBLEScan();
    }

    public void connectScanDevice(ScanDevice scanDevice) {
        if (null == scanDevice) return;
        mBluetoothHelper.connectDevice(scanDevice.getDevice(), scanDevice.getBleScanMessage());
    }

    public void disconnectDevice(BluetoothDevice device) {
        if (null == device) return;
        mBluetoothHelper.disconnectDevice(device);
    }

    /**
     * 重新连接历史设备
     */
    public void reconnectHistory(HistoryDevice historyDevice) {
        if (null == historyDevice || null == historyDevice.getRecord()) return;
        stopScan();
        mHistoryRecordOp.connectHistoryRecord(historyDevice.getRecord(), new OnHistoryRecordCallback() {
            @Override
            public void onSuccess(HistoryRecord record) {
                getHistoryList();
            }

            @Override
            public void onFailed(int code, String message) {
                mTipMsgMLD.postValue(message);
                getHistoryList();
            }
        });
    }

    /**
     * 删除历史记录
     */
    public void removeHistory(HistoryDevice historyDevice) {
        if (null == historyDevice || null == historyDevice.getRecord()) return;
        mHistoryRecordOp.removeHistoryRecord(historyDevice.getAddress(), new OnHistoryRecordCallback() {
            @Override
            public void onSuccess(HistoryRecord record) {
                getHistoryList();
            }

            @Override
            public void onFailed(int code, String message) {
                mTipMsgMLD.postValue(message);
            }
        });
    }

    public void getHistoryList() {
        List<HistoryDevice> list = new ArrayList<>();
        if (BluetoothUtil.isBluetoothEnable()) {
            List<HistoryRecord> records = mHistoryRecordOp.getHistoryRecordList();
            if (null != records) {
                for (HistoryRecord record : records) {
                    if (null == record) continue;
                    HistoryDevice historyDevice = new HistoryDevice(record);
                    historyDevice.setConnection(mBluetoothHelper.getConnectionStatus(historyDevice.getDevice()));
                    historyDevice.setNearby(isNearby(historyDevice));
                    list.add(historyDevice);
                }
            }
        }
        mHistoryListMLD.postValue(list);
    }

    /**
     * 判断设备是否已存在于历史记录中
     */
    public boolean isHistoryDevice(BluetoothDevice device) {
        if (null == device) return false;
        List<HistoryRecord> records = mHistoryRecordOp.getHistoryRecordList();
        if (null == records) return false;
        for (HistoryRecord record : records) {
            if (mHistoryRecordOp.isMatchDevice(record.getAddress(), device.getAddress())) {
                return true;
            }
        }
        return false;
    }

    private boolean isNearby(HistoryDevice device) {
        if (null == device) return false;
        for (String address : mNearbyAddresses) {
            if (device.isMatchAddress(address)) return true;
        }
        return false;
    }

    /**
     * 更新历史设备的附近状态
     */
    private void updateHistoryDeviceNearby(BluetoothDevice device) {
        if (null == device) return;
        final String address = device.getAddress();
        if (TextUtils.isEmpty(address) || !mNearbyAddresses.add(address)) return;
        List<HistoryDevice> list = mHistoryListMLD.getValue();
        if (null == list) return;
        boolean changed = false;
        for (HistoryDevice item : list) {
            if (!item.isNearby() && item.isMatchAddress(address)) {
                item.setNearby(true);
                changed = true;
            }
        }
        if (changed) mHistoryListMLD.postValue(new ArrayList<>(list));
    }

    /**
     * 重新扫描时清空上次的附近状态
     */
    private void clearNearbyState() {
        if (mNearbyAddresses.isEmpty()) return;
        mNearbyAddresses.clear();
        List<HistoryDevice> list = mHistoryListMLD.getValue();
        if (null == list) return;
        boolean changed = false;
        for (HistoryDevice item : list) {
            if (item.isNearby()) {
                item.setNearby(false);
                changed = true;
            }
        }
        if (changed) mHistoryListMLD.postValue(new ArrayList<>(list));
    }

    private void postDeviceReady(BluetoothDevice device) {
        if (null == device || !isConnectedDevice(device)) return;
        final String address = device.getAddress();
        if (null != address && address.equals(mAutoOpenAddress)) return;
        mAutoOpenAddress = address;
        JL_Log.i(tag, "postDeviceReady", AppUtil.printBtDeviceInfo(device));
        mDeviceReadyMLD.postValue(new Event<>(device));
    }

    @SuppressLint("MissingPermission")
    private void syncSystemBtDeviceList() {
        List<BluetoothDevice> connectedList = BluetoothUtil.getSystemConnectedBtDeviceList(getContext());
        if (connectedList.isEmpty() || !ConnectUtil.isHasConnectPermission(getContext())) return;
        boolean isUseSppWay = mConfigHelper.isSPPConnectWay();
        for (BluetoothDevice sysConnectDev : connectedList) {
            if (!mBluetoothHelper.isConnectedBtDevice(sysConnectDev) && !hasScanDevice(sysConnectDev)) {
                final ParcelUuid[] uuids = sysConnectDev.getUuids();
                if (null == uuids || uuids.length == 0) continue;
                boolean isTargetDevice = false;
                for (ParcelUuid parcelUuid : uuids) {
                    UUID uuid = parcelUuid.getUuid();
                    if (isUseSppWay && UuidUtil.equalUUID(BluetoothConstant.UUID_SPP, uuid)) {
                        isTargetDevice = true;
                        break;
                    } else if (!isUseSppWay && UuidUtil.equalUUID(BluetoothConstant.UUID_JIE_LI_SPP, uuid)) {
                        isTargetDevice = true;
                        break;
                    }
                }
                if (isTargetDevice) {
                    mScanDeviceMLD.postValue(new ScanDevice(sysConnectDev, null));
                }
            }
        }
    }

    private boolean hasScanDevice(BluetoothDevice device) {
        if (device == null) return false;
        return mBluetoothHelper.getBluetoothOp().getDiscoveredBluetoothDevices().contains(device);
    }

    private final BluetoothEventListener mDeviceEventListener = new BluetoothEventListener() {
        @Override
        public void onAdapterStatus(boolean bEnabled) {
            mBtAdapterStatusMLD.postValue(bEnabled);
            if (bEnabled) {
                getHistoryList();
            }
        }

        @Override
        public void onBtDiscoveryStatus(boolean bBle, boolean bStart) {
            mScanStatusMLD.postValue(bStart);
            if (bStart) {
                final BluetoothDevice device = getConnectedDevice();
                if (isConnected() && !hasScanDevice(device) && !isHistoryDevice(device)) {
                    mScanDeviceMLD.postValue(new ScanDevice(device, null)
                            .setConnectStatus(StateCode.CONNECTION_OK));
                }
                syncSystemBtDeviceList();
            }
        }

        @Override
        public void onBtDiscovery(BluetoothDevice device, BleScanMessage bleScanMessage) {
            if (null == device) return;
            if (isHistoryDevice(device)) { //历史设备在“我的设备”中展示，这里只更新附近状态
                updateHistoryDeviceNearby(device);
                return;
            }
            mScanDeviceMLD.postValue(new ScanDevice(device, bleScanMessage));
        }

        @Override
        public void onConnection(BluetoothDevice device, int status) {
            int newState = AppUtil.convertWatchConnectStatus(status);
            if (newState != StateCode.CONNECTION_OK && mBluetoothHelper.isSwitchingToSpp(device)) {
                // BLE→SPP 切换：BLE 的断开是流程的一部分。这里既不能清 mAutoOpenAddress
                // （否则 SPP 连上后 RCSP 再次初始化会重复自动进入详情页），
                // 也不能把 DISCONNECT 抛给 UI（详情页会收到断开直接 finish）。
                JL_Log.d(tag, "onConnection", "BLE->SPP switching, ignore disconnect. device : "
                        + AppUtil.printBtDeviceInfo(device));
                return;
            }
            if (newState == StateCode.CONNECTION_DISCONNECT) {
                mAutoOpenAddress = null;
            }
            mDeviceStateMLD.postValue(new DeviceConnection(device, newState));
            getHistoryList();
        }

        @Override
        public void onHistoryRecord(int op, HistoryRecord record) {
            getHistoryList();
        }
    };

    private final OnWatchCallback mDeviceWatchCallback = new OnWatchCallback() {
        @Override
        public void onRcspInit(BluetoothDevice device, boolean isInit) {
            if (isInit && !mConfigHelper.isWatchMode()) {
                postDeviceReady(device);
            }
        }

        @Override
        public void onWatchSystemInit(int code) {
            if (code == WatchError.ERR_NONE) {
                postDeviceReady(getConnectedDevice());
            }
        }

        @Override
        public void onWatchSystemException(BluetoothDevice device, int sysStatus) {
            //系统异常时也进入测试页，由测试页负责恢复系统
            postDeviceReady(device);
        }

        @Override
        public void onMandatoryUpgrade(BluetoothDevice device) {
            postDeviceReady(device);
        }

        @Override
        public void onResourceUpdateUnfinished(BluetoothDevice device) {
            postDeviceReady(device);
        }
    };
}
