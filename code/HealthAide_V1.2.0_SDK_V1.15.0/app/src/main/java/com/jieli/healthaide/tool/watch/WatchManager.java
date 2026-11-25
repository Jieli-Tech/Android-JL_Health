package com.jieli.healthaide.tool.watch;

import android.bluetooth.BluetoothDevice;
import android.os.Build;
import android.os.SystemClock;
import android.text.TextUtils;

import androidx.annotation.NonNull;

import com.jieli.bluetooth_connect.bean.history.HistoryRecord;
import com.jieli.bluetooth_connect.constant.BluetoothConstant;
import com.jieli.bluetooth_connect.constant.JL_DeviceType;
import com.jieli.bluetooth_connect.data.HistoryRecordDbHelper;
import com.jieli.bluetooth_connect.impl.BluetoothManager;
import com.jieli.bluetooth_connect.util.BluetoothUtil;
import com.jieli.bluetooth_connect.util.CHexConverter;
import com.jieli.bluetooth_connect.util.ParseDataUtil;
import com.jieli.healthaide.HealthApplication;
import com.jieli.healthaide.data.constant.Config;
import com.jieli.healthaide.tool.bluetooth.BluetoothEventListener;
import com.jieli.healthaide.tool.bluetooth.BluetoothHelper;
import com.jieli.healthaide.tool.customdial.CustomDialCache;
import com.jieli.healthaide.tool.watch.cache.WatchCacher;
import com.jieli.healthaide.tool.watch.synctask.SyncTaskManager;
import com.jieli.healthaide.tool.watch.synctask.WatchListSyncTask;
import com.jieli.healthaide.ui.device.bean.WatchInfo;
import com.jieli.healthaide.util.GlobalScope;
import com.jieli.healthaide.util.HarmonyUtils;
import com.jieli.healthaide.util.HealthUtil;
import com.jieli.jl_fatfs.FatFsErrCode;
import com.jieli.jl_fatfs.interfaces.OnFatFileProgressListener;
import com.jieli.jl_fatfs.model.FatFile;
import com.jieli.jl_fatfs.utils.FatUtil;
import com.jieli.jl_rcsp.constant.JLChipFlag;
import com.jieli.jl_rcsp.constant.RcspConstant;
import com.jieli.jl_rcsp.constant.StateCode;
import com.jieli.jl_rcsp.constant.WatchError;
import com.jieli.jl_rcsp.impl.HealthOpImpl;
import com.jieli.jl_rcsp.impl.WatchOpImpl;
import com.jieli.jl_rcsp.interfaces.bluetooth.CmdSnGenerator;
import com.jieli.jl_rcsp.interfaces.rcsp.OnRcspEventListener;
import com.jieli.jl_rcsp.interfaces.watch.OnWatchCallback;
import com.jieli.jl_rcsp.interfaces.watch.OnWatchOpCallback;
import com.jieli.jl_rcsp.model.WatchConfigure;
import com.jieli.jl_rcsp.model.base.BaseError;
import com.jieli.jl_rcsp.model.device.DeviceConfiguration;
import com.jieli.jl_rcsp.model.device.DeviceInfo;
import com.jieli.jl_rcsp.model.device.IrkMessage;
import com.jieli.jl_rcsp.model.device.settings.v0.DialExpandInfo;
import com.jieli.jl_rcsp.model.response.ExternalFlashMsgResponse;
import com.jieli.jl_rcsp.tool.DeviceStatusManager;
import com.jieli.jl_rcsp.util.JL_Log;
import com.jieli.jl_rcsp.util.RcspUtil;
import com.jieli.jl_rcsp.util.WatchUtil;

import java.util.ArrayList;
import java.util.List;

/**
 * 手表管理类
 *
 * @author zqjasonZhong
 * @since 2021/3/8
 */
public class WatchManager extends WatchOpImpl {


    public static WatchInfo findWatchInfoByFatFile(List<WatchInfo> watchInfoList, FatFile watchFile) {
        if (watchFile == null || null == watchInfoList || watchInfoList.isEmpty()) return null;
        String fatFilePath = watchFile.getPath();
        if (null == fatFilePath) return null;
        for (WatchInfo watchInfo : watchInfoList) {
            FatFile fatFile = watchInfo.getWatchFile();
            if (null == fatFile) continue;
            if (fatFilePath.equalsIgnoreCase(fatFile.getPath())) {
                return watchInfo;
            }
        }
        return null;
    }

    private final static String TAG = WatchManager.class.getSimpleName();
    private volatile static WatchManager instance;

    private final BluetoothHelper mBluetoothHelper;
    private final DeviceStatusManager mStatusManager;
    private final HistoryRecordDbHelper mHistoryRecordDbHelper;
    private final DeviceConfigureListenerHelper mConfigureListenerHelper;
    private HealthOpImpl healthOp;
//    private final ALiIOTKit mALiIOTKit;
    private AlarmHandleTask mAlarmHandleTask;

