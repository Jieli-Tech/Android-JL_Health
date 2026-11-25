package com.jieli.healthaide.ui.device.watch;

import android.bluetooth.BluetoothDevice;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.Observer;

import com.jieli.bluetooth_connect.bean.history.HistoryRecord;
import com.jieli.bluetooth_connect.constant.BluetoothConstant;
import com.jieli.bluetooth_connect.impl.BluetoothManager;
import com.jieli.bluetooth_connect.interfaces.callback.OnHistoryRecordCallback;
import com.jieli.bluetooth_connect.util.BluetoothUtil;
import com.jieli.bluetooth_connect.util.CHexConverter;
import com.jieli.healthaide.R;
import com.jieli.healthaide.data.constant.Config;
import com.jieli.healthaide.tool.aiui.model.OpResult;
import com.jieli.healthaide.tool.bluetooth.BluetoothEventListener;
import com.jieli.healthaide.tool.history.HistoryRecordManager;
import com.jieli.healthaide.tool.history.HistoryTask;
import com.jieli.healthaide.tool.history.OnServiceRecordListener;
import com.jieli.healthaide.tool.watch.OnDeviceConfigureListener;
import com.jieli.healthaide.tool.watch.WatchManager;
import com.jieli.healthaide.tool.watch.WatchServerCacheHelper;
import com.jieli.healthaide.tool.watch.cache.WatchCacher;
import com.jieli.healthaide.ui.device.BluetoothViewModel;
import com.jieli.healthaide.ui.device.bean.DevPowerMsg;
import com.jieli.healthaide.ui.device.bean.DevRecordListBean;
import com.jieli.healthaide.ui.device.bean.DeviceConnection;
import com.jieli.healthaide.ui.device.bean.DeviceHistoryRecord;
import com.jieli.healthaide.ui.device.bean.WatchInfo;
import com.jieli.healthaide.ui.device.bean.WatchOpData;
import com.jieli.healthaide.ui.device.bean.WatchStatus;
import com.jieli.healthaide.ui.device.history.HistoryRecordViewModel;
import com.jieli.healthaide.util.CalendarUtil;
import com.jieli.healthaide.util.GlobalScope;
import com.jieli.healthaide.util.HealthUtil;
import com.jieli.jl_fatfs.FatFsErrCode;
import com.jieli.jl_fatfs.interfaces.OnFatFileProgressListener;
import com.jieli.jl_fatfs.utils.FatUtil;
import com.jieli.jl_health_http.model.WatchFileMsg;
import com.jieli.jl_health_http.model.WatchProduct;
import com.jieli.jl_health_http.model.device.DevMessage;
import com.jieli.jl_rcsp.constant.StateCode;
import com.jieli.jl_rcsp.constant.WatchConstant;
import com.jieli.jl_rcsp.constant.WatchError;
import com.jieli.jl_rcsp.interfaces.watch.OnWatchCallback;
import com.jieli.jl_rcsp.interfaces.watch.OnWatchOpCallback;
import com.jieli.jl_rcsp.model.WatchConfigure;
import com.jieli.jl_rcsp.model.base.BaseError;
import com.jieli.jl_rcsp.model.device.BatteryInfo;
import com.jieli.jl_rcsp.model.device.DeviceInfo;
import com.jieli.jl_rcsp.model.device.settings.v0.DialExpandInfo;
import com.jieli.jl_rcsp.model.response.TargetInfoResponse;
import com.jieli.jl_rcsp.util.JL_Log;
import com.jieli.jl_rcsp.util.RcspUtil;

import java.util.ArrayList;
import java.util.List;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 手表操作ViewModel
 * @since 2021/3/10
 */
public class WatchViewModel extends BluetoothViewModel {

    /**
     * 读取设备剩余空间
     */
    public static final int OP_READ_FREE_SIZE = 0x1000;
    /**
     * 请求产品信息
     */
    public static final int OP_REQUEST_PRODUCT_MSG = 0x1001;
    /**
     * 查询表盘文件列表
     */
    public static final int OP_QUERY_DIAL_LIST = 0x1002;
    /**
     * 查询正在使用的表盘信息
     */
    public static final int OP_GET_CURRENT_DIAL = 0x1003;
    /**
     * 设置使用的表盘
     */
    public static final int OP_SET_CURRENT_DIAL = 0x1004;


