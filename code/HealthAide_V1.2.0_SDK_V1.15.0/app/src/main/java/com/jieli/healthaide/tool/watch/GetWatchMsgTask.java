package com.jieli.healthaide.tool.watch;

import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;

import com.jieli.component.thread.ThreadManager;
import com.jieli.healthaide.ui.device.bean.WatchInfo;
import com.jieli.healthaide.util.HealthUtil;
import com.jieli.jl_fatfs.FatFsErrCode;
import com.jieli.jl_fatfs.model.FatFile;
import com.jieli.jl_rcsp.constant.WatchError;
import com.jieli.jl_rcsp.impl.WatchOpImpl;
import com.jieli.jl_rcsp.interfaces.listener.ThreadStateListener;
import com.jieli.jl_rcsp.interfaces.watch.OnWatchOpCallback;
import com.jieli.jl_rcsp.model.WatchConfigure;
import com.jieli.jl_rcsp.model.WatchFileContent;
import com.jieli.jl_rcsp.model.base.BaseError;
import com.jieli.jl_rcsp.model.device.settings.v0.DialExpandInfo;
import com.jieli.jl_rcsp.util.JL_Log;

import java.util.ArrayList;
import java.util.List;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 获取表盘额外信息任务
 * @since 2021/3/31
 */
public class GetWatchMsgTask extends Thread {
    private final static String TAG = GetWatchMsgTask.class.getSimpleName();
    private final WatchOpImpl mWatchOp;
    private final List<FatFile> taskList;
    private final OnWatchOpCallback<ArrayList<WatchInfo>> mCallback;
    private final ThreadStateListener mStateListener;
    private final ArrayList<WatchInfo> watchList = new ArrayList<>();

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final Object mLock = new Object();
    private volatile boolean isLock;

    public GetWatchMsgTask(WatchOpImpl impl, List<FatFile> list, OnWatchOpCallback<ArrayList<WatchInfo>> callback, ThreadStateListener listener) {
        mWatchOp = impl;
        taskList = list;
        mCallback = callback;
        mStateListener = listener;
    }

    @Override
    public synchronized void start() {
//        super.start();
        ThreadManager.getInstance().postRunnable(this);
    }