    private BluetoothDevice mTargetDevice;
    private boolean isFirmwareOTA; //是否固件升级标志

    private boolean isBleChangeSpp; //是否需要BLE切换SPP

    //表盘信息列表
    public final ArrayList<WatchInfo> watchInfoList = new ArrayList<>();
    public final ArrayList<FatFile> devFatFileList = new ArrayList<>();

    public final static int ERR_OVER_LIMIT = 99;

    private WatchManager(int func) {
        super(func);
        mBluetoothHelper = BluetoothHelper.getInstance();
        mStatusManager = DeviceStatusManager.getInstance();
        mHistoryRecordDbHelper = HistoryRecordDbHelper.getInstance();
        mConfigureListenerHelper = new DeviceConfigureListenerHelper();
        mBluetoothHelper.addBluetoothEventListener(mEventListener);

//        mALiIOTKit = new ALiIOTKit(this);
        final BluetoothDevice connectedDev = mBluetoothHelper.getConnectedBtDevice();
        if (mBluetoothHelper.isConnectedDevice() && mBluetoothHelper.isAuthDevice(connectedDev)) {
            setTargetDevice(connectedDev);
        }

        registerOnWatchCallback(mOnWatchCallback);
        mAlarmHandleTask = new AlarmHandleTask(this);
        registerOnWatchCallback(mAlarmHandleTask);
        registerOnRcspEventListener(mOnRcspEventListener);
    }

    public static WatchManager getInstance() {
        if (null == instance) {
            synchronized (WatchManager.class) {
                if (null == instance) {
                    instance = new WatchManager(FUNC_WATCH);
                }
            }
        }
        return instance;
    }

    @Override
    public void release() {
        JL_Log.e(TAG, "release", "clazz : " + this);
        if (null != healthOp) {
            healthOp.destroy();
            healthOp = null;
        }
        if (null != mAlarmHandleTask) {
            unregisterOnWatchCallback(mAlarmHandleTask);
            mAlarmHandleTask.release();
            mAlarmHandleTask = null;
        }
        super.release();
        releaseResource();
        unregisterOnWatchCallback(mOnWatchCallback);
        unregisterOnRcspEventListener(mOnRcspEventListener);
        mBluetoothHelper.removeBluetoothEventListener(mEventListener);
//        mALiIOTKit.destroy();
        mConfigureListenerHelper.release();
        instance = null;
    }

    @Override
    public BluetoothDevice getConnectedDevice() {
        return mTargetDevice;
    }

    public HealthOpImpl getHealthOp() {
        if (null == healthOp) {
            healthOp = new HealthOpImpl(this);
        }
        return healthOp;
    }

    @Override
    public boolean sendDataToDevice(BluetoothDevice device, byte[] data) {
        //自行实现蓝牙连接的客户，请打开下面打印代码
//        JL_Log.d(TAG, CalendarUtil.formatString("sendDataToDevice >> %s, data:[%s]",
//                HealthUtil.printBtDeviceInfo(device), CHexConver.byte2HexStr(data)));
        return mBluetoothHelper.sendDataToDevice(device, data);
    }

    public void addOnDeviceConfigureListener(OnDeviceConfigureListener listener) {
        mConfigureListenerHelper.addListener(listener);
    }

    public void removeOnDeviceConfigureListener(OnDeviceConfigureListener listener) {
        mConfigureListenerHelper.removeListener(listener);
    }

    public boolean isConnected() {
        return isWatchSystemInit(getConnectedDevice());
    }

    public boolean isWatchSystemInit(BluetoothDevice device) {
        if (null == device) return false;
        return BluetoothUtil.deviceEquals(getConnectedDevice(), device) && isWatchSystemOk();
    }

    public boolean isBleChangeSpp() {
        return isBleChangeSpp;
    }

    public void setBleChangeSpp(boolean bleChangeSpp) {
        if (isBleChangeSpp != bleChangeSpp) {
            final StackTraceElement[] stackTrace = new Throwable().getStackTrace();
            final String caller = stackTrace.length > 1
                    ? stackTrace[1].getClassName() + "#" + stackTrace[1].getMethodName() : "unknown";
            JL_Log.i(TAG, "setBleChangeSpp", "isBleChangeSpp : " + isBleChangeSpp + " -> " + bleChangeSpp
                    + ", caller : " + caller);
        }
        isBleChangeSpp = bleChangeSpp;
    }

    public boolean isFirmwareOTA() {
        return isFirmwareOTA;
    }

    public void setFirmwareOTA(boolean firmwareOTA) {
        isFirmwareOTA = firmwareOTA;
    }


    public BluetoothHelper getBluetoothHelper() {
        return mBluetoothHelper;
    }

    public CmdSnGenerator getCmdSnGenerator() {
        return mCmdSnGenerator;
    }