    protected final WatchManager mWatchManager = WatchManager.getInstance();
    protected final WatchServerCacheHelper mWatchServerCacheHelper = WatchServerCacheHelper.getInstance();

    private final HistoryRecordManager mHistoryRecordManager = HistoryRecordManager.getInstance();


    public final MutableLiveData<DeviceConnection> mConnectionDataMLD = new MutableLiveData<>();
    public final MutableLiveData<WatchStatus> mWatchStatusMLD = new MutableLiveData<>();
    public final MutableLiveData<ArrayList<WatchInfo>> mWatchListMLD = new MutableLiveData<>();
    public final MutableLiveData<WatchOpData> mWatchOpDataMLD = new MutableLiveData<>();
    public final MutableLiveData<DevPowerMsg> mDevPowerMsgMLD = new MutableLiveData<>();
    public final MutableLiveData<DevRecordListBean> mHistoryRecordListMLD = new MutableLiveData<>();
    public final MutableLiveData<Integer> mHistoryRecordChangeMLD = new MutableLiveData<>();
    public final MutableLiveData<HistoryRecordViewModel.HistoryConnectStatus> mHistoryConnectStatusMLD = new MutableLiveData<>();
    public final MutableLiveData<BluetoothDevice> mDeviceConfigureMLD = new MutableLiveData<>();

    protected final MutableLiveData<OpResult<Object>> opResultMLD = new MutableLiveData<>();

    private boolean isRequestWatchMsg;
    private DeviceHistoryRecord reconnectRecord;

    private long freeSize;

    private static final int MSG_RECONNECT_HISTORY_TIMEOUT = 2034;
    private final Handler mUIHandler = new Handler(Looper.getMainLooper(), new Handler.Callback() {
        @Override
        public boolean handleMessage(@NonNull Message msg) {
            if (MSG_RECONNECT_HISTORY_TIMEOUT == msg.what && reconnectRecord != null) {
                BluetoothDevice device = getRemoteDevice(reconnectRecord.getHistoryRecord().getAddress());
                if (isConnectedDevice(device)) {
                    callbackReconnectHistorySuccess();
                } else {
                    callbackReconnectHistoryFailure();
                }
            }
            return true;
        }
    });

    private final Observer<DeviceConnection> watchConnectionObserver = deviceConnection -> {
        final BluetoothDevice device = deviceConnection.getDevice();
        if (mUIHandler.hasMessages(MSG_RECONNECT_HISTORY_TIMEOUT) && reconnectRecord != null) {
            BluetoothDevice reconnectDevice = getRemoteDevice(reconnectRecord.getHistoryRecord().getAddress());
            if (BluetoothUtil.deviceEquals(reconnectDevice, device)) {
                if (!deviceConnection.isConnecting()) {
                    mUIHandler.removeMessages(MSG_RECONNECT_HISTORY_TIMEOUT);
                }
                if (deviceConnection.isConnected()) {
                    callbackReconnectHistorySuccess();
                } else {
                    callbackReconnectHistoryFailure();
                }
            }
        }
    };

    public WatchViewModel() {
        super();
        mWatchManager.addOnDeviceConfigureListener(mOnDeviceConfigureListener);
        mBluetoothHelper.addBluetoothEventListener(mEventListener);
        mWatchManager.registerOnWatchCallback(mOnWatchCallback);
        mHistoryRecordManager.addOnServiceRecordListener(mRecordListener);
        mConnectionDataMLD.observeForever(watchConnectionObserver);
    }

    @Override
    protected void onCleared() {
        super.onCleared();
        release();
    }

    protected void release() {
        mConnectionDataMLD.removeObserver(watchConnectionObserver);
        mHistoryRecordManager.removeOnServiceRecordListener(mRecordListener);
        mBluetoothHelper.removeBluetoothEventListener(mEventListener);
        mWatchManager.removeOnDeviceConfigureListener(mOnDeviceConfigureListener);
        mWatchManager.unregisterOnWatchCallback(mOnWatchCallback);
    }

    public LiveData<OpResult<Object>> getOpResultMLD() {
        return opResultMLD;
    }

    public long getDeviceFreeSize() {
        return freeSize;
    }

    public boolean isBleChangeSpp() {
        return mWatchManager.isBleChangeSpp();
    }

    public boolean isCallWorkState() {
        final DeviceInfo deviceInfo = getDeviceInfo(getConnectedDevice());
        return deviceInfo != null && deviceInfo.getPhoneStatus() == WatchConstant.DEVICE_PHONE_STATUS_CALLING
                && !isSupportOperatingInCalling();
    }