    @Override
    public void run() {
        if (null != mStateListener) mStateListener.onStart(getId());
        if (taskList == null || taskList.isEmpty()) {
            if (null != mStateListener) mStateListener.onFinish(getId());
            return;
        }
        synchronized (mLock) {
            for (final FatFile watchFile : taskList) {
                final String filePath = watchFile.getPath();
                JL_Log.d(TAG, "getWatchMessage", "filePath : " + filePath);
                final WatchInfo watchInfo = new WatchInfo()
                        .setWatchFile(watchFile)
                        .setStatus(WatchInfo.WATCH_STATUS_EXIST);
                mWatchOp.getWatchMessage(filePath, new OnWatchOpCallback<>() {
                    @Override
                    public void onSuccess(String result) {
                        JL_Log.d(TAG, "getWatchMessage", "(onSuccess) ---> " + result);
                        String version = result;
                        String uuid = "";
                        if (version != null && version.contains(",")) {
                            String[] array = version.split(",");
                            if (array.length > 0) {
                                version = array[0];
                                if (array.length > 1) {
                                    uuid = array[1];
                                }
                            }
                        }
                        watchInfo.setVersion(version)
                                .setUuid(uuid);
                        JL_Log.d(TAG, "getCustomWatchBgInfo", "filePath ---> " + filePath);
                        mWatchOp.getCustomWatchBgInfo(filePath, new OnWatchOpCallback<>() {
                            @Override
                            public void onSuccess(String result) {
                                JL_Log.d(TAG, "getCustomWatchBgInfo", "(onSuccess) ---> " + result);
                                String customBgPath = result;
                                if (!"null".equalsIgnoreCase(customBgPath) && !"/null".equalsIgnoreCase(customBgPath)) {
                                    customBgPath = "/" + HealthUtil.getFileNameByPath(result).toUpperCase();
                                } else {
                                    customBgPath = "";
                                }
                                final DialExpandInfo dialExpandInfo = getDialExpandInfo();
                                watchInfo.setCustomBgFatPath(customBgPath)
                                        .setCircleDial(null == dialExpandInfo || dialExpandInfo.isCircular());
                                if (!TextUtils.isEmpty(customBgPath)) {
                                    JL_Log.d(TAG, "getWatchFileSize", "customBgPath ---> " + customBgPath);
                                    mWatchOp.getWatchFileSize(customBgPath, new OnWatchOpCallback<>() {
                                        @Override
                                        public void onSuccess(WatchFileContent result) {
                                            JL_Log.d(TAG, "getWatchFileSize", "(onSuccess) ---> " + result);
                                            if (null != result) {
                                                watchInfo.setCustomDialBgCrc(result.getCrc());
                                            }

                                            watchList.add(watchInfo);
                                            unlock();
                                        }

                                        @Override
                                        public void onFailed(BaseError error) {
                                            JL_Log.e(TAG, "getWatchFileSize", "(onFailed) ---> " + error);
                                            watchList.add(watchInfo);
                                            unlock();
                                        }
                                    });
                                    return;
                                }
                                watchList.add(watchInfo);
                                unlock();
                            }

                            @Override
                            public void onFailed(BaseError error) {
                                JL_Log.e(TAG, "getCustomWatchBgInfo", "(onFailed) ---> " + error);
                                watchList.add(watchInfo);
                                unlock();
                            }
                        });
                    }

                    @Override
                    public void onFailed(BaseError error) {
                        JL_Log.e(TAG, "getWatchMessage", "(onFailed) ---> " + error);
                        watchList.add(watchInfo);
                        unlock();
                    }
                });
                lock();
            }
            mWatchOp.getCurrentWatchInfo(new OnWatchOpCallback<>() {
                @Override
                public void onSuccess(FatFile result) {
                    JL_Log.d(TAG, "getCurrentWatchInfo", "(onSuccess) ---> " + result);
                    if (null == result) {
                        onFailed(new BaseError(WatchError.ERR_FAT_NO_PATH));
                        return;
                    }
                    for (WatchInfo info : watchList) {
                        if (result.equals(info.getWatchFile())) {
                            info.setStatus(WatchInfo.WATCH_STATUS_USING);
                            break;
                        }
                    }
                    onFailed(new BaseError(WatchError.ERR_NONE));
                }

                @Override
                public void onFailed(BaseError error) {
                    if (null != error && error.getSubCode() != WatchError.ERR_NONE) {
                        JL_Log.e(TAG, "getCurrentWatchInfo", "(onFailed) ---> " + error);
                    }
                    unlock();
                }
            });
            lock();
            if (mCallback != null) {
                mHandler.post(() -> {
                    if (watchList.isEmpty()) {
                        mCallback.onFailed(new BaseError(FatFsErrCode.RES_RCSP_SEND, "request watch message failed."));
                    } else {
                        mCallback.onSuccess(watchList);
                    }
                });
            }
        }
        JL_Log.e(TAG, "onFinish", "(id) ---> " + getId());
        if (null != mStateListener) mStateListener.onFinish(getId());
    }

    private void lock() {
        synchronized (mLock) {
            if (isLock) return;
            try {
                isLock = true;
                mLock.wait();
            } catch (InterruptedException e) {
                e.printStackTrace();
            }
            isLock = false;
        }
    }

    private void unlock() {
        synchronized (mLock) {
            if (!isLock) return;
            mLock.notify();
        }
    }

    private DialExpandInfo getDialExpandInfo() {
        WatchConfigure configure = mWatchOp.getWatchConfigure(mWatchOp.getConnectedDevice());
        if (null == configure) return null;
        return configure.getDialExpandInfo();
    }
}