    @NonNull
    public String getMac(BluetoothDevice device) {
        if (null == device) return "";
        String mac = "";
        final DeviceInfo deviceInfo = getDeviceInfo(device);
        if (null != deviceInfo) {
            mac = deviceInfo.getEdrAddr();
        }
        if (!CHexConverter.checkBluetoothAddress(mac)) {
            mac = device.getAddress();
        }
        return mac;
    }

    public DialExpandInfo getDialExpandInfo(BluetoothDevice device) {
        final WatchConfigure watchConfigure = getWatchConfigure(device);
        if (null == watchConfigure) return null;
        DialExpandInfo dialExpandInfo = watchConfigure.getDialExpandInfo();
        if (null != dialExpandInfo) {
            if (dialExpandInfo.getScreeWidth() == 0 || dialExpandInfo.getScreenHeight() == 0) {
                ExternalFlashMsgResponse flashMsg = getExternalFlashMsg(device);
                if (flashMsg != null) {
                    dialExpandInfo.setScreeWidth(flashMsg.getScreenWidth())
                            .setScreenHeight(flashMsg.getScreenHeight());
                }
            }
        }
        return dialExpandInfo;
    }

    public ExternalFlashMsgResponse getExternalFlashMsg(BluetoothDevice device) {
        return mStatusManager.getExtFlashMsg(device);
    }

    public int getWatchWidth(BluetoothDevice device) {
        if (null == device) return 0;
        int defaultValue = 240;
        DialExpandInfo dialExpandInfo = getDialExpandInfo(device);
        int width = null == dialExpandInfo ? defaultValue : dialExpandInfo.getScreeWidth();
        if (width == 0) {
            width = defaultValue;
        }
        return width;
    }

    public int getWatchHeight(BluetoothDevice device) {
        if (null == device) return 0;
        int defaultValue = 280;
        DialExpandInfo dialExpandInfo = getDialExpandInfo(device);
        int height = null == dialExpandInfo ? defaultValue : dialExpandInfo.getScreenHeight();
        if (height == 0) {
            height = defaultValue;
        }
        return height;
    }

    public WatchInfo getUsingWatchInfo() {
        for (WatchInfo info : watchInfoList) {
            if (info.getStatus() == WatchInfo.WATCH_STATUS_USING) {
                return info;
            }
        }
        return null;
    }


    public void listWatchFileList(OnWatchOpCallback<ArrayList<WatchInfo>> callback) {
        if (watchInfoList.isEmpty()) {
            //轮询在异步线程执行，回调统一投递到主线程
            final OnWatchOpCallback<ArrayList<WatchInfo>> mainCallback = callbackOnMain(callback);
            GlobalScope.run(GlobalScope.Dispatch.IO, () -> {
                int time = 0;
                int interval = 500; //查询间隔
                int timeout = 3000; //超时时间
                int ret = WatchError.ERR_OP_FAILED;
                while (time < timeout) {
                    ret = SyncTaskManager.getInstance().addTask(new WatchListSyncTask(mainCallback, SyncTaskManager.getInstance()), true);
                    JL_Log.d(TAG, "listWatchFileList", "add WatchListSyncTask ---> " + ret);
                    if (ret == WatchError.ERR_IN_PROGRESS) {
                        try {
                            Thread.sleep(interval);
                        } catch (InterruptedException e) {
                            break;
                        }
                        time += interval;
                    } else {
                        break;
                    }
                }
                final int result = ret;
                if (result != WatchError.ERR_NONE) {
                    WatchUtil.callbackWatchOpError(TAG, "listWatchFileList", mainCallback, new BaseError(result));
                }
            });
        } else {
            if (callback != null) callback.onSuccess(watchInfoList);
        }
    }

    /**
     * 把回调包装成主线程执行，保证回调线程一致
     */
    private <T> OnWatchOpCallback<T> callbackOnMain(OnWatchOpCallback<T> callback) {
        if (null == callback) return null;
        return new OnWatchOpCallback<T>() {
            @Override
            public void onSuccess(T result) {
                GlobalScope.run(GlobalScope.Dispatch.MAIN, () -> callback.onSuccess(result));
            }

            @Override
            public void onFailed(BaseError error) {
                GlobalScope.run(GlobalScope.Dispatch.MAIN, () -> callback.onFailed(error));
            }
        };
    }

    public void updateWatchFileListByDevice(final OnWatchOpCallback<ArrayList<WatchInfo>> callback) {
        JL_Log.d(TAG, "updateWatchFileListByDevice", "");
        watchInfoList.clear();
        listWatchFileList(callback);
    }