    public boolean isSupportOperatingInCalling() {
        WatchConfigure configuration = mWatchManager.getWatchConfigure(getConnectedDevice());
        if (null == configuration) return false;
        return configuration.getFunctionOption().isSupportOperatingInCalling();
    }

    public DeviceInfo getDeviceInfo(BluetoothDevice device) {
        return mWatchManager.getDeviceInfo(device);
    }

    public WatchConfigure getWatchConfigure(BluetoothDevice device) {
        return mWatchManager.getWatchConfigure(device);
    }

    public DialExpandInfo getDialExpandInfo(BluetoothDevice device) {
        return mWatchManager.getDialExpandInfo(device);
    }

    public boolean isWatchSystemInit(BluetoothDevice device) {
        if (!isConnectedDevice(device)) return false;
        return mWatchManager.isWatchSystemInit(device);
    }

    public boolean isSupportDialPayment() {
        return mWatchServerCacheHelper.isSupportDialPayment(mWatchManager);
    }

    /**
     * 判断产品信息缓存是否已过期
     *
     * @param uid int 客户ID
     * @param pid int 产品ID
     * @return boolean true表示已过期
     */
    public boolean isWatchProductCacheExpired(int uid, int pid) {
        return mWatchServerCacheHelper.isWatchProductCacheExpired(uid, pid);
    }

    public String getMac() {
        return getMac(getConnectedDevice());
    }

    public String getMac(BluetoothDevice device) {
        return mWatchManager.getMac(device);
    }

    @Override
    public int getDeviceConnection(BluetoothDevice device) {
        int state = super.getDeviceConnection(device);
        if (state == StateCode.CONNECTION_OK && !isWatchSystemInit(device)) {
            state = StateCode.CONNECTION_CONNECTING;
        }
        return state;
    }

    public int getConnectedDeviceConnectWay(BluetoothDevice device) {
        if (!mBluetoothHelper.isConnectedBtDevice(device)) return -1;
        BluetoothManager btOp = mBluetoothHelper.getBluetoothOp();
        return btOp.isConnectedSppDevice(device) ? BluetoothConstant.PROTOCOL_TYPE_SPP : btOp.isConnectedGattOverBrEdrDevice(device)
                ? BluetoothConstant.PROTOCOL_TYPE_GATT_OVER_BR_EDR : BluetoothConstant.PROTOCOL_TYPE_BLE;
    }

    public void syncHistoryRecordList() {
        List<HistoryRecord> historyRecordList = mBluetoothHelper.getBluetoothOp().getHistoryRecordList();
        List<DeviceHistoryRecord> list = convertDeviceHistoryRecordByLocal(historyRecordList);
        mHistoryRecordListMLD.setValue(new DevRecordListBean(list, obtainUsingIndex(list))); //返回本地数据
        mHistoryRecordManager.syncHistoryRecordList();//请求服务器数据
    }

    public WatchInfo getUsingWatch() {
        return findUsingWatchInfo(mWatchListMLD.getValue());
    }

    public void listWatchList() {
        syncWatchList(false);
    }

    public void syncWatchList() {
        syncWatchList(true);
    }

    public void getCurrentWatch() {
        mWatchManager.getCurrentWatchMsg(new OnWatchOpCallback<WatchInfo>() {
            @Override
            public void onSuccess(WatchInfo result) {
                postOpResult(OP_GET_CURRENT_DIAL, WatchError.ERR_NONE, "", result);
                updateUsingWatch(result);
            }

            @Override
            public void onFailed(BaseError error) {
                if (null == error) return;
                JL_Log.w(tag, "getCurrentWatch", "onFailed: " + error);
                postOpResult(OP_GET_CURRENT_DIAL, error.getSubCode(), error.getMessage(), null);
            }
        });
    }

    public void enableCurrentWatch(String fatPath) {
        mWatchManager.enableCurrentWatch(fatPath, new OnWatchOpCallback<WatchInfo>() {
            @Override
            public void onSuccess(WatchInfo result) {
                postOpResult(OP_SET_CURRENT_DIAL, WatchError.ERR_NONE, "", result);
                updateUsingWatch(result);
            }

            @Override
            public void onFailed(BaseError error) {
                if (null == error) return;
                postOpResult(OP_SET_CURRENT_DIAL, error.getSubCode(), error.getMessage(), null);
            }
        });
    }

