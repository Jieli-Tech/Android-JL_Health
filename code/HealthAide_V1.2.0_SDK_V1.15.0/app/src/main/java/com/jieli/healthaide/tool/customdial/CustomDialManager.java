package com.jieli.healthaide.tool.customdial;


import android.bluetooth.BluetoothDevice;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.core.util.Consumer;

import com.jieli.bmp_convert.BmpConvert;
import com.jieli.bmp_convert.ConvertParam;
import com.jieli.bmp_convert.ConvertResult;
import com.jieli.bmp_convert.OnConvertListener;
import com.jieli.component.utils.FileUtil;
import com.jieli.healthaide.HealthApplication;
import com.jieli.healthaide.data.constant.Config;
import com.jieli.healthaide.tool.aiui.model.OpResult;
import com.jieli.healthaide.tool.aiui.model.StateResult;
import com.jieli.healthaide.tool.customdial.callback.OnTranscodingResourceCallback;
import com.jieli.healthaide.tool.customdial.callback.OnTransferResourceCallback;
import com.jieli.healthaide.tool.customdial.model.CustomDialInfo;
import com.jieli.healthaide.tool.watch.WatchManager;
import com.jieli.healthaide.ui.device.bean.WatchInfo;
import com.jieli.healthaide.util.CustomDialUtil;
import com.jieli.healthaide.util.HealthUtil;
import com.jieli.jl_fatfs.FatFsErrCode;
import com.jieli.jl_fatfs.interfaces.OnFatFileProgressListener;
import com.jieli.jl_fatfs.model.FatFile;
import com.jieli.jl_fatfs.utils.FatUtil;
import com.jieli.jl_rcsp.constant.JLChipFlag;
import com.jieli.jl_rcsp.constant.WatchConstant;
import com.jieli.jl_rcsp.constant.WatchError;
import com.jieli.jl_rcsp.interfaces.watch.OnWatchOpCallback;
import com.jieli.jl_rcsp.model.WatchConfigure;
import com.jieli.jl_rcsp.model.base.BaseError;
import com.jieli.jl_rcsp.model.device.DeviceInfo;
import com.jieli.jl_rcsp.model.device.settings.v0.DialExpandInfo;
import com.jieli.jl_rcsp.util.CHexConver;
import com.jieli.jl_rcsp.util.CryptoUtil;
import com.jieli.jl_rcsp.util.JL_Log;
import com.jieli.jl_rcsp.util.RcspUtil;
import com.jieli.jl_rcsp.util.WatchFileUtil;
import com.jieli.lib.gif.GifConverter;
import com.jieli.lib.gif.model.GifBin;
import com.jieli.lib.video.tool.VideoTool;
import com.jieli.lib.video.tool.model.InputOption;
import com.jieli.lib.video.tool.util.OutputType;
import com.jieli.lib.video.tool.util.ResultCode;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * @ClassName: CustomDialManager
 * @Description: 自定义表盘（按用户+设备mac保存）
 * @Author: ZhangHuanMing
 * @CreateDate: 2023/10/11 15:23
 */
public class CustomDialManager {

    public static final int OP_ENABLE_CUSTOM_BG = 0xF100;
    public static final int OP_RESET_CUSTOM_BG = 0xF101;
    public static final int OP_DELETE_CUSTOM_BG = 0xF102;


    private static final int STATE_DELETE_FILE_SUCCESS = 15;

    /**
     * 传输超时消息
     */
    private static final int MSG_TRANSFER_TIMEOUT = 2036;
    /**
     * 转码、传输、使能全流程的兜底超时。
     * 转码阶段没有进度回调，传输阶段每次进度回调都会重置计时
     */
    private static final long TRANSFER_TIMEOUT = 60 * 1000L;

    private volatile static CustomDialManager instance;

    private final String tag = getClass().getSimpleName();

    /**
     * 手表管理对象
     */
    private final WatchManager watchManager;
    /**
     * 自定义表盘背景缓存器
     */
    private final CustomDialCache customDialCache;

    /**
     * 转码资源参数封装器
     */
    private volatile TranscodingResourceWrapper transcodingWrapper;
    /**
     * 传输资源参数封装器
     */
    private volatile TransferringResourceWrapper transferringWrapper;

    /**
     * UI处理
     */
    private final Handler uiHandler = new Handler(Looper.getMainLooper(), msg -> {
        if (MSG_TRANSFER_TIMEOUT == msg.what) {
            onTransferTimeout();
        }
        return true;
    });


    public static CustomDialManager getInstance() {
        if (null == instance) {
            synchronized (CustomDialManager.class) {
                if (null == instance) {
                    instance = new CustomDialManager();
                }
            }
        }
        return instance;
    }

    private CustomDialManager() {
        watchManager = WatchManager.getInstance();
        customDialCache = CustomDialCache.getInstance();
    }


    public void destroy() {
        uiHandler.removeCallbacksAndMessages(null);
        transcodingWrapper = null;
        transferringWrapper = null;
        instance = null;
    }

    public int getWatchWidth(BluetoothDevice device) {
        return watchManager.getWatchWidth(device);
    }

    public int getWatchHeight(BluetoothDevice device) {
        return watchManager.getWatchHeight(device);
    }

    /**
     * 转码资源
     *
     * @param device         BluetoothDevice 蓝牙设备
     * @param customDialInfo CustomDialInfo 自定义表盘背景信息
     * @param callback       OnTranscodingResourceCallback 转码资源回调
     */
    public void transcodingResources(@NonNull BluetoothDevice device, @NonNull CustomDialInfo customDialInfo, OnTranscodingResourceCallback callback) {
        final int resourceType = customDialInfo.getResourceType();
        if (null != transcodingWrapper) {
            callbackTranscodingError("transcodingResources", callback, resourceType, new BaseError(WatchError.ERR_IN_PROGRESS));
            return;
        }
        //防止流程重入
        transcodingWrapper = new TranscodingResourceWrapper(device, customDialInfo, callback);
        switch (resourceType) {
            case CustomDialInfo.RESOURCE_TYPE_GIF:
            case CustomDialInfo.RESOURCE_TYPE_GIF_VIDEO:
                transcodingGif(device, customDialInfo, callback);
                break;
            case CustomDialInfo.RESOURCE_TYPE_VIDEO:
                transcodingVideo(device, customDialInfo, callback);
                break;
            default:
                transcodingBitmap(device, customDialInfo, callback);
                break;
        }
    }