    public void getCurrentWatchMsg(OnWatchOpCallback<WatchInfo> callback) {
        if (!isWatchSystemInit(getConnectedDevice())) {
            WatchUtil.callbackWatchOpError(TAG, "getCurrentWatchMsg", callback, new BaseError(FatFsErrCode.RES_INT_ERR,
                    FatUtil.getFatFsErrorCodeMsg(FatFsErrCode.RES_INT_ERR)));
            return;
        }
        final WatchInfo usingWatchInfo = getUsingWatchInfo();
        if (null != usingWatchInfo) {
            if (callback != null) callback.onSuccess(usingWatchInfo);
            return;
        }
        listWatchFileList(new OnWatchOpCallback<ArrayList<WatchInfo>>() {
            @Override
            public void onSuccess(ArrayList<WatchInfo> result) {
                if (null == result || result.isEmpty()) { //设备没有表盘文件，属于正常业务结果，不是FAT读取错误
                    JL_Log.w(TAG, "getCurrentWatchMsg", "device has no dial file.");
                    if (callback != null) callback.onSuccess(null);
                    return;
                }
                WatchInfo usingWatch = getUsingWatchInfo();
                if (null == usingWatch) {
                    getCurrentWatchInfo(new OnWatchOpCallback<FatFile>() {
                        @Override
                        public void onSuccess(FatFile result) {
                            WatchInfo info = getWatchInfoByFatFile(result);
                            JL_Log.d(TAG, "getCurrentWatchMsg#getCurrentWatchInfo", "onSuccess ---> \n" +
                                    "device file : " + result + ", \n" + info);
                            if (null == info) {
                                onFailed(new BaseError(WatchError.ERR_FAT_NO_FILE));
                                return;
                            }
                            setUsingWatchInfo(info);
                            if (callback != null) callback.onSuccess(info);
                        }

                        @Override
                        public void onFailed(BaseError error) {
                            WatchUtil.callbackWatchOpError(TAG, "getCurrentWatchMsg#getCurrentWatchInfo", callback, error);
                        }
                    });
                    return;
                }
                if (callback != null) callback.onSuccess(usingWatch);
            }

            @Override
            public void onFailed(BaseError error) {
                WatchUtil.callbackWatchOpError(TAG, "getCurrentWatchMsg", callback, error);
            }
        });
    }

    public void deleteWatch(WatchInfo info, OnFatFileProgressListener listener) {
        if (null == info || null == info.getWatchFile()) { //没有表盘文件，回调错误码，避免调用方一直等不到结果
            JL_Log.w(TAG, "deleteWatch", "Invalid watch info. " + info);
            if (null != listener) listener.onStop(FatFsErrCode.RES_INVALID_PARAMETER);
            return;
        }
        JL_Log.d(TAG, "deleteWatch", info.toString());
        if (info.hasCustomBgFatPath()) { //有自定义背景，先删除自定义背景，再删除表盘文件
            final String customDialBgPath = info.getCustomBgFatPath();
            final short customDialBgCrc = info.getCustomDialBgCrc();
            JL_Log.w(TAG, "deleteWatch", "customDialBgPath : " + customDialBgPath
                    + ", crc : " + RcspUtil.formatInt(customDialBgCrc));
            deleteWatchFile(customDialBgPath, new OnFatFileProgressListener() {
                @Override
                public void onStart(String filePath) {
                    if (listener != null) listener.onStart(info.getWatchFile().getPath());
                }

                @Override
                public void onProgress(float progress) {
                    float cProgress = progress * 100 / 200f;
                    if (listener != null) listener.onProgress(cProgress);
                }

                @Override
                public void onStop(int result) {
                    JL_Log.i(TAG, "deleteWatch#CustomBg", "Results of deleting custom dial background : " + result);
                    if (result == FatFsErrCode.RES_OK) {
                        info.setCustomBgFatPath(null).setCustomDialBgCrc((short) 0);
                        deleteWatch(info, listener);
                        return;
                    }
                    if (listener != null) listener.onStop(result);
                }
            });
            return;
        }
        JL_Log.d(TAG, "deleteWatch", "No custom background, delete dial directly. dial path : " + info.getWatchFile().getPath());
        deleteWatchFile(info.getWatchFile().getPath(), new OnFatFileProgressListener() {
            @Override
            public void onStart(String filePath) {
                if (listener != null) listener.onStart(filePath);
            }

            @Override
            public void onProgress(float progress) {
                if (listener != null) listener.onProgress(progress);
            }

            @Override
            public void onStop(int result) {
                JL_Log.w(TAG, "deleteWatch", "onStop : " + result);
                if (result == FatFsErrCode.RES_OK) {
                    updateWatchFileListByDevice(new OnWatchOpCallback<ArrayList<WatchInfo>>() {
                        @Override
                        public void onSuccess(ArrayList<WatchInfo> result) {
                            if (listener != null) listener.onStop(FatFsErrCode.RES_OK);
                        }

                        @Override
                        public void onFailed(BaseError error) {
                            if (listener != null) listener.onStop(error.getSubCode());
                        }
                    });
                } else {
                    if (listener != null) listener.onStop(result);
                }
            }
        });
    }