    public void deleteWatch(WatchInfo info) {
        if (null == info) {
            postWatchOpEnd(WatchOpData.OP_DELETE_FILE, null, FatFsErrCode.RES_INVALID_PARAMETER);
            return;
        }
        String filePath = info.getWatchFile() == null ? null : info.getWatchFile().getPath();
        if (mWatchListMLD.getValue() == null || mWatchListMLD.getValue().size() <= 2) {
            postWatchOpEnd(WatchOpData.OP_DELETE_FILE, filePath, FatFsErrCode.RES_OP_NOT_ALLOW,
                    "Device has at least two dial faces");
            return;
        }
        if (isCallWorkState()) {
            postWatchOpEnd(WatchOpData.OP_DELETE_FILE, filePath, WatchError.ERR_DEVICE_IN_CALLING,
                    getContext().getString(R.string.call_phone_error_tips));
            return;
        }
        mWatchManager.deleteWatch(info, new OnFatFileProgressListener() {
            @Override
            public void onStart(String filePath) {
                postWatchOpStart(WatchOpData.OP_DELETE_FILE, filePath);
            }

            @Override
            public void onProgress(float progress) {
                postWatchOpProgress(WatchOpData.OP_DELETE_FILE, filePath, progress);
            }

            @Override
            public void onStop(int result) {
                postWatchOpEnd(WatchOpData.OP_DELETE_FILE, filePath, result);
            }
        });
    }

    /**
     * 获取手表产品信息
     */
    public void getWatchProductMsg(int uid, int pid) {
        JL_Log.i(tag, "getWatchProductMsg", "uid = " + uid + ", pid = " + pid);
        mWatchServerCacheHelper.getWatchProductMsg(uid, pid, new WatchServerCacheHelper.IWatchHttpCallback<WatchProduct>() {
            @Override
            public void onSuccess(WatchProduct result) {
                JL_Log.i(tag, "getWatchProductMsg", "result = " + result);
                postOpResult(OP_REQUEST_PRODUCT_MSG, WatchError.ERR_NONE, "", result);
            }

            @Override
            public void onFailed(int code, String message) {
                JL_Log.e(tag, "getWatchProductMsg", "onFailed = " + code + ", message = " + message);
                postOpResult(OP_REQUEST_PRODUCT_MSG, code, message, null);
            }
        });
    }

    public void reconnectHistory(DeviceHistoryRecord historyRecord) {
        if (null == historyRecord) return;
        mHistoryConnectStatusMLD.postValue(new HistoryRecordViewModel.HistoryConnectStatus()
                .setConnectStatus(StateCode.CONNECTION_CONNECTING)
                .setRecord(historyRecord));
        if (historyRecord.getSource() == DeviceHistoryRecord.SOURCE_SERVER) {
            this.reconnectRecord = historyRecord;
            HistoryRecordManager.getInstance().reconnectHistory(historyRecord.getHistoryRecord(), mOnHistoryRecordCallback);
            return;
        }
        //直连设备
       /* if (!mUIHandler.hasMessages(MSG_RECONNECT_HISTORY_TIMEOUT)) {
            JL_Log.e(TAG, "reconnectHistory : " + historyRecord.getHistoryRecord());
            boolean isSpecialWay = historyRecord.getHistoryRecord().getDevType() == JL_DeviceType.JL_DEVICE_TYPE_WATCH
                    && historyRecord.getHistoryRecord().getConnectType() == BluetoothConstant.PROTOCOL_TYPE_SPP;
            BluetoothDevice device = isSpecialWay ?
                    getRemoteDevice(historyRecord.getHistoryRecord().getMappedAddress()) :
                    getRemoteDevice(historyRecord.getHistoryRecord().getAddress());
            if (device == null) {
                callbackReconnectHistoryFailure();
                return;
            }
            int connectWay = isSpecialWay ? BluetoothConstant.PROTOCOL_TYPE_BLE : historyRecord.getHistoryRecord().getConnectType();
            JL_Log.e(TAG, "reconnectHistory : device : " + device + ", connectWay = " + connectWay);
            if (mBluetoothHelper.getBluetoothOp().connectBtDevice(device, connectWay)) {//开始回连设备
                this.reconnectRecord = historyRecord;
                mUIHandler.sendEmptyMessageDelayed(MSG_RECONNECT_HISTORY_TIMEOUT, 36 * 1000);
            } else { //回连失败
                callbackReconnectHistoryFailure();
            }
        }*/
        connectHistoryRecord(historyRecord.getHistoryRecord(), mOnHistoryRecordCallback);
    }