    /**
     * 传输自定义表盘背景
     *
     * @param device         BluetoothDevice 蓝牙设备
     * @param customDialInfo CustomDialInfo 自定义表盘背景信息
     * @param callback       OnTransferResourceCallback 传输资源回调
     */
    public void transferCustomDialBg(@NonNull BluetoothDevice device, @NonNull CustomDialInfo customDialInfo, OnTransferResourceCallback callback) {
        transferCustomDialBg(device, customDialInfo, true, callback);
    }

    /**
     * 传输自定义表盘背景
     *
     * @param device             BluetoothDevice 蓝牙设备
     * @param customDialInfo     CustomDialInfo 自定义表盘背景信息
     * @param isEnableCustomDial boolean 是否使能自定义表盘背景
     * @param callback           OnTransferResourceCallback 传输资源回调
     */
    public void transferCustomDialBg(@NonNull BluetoothDevice device, @NonNull CustomDialInfo customDialInfo,
                                     boolean isEnableCustomDial, OnTransferResourceCallback callback) {
        transferCustomDialBg(device, customDialInfo, isEnableCustomDial, false, callback);
    }

    /**
     * 传输自定义表盘背景
     *
     * @param device             BluetoothDevice 蓝牙设备
     * @param customDialInfo     CustomDialInfo 自定义表盘背景信息
     * @param isEnableCustomDial boolean 是否使能自定义表盘背景
     * @param isContinue         boolean 是否继续流程
     * @param callback           OnTransferResourceCallback 传输资源回调
     */
    private void transferCustomDialBg(@NonNull BluetoothDevice device, @NonNull CustomDialInfo customDialInfo,
                                      boolean isEnableCustomDial, boolean isContinue, OnTransferResourceCallback callback) {
        if (null != transferringWrapper) {
            callbackTransferringError("transferCustomDialBg", callback, new BaseError(WatchError.ERR_IN_PROGRESS));
            return;
        }
        transferringWrapper = new TransferringResourceWrapper(device, customDialInfo, isEnableCustomDial, callback);
        startTransferWatchdog(TRANSFER_TIMEOUT);
        if (!isContinue) {
            callbackTransferringStart("transferCustomDialBg", callback, customDialInfo);
        }
        String binFilePath = customDialInfo.getBinFilePath();
        if (!FileUtil.checkFileExist(binFilePath)) { //没有转码文件
            customDialInfo.setBinFilePath(null);
            transcodingResources(device, customDialInfo, new OnTranscodingResourceCallback() {
                @Override
                public void onStart(int type, String path) {

                }

                @Override
                public void onProgress(int type, int progress) {

                }

                @Override
                public void onFinish(int type, String output) {
                    customDialInfo.setBinFilePath(output)
                            .setBinFileCrc(CryptoUtil.CRC16(FileUtil.getBytes(output), (short) 0));
                    transferringWrapper = null; //防止触发防重入条件
                    transferCustomDialBg(device, customDialInfo, isEnableCustomDial, true, callback);
                }

                @Override
                public void onError(int type, int error, String message) {
                    callbackTransferringError("transferCustomDialBg", callback, error, message);
                }
            });
            return;
        }
        short binFileCrc = customDialInfo.getBinFileCrc();
        if (binFileCrc == 0) { //补全文件CRC值
            binFileCrc = CryptoUtil.CRC16(FileUtil.getBytes(binFilePath), (short) 0);
            customDialInfo.setBinFileCrc(binFileCrc);
        }
        transferringResource(device, customDialInfo, isEnableCustomDial, callback);
    }

    /**
     * 重置表盘自定义背景
     *
     * @param watchInfo WatchInfo 表盘信息
     * @param callback  Consumer<StateResult<WatchInfo>> 流程事件回调
     */
    public void resetCustomDialBg(@NonNull WatchInfo watchInfo, Consumer<StateResult<WatchInfo>> callback) {
        resetCustomDialBg(watchInfo, false, callback);
    }