    public void insertWatch(String filePath, boolean isNoNeedCheck, OnFatFileProgressListener listener) {
        if (devFatFileList.size() >= Config.WATCH_MAX_COUNT) {
            JL_Log.d(TAG, "insertWatch", "The number of dial files exceeds the limit.");
            if (null != listener) listener.onStop(ERR_OVER_LIMIT);
            return;
        }
        createWatchFile(filePath, isNoNeedCheck, new OnFatFileProgressListener() {
            @Override
            public void onStart(String filePath) {
                if (listener != null) listener.onStart(filePath);
            }

            @Override
            public void onProgress(float progress) {
                if (listener != null) listener.onProgress(progress);
            }

            @Override
            public void onStop(int result) {
                JL_Log.i(TAG, "insertWatch", "onStop : " + RcspUtil.formatInt(result));
                if (result == FatFsErrCode.RES_OK) {
                    /*if (!BuildConfig.DEBUG) {
                        FileUtil.deleteFile(new File(filePath));
                    }*/
                    SystemClock.sleep(100);
                    updateWatchFileListByDevice(new OnWatchOpCallback<ArrayList<WatchInfo>>() {
                        @Override
                        public void onSuccess(ArrayList<WatchInfo> result) {
                            if (listener != null) listener.onStop(FatFsErrCode.RES_OK);
                        }

                        @Override
                        public void onFailed(BaseError error) {
                            if (listener != null)
                                listener.onStop(WatchError.fatfsToWatchErr(error.getSubCode()));
                        }
                    });
                } else {
                    if (listener != null) listener.onStop(result);
                }
            }
        });
    }

    public void replaceWatch(String filePath, boolean isEnableWatch, OnFatFileProgressListener listener) {
        replaceWatchFile(filePath, new OnFatFileProgressListener() {
            @Override
            public void onStart(String filePath) {
                if (null != listener) {
                    listener.onStart(filePath);
                }
            }

            @Override
            public void onProgress(float progress) {
                if (null != listener) {
                    listener.onProgress(progress);
                }
            }

            @Override
            public void onStop(int result) {
                if (result == FatFsErrCode.RES_OK) {
                    updateWatchFileListByDevice(new OnWatchOpCallback<ArrayList<WatchInfo>>() {
                        @Override
                        public void onSuccess(ArrayList<WatchInfo> result) {
                            if (isEnableWatch) {
                                enableCurrentWatch(FatUtil.getFatFilePath(filePath), new OnWatchOpCallback<WatchInfo>() {
                                    @Override
                                    public void onSuccess(WatchInfo result) {
                                        if (null != listener) {
                                            listener.onStop(FatFsErrCode.RES_OK);
                                        }
                                    }

                                    @Override
                                    public void onFailed(BaseError error) {
                                        if (null != listener) {
                                            listener.onStop(error.getSubCode());
                                        }
                                    }
                                });
                                return;
                            }
                            if (null != listener) {
                                listener.onStop(FatFsErrCode.RES_OK);
                            }
                        }

                        @Override
                        public void onFailed(BaseError error) {
                            if (null != listener) {
                                listener.onStop(error.getSubCode());
                            }
                        }
                    });
                    return;
                }
                if (null != listener) {
                    listener.onStop(result);
                }
            }
        });
    }

    public void enableWatchCustomBg(String fatFilePath, OnWatchOpCallback<FatFile> callback) {
        enableCustomWatchBg(fatFilePath, new OnWatchOpCallback<FatFile>() {
            @Override
            public void onSuccess(FatFile custom) {
                getCurrentWatchMsg(new OnWatchOpCallback<WatchInfo>() {
                    @Override
                    public void onSuccess(WatchInfo result) {
                        JL_Log.d(TAG, "enableWatchCustomBg#getCurrentWatchMsg", "" + result);
                        if (callback != null) callback.onSuccess(custom);
                    }

                    @Override
                    public void onFailed(BaseError error) {
                        WatchUtil.callbackWatchOpError(TAG, "enableWatchCustomBg#getCurrentWatchMsg", callback, error);
                    }
                });
            }

            @Override
            public void onFailed(BaseError error) {
                WatchUtil.callbackWatchOpError(TAG, "enableWatchCustomBg", callback, error);
            }
        });
    }

    public void enableCurrentWatch(String fatPath, OnWatchOpCallback<WatchInfo> callback) {
        setCurrentWatchInfo(fatPath, new OnWatchOpCallback<FatFile>() {
            @Override
            public void onSuccess(FatFile result) {
                WatchInfo watchInfo = getWatchInfoByFatFile(result);
                JL_Log.d(TAG, "enableCurrentWatch", result + ",\n watchInfo : " + watchInfo);
                setUsingWatchInfo(watchInfo);
            }

            @Override
            public void onFailed(BaseError error) {
                WatchUtil.callbackWatchOpError(TAG, "enableCurrentWatch", callback, error);
            }
        });
    }

