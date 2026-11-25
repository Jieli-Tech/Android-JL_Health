package com.jieli.watchtesttool.ui.home;

import android.content.Context;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.jieli.component.utils.FileUtil;
import com.jieli.jl_rcsp.util.JL_Log;
import com.jieli.watchtesttool.tool.bluetooth.BluetoothHelper;
import com.jieli.watchtesttool.tool.config.ConfigHelper;
import com.jieli.watchtesttool.tool.watch.WatchManager;
import com.jieli.watchtesttool.ui.base.BaseViewModel;
import com.jieli.watchtesttool.ui.function.upgrade.fileobserver.OtaFileObserverHelper;
import com.jieli.watchtesttool.util.AppUtil;
import com.jieli.watchtesttool.util.WatchTestConstant;

import java.io.File;
import java.util.Locale;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 主界面会话逻辑：资源同步 + 全局蓝牙资源释放
 * @since 2021/4/23
 */
public class MainViewModel extends BaseViewModel {

    /**
     * 资源同步开始
     */
    public final static int SYNC_STATE_START = 1;
    /**
     * 资源同步结束
     */
    public final static int SYNC_STATE_FINISH = 2;

    private final WatchManager mWatchManager = WatchManager.getInstance();
    private final BluetoothHelper mBluetoothHelper = BluetoothHelper.getInstance();

    private final MutableLiveData<Integer> mResourceSyncStateMLD = new MutableLiveData<>();

    private Thread mSyncResThread;
    private boolean isReleased;

    public LiveData<Integer> getResourceSyncStateMLD() {
        return mResourceSyncStateMLD;
    }

    /**
     * 同步测试资源文件
     */
    public void syncTestResources() {
        if (mSyncResThread != null) return;
        final Context appContext = getContext();
        if (appContext == null) return;
        mSyncResThread = new Thread(() -> {
            mResourceSyncStateMLD.postValue(SYNC_STATE_START);
            try {
                String[] dirArray = new String[]{WatchTestConstant.DIR_WATCH,
                        WatchTestConstant.DIR_WATCH_BG,
                        WatchTestConstant.DIR_MUSIC,
                        WatchTestConstant.DIR_CONTACTS};
                //26版本以上，默认重新安装需要强制升级资源一次
                boolean isUpdate = ConfigHelper.getInstance().isNeedUpdateResource();
                for (String dirName : dirArray) {
                    String dirPath = AppUtil.createFilePath(appContext, dirName);
                    File dir = new File(dirPath);
                    if (isUpdate) {
                        if (dir.exists()) {
                            FileUtil.deleteFile(dir);//删除旧的资源文件
                            JL_Log.w(tag, String.format(Locale.getDefault(), "delete dir[%s]", dir.getPath()));
                        }
                        AppUtil.copyAssets(appContext, dirName, dirPath);
                    } else {
                        File[] files = dir.listFiles();
                        if (files == null || files.length == 0) {
                            AppUtil.copyAssets(appContext, dirName, dirPath);
                        }
                    }
                }
                if (isUpdate) {
                    ConfigHelper.getInstance().updateUpdateResourceVersion(appContext);
                }
            } catch (Exception e) {
                JL_Log.e(tag, "syncTestResources", "error : " + e.getMessage());
            } finally {
                mSyncResThread = null;
                mResourceSyncStateMLD.postValue(SYNC_STATE_FINISH);
            }
        });
        mSyncResThread.start();
    }

    /**
     * 释放全局蓝牙资源。只应在应用退出时调用。
     */
    public void release() {
        if (isReleased) return;
        isReleased = true;
        mWatchManager.release();
        mBluetoothHelper.destroy();
        OtaFileObserverHelper.getInstance().destroy();
    }
}