    /**
     * 重置表盘自定义背景
     *
     * @param watchInfo     WatchInfo 表盘信息
     * @param isSkipUnBound boolean 是否跳过解除绑定流程
     * @param callback      Consumer<StateResult<WatchInfo>> 流程事件回调
     */
    private void resetCustomDialBg(@NonNull WatchInfo watchInfo, boolean isSkipUnBound, Consumer<StateResult<WatchInfo>> callback) {
        final int op = OP_RESET_CUSTOM_BG;
        if (!isSkipUnBound) {
            callbackFlowStart("resetCustomDialBg", callback, op);
        }
        if (!watchInfo.hasCustomBgFatPath()) { //没有自定义背景文件
            callbackFlowFinish("resetCustomDialBg", callback, op, watchInfo);
            return;
        }
        /*if (isCallWorkState(watchManager.getConnectedDevice())) {
            int code = WatchError.ERR_DEVICE_IN_CALLING;
            callbackFlowFailed("resetCustomDialBg", callback, op, code, WatchError.getErrorDesc(code));
            return;
        }*/
        if (!isSkipUnBound) {
            JL_Log.d(tag, "resetCustomDialBg", "watchInfo : " + watchInfo + ",\n usingWatchInfo : " + watchManager.getUsingWatchInfo());
        }
        //1. 解除绑定关系
        if (!isSkipUnBound && watchInfo.equals(watchManager.getUsingWatchInfo())) {
            watchManager.enableWatchCustomBg(WatchConstant.DEFAULT_DIAL_BACKGROUND_NAME, new OnWatchOpCallback<FatFile>() {
                @Override
                public void onSuccess(FatFile result) {
                    JL_Log.d(tag, "resetCustomDialBg", "enableWatchCustomBg (onSuccess) ---> /null");
                    resetCustomDialBg(watchInfo, true, callback);
                }

                @Override
                public void onFailed(BaseError error) {
                    if (null == error) return;
                    callbackFlowFailed("resetCustomDialBg#enableWatchCustomBg", callback, op,
                            error.getSubCode(), error.getMessage());
                }
            });
            return;
        }
        final String fatFilePath = watchInfo.getCustomBgFatPath();
        //2. 删除自定义表盘背景
        deleteFatFile(fatFilePath, stateResult -> {
            switch (stateResult.getState()) {
                case StateResult.STATE_WORKING: {
                    callbackFlowProgress("resetCustomDialBg", callback, op, stateResult.getProgress());
                    break;
                }
                case STATE_DELETE_FILE_SUCCESS: //删除文件成功
                    watchInfo.setCustomBgFatPath(null).setCustomDialBgCrc((short) 0);
                    break;
                case StateResult.STATE_IDLE: {
                    //找不到文件也认为是删除文件成功
                    if (stateResult.isSuccess() || stateResult.getCode() == WatchError.ERR_FAT_NO_FILE) {
                        callbackFlowFinish("resetCustomDialBg", callback, op, watchInfo);
                    } else {
                        callbackFlowFailed("resetCustomDialBg#deleteFatFile", callback,
                                op, stateResult.getCode(), stateResult.getMessage());
                    }
                    break;
                }
            }
        });
    }


    /**
     * 删除自定义表盘背景
     *
     * @param customDialInfo CustomDialInfo 自定义表盘背景信息
     * @param callback       Consumer<StateResult<CustomDialInfo>> 流程事件回调
     */
    public void deleteCustomDialBg(@NonNull CustomDialInfo customDialInfo, Consumer<StateResult<CustomDialInfo>> callback) {
        final int op = OP_DELETE_CUSTOM_BG;
        callbackFlowStart("deleteCustomDialBg", callback, op);
        JL_Log.d(tag, "deleteCustomDialBg", "" + customDialInfo);
        WatchInfo watchInfo = foundWatchInfo(customDialInfo);
        JL_Log.d(tag, "deleteCustomDialBg", "foundWatchInfo ---> " + watchInfo);
        if (null == watchInfo) {
            FatFile devFile = findFatFile(customDialInfo);
            if (null == devFile) {
                customDialCache.removeCustomDialInfo(customDialInfo);
                callbackFlowFinish("deleteCustomDialBg", callback, op, customDialInfo);
                return;
            }
            deleteFatFile(devFile.getPath(), stateResult -> {
                switch (stateResult.getState()) {
                    case StateResult.STATE_WORKING: {
                        callbackFlowProgress("resetCustomDialBg", callback, op, stateResult.getProgress());
                        break;
                    }
                    case STATE_DELETE_FILE_SUCCESS: //删除文件成功
                        break;
                    case StateResult.STATE_IDLE: {
                        //找不到文件也认为是删除文件成功
                        if (stateResult.isSuccess() || stateResult.getCode() == WatchError.ERR_FAT_NO_FILE) {
                            customDialCache.removeCustomDialInfo(customDialInfo);
                            callbackFlowFinish("deleteCustomDialBg", callback, op, customDialInfo);
                        } else {
                            callbackFlowFailed("deleteCustomDialBg#deleteFatFile", callback, op,
                                    stateResult.getCode(), stateResult.getMessage());
                        }
                        break;
                    }
                }
            });
            return;
        }
        resetCustomDialBg(watchInfo, stateResult -> {
            switch (stateResult.getState()) {
                case StateResult.STATE_WORKING:
                    callbackFlowProgress("deleteCustomDialBg", callback, op, stateResult.getProgress());
                    break;
                case StateResult.STATE_IDLE:
                    if (stateResult.isSuccess()) {
                        customDialCache.removeCustomDialInfo(customDialInfo);
                        callbackFlowFinish("deleteCustomDialBg", callback, op, customDialInfo);
                        return;
                    }
                    callbackFlowFailed("deleteCustomDialBg", callback, op, stateResult.getCode(), stateResult.getMessage());
                    break;
            }
        });
    }

    private boolean isCallWorkState(BluetoothDevice device) {
        DeviceInfo deviceInfo = watchManager.getDeviceInfo(device);
        if (null == deviceInfo) return false;
        return deviceInfo.getPhoneStatus() == WatchConstant.DEVICE_PHONE_STATUS_CALLING && !isSupportOperatingInCalling(device);
    }

    private boolean isSupportOperatingInCalling(BluetoothDevice device) {
        WatchConfigure configuration = watchManager.getWatchConfigure(device);
        if (null == configuration) return false;
        return configuration.getFunctionOption().isSupportOperatingInCalling();
    }

    private Context getContext() {
        return HealthApplication.getAppViewModel().getApplication();
    }

    private String getTranscodingResourcePath(@NonNull String filePath, String dialName, int resourceType) {
        return WatchFileUtil.getDirPath(filePath) + File.separator + CustomDialUtil.generateCustomFileName(resourceType, dialName);
    }