    public void updateWatchInfo(WatchInfo info) {
        if (null == info || null == info.getWatchFile()) return;
        WatchInfo cacheInfo = getWatchInfoByFatFile(info.getWatchFile());
        if (null == cacheInfo) return;
        if (cacheInfo.getStatus() != info.getStatus()) {
            cacheInfo.setStatus(info.getStatus());
        }
        if (cacheInfo.getServerFile() != info.getServerFile()) {
            cacheInfo.setServerFile(info.getServerFile());
        }
        if (cacheInfo.getUpdateUUID() == null || !cacheInfo.getUpdateUUID().equals(info.getUpdateUUID())) {
            cacheInfo.setUpdateUUID(info.getUpdateUUID());
        }
        if (cacheInfo.getUpdateFile() != info.getUpdateFile()) {
            cacheInfo.setUpdateFile(info.getUpdateFile());
        }
    }

    private void setTargetDevice(BluetoothDevice device) {
        if (!BluetoothUtil.deviceEquals(device, mTargetDevice)) {
            mTargetDevice = device;
            BluetoothDevice connectedDevice = getTargetDevice();
            JL_Log.i(TAG, "setTargetDevice", "device = " + HealthUtil.printBtDeviceInfo(device)
                    + ", connectedDevice = " + HealthUtil.printBtDeviceInfo(connectedDevice));
            if (device != null) {
                notifyBtDeviceConnection(device, StateCode.CONNECTION_OK);
            }
        }
    }

    private void updateHistoryRecordMsg(BluetoothDevice device) {
        if (!mBluetoothHelper.isConnectedBtDevice(device)) return;
        DeviceInfo deviceInfo = mStatusManager.getDeviceInfo(device);
        if (deviceInfo == null) return;
        final BluetoothManager btOp = mBluetoothHelper.getBluetoothOp();
        final HistoryRecord record = btOp.getHistoryRecord(device.getAddress());
        if (null == record) return;
        boolean isChange = false;
        final int sdkType = deviceInfo.getSdkType();
        int connectWay = btOp.isConnectedSppDevice(device) ? BluetoothConstant.PROTOCOL_TYPE_SPP :
                btOp.isConnectedGattOverBrEdrDevice(device) ? BluetoothConstant.PROTOCOL_TYPE_GATT_OVER_BR_EDR
                        : BluetoothConstant.PROTOCOL_TYPE_BLE;
        if (sdkType != record.getSdkFlag()) {
            record.setSdkFlag(sdkType);
            isChange = true;
        }
        String mappedAddress;
        if (connectWay == BluetoothConstant.PROTOCOL_TYPE_BLE) {
            mappedAddress = deviceInfo.getEdrAddr();
        } else {
            mappedAddress = deviceInfo.getBleAddr();
        }
        if (CHexConverter.checkBluetoothAddress(mappedAddress) && !TextUtils.equals(mappedAddress, record.getMappedAddress())) {
            record.setMappedAddress(mappedAddress);
            isChange = true;
        }
        if (deviceInfo.getUid() != 0 || deviceInfo.getPid() != 0) {
            if (deviceInfo.getVid() != record.getVid()) {
                record.setVid(deviceInfo.getVid());
                isChange = true;
            }
            if (deviceInfo.getUid() != record.getUid()) {
                record.setUid(deviceInfo.getUid());
                isChange = true;
            }
            if (deviceInfo.getPid() != record.getPid()) {
                record.setPid(deviceInfo.getPid());
                isChange = true;
            }
        }
        boolean isWatch = sdkType == JLChipFlag.JL_CHIP_FLAG_695X_WATCH || sdkType == JLChipFlag.JL_CHIP_FLAG_701X_WATCH
                || sdkType == JLChipFlag.JL_CHIP_FLAG_707N_WATCH || sdkType == JLChipFlag.JL_CHIP_FLAG_681N_WATCH;
        if (isWatch) {
            if (record.getDevType() != JL_DeviceType.JL_DEVICE_TYPE_WATCH) { //FIXME : 后续要修改
                JL_Log.i(TAG, "updateHistoryRecordMsg", "change device type: 5");
                record.setDevType(JL_DeviceType.JL_DEVICE_TYPE_WATCH);
                isChange = true;
            }
        }
        if (isChange) {
            JL_Log.i(TAG, "updateHistoryRecordMsg", "updateHistoryRecord");
            mHistoryRecordDbHelper.updateHistoryRecord(record);
        }
    }

    public ArrayList<FatFile> getWatchList(ArrayList<FatFile> list) {
        if (null == list) return new ArrayList<>();
        ArrayList<FatFile> result = new ArrayList<>();
        for (FatFile watchFile : list) {
            final String fileName = watchFile.getName();
            if (fileName == null) continue;
            if (fileName.startsWith("WATCH") || fileName.startsWith("watch")) {
                result.add(watchFile);
            }
        }
        return result;
    }

    public WatchInfo getWatchInfoByFatFile(FatFile watchFile) {
        return findWatchInfoByFatFile(watchInfoList, watchFile);
    }

    public WatchInfo getWatchInfoByPath(String fatFilePath) {
        if (null == fatFilePath || null == devFatFileList || devFatFileList.isEmpty()) return null;
        FatFile watchFile = null;
        for (FatFile file : devFatFileList) {
            if (fatFilePath.equalsIgnoreCase(file.getPath())) {
                watchFile = file;
                break;
            }
        }
        return getWatchInfoByFatFile(watchFile);
    }

    private void setUsingWatchInfo(WatchInfo watchInfo) {
        if (null == watchInfo || null == watchInfo.getWatchFile()) return;
        FatFile fatFile = watchInfo.getWatchFile();
        for (WatchInfo info : watchInfoList) {
            if (fatFile.equals(info.getWatchFile())) {
                info.setStatus(WatchInfo.WATCH_STATUS_USING);
                return;
            }
        }
    }

    private void releaseResource() {
        setTargetDevice(null);
        watchInfoList.clear();
    }

    private void requestDeviceConfigure(BluetoothDevice device) {
        DeviceConfiguration deviceConfiguration = mStatusManager.getDeviceConfigure(device);
        if (null == deviceConfiguration) {
            requestDeviceConfigure(new OnWatchOpCallback<WatchConfigure>() {
                @Override
                public void onSuccess(WatchConfigure result) {
                    mConfigureListenerHelper.onUpdate(device);
                }

                @Override
                public void onFailed(BaseError error) {

                }
            });
        } else {
            mConfigureListenerHelper.onUpdate(device);
        }
    }

    private void syncIrkMsg(BluetoothDevice device) {
        if (null == device) return;
        final DeviceInfo deviceInfo = getDeviceInfo(device);
        if (null == deviceInfo) return;
        final String bleAddress = deviceInfo.getBleAddr();
        //不是RPA，不去获取IRK信息
        if (!ParseDataUtil.isResolvablePrivateAddress(bleAddress)) return;
        final IrkMessage irkMessage = deviceInfo.getIrkMessage();
        JL_Log.d(TAG, "syncIrkMsg", "irkMessage : " + irkMessage);
        if (irkMessage == null || !irkMessage.isPaired()) {
            syncIrkMessage(new OnWatchOpCallback<IrkMessage>() {
                @Override
                public void onSuccess(IrkMessage result) {
                    JL_Log.d(TAG, "syncIrkMsg", "sync irk success. irk : " + result);
                }

                @Override
                public void onFailed(BaseError error) {
                    JL_Log.i(TAG, "syncIrkMsg", "(syncIrkMessage) --> onFailed : " + error);
                }
            });
        }
    }

    private int getConnectWay(@NonNull DeviceInfo deviceInfo) {
        int connectWay = BluetoothConstant.PROTOCOL_TYPE_BLE;
        if (deviceInfo.isSupportGattOverBrEDR() && deviceInfo.isPriorityConnectGattOverBrEDR()) {
            connectWay = BluetoothConstant.PROTOCOL_TYPE_GATT_OVER_BR_EDR;
            boolean isHarmonyOSNext = HarmonyUtils.isHarmonyOSNext(); //是否纯血鸿蒙系统，可能不准确
            boolean isAndroid9System = Build.VERSION.SDK_INT <= Build.VERSION_CODES.P; //是否Android 9以下系统
            if (isHarmonyOSNext || isAndroid9System) {
                connectWay = BluetoothConstant.PROTOCOL_TYPE_SPP;
            }
        } else if ((deviceInfo.getEdrProfile() & 0x80) > 0) {
            connectWay = BluetoothConstant.PROTOCOL_TYPE_SPP;
        }
        return connectWay;
    }

    private final BluetoothEventListener mEventListener = new BluetoothEventListener() {
        @Override
        public void onConnection(BluetoothDevice device, int status) {
            status = HealthUtil.convertWatchConnectStatus(status);
            switch (status) {
                case StateCode.CONNECTION_OK:
                    setTargetDevice(device);
                    break;
                case StateCode.CONNECTION_CONNECTING:
                    notifyBtDeviceConnection(device, status);
                    break;
                case StateCode.CONNECTION_FAILED:
                case StateCode.CONNECTION_DISCONNECT:
                    if (getTargetDevice() == null || BluetoothUtil.deviceEquals(getTargetDevice(), device)) {
                        releaseResource();
                        notifyBtDeviceConnection(device, status);
                    }
                    break;
            }
        }

        @Override
        public void onReceiveData(BluetoothDevice device, byte[] data) {
            if (BluetoothUtil.deviceEquals(device, getConnectedDevice())) {
                notifyReceiveDeviceData(device, data);
            }
        }

        @Override
        public void onHistoryRecord(int op, HistoryRecord record) {
            if (op == BluetoothConstant.HISTORY_OP_DELETE && null != record) {
                WatchCacher.getInstance().removeDialExpandInfo(record.getClassicAddress());
                CustomDialCache.getInstance().removeDeviceCustomDials(HealthApplication.getAppViewModel().getApplication(),
                        HealthApplication.getAppViewModel().getUid(), record.getClassicAddress());
            }
        }
    };

    private final OnWatchCallback mOnWatchCallback = new OnWatchCallback() {

        @Override
        public void onRcspInit(BluetoothDevice device, boolean isInit) {
            if (isInit) {
                updateHistoryRecordMsg(device);
                boolean isBleChangeSpp = false;
                if (mBluetoothHelper.getBluetoothOp().isConnectedBLEDevice(device)) {
                    DeviceInfo deviceInfo = getDeviceInfo(device);
                    if (null != deviceInfo) {
                        int connectWay = getConnectWay(deviceInfo);
                        isBleChangeSpp = connectWay != BluetoothConstant.PROTOCOL_TYPE_BLE;
                    }
                }
                setBleChangeSpp(isBleChangeSpp);
            } else {
                mBluetoothHelper.disconnectDevice(device);
            }
        }

        @Override
        public void onMandatoryUpgrade(BluetoothDevice device) {
            updateHistoryRecordMsg(device);
        }

        @Override
        public void onWatchSystemInit(int code) {
            if (code == WatchError.ERR_NONE) {
                final BluetoothDevice connectedDevice = getConnectedDevice();
                final DeviceInfo deviceInfo = getDeviceInfo(connectedDevice);
                if (null == deviceInfo) {
                    //拿不到设备信息，无法判断是否需要BLE切换SPP，复位标志位，避免后续断开回调被吞掉
                    setBleChangeSpp(false);
                    return;
                }
                int expandMode = deviceInfo.getExpandMode();
                if (isBleChangeSpp()) {
                    setBleChangeSpp(expandMode == RcspConstant.EXPAND_MODE_NONE);
                }
                if (!Config.ONLY_CONNECT_BLE) {
                    if (isBleChangeSpp()) {
                        int connectWay = getConnectWay(deviceInfo);
                        // TODO: 2022/4/19 增加检测是否需要BLE切换SPP流程
                        mBluetoothHelper.bleChangeSpp(WatchManager.this, connectedDevice,
                                connectWay == BluetoothConstant.PROTOCOL_TYPE_GATT_OVER_BR_EDR);
                        return;
                    }
                    if (expandMode == RcspConstant.EXPAND_MODE_NONE || expandMode == RcspConstant.EXPAND_MODE_ONLY_UPDATE_RESOURCE) {
                        mBluetoothHelper.syncEdrConnectionStatus(connectedDevice, deviceInfo);
                    }
                }
                syncIrkMsg(connectedDevice);
                WatchCacher.getInstance().saveDialExpandInfo(getMac(connectedDevice), getDialExpandInfo(connectedDevice));
                return;
            }
            //手表系统初始化失败，不设置切换标志位
            setBleChangeSpp(false);
            mBluetoothHelper.disconnectDevice(mBluetoothHelper.getConnectedBtDevice());
        }

        @Override
        public void onCurrentWatchInfo(BluetoothDevice device, String fatFilePath) {
            WatchInfo watchInfo = getWatchInfoByPath(fatFilePath);
            if (null != watchInfo) {
                setUsingWatchInfo(watchInfo);
                return;
            }
            //没找到对应的表盘信息，重新读取表盘列表
            updateWatchFileListByDevice(new OnWatchOpCallback<ArrayList<WatchInfo>>() {
                @Override
                public void onSuccess(ArrayList<WatchInfo> result) {
                    setUsingWatchInfo(getWatchInfoByPath(fatFilePath));
                }

                @Override
                public void onFailed(BaseError error) {

                }
            });
        }
    };

    private final OnRcspEventListener mOnRcspEventListener = new OnRcspEventListener() {
        @Override
        public void onIrkMessage(BluetoothDevice device, IrkMessage irkMessage) {
            if (null == device || null == irkMessage) return;
            final HistoryRecord historyRecord = mBluetoothHelper.getBluetoothOp().getHistoryRecord(device.getAddress());
            if (null == historyRecord) return;
            String irkValue = CHexConverter.byte2HexStr(irkMessage.getIrkValue());
            if (!irkValue.equals(historyRecord.getIrkValue())) {
                historyRecord.setIrkValue(irkValue);
                JL_Log.d(TAG, "onIrkMessage", "save irk value : " + irkValue);
                mBluetoothHelper.getBluetoothOp().getHistoryRecordHelper().updateHistoryRecord(historyRecord);
            }
        }
    };
}