    public void requestFreeSize() {
        mWatchManager.getWatchSysLeftSize(new OnWatchOpCallback<Long>() {
            @Override
            public void onSuccess(Long result) {
                freeSize = null == result ? 0 : result;
                JL_Log.d(tag, "requestFreeSize", "freeSize ---> " + freeSize);
                postOpResult(OP_READ_FREE_SIZE, WatchError.ERR_NONE, "", freeSize);
            }

            @Override
            public void onFailed(BaseError error) {
                if (null == error) return;
                postOpResult(OP_READ_FREE_SIZE, error.getSubCode(), error.getMessage(), null);
            }
        });
    }

    protected void postOpResult(int op, int code, String message, Object result) {
        if (code == WatchError.ERR_NONE) {
            JL_Log.d(tag, "postOpResult", "op : " + RcspUtil.formatInt(op) + ", code : " + RcspUtil.formatInt(code)
                    + ",\n result : " + result);
        } else {
            JL_Log.e(tag, "postOpResult", "op : " + RcspUtil.formatInt(op) + ", code : " + RcspUtil.formatInt(code)
                    + "\n message : " + message);
        }
        opResultMLD.postValue(new OpResult<>()
                .setOp(op)
                .setCode(code)
                .setMessage(message)
                .setResult(result));
    }

    private void syncWatchList(boolean isFromDevice) {
        JL_Log.d(tag, "syncWatchList", "isFromDevice : " + isFromDevice);
        final OnWatchOpCallback<ArrayList<WatchInfo>> callback = new OnWatchOpCallback<ArrayList<WatchInfo>>() {
            @Override
            public void onSuccess(ArrayList<WatchInfo> result) {
                List<String> taskList = new ArrayList<>();
                JL_Log.d(tag, "syncWatchList", CalendarUtil.formatString("===============>>start[%d]<<===============", result.size()));
                for (WatchInfo info : result) {
                    JL_Log.d(tag, "syncWatchList", info.toString());
                    if (!TextUtils.isEmpty(info.getUuid())
                            && mWatchServerCacheHelper.isWatchFileCacheExpired(mWatchManager, info.getUuid())) {
                        taskList.add(info.getUuid());
                        JL_Log.d(tag, "syncWatchList", "add Task --> " + info.getUuid());
                    }
                }
                JL_Log.d(tag, "syncWatchList", "===============>>end<<===============");
                if (!taskList.isEmpty()) {
                    if (!isRequestWatchMsg) {
                        isRequestWatchMsg = true;
                        //开始请求表盘信息
                        requestWatchMsgList(taskList);
                    }
                }
                mWatchListMLD.setValue(result);
                //设备没有表盘时不需要再查询当前表盘，避免多跑一次设备轮询
                if (!result.isEmpty() && null == findUsingWatchInfo(result)) {
                    getCurrentWatch();
                }
            }

            @Override
            public void onFailed(BaseError error) {
                if (null == error) return;
                JL_Log.e(tag, "syncWatchList", "onFailed: " + error);
                postOpResult(OP_QUERY_DIAL_LIST, error.getSubCode(), error.getMessage(), null);
            }
        };
        if (isFromDevice) {
            mWatchManager.updateWatchFileListByDevice(callback);
        } else {
            mWatchManager.listWatchFileList(callback);
        }
    }