    private WatchInfo foundWatchInfo(CustomDialInfo dialInfo) {
        if (null == dialInfo) return null;
        List<WatchInfo> watchInfos = watchManager.watchInfoList;
        String fileName = WatchFileUtil.getNameNoSuffix(WatchFileUtil.getFileName(dialInfo.getDisplayFilePath()));
        if (!fileName.contains("-")) return null;
        String[] array = fileName.split("-");
        if (array.length != 2) return null;
        String binFileName = array[0];
        short binFileCrc = CHexConver.bytesToShort(CHexConver.hexStr2Bytes(array[1]), 0);
        JL_Log.d(tag, "foundWatchInfo", "binFileName : " + binFileName + ", binFileCrc : " + RcspUtil.formatInt(binFileCrc));
        for (WatchInfo info : watchInfos) {
            FatFile fatFile = info.getWatchFile();
            if (null == fatFile || !info.hasCustomBgFatPath()) continue;
            String customBgName = WatchFileUtil.getFileName(info.getCustomBgFatPath());
            JL_Log.d(tag, "foundWatchInfo", "customBgName : " + customBgName + ", crc : " + RcspUtil.formatInt(info.getCustomDialBgCrc()));
            if (binFileName.equalsIgnoreCase(customBgName)
                    && (info.getCustomDialBgCrc() == 0 || info.getCustomDialBgCrc() == binFileCrc)) {
                return info;
            }
        }
        return null;
    }

    private FatFile findFatFile(CustomDialInfo dialInfo) {
        if (null == dialInfo) return null;
        List<FatFile> fatFiles = watchManager.devFatFileList;
        String fileName = WatchFileUtil.getNameNoSuffix(WatchFileUtil.getFileName(dialInfo.getDisplayFilePath()));
        if (!fileName.contains("-")) return null;
        String[] array = fileName.split("-");
        if (array.length != 2) return null;
        String binFileName = array[0];
        short binFileCrc = CHexConver.bytesToShort(CHexConver.hexStr2Bytes(array[1]), 0);
        JL_Log.d(tag, "findFatFile", "binFileName : " + binFileName + ", binFileCrc : " + RcspUtil.formatInt(binFileCrc));
        for (FatFile fatFile : fatFiles) {
            String fatFileName = fatFile.getName();
            JL_Log.d(tag, "findFatFile", "fatFileName : " + fatFileName);
            if (binFileName.equalsIgnoreCase(fatFileName)) {
                return fatFile;
            }
        }
        return null;
    }

    private void deleteFatFile(String fatFilePath, Consumer<StateResult<String>> callback) {
        if (null != callback) {
            callback.accept(new StateResult<String>()
                    .setState(StateResult.STATE_START)
                    .setCode(OpResult.ERR_NONE));
        }
        JL_Log.d(tag, "deleteFatFile", "fatFilePath ---> " + fatFilePath);
        watchManager.deleteWatchFile(fatFilePath, new OnFatFileProgressListener() {
            @Override
            public void onStart(String filePath) {

            }

            @Override
            public void onProgress(float progress) {
                if (null != callback) {
                    callback.accept(new StateResult<String>()
                            .setState(StateResult.STATE_WORKING)
                            .setCode(OpResult.ERR_NONE)
                            .setProgress(progress));
                }
            }

            @Override
            public void onStop(int result) {
                int code = WatchError.fatfsToWatchErr(result);
                String message = WatchError.getErrorDesc(code);
                JL_Log.i(tag, "deleteFatFile", "(onStop) ---> code : " + RcspUtil.formatInt(code) + ", " + message);
                if (code == WatchError.ERR_NONE) { //删除文件成功
                    if (null != callback) {
                        callback.accept(new StateResult<String>()
                                .setState(STATE_DELETE_FILE_SUCCESS) //删除文件成功
                                .setCode(OpResult.ERR_NONE)
                                .setMessage(fatFilePath));
                    }

                    //Step03. 重新同步设备的表盘列表信息
                    watchManager.updateWatchFileListByDevice(new OnWatchOpCallback<ArrayList<WatchInfo>>() {
                        @Override
                        public void onSuccess(ArrayList<WatchInfo> result) {
                            if (null != callback) {
                                callback.accept(new StateResult<String>()
                                        .setState(StateResult.STATE_IDLE)
                                        .setCode(OpResult.ERR_NONE)
                                        .setResult(fatFilePath));
                            }
                        }

                        @Override
                        public void onFailed(BaseError error) {
                            if (null == error) return;
                            if (null != callback) {
                                callback.accept(new StateResult<String>()
                                        .setState(StateResult.STATE_IDLE)
                                        .setCode(error.getSubCode())
                                        .setMessage(error.getMessage()));
                            }
                        }
                    });
                    return;
                }
                //删除文件失败
                if (null != callback) {
                    callback.accept(new StateResult<String>()
                            .setState(StateResult.STATE_IDLE)
                            .setCode(code)
                            .setMessage(message));
                }
            }
        });
    }

    private void runInMainThread(Runnable runnable) {
        if (null == runnable) return;
        boolean isInMainThread = Thread.currentThread() == Looper.getMainLooper().getThread();
        if (isInMainThread) {
            runnable.run();
            return;
        }
        uiHandler.post(runnable);
    }

    /**
     * 启动传输看门狗。超时时间内没有进度或结束回调，则按传输失败处理，
     * 避免底层回调丢失导致界面一直停留在进度弹窗
     *
     * @param timeout long 超时时间
     */
    private void startTransferWatchdog(long timeout) {
        uiHandler.removeMessages(MSG_TRANSFER_TIMEOUT);
        uiHandler.sendEmptyMessageDelayed(MSG_TRANSFER_TIMEOUT, timeout);
    }

    /**
     * 停止传输看门狗
     */
    private void stopTransferWatchdog() {
        uiHandler.removeMessages(MSG_TRANSFER_TIMEOUT);
    }

    /**
     * 传输超时处理。此时底层回调已经丢失，直接按失败结束流程
     */
    private void onTransferTimeout() {
        final TransferringResourceWrapper wrapper = transferringWrapper;
        if (null == wrapper) return;
        JL_Log.e(tag, "onTransferTimeout", "Transfer custom dial background timeout.");
        callbackTransferringError("onTransferTimeout", wrapper.getCallback(), WatchError.ERR_FAT_TIMEOUT,
                WatchError.getErrorDesc(WatchError.ERR_FAT_TIMEOUT));
    }

    private void callbackTransferringStart(String method, OnTransferResourceCallback callback, CustomDialInfo dialInfo) {
        JL_Log.d(tag, method, "Transferring File. " + dialInfo);
        if (null == callback) return;
        callback.onStart(dialInfo);
    }

    private void callbackTransferringProgress(String method, OnTransferResourceCallback callback, float progress) {
        if (null == callback) return;
        //有进度上报，说明传输仍在进行，重置超时计时
        startTransferWatchdog(TRANSFER_TIMEOUT);
        if (progress >= 100) {
            progress = 99.9f;
        }
        JL_Log.d(tag, method, RcspUtil.formatString("Transferring ---> %.1f", progress));
        callback.onProgress(progress);
    }

    private void callbackTransferringFinish(String method, OnTransferResourceCallback callback, @NonNull CustomDialInfo dialInfo) {
        JL_Log.i(tag, method, "File transfer successful. " + dialInfo);
        //更改文件名
        String displayFilePath = dialInfo.getDisplayFilePath();
        File displayFile = new File(dialInfo.getDisplayFilePath());
        File binFile = new File(dialInfo.getBinFilePath());
        String displayFileName = displayFile.getName();
        String binFileName = binFile.getName();
        //展示文件的文件名组成: [二进制文件名]-[二进制文件CRC].[展示文件文件后续]
        String newFileName = binFileName + "-" + CHexConver.byte2HexStr(CHexConver.shortToBigBytes(dialInfo.getBinFileCrc())).replaceAll(" ", "")
                + com.jieli.healthaide.util.FileUtil.getFileSuffix(displayFileName);
        boolean ret;
        if (TextUtils.equals(displayFileName, newFileName)) {
            ret = displayFile.setLastModified(HealthUtil.getCurrentTime());
            JL_Log.d(tag, method, "setLastModified --->  " + ret + ", " + newFileName);
        } else {
            String filePath = WatchFileUtil.getDirPath(displayFilePath) + File.separator + newFileName;
            ret = displayFile.renameTo(new File(filePath));
            JL_Log.d(tag, method, "renameTo --->  " + ret + ", filePath : " + filePath);
            if (ret) {
                dialInfo.setDisplayFilePath(filePath);
            }
        }
        //删除二进制文件
        if (binFile.delete()) {
            JL_Log.d(tag, method, "delete bin file.  " + dialInfo.getBinFilePath());
            dialInfo.setBinFilePath(null).setBinFileCrc((short) 0);
        }
        JL_Log.d(tag, method, "addCustomDialInfo : " + dialInfo);
        customDialCache.addCustomDialInfo(dialInfo);
        transferringWrapper = null;
        stopTransferWatchdog();
        if (null == callback) return;
        callback.onProgress(100f);
        callback.onFinish();
    }

    private void callbackTransferringError(String method, OnTransferResourceCallback callback, int code, String message) {
        JL_Log.e(tag, method, RcspUtil.formatString("File transfer failed. ---> code : %s, %s", RcspUtil.formatInt(code), message));
        if (null != transferringWrapper) {
            CustomDialInfo dialInfo = transferringWrapper.getCustomDialInfo();
            String binFilePath = dialInfo.getBinFilePath();
            if (null != binFilePath) {
                File binFile = new File(binFilePath);
                //删除二进制文件
                if (binFile.delete()) {
                    JL_Log.d(tag, method, "delete bin file.  " + binFilePath);
                    dialInfo.setBinFilePath(null).setBinFileCrc((short) 0);
                }
            }
        }
        transferringWrapper = null;
        stopTransferWatchdog();
        if (null == callback) return;
        callback.onError(code, message);
    }

    private void callbackTransferringError(String method, OnTransferResourceCallback callback, BaseError error) {
        if (null == error) return;
        callbackTransferringError(method, callback, error.getSubCode(), error.getMessage());
    }

    private void callbackTranscodingStart(String method, OnTranscodingResourceCallback callback,
                                          int type, String filePath, String outputPath) {
        JL_Log.d(tag, method, "Converting File. type : " + CustomDialInfo.printfResourceType(type)
                + ", path : " + filePath + ", \noutputPath : " + outputPath);
        if (null == callback) return;
        runInMainThread(() -> {
            callback.onStart(type, filePath);
            callback.onProgress(type, 0);
        });
    }

    private void callbackTranscodingSuccess(String method, OnTranscodingResourceCallback callback,
                                            int type, String outputPath) {
        JL_Log.i(tag, method, "File transcoding successful. type : " + CustomDialInfo.printfResourceType(type)
                + ", outputPath : " + outputPath);
        transcodingWrapper = null;
        if (null == callback) return;
        runInMainThread(() -> {
            callback.onProgress(type, 100);
            callback.onFinish(type, outputPath);
        });
    }

    private void callbackTranscodingError(String method, OnTranscodingResourceCallback callback,
                                          int type, BaseError error) {
        JL_Log.e(tag, "callbackTranscodingError", "(" + method + ") ---> " + error);
        transcodingWrapper = null;
        if (null == callback || null == error) return;
        runInMainThread(() -> callback.onError(type, error.getSubCode(), error.getMessage()));
    }

    private <T> void callbackFlowStart(String method, Consumer<StateResult<T>> callback, int op) {
        JL_Log.d(tag, "callbackFlowStart", RcspUtil.formatString("(%s) [%s] ---> start",
                method, RcspUtil.formatInt(op)));
        if (null == callback) return;
        callback.accept(new StateResult<T>()
                .setOp(op)
                .setState(StateResult.STATE_START)
                .setCode(OpResult.ERR_NONE));
    }

    private <T> void callbackFlowProgress(String method, Consumer<StateResult<T>> callback, int op, float progress) {
        JL_Log.d(tag, "callbackFlowProgress", RcspUtil.formatString("(%s) [%s] ---> %.1f",
                method, RcspUtil.formatInt(op), progress));
        if (null == callback) return;
        runInMainThread(() -> callback.accept(new StateResult<T>()
                .setOp(op)
                .setState(StateResult.STATE_WORKING)
                .setCode(OpResult.ERR_NONE)
                .setProgress(progress)));
    }

