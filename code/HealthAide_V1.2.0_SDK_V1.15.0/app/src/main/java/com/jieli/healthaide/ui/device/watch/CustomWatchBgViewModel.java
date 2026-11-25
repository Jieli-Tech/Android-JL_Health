package com.jieli.healthaide.ui.device.watch;

import androidx.annotation.NonNull;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.Observer;

import com.jieli.healthaide.HealthApplication;
import com.jieli.healthaide.R;
import com.jieli.healthaide.tool.aiui.model.OpResult;
import com.jieli.healthaide.tool.aiui.model.StateResult;
import com.jieli.healthaide.tool.customdial.CustomDialCache;
import com.jieli.healthaide.tool.customdial.CustomDialManager;
import com.jieli.healthaide.tool.customdial.callback.OnTransferResourceCallback;
import com.jieli.healthaide.tool.customdial.model.CustomDialInfo;
import com.jieli.healthaide.ui.device.bean.WatchInfo;
import com.jieli.healthaide.ui.device.bean.WatchOpData;
import com.jieli.healthaide.util.CustomDialUtil;
import com.jieli.healthaide.util.FileUtil;
import com.jieli.jl_fatfs.interfaces.OnFatFileProgressListener;
import com.jieli.jl_fatfs.utils.FatUtil;
import com.jieli.jl_rcsp.constant.WatchError;
import com.jieli.jl_rcsp.model.device.settings.v0.DialExpandInfo;
import com.jieli.jl_rcsp.util.JL_Log;
import com.jieli.jl_rcsp.util.RcspUtil;

import java.util.ArrayList;
import java.util.List;

/**
 * 自定义表盘背景逻辑实现
 */
public class CustomWatchBgViewModel extends WatchViewModel {

    /**
     * 自定义表盘管理器
     */
    private final CustomDialManager customDialManager;
    /**
     * 自定义表盘缓存器
     */
    private final CustomDialCache customDialCache;

    public final MutableLiveData<CustomBgStatus> mCustomBgStatusMLD = new MutableLiveData<>();
    public final MutableLiveData<WatchInfo> mCurrentWatchMLD = new MutableLiveData<>();
    public final MutableLiveData<WatchOpData> mWatchOpDataMLD = new MutableLiveData<>();
    public final MutableLiveData<OpResult<CustomDialInfo>> cacheDialChangeMLD = new MutableLiveData<>();

    private final Observer<ArrayList<WatchInfo>> dialListObserver = watchInfos -> {
        for (WatchInfo watchInfo : watchInfos) {
            JL_Log.d(tag, "dialListObserver", "" + watchInfo);
            if (watchInfo.getStatus() == WatchInfo.WATCH_STATUS_USING) {
                postCurrentWatchInfo(watchInfo);
                break;
            }
        }
    };

    public CustomWatchBgViewModel() {
        customDialManager = CustomDialManager.getInstance();
        customDialCache = CustomDialCache.getInstance();
        customDialCache.addListener(listener);
        mWatchListMLD.observeForever(dialListObserver);
    }

    @Override
    protected void onCleared() {
        super.onCleared();
        customDialCache.removeListener(listener);
        mWatchListMLD.removeObserver(dialListObserver);
    }

    public boolean isSupportDynamicDial() {
        final DialExpandInfo dialExpandInfo = getDialExpandInfo(getConnectedDevice());
        if (null == dialExpandInfo) return false;
        return dialExpandInfo.isSupportDynamicDial();
    }

    public boolean isSupportGif() {
        final DialExpandInfo dialExpandInfo = getDialExpandInfo(getConnectedDevice());
        if (null == dialExpandInfo) return false;
        return dialExpandInfo.isSupportGifFile();
    }

    public boolean isSupportAvi() {
        final DialExpandInfo dialExpandInfo = getDialExpandInfo(getConnectedDevice());
        if (null == dialExpandInfo) return false;
        return dialExpandInfo.isSupportAviFile();
    }