    private List<DeviceHistoryRecord> convertDeviceHistoryRecordByLocal(List<HistoryRecord> historyList) {
        if (historyList == null || historyList.isEmpty()) {
            return new ArrayList<>();
        }
        List<DeviceHistoryRecord> list = new ArrayList<>();
        for (HistoryRecord record : historyList) {
            DeviceHistoryRecord deviceHistoryRecord = new DeviceHistoryRecord(record);
            deviceHistoryRecord.setSource(DeviceHistoryRecord.SOURCE_LOCAL);
            deviceHistoryRecord.setDialExpandInfo(WatchCacher.getInstance().getDialExpandInfo(record.getClassicAddress()));
            BluetoothDevice device = null;
            if (CHexConverter.checkBluetoothAddress(record.getUpdateAddress())) {
                device = getRemoteDevice(record.getUpdateAddress());
                int status = getDeviceConnection(device);
                if (status == StateCode.CONNECTION_DISCONNECT) { //当前状态为无效状态
                    device = null;
                }
            }
            if (null == device) {
                device = getRemoteDevice(record.getAddress());
            }
            if (device != null) {
                int status = getDeviceConnection(device);
                JL_Log.i(tag, "convertDeviceHistoryRecordByLocal", "status : " + StateCode.printConnectionState(status)
                        + ", device : " + HealthUtil.printBtDeviceInfo(device));
                deviceHistoryRecord.setStatus(status);
                if (status == StateCode.CONNECTION_OK) {
                    deviceHistoryRecord.setConnectedDev(device);
                    TargetInfoResponse deviceInfo = mWatchManager.getDeviceInfo(device);
                    if (deviceInfo != null) {
                        int battery = deviceInfo.getQuantity();
                        deviceHistoryRecord.setBattery(battery);
                    }
                } else {
                    deviceHistoryRecord.setBattery(0);
                }
            }
            list.add(deviceHistoryRecord);
        }
        return list;
    }

    public int obtainUsingIndex(List<DeviceHistoryRecord> list) {
        int index = 0;
        if (!list.isEmpty()) {
            for (int i = 0; i < list.size(); i++) {
                DeviceHistoryRecord historyRecord = list.get(i);
                if (historyRecord.isConnected()) {
                    BluetoothDevice device = getRemoteDevice(historyRecord.getHistoryRecord().getAddress());
                    if (device != null && BluetoothUtil.deviceEquals(device, getConnectedDevice())) {
                        index = i;
                        break;
                    }
                }
            }
        }
        JL_Log.d(tag, "obtainUsingIndex", "index : " + index);
        return index;
    }

    private void updateUsingWatch(WatchInfo watchInfo) {
        if (watchInfo == null || watchInfo.getWatchFile() == null) return;
        List<WatchInfo> cache = mWatchListMLD.getValue();
        if (null == cache) cache = new ArrayList<>();
        ArrayList<WatchInfo> list = new ArrayList<>(cache);
        if (!list.isEmpty()) {
            for (WatchInfo info : list) {
                if (info.getStatus() <= WatchInfo.WATCH_STATUS_NONE_EXIST || info.getWatchFile() == null)
                    continue;
                if (info.getWatchFile().equals(watchInfo.getWatchFile())) {
                    info.setStatus(WatchInfo.WATCH_STATUS_USING);
                } else {
                    info.setStatus(WatchInfo.WATCH_STATUS_EXIST);
                }
            }
        }
        JL_Log.d(tag, "updateUsingWatch", "" + watchInfo);
        mWatchListMLD.setValue(list);
    }

    private void updateWatchMsg(WatchFileMsg fileMsg) {
        if (null == fileMsg) return;
        ArrayList<WatchInfo> list = mWatchListMLD.getValue();
        if (list != null && !list.isEmpty()) {
            for (WatchInfo info : list) {
                if (info.getUuid().equals(fileMsg.getUuid())) {
                    info.setServerFile(fileMsg);
                    break;
                }
            }
        }
    }

    private void requestWatchMsgList(final List<String> taskList) {
        if (taskList.isEmpty()) {
            isRequestWatchMsg = false;
            //保证在主线程刷新消息
            GlobalScope.run(GlobalScope.Dispatch.MAIN, () -> mWatchListMLD.setValue(mWatchListMLD.getValue()));
            return;
        }
        String uuid = taskList.remove(0);
        JL_Log.d(tag, "requestWatchMsgList", "uuid = " + uuid);
        mWatchServerCacheHelper.queryWatchInfoByUUID(mWatchManager, uuid, new WatchServerCacheHelper.IWatchHttpCallback<WatchFileMsg>() {
            @Override
            public void onSuccess(WatchFileMsg result) {
                JL_Log.d(tag, "requestWatchMsgList", "result = " + result);
                //HTTP回调在异步线程，切换到主线程更新数据
                GlobalScope.run(GlobalScope.Dispatch.MAIN, () -> updateWatchMsg(result));
                requestWatchMsgList(taskList);
            }

            @Override
            public void onFailed(int code, String message) {
                JL_Log.w(tag, "requestWatchMsgList", "code = " + code + ", message = " + message);
                requestWatchMsgList(taskList);
            }
        });
    }

    protected void postWatchOpStart(int op, String filePath) {
        mWatchOpDataMLD.setValue(new WatchOpData()
                .setOp(op)
                .setState(WatchOpData.STATE_START)
                .setFilePath(filePath));
    }

    protected void postWatchOpProgress(int op, String filePath, float progress) {
        mWatchOpDataMLD.setValue(new WatchOpData()
                .setOp(op)
                .setState(WatchOpData.STATE_PROGRESS)
                .setFilePath(filePath)
                .setProgress(progress));
    }

    protected void postWatchOpEnd(int op, String filePath, int result, String message) {
        mWatchOpDataMLD.setValue(new WatchOpData()
                .setOp(op)
                .setState(WatchOpData.STATE_END)
                .setFilePath(filePath)
                .setResult(result)
                .setMessage(message));
    }

    protected void postWatchOpEnd(int op, String filePath, int result) {
        postWatchOpEnd(op, filePath, result, FatUtil.getFatFsErrorCodeMsg(result));
    }

    private void callbackReconnectHistoryFailure() {
        int code = WatchError.ERR_REMOTE_NOT_CONNECT;
        callbackReconnectHistoryFailure(code, WatchError.getErrorDesc(code));
    }

    private void callbackReconnectHistoryFailure(int code, String message) {
        if (reconnectRecord == null) return;
        mHistoryConnectStatusMLD.postValue(new HistoryRecordViewModel.HistoryConnectStatus()
                .setConnectStatus(StateCode.CONNECTION_DISCONNECT)
                .setRecord(reconnectRecord)
                .setCode(code)
                .setMessage(message));
        reconnectRecord = null;
    }

    private void callbackReconnectHistorySuccess() {
        if (reconnectRecord == null) return;
        mHistoryConnectStatusMLD.postValue(new HistoryRecordViewModel.HistoryConnectStatus()
                .setConnectStatus(StateCode.CONNECTION_OK)
                .setRecord(reconnectRecord));
        reconnectRecord = null;
    }

    private BluetoothDevice getRemoteDevice(String address) {
        return HealthUtil.getRemoteDevice(address);
    }

    private WatchInfo findUsingWatchInfo(List<WatchInfo> watchInfos) {
        if (null == watchInfos || watchInfos.isEmpty()) return null;
        for (WatchInfo info : watchInfos) {
            if (info.getStatus() == WatchInfo.WATCH_STATUS_USING) {
                return info;
            }
        }
        return null;
    }

    private final Runnable cbDeviceConnected = () -> {
        final BluetoothDevice device = getConnectedDevice();
        boolean isBleChangeSpp = isBleChangeSpp();
        JL_Log.i(tag, "cbDeviceConnected", "isBleChangeSpp = " + isBleChangeSpp);
        if (isBleChangeSpp) return;
        WatchStatus watchStatus = new WatchStatus(device);
        watchStatus.setException(0);
        mConnectionDataMLD.setValue(new DeviceConnection(device, StateCode.CONNECTION_OK));
        mWatchStatusMLD.postValue(watchStatus);
        if (Config.SYNC_DEV_POWER) mWatchManager.requestDevicePower(null); //请求同步电量
    };

    private final BluetoothEventListener mEventListener = new BluetoothEventListener() {
        @Override
        public void onHistoryRecord(int op, HistoryRecord record) {
            if (op == BluetoothConstant.HISTORY_OP_MODIFY && isBleChangeSpp()) return;
            mHistoryRecordChangeMLD.postValue(op);
        }
    };

    private final OnWatchCallback mOnWatchCallback = new OnWatchCallback() {

        @Override
        public void onConnectStateChange(BluetoothDevice device, int status) {
            boolean isBleChangeSpp = isBleChangeSpp();
            JL_Log.i(tag, "onConnectStateChange", "device = " + HealthUtil.printBtDeviceInfo(device)
                    + ", status = " + StateCode.printConnectionState(status) + ", isBleChangeSpp = " + isBleChangeSpp);
            if (status != StateCode.CONNECTION_CONNECTING) {
                mUIHandler.removeCallbacks(cbDeviceConnected);
            }
            if (status != StateCode.CONNECTION_OK && !isBleChangeSpp) {
                mConnectionDataMLD.setValue(new DeviceConnection(device, status));
            }
        }

        @Override
        public void onRcspInit(BluetoothDevice device, boolean isInit) {
            JL_Log.d(tag, "onRcspInit", "device : " + device + ", isInit = " + isInit);
        }

        @Override
        public void onWatchSystemInit(int code) {
            JL_Log.i(tag, "onWatchSystemInit", "code = " + code);
            final BluetoothDevice device = mWatchManager.getConnectedDevice();
            if (code != WatchError.ERR_NONE) {
                mWatchStatusMLD.postValue(new WatchStatus(device).setException(code));
            } else { //初始化成功
                mUIHandler.removeCallbacks(cbDeviceConnected);
                mUIHandler.postDelayed(cbDeviceConnected, 500L);
            }
        }

        @Override
        public void onWatchSystemException(BluetoothDevice device, int sysStatus) {
            JL_Log.w(tag, "onWatchSystemException", "device : " + device + ", sysStatus : " + sysStatus);
        }

        @Override
        public void onMandatoryUpgrade(BluetoothDevice device) {
            JL_Log.w(tag, "onMandatoryUpgrade", "device : " + device);
            mConnectionDataMLD.setValue(new DeviceConnection(device, StateCode.CONNECTION_OK));
        }

        @Override
        public void onCurrentWatchInfo(BluetoothDevice device, String fatFilePath) {
            JL_Log.d(tag, "onCurrentWatchInfo", "device : " + HealthUtil.printBtDeviceInfo(device) + ", fatFilePath = " + fatFilePath);
            if (null == fatFilePath) return;
            WatchInfo currentWatch = getUsingWatch();
            JL_Log.i(tag, "onCurrentWatchInfo", "currentWatch = " + currentWatch);
            /*
             * 因为每次切模式，小机都会发送当前表盘信息过来。不知道是否是固件BUG
             * 现在判断当前表盘相同就不更新
             */
            /*if (currentWatch == null || currentWatch.getWatchFile() == null || !fatFilePath.equals(currentWatch.getWatchFile().getPath()))*/
            {
                WatchInfo watchInfo = mWatchManager.getWatchInfoByPath(fatFilePath);
                JL_Log.i(tag, "onCurrentWatchInfo", "update  >>> watchInfo = " + watchInfo);
                updateUsingWatch(watchInfo);
            }
        }

        @Override
        public void onDevicePower(BluetoothDevice device, BatteryInfo batteryInfo) {
            JL_Log.i(tag, "onDevicePower", "" + batteryInfo);
            mDevPowerMsgMLD.postValue(new DevPowerMsg(device, batteryInfo));
        }
    };

    private final OnServiceRecordListener mRecordListener = new OnServiceRecordListener() {
        @Override
        public void onServiceRecord(List<DeviceHistoryRecord> recordList) {
            DevRecordListBean recordListBean = mHistoryRecordListMLD.getValue();
            if (recordListBean == null || recordListBean.getList() == null || recordListBean.getList().isEmpty()) {
                mHistoryRecordListMLD.setValue(new DevRecordListBean(recordList, obtainUsingIndex(recordList)));
                return;
            }
            List<DeviceHistoryRecord> records = recordListBean.getList();
            for (DeviceHistoryRecord record : recordList) {
                if (!records.contains(record)) {
                    records.add(record);
                }
            }
            mHistoryRecordListMLD.setValue(new DevRecordListBean(records, obtainUsingIndex(records)));
        }

        @Override
        public void onRecordChange(int op, DevMessage devMessage) {
            if (op == HistoryTask.OP_REMOVE) {
                mHistoryRecordChangeMLD.postValue(op);
            }
        }
    };

    private final OnHistoryRecordCallback mOnHistoryRecordCallback = new OnHistoryRecordCallback() {
        @Override
        public void onSuccess(HistoryRecord record) {
            HistoryRecordViewModel.HistoryConnectStatus status = new HistoryRecordViewModel.HistoryConnectStatus();
            status.setConnectStatus(StateCode.CONNECTION_OK);
            status.setRecord(reconnectRecord);
            mHistoryConnectStatusMLD.postValue(status);
            reconnectRecord = null;
        }

        @Override
        public void onFailed(int code, String message) {
            mHistoryConnectStatusMLD.postValue(new HistoryRecordViewModel.HistoryConnectStatus()
                    .setConnectStatus(StateCode.CONNECTION_DISCONNECT)
                    .setRecord(reconnectRecord)
                    .setCode(code)
                    .setMessage(message));
            reconnectRecord = null;
        }
    };

    private final OnDeviceConfigureListener mOnDeviceConfigureListener = mDeviceConfigureMLD::postValue;

}