    private <T> void callbackFlowFinish(String method, Consumer<StateResult<T>> callback, int op, T data) {
        JL_Log.i(tag, "callbackFlowFinish", RcspUtil.formatString("(%s) [%s] ---> %s",
                method, RcspUtil.formatInt(op), data));
        if (null == callback) return;
        runInMainThread(() -> callback.accept(new StateResult<T>()
                .setOp(op)
                .setState(StateResult.STATE_IDLE)
                .setCode(OpResult.ERR_NONE)
                .setProgress(100f)
                .setResult(data)));
    }

    private <T> void callbackFlowFailed(String method, Consumer<StateResult<T>> callback, int op, int code, String message) {
        JL_Log.e(tag, "callbackFlowFailed", RcspUtil.formatString("(%s) [%s] ---> code : %s, %s",
                method, RcspUtil.formatInt(op), RcspUtil.formatInt(code), message));
        if (null == callback) return;
        runInMainThread(() -> callback.accept(new StateResult<T>()
                .setOp(op)
                .setState(StateResult.STATE_IDLE)
                .setCode(code)
                .setMessage(message)));
    }

    /**
     * 转码图像
     *
     * @param device         BluetoothDevice 蓝牙设备
     * @param customDialInfo CustomDialInfo 自定义表盘背景信息
     * @param callback       OnTranscodingResourceCallback 转码资源回调
     */
    private void transcodingBitmap(@NonNull BluetoothDevice device, @NonNull CustomDialInfo customDialInfo, OnTranscodingResourceCallback callback) {
        final int resourceType = customDialInfo.getResourceType();
        try {
            final DeviceInfo deviceInfo = watchManager.getDeviceInfo(device);
            if (deviceInfo == null) {
                callbackTranscodingError("transcodingBitmap", callback, resourceType,
                        new BaseError(WatchError.ERR_REMOTE_NOT_CONNECT));
                return;
            }
            final WatchInfo usingWatchInfo = watchManager.getUsingWatchInfo();
            if (null == usingWatchInfo) {
                callbackTranscodingError("transcodingBitmap", callback, resourceType,
                        new BaseError(WatchError.ERR_FAT_NO_FILE, "Not found using watch."));
                return;
            }
            WatchConfigure watchConfigure = watchManager.getWatchConfigure(device);
            boolean isSupportDialExpandInfo = null != watchConfigure && null != watchConfigure.getFunctionOption()
                    && watchConfigure.getFunctionOption().isSupportDialExpandInfo();
            int type;
            switch (deviceInfo.getSdkType()) {
                case JLChipFlag.JL_CHIP_FLAG_701X_WATCH:
                    type = isSupportDialExpandInfo ? BmpConvert.TYPE_701N_ARGB : BmpConvert.TYPE_701N_RGB;
                    break;
                case JLChipFlag.JL_CHIP_FLAG_707N_WATCH:
                    type = isSupportDialExpandInfo ? BmpConvert.TYPE_707N_ARGB : BmpConvert.TYPE_707N_RGB;
                    break;
                case JLChipFlag.JL_CHIP_FLAG_681N_WATCH:
                    type = BmpConvert.TYPE_681N_IMAGE;
                    break;
                default:
                    type = BmpConvert.TYPE_695N_RBG;
                    break;
            }
            final String filePath = customDialInfo.getDisplayFilePath();
            final String outputPath = getTranscodingResourcePath(filePath, usingWatchInfo.getDialName(), resourceType);
            callbackTranscodingStart("transcodingBitmap", callback, resourceType, filePath, outputPath);
            final BmpConvert bmpConvert = new BmpConvert();
            ConvertParam param = new ConvertParam(); //使用默认参数
            bmpConvert.bitmapConvert(type, filePath, outputPath, param, new OnConvertListener() {
                @Override
                public void onStart(String path) {

                }

                @Override
                public void onStop(boolean result, String output) {

                }

                @Override
                public void onStop(ConvertResult convertResult, String output) {
                    if (convertResult.isConvertSuccess()) {
                        callbackTranscodingSuccess("transcodingBitmap", callback, resourceType, output);
                    } else {
                        callbackTranscodingError("transcodingBitmap", callback, resourceType, new BaseError(WatchError.ERR_OP_FAILED));
                    }
                    bmpConvert.release();
                }
            });
        } catch (Exception e) {
            callbackTranscodingError("transcodingBitmap", callback, resourceType, new BaseError(WatchError.ERR_IO_EXCEPTION, e.getMessage()));
        }
    }