    public boolean isSupportAni() {
        final DialExpandInfo dialExpandInfo = getDialExpandInfo(getConnectedDevice());
        if (null == dialExpandInfo) return false;
        return dialExpandInfo.isSupportAniFile();
    }

    public boolean isSupportVideo() {
        return isSupportAvi() || isSupportAni();
    }

    public boolean isCircular() {
        final DialExpandInfo dialExpandInfo = getDialExpandInfo(getConnectedDevice());
        if (null == dialExpandInfo) return false;
        return dialExpandInfo.isCircular();
    }

    public int getRadius() {
        final DialExpandInfo dialExpandInfo = getDialExpandInfo(getConnectedDevice());
        if (null == dialExpandInfo) return 0;
        return dialExpandInfo.getRadius();
    }

    public int getScreenWidth() {
        return customDialManager.getWatchWidth(getConnectedDevice());
    }

    public int getScreenHeight() {
        return customDialManager.getWatchHeight(getConnectedDevice());
    }

    public int getMaxDuration() {
        final DialExpandInfo dialExpandInfo = getDialExpandInfo(getConnectedDevice());
        if (null == dialExpandInfo) return 0;
        return dialExpandInfo.getMaxDuration();
    }

    public int getMaxFrameRate() {
        final DialExpandInfo dialExpandInfo = getDialExpandInfo(getConnectedDevice());
        if (null == dialExpandInfo) return 0;
        return dialExpandInfo.getMaxFrameRate();
    }

    public WatchInfo getUsingWatchInfo() {
        return mCurrentWatchMLD.getValue();
    }

    public String getUsingDialName() {
        WatchInfo watchInfo = getUsingWatchInfo();
        if (null == watchInfo) return "";
        return watchInfo.getDialName();
    }

    public List<CustomDialInfo> readCustomDialList() {
        return customDialCache.getCustomDialInfos(getUid(), getMac(getConnectedDevice()));
    }

    public void saveCustomDialInfo(CustomDialInfo dialInfo) {
        if (null == dialInfo) return;
        customDialCache.addCustomDialInfo(dialInfo);
    }

    public void enableCustomBg(CustomDialInfo customDialInfo) {
        if (null == customDialInfo) return;
        final CustomBgStatus status = mCustomBgStatusMLD.getValue();
        if (status != null && status.getStatus() != CustomBgStatus.STATUS_END) { //正在操作中
            JL_Log.i(tag, "enableCustomBg", "In operation.");
            return;
        }
        final String filePath = "/" + CustomDialUtil.generateCustomFileName(customDialInfo.getResourceType(), getUsingDialName());
        postCustomBgStart(filePath); //提前回调开始状态，避免重复操作
        customDialManager.transferCustomDialBg(getConnectedDevice(), customDialInfo,
                new OnTransferResourceCallback() {
                    @Override
                    public void onStart(CustomDialInfo dialInfo) {

                    }

                    @Override
                    public void onProgress(float progress) {
                        postCustomBgProgress(progress);
                    }

                    @Override
                    public void onFinish() {
                        if (isSupportGif()) {
                            WatchInfo dialInfo = findOtherRelatedCustomDial(filePath);
                            if (dialInfo != null) {
                                JL_Log.d(tag, "enableCustomBg", "findOtherRelatedCustomDial ---> " + dialInfo);
                                mWatchManager.deleteWatch(dialInfo, new OnFatFileProgressListener() {
                                    @Override
                                    public void onStart(String filePath) {

                                    }

                                    @Override
                                    public void onProgress(float progress) {

                                    }

                                    @Override
                                    public void onStop(int result) {
                                        postCustomBgFinish();
                                    }
                                });
                                return;
                            }
                        }
                        postCustomBgFinish();
                    }

                    @Override
                    public void onError(int code, String message) {
                        postCustomBgFail(filePath, code, message);
                    }
                });
    }