    /**
     * 转码GIF文件
     *
     * @param device         BluetoothDevice 蓝牙设备
     * @param customDialInfo CustomDialInfo 自定义表盘背景信息
     * @param callback       OnTranscodingResourceCallback 转码资源回调
     */
    private void transcodingGif(@NonNull BluetoothDevice device, @NonNull CustomDialInfo customDialInfo, OnTranscodingResourceCallback callback) {
        final int resourceType = customDialInfo.getResourceType();
        try {
            final DeviceInfo deviceInfo = watchManager.getDeviceInfo(device);
            if (deviceInfo == null) {
                callbackTranscodingError("transcodingGif", callback, resourceType,
                        new BaseError(WatchError.ERR_REMOTE_NOT_CONNECT));
                return;
            }
            final WatchInfo usingWatchInfo = watchManager.getUsingWatchInfo();
            if (null == usingWatchInfo) {
                callbackTranscodingError("transcodingGif", callback, resourceType,
                        new BaseError(WatchError.ERR_FAT_NO_FILE, "Not found using watch."));
                return;
            }
            WatchConfigure watchConfigure = watchManager.getWatchConfigure(device);
            boolean isSupportDialExpandInfo = null != watchConfigure && null != watchConfigure.getFunctionOption()
                    && watchConfigure.getFunctionOption().isSupportDialExpandInfo();
            DialExpandInfo dialExpandInfo = null == watchConfigure ? null : watchConfigure.getDialExpandInfo();
            if (!isSupportDialExpandInfo || null == dialExpandInfo) {
                callbackTranscodingError("transcodingGif", callback, resourceType, new BaseError(WatchError.ERR_INVALID_PARAMETER,
                        "Missing extended dial information."));
                return;
            }
            if (!dialExpandInfo.isSupportDynamicDial() || !dialExpandInfo.isSupportGifFile()) {
                callbackTranscodingError("transcodingGif", callback, resourceType, new BaseError(WatchError.ERR_FUNC_NOT_SUPPORT));
                return;
            }
            int sdkType = deviceInfo.getSdkType();
            if (sdkType == JLChipFlag.JL_CHIP_FLAG_695X_WATCH || sdkType == JLChipFlag.JL_CHIP_FLAG_681N_WATCH) {
                callbackTranscodingError("transcodingGif", callback, resourceType, new BaseError(WatchError.ERR_OP_FAILED,
                        "Missing the corresponding transcoding algorithm. sdk : " + sdkType));
                return;
            }
            int chip = deviceInfo.getSdkType() == JLChipFlag.JL_CHIP_FLAG_707N_WATCH ? GifConverter.CHIP_707N : GifConverter.CHIP_701N;
            final String filePath = customDialInfo.getDisplayFilePath();
            final String outputPath = getTranscodingResourcePath(filePath, usingWatchInfo.getDialName(), resourceType);
            callbackTranscodingStart("transcodingGif", callback, resourceType, filePath, outputPath);
            final GifConverter converter = GifConverter.getInstance();
            converter.gif2BinAsync(filePath, outputPath, GifConverter.MODE_LOW_COMPRESSION_RATE, chip, new GifConverter.ResultCallback<GifBin>() {
                @Override
                public void onSuccess(GifBin gifBin) {
                    callbackTranscodingSuccess("transcodingGif", callback, resourceType, gifBin.getPath());
                }

                @Override
                public void onError(int code, String message) {
                    callbackTranscodingError("transcodingGif", callback, resourceType, new BaseError(WatchError.ERR_OP_FAILED,
                            RcspUtil.formatString("code: %s, %s", RcspUtil.formatInt(code), message)));
                }
            });
        } catch (Exception e) {
            callbackTranscodingError("transcodingGif", callback, resourceType, new BaseError(WatchError.ERR_IO_EXCEPTION, e.getMessage()));
        }
    }

    /**
     * 转码视频文件
     *
     * @param device         BluetoothDevice 蓝牙设备
     * @param customDialInfo CustomDialInfo 自定义表盘背景信息
     * @param callback       OnTranscodingResourceCallback 转码资源回调
     */
    private void transcodingVideo(@NonNull BluetoothDevice device, @NonNull CustomDialInfo customDialInfo, OnTranscodingResourceCallback callback) {
        final int resourceType = customDialInfo.getResourceType();
        try {
            final DeviceInfo deviceInfo = watchManager.getDeviceInfo(device);
            if (deviceInfo == null) {
                callbackTranscodingError("transcodingVideo", callback, resourceType,
                        new BaseError(WatchError.ERR_REMOTE_NOT_CONNECT));
                return;
            }
            final WatchInfo usingWatchInfo = watchManager.getUsingWatchInfo();
            if (null == usingWatchInfo) {
                callbackTranscodingError("transcodingVideo", callback, resourceType,
                        new BaseError(WatchError.ERR_FAT_NO_FILE, "Not found using watch."));
                return;
            }
            WatchConfigure watchConfigure = watchManager.getWatchConfigure(device);
            boolean isSupportDialExpandInfo = null != watchConfigure && null != watchConfigure.getFunctionOption()
                    && watchConfigure.getFunctionOption().isSupportDialExpandInfo();
            DialExpandInfo dialExpandInfo = null == watchConfigure ? null : watchConfigure.getDialExpandInfo();
            if (!isSupportDialExpandInfo || null == dialExpandInfo) {
                callbackTranscodingError("transcodingVideo", callback, resourceType, new BaseError(WatchError.ERR_INVALID_PARAMETER,
                        "Missing extended dial information."));
                return;
            }
            if (!dialExpandInfo.isSupportDynamicDial() || (!dialExpandInfo.isSupportAniFile() && !dialExpandInfo.isSupportAviFile())) {
                callbackTranscodingError("transcodingVideo", callback, resourceType, new BaseError(WatchError.ERR_FUNC_NOT_SUPPORT));
                return;
            }
            OutputType outType = dialExpandInfo.isSupportAniFile() ? OutputType.ANI : OutputType.AVI;
            final String filePath = customDialInfo.getDisplayFilePath();
            final String outputPath = getTranscodingResourcePath(filePath, usingWatchInfo.getDialName(), resourceType);
            callbackTranscodingStart("transcodingVideo", callback, resourceType, filePath, outputPath);
            final VideoTool videoTool = new VideoTool(getContext());
            videoTool.setOnConversionListener((resultCode, message) -> {
                if (resultCode == ResultCode.Success) {
                    callbackTranscodingSuccess("transcodingVideo", callback, resourceType, outputPath);
                    return;
                }
                callbackTranscodingError("transcodingVideo", callback, resourceType, new BaseError(WatchError.ERR_OP_FAILED, message));
                videoTool.release();
            });
            boolean ret = videoTool.tryToConvert(new InputOption()
                    .setInPath(filePath).setOutPath(outputPath).setOutputType(outType)
                    .setWidth(getWatchWidth(device))
                    .setHeight(getWatchHeight(device))
                    .setQuality(8).setFrameRate(dialExpandInfo.getMaxFrameRate()));
            if (!ret) {
                callbackTranscodingError("transcodingVideo", callback, resourceType, new BaseError(WatchError.ERR_OP_FAILED));
                videoTool.release();
            }
        } catch (Exception e) {
            callbackTranscodingError("transcodingVideo", callback, resourceType, new BaseError(WatchError.ERR_IO_EXCEPTION, e.getMessage()));
        }
    }

    private void transferringResource(@NonNull BluetoothDevice device, @NonNull CustomDialInfo customDialInfo,
                                      boolean isEnableCustomDial, OnTransferResourceCallback callback) {
        if (isCallWorkState(device)) {
            callbackTransferringError("transferringResource", callback, new BaseError(WatchError.ERR_DEVICE_IN_CALLING,
                    WatchError.getErrorDesc(WatchError.ERR_DEVICE_IN_CALLING)));
            return;
        }
        final String binFilePath = customDialInfo.getBinFilePath();
        final String fatFilePath = FatUtil.getFatFilePath(binFilePath);
        JL_Log.d(tag, "transferringResource", "binFilePath : " + binFilePath);
        watchManager.insertWatch(binFilePath, true, new OnFatFileProgressListener() {
            @Override
            public void onStart(String filePath) {
                JL_Log.d(tag, "transferringResource", "insertWatch#onStart : " + filePath);
            }

            @Override
            public void onProgress(float progress) {
                callbackTransferringProgress("transferringResource", callback, progress);
            }

            @Override
            public void onStop(int result) {
                if (result == FatFsErrCode.RES_OK) { //传输表盘资源成功
                    if (isEnableCustomDial) { //需要使能表盘资源
                        JL_Log.d(tag, "transferringResource", "enableWatchCustomBg ---> fatFilePath : " + fatFilePath);
                        watchManager.enableWatchCustomBg(fatFilePath, new OnWatchOpCallback<FatFile>() {
                            @Override
                            public void onSuccess(FatFile result) {
                                callbackTransferringFinish("transferringResource", callback, customDialInfo);
                            }

                            @Override
                            public void onFailed(BaseError error) {
                                callbackTransferringError("transferringResource", callback, error);
                            }
                        });
                        return;
                    }
                    callbackTransferringFinish("transferringResource", callback, customDialInfo);
                    return;
                }
                BaseError error;
                if (result == WatchManager.ERR_OVER_LIMIT) {
                    error = new BaseError(result, RcspUtil.formatString("The number of dial files exceeds the limit[%d].", Config.WATCH_MAX_COUNT));
                } else {
                    int code = WatchError.fatfsToWatchErr(result);
                    error = new BaseError(code, WatchError.getErrorDesc(code));
                }
                callbackTransferringError("transferringResource", callback, error);
            }
        });
    }

    /*public String getCustomBgName(String dialName) {
        if (HealthConstant.IS_SINGLE_CUSTOM_DIAL_BG) {
            String seq = formatSeq(0);
            if (dialName != null && (dialName.startsWith(WATCH_PREFIX)
                    || dialName.startsWith(WATCH_PREFIX.toLowerCase()))) {
                int start = WATCH_PREFIX.length();
                int end = dialName.getBytes().length;
                if (end > start) {
                    seq = dialName.substring(start, end);
                }
                try {
                    seq = formatSeq(Integer.parseInt(seq));
                } catch (Exception e) {
                    e.printStackTrace();
                    seq = formatSeq(0);
                }
            }
            return CUSTOM_BG_PREFIX + seq *//*+ PNG_FORMAT*//*;
        }
        List<FatFile> fatFileList = watchManager.devFatFileList;
        if (fatFileList == null || fatFileList.isEmpty())
            return CUSTOM_BG_PREFIX + formatSeq(0) *//*+ PNG_FORMAT*//*;
        int seq = 0;
        for (FatFile fatFile : fatFileList) {
            if (null == fatFile) continue;
            String filename = fatFile.getName();
            if (null == filename) continue;
            filename = filename.toUpperCase();
            if (filename.startsWith(CUSTOM_BG_PREFIX)) {
                String fileSeq = filename.replaceAll(CUSTOM_BG_PREFIX, "");
                try {
                    seq = Integer.parseInt(fileSeq);
                } catch (Exception e) {
                    e.printStackTrace();
                }
                seq++;
            }
        }
        return CUSTOM_BG_PREFIX + formatSeq(seq) *//*+ PNG_FORMAT*//*;
    }*/

    static class TranscodingResourceWrapper {
        @NonNull
        private final BluetoothDevice device;
        @NonNull
        private final CustomDialInfo customDialInfo;
        private final OnTranscodingResourceCallback callback;

        public TranscodingResourceWrapper(@NonNull BluetoothDevice device, @NonNull CustomDialInfo customDialInfo,
                                          OnTranscodingResourceCallback callback) {
            this.device = device;
            this.customDialInfo = customDialInfo;
            this.callback = callback;
        }

        @NonNull
        public BluetoothDevice getDevice() {
            return device;
        }

        @NonNull
        public CustomDialInfo getCustomDialInfo() {
            return customDialInfo;
        }

        public OnTranscodingResourceCallback getCallback() {
            return callback;
        }
    }

    static class TransferringResourceWrapper {
        @NonNull
        private final BluetoothDevice device;
        @NonNull
        private final CustomDialInfo customDialInfo;
        private final boolean isEnableCustomDial;
        private final OnTransferResourceCallback callback;

        public TransferringResourceWrapper(@NonNull BluetoothDevice device, @NonNull CustomDialInfo customDialInfo,
                                           boolean isEnableCustomDial, OnTransferResourceCallback callback) {
            this.device = device;
            this.customDialInfo = customDialInfo;
            this.isEnableCustomDial = isEnableCustomDial;
            this.callback = callback;
        }

        @NonNull
        public BluetoothDevice getDevice() {
            return device;
        }

        @NonNull
        public CustomDialInfo getCustomDialInfo() {
            return customDialInfo;
        }

        public boolean isEnableCustomDial() {
            return isEnableCustomDial;
        }

        public OnTransferResourceCallback getCallback() {
            return callback;
        }
    }
}