    public void deleteCustomDial(CustomDialInfo dialInfo) {
        if (null == dialInfo) return;
        customDialManager.deleteCustomDialBg(dialInfo, stateResult -> {
            switch (stateResult.getState()) {
                case StateResult.STATE_START: {
                    postDeleteCustomBgStart(dialInfo.getDisplayFilePath());
                    break;
                }
                case StateResult.STATE_WORKING: {
                    postDeleteCustomBgProgress(stateResult.getProgress());
                    break;
                }
                default: {
                    postDeleteCustomBgEnd("deleteCustomDial", stateResult.getCode());
                    break;
                }
            }
        });
    }

    public void restoreCustomBg(WatchInfo info) {
        if (null == info) return;
        final String fatFilePath = info.getCustomBgFatPath();
        customDialManager.resetCustomDialBg(info, stateResult -> {
            switch (stateResult.getState()) {
                case StateResult.STATE_START: {
                    postDeleteCustomBgStart(fatFilePath);
                    break;
                }
                case StateResult.STATE_WORKING: {
                    postDeleteCustomBgProgress(stateResult.getProgress());
                    break;
                }
                default: {
                    postDeleteCustomBgEnd("restoreCustomBg", stateResult.getCode());
                    break;
                }
            }
        });
    }

    private boolean isSameWatchInfo(WatchInfo info) {
        if (null == info) return false;
        final WatchInfo watchInfo = getUsingWatchInfo();
        if (null == watchInfo) return false;
        return info.getWatchFile() != null && watchInfo.getWatchFile() != null
                && info.getWatchFile().equals(watchInfo.getWatchFile());
    }

    private String getUid() {
        return HealthApplication.getAppViewModel().getUid();
    }

    @NonNull
    private CustomBgStatus getCustomBgStatus() {
        CustomBgStatus status = mCustomBgStatusMLD.getValue();
        if (status == null) {
            status = new CustomBgStatus();
        }
        return status;
    }

    private void postCustomBgStart(String filePath) {
        mCustomBgStatusMLD.postValue(getCustomBgStatus()
                .setStatus(CustomBgStatus.STATUS_START)
                .setFilePath(FatUtil.getFatFilePath(filePath)));
    }

    private void postCustomBgProgress(float progress) {
        mCustomBgStatusMLD.postValue(getCustomBgStatus()
                .setStatus(CustomBgStatus.STATUS_PROGRESS)
                .setProgress(progress));
    }

    private void postCustomBgFinish() {
        listWatchList();
        mCustomBgStatusMLD.postValue(getCustomBgStatus()
                .setStatus(CustomBgStatus.STATUS_END)
                .setResult(true));
    }

    private void postCustomBgFail(String filePath, int code, String message) {
        JL_Log.w(tag, "postCustomBgFail", RcspUtil.formatString("filePath : %s, \ncode :%s, %s.",
                filePath, code, message));
        switch (code) {
            case WatchError.ERR_FAT_TIMEOUT: { //传输超时，使用本地化提示
                message = getContext().getString(R.string.operation_failed, getContext().getString(R.string.custom_dial));
                break;
            }
            case WatchError.ERR_DEVICE_IN_CALLING: { //设备处于通话状态
                message = getContext().getString(R.string.call_phone_error_tips);
                break;
            }
        }
        mCustomBgStatusMLD.postValue(getCustomBgStatus()
                .setStatus(CustomBgStatus.STATUS_END)
                .setResult(false)
                .setCode(code)
                .setMessage(message));
    }

    @NonNull
    private WatchOpData getWatchOpData() {
        WatchOpData opData = mWatchOpDataMLD.getValue();
        if (opData == null) {
            opData = new WatchOpData();
        }
        return opData;
    }

    private void postDeleteCustomBgStart(String filePath) {
        mWatchOpDataMLD.setValue(getWatchOpData()
                .setOp(WatchOpData.OP_DELETE_FILE)
                .setState(WatchOpData.STATE_START)
                .setFilePath(filePath));
    }

    private void postDeleteCustomBgProgress(float progress) {
        mWatchOpDataMLD.setValue(getWatchOpData().setOp(WatchOpData.OP_DELETE_FILE)
                .setState(WatchOpData.STATE_PROGRESS)
                .setProgress(progress));
    }

    private void postDeleteCustomBgEnd(String method, int result) {
        JL_Log.w(tag, "postDeleteCustomBgEnd", RcspUtil.formatString("(%s) ---> result : %d(0x%X).",
                method, result, result));
        if (result == WatchError.ERR_NONE) {
            listWatchList();
        }
        mWatchOpDataMLD.setValue(getWatchOpData().setOp(WatchOpData.OP_DELETE_FILE)
                .setState(WatchOpData.STATE_END)
                .setResult(result));
    }

    private void postCurrentWatchInfo(WatchInfo info) {
        if (null == info) return;
        JL_Log.d(tag, "postCurrentWatchInfo", "WatchInfo : " + info);
        mCurrentWatchMLD.postValue(info);
    }

    private WatchInfo findOtherRelatedCustomDial(String filePath) {
        if (null == filePath || mWatchManager.watchInfoList.isEmpty()) return null;
        final String customDialName = FileUtil.getFileNameByPath(filePath);
        String relatedDialName = null;
        if (customDialName.startsWith(CustomDialUtil.CUSTOM_BG_BITMAP_PREFIX)) {
            relatedDialName = customDialName.replace(CustomDialUtil.CUSTOM_BG_BITMAP_PREFIX, CustomDialUtil.CUSTOM_BG_GIF_PREFIX);
        } else if (customDialName.startsWith(CustomDialUtil.CUSTOM_BG_GIF_PREFIX)) {
            relatedDialName = customDialName.replace(CustomDialUtil.CUSTOM_BG_GIF_PREFIX, CustomDialUtil.CUSTOM_BG_BITMAP_PREFIX);
        }
        if (null == relatedDialName) return null;
        for (WatchInfo info : mWatchManager.watchInfoList) {
            String fileName = info.getDialName();
            if (relatedDialName.equalsIgnoreCase(fileName)) {
                return info;
            }
        }
        return null;
    }

    private final CustomDialCache.OnDataChangeListener listener = (op, info) ->
            cacheDialChangeMLD.postValue(new OpResult<CustomDialInfo>()
                    .setOp(op).setCode(OpResult.ERR_NONE).setResult(info));

    public static class CustomBgStatus {
        private int status;
        private float progress;
        private boolean result;
        private int code;
        private String message;
        private String filePath;

        public final static int STATUS_END = 0;
        public final static int STATUS_START = 1;
        public final static int STATUS_PROGRESS = 2;

        public int getStatus() {
            return status;
        }

        public CustomBgStatus setStatus(int status) {
            this.status = status;
            return this;
        }

        public float getProgress() {
            return progress;
        }

        public CustomBgStatus setProgress(float progress) {
            this.progress = progress;
            return this;
        }

        public boolean isResult() {
            return result;
        }

        public CustomBgStatus setResult(boolean result) {
            this.result = result;
            return this;
        }

        public int getCode() {
            return code;
        }

        public CustomBgStatus setCode(int code) {
            this.code = code;
            return this;
        }

        public String getMessage() {
            return message;
        }

        public CustomBgStatus setMessage(String message) {
            this.message = message;
            return this;
        }

        public String getFilePath() {
            return filePath;
        }

        public CustomBgStatus setFilePath(String filePath) {
            this.filePath = filePath;
            return this;
        }

        @NonNull
        @Override
        public String toString() {
            return "CustomBgStatus{" +
                    "status=" + status +
                    ", progress=" + progress +
                    ", result=" + result +
                    ", code=" + code +
                    ", message='" + message + '\'' +
                    ", filePath='" + filePath + '\'' +
                    '}';
        }
    }
}