package com.jieli.watchtesttool.ui.function.watch;

import android.app.Application;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.jieli.jl_fatfs.model.FatFile;
import com.jieli.jl_filebrowse.FileBrowseManager;
import com.jieli.jl_filebrowse.bean.SDCardBean;
import com.jieli.jl_rcsp.constant.JLChipFlag;
import com.jieli.jl_rcsp.interfaces.watch.OnWatchOpCallback;
import com.jieli.jl_rcsp.model.base.BaseError;
import com.jieli.jl_rcsp.model.device.DeviceInfo;
import com.jieli.jl_rcsp.model.response.ExternalFlashMsgResponse;
import com.jieli.watchtesttool.R;
import com.jieli.watchtesttool.WatchApplication;
import com.jieli.watchtesttool.data.bean.device.WatchInfo;
import com.jieli.watchtesttool.tool.watch.WatchManager;
import com.jieli.watchtesttool.ui.function.watch.model.WatchBrowseData;
import com.jieli.watchtesttool.ui.function.watch.model.WatchBrowseItem;
import com.jieli.watchtesttool.util.AppUtil;
import com.jieli.watchtesttool.util.WatchTestConstant;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 表盘浏览界面
 * @since 2026/10/26
 */
public class WatchBrowseViewModel extends AndroidViewModel {
    private final WatchManager mWatchManager = WatchManager.getInstance();

    private final MutableLiveData<WatchBrowseData> mDataMLD = new MutableLiveData<>();
    private final MutableLiveData<String> mErrorMLD = new MutableLiveData<>();

    public WatchBrowseViewModel(@NonNull Application application) {
        super(application);
    }

    public LiveData<WatchBrowseData> getDataMLD() {
        return mDataMLD;
    }

    public LiveData<String> getErrorMLD() {
        return mErrorMLD;
    }

    /**
     * 加载表盘和表盘背景列表
     */
    public void loadWatchFiles() {
        mWatchManager.updateWatchFileListByDevice(new OnWatchOpCallback<ArrayList<WatchInfo>>() {
            @Override
            public void onSuccess(ArrayList<WatchInfo> result) {
                loadCurrentWatch(result);
            }

            @Override
            public void onFailed(BaseError error) {
                mErrorMLD.postValue(null == error ? null : error.getMessage());
                loadCurrentWatch(new ArrayList<>());
            }
        });
    }

    /**
     * 删除文件成功后刷新数据
     */
    public void refreshAfterDelete() {
        List<SDCardBean> list = FileBrowseManager.getInstance().getOnlineDev();
        if (null != list) {
            for (SDCardBean sdCardBean : list) {
                if (null != sdCardBean && sdCardBean.getType() == SDCardBean.FLASH) {
                    FileBrowseManager.getInstance().cleanCache(sdCardBean);
                }
            }
        }
        loadWatchFiles();
    }

    /**
     * 获取可插入的表盘文件
     *
     * @param isBackground 是否为表盘背景
     * @return 本地文件列表
     */
    public List<File> getLocalWatchFiles(boolean isBackground) {
        List<File> result = new ArrayList<>();
        DeviceInfo deviceInfo = mWatchManager.getDeviceInfo();
        if (null == deviceInfo) return result;
        String subDir;
        String versionDir = null;
        switch (deviceInfo.getSdkType()) {
            case JLChipFlag.JL_CHIP_FLAG_701X_WATCH:
                subDir = WatchTestConstant.DIR_BR28;
                if (!isBackground) {
                    versionDir = WatchTestConstant.VERSION_W001;
                    ExternalFlashMsgResponse flashMsg = mWatchManager.getExternalFlashMsg(mWatchManager.getConnectedDevice());
                    if (null != flashMsg) {
                        String[] matchVersions = flashMsg.getMatchVersions();
                        if (null != matchVersions) {
                            for (String matchVersion : matchVersions) {
                                if (WatchTestConstant.VERSION_W002.equalsIgnoreCase(matchVersion)) {
                                    versionDir = WatchTestConstant.VERSION_W002;
                                    break;
                                }
                            }
                        }
                    }
                }
                break;
            case JLChipFlag.JL_CHIP_FLAG_707N_WATCH:
                subDir = WatchTestConstant.DIR_BR35;
                break;
            case JLChipFlag.JL_CHIP_FLAG_681N_WATCH:
                subDir = WatchTestConstant.DIR_BR33;
                break;
            default:
                subDir = WatchTestConstant.DIR_BR23;
                break;
        }
        String dirPath;
        if (TextUtils.isEmpty(versionDir)) {
            dirPath = AppUtil.createFilePath(WatchApplication.getWatchApplication(),
                    isBackground ? WatchTestConstant.DIR_WATCH_BG : WatchTestConstant.DIR_WATCH, subDir);
        } else {
            dirPath = AppUtil.createFilePath(WatchApplication.getWatchApplication(),
                    WatchTestConstant.DIR_WATCH, subDir, versionDir);
        }
        File[] files = new File(dirPath).listFiles();
        if (null != files) {
            for (File file : files) {
                if (file.isFile()) {
                    result.add(file);
                }
            }
        }
        result.sort((first, second) -> first.getName().compareToIgnoreCase(second.getName()));
        return result;
    }

    private void loadCurrentWatch(List<WatchInfo> watchInfos) {
        mWatchManager.getCurrentWatchInfo(new OnWatchOpCallback<FatFile>() {
            @Override
            public void onSuccess(FatFile result) {
                postWatchData(watchInfos, result);
            }

            @Override
            public void onFailed(BaseError error) {
                postWatchData(watchInfos, null);
            }
        });
    }

    private void postWatchData(List<WatchInfo> watchInfos, FatFile currentWatch) {
        mDataMLD.postValue(buildData(watchInfos, currentWatch));
    }

    private WatchBrowseData buildData(List<WatchInfo> watchInfos, FatFile currentWatch) {
        Map<String, WatchInfo> infoMap = new HashMap<>();
        if (null != watchInfos) {
            for (WatchInfo info : watchInfos) {
                if (null == info || null == info.getFatFile() || null == info.getFatFile().getPath()) continue;
                infoMap.put(info.getFatFile().getPath().toUpperCase(Locale.ROOT), info);
            }
        }
        String currentWatchPath = null == currentWatch ? null : currentWatch.getPath();
        String currentBgPath = null;
        if (null != currentWatchPath) {
            WatchInfo currentInfo = infoMap.get(currentWatchPath.toUpperCase(Locale.ROOT));
            if (null != currentInfo && currentInfo.hasCustomBgFatPath()) {
                currentBgPath = currentInfo.getCustomBgFatPath();
            }
        }

        List<WatchBrowseItem> watchItems = new ArrayList<>();
        for (FatFile file : mWatchManager.getDeviceWatchFiles()) {
            String filePath = file.getPath();
            WatchInfo info = null == filePath ? null : infoMap.get(filePath.toUpperCase(Locale.ROOT));
            if (null == info) {
                info = new WatchInfo()
                        .setName(file.getName())
                        .setFatFile(file)
                        .setStatus(WatchInfo.WATCH_STATUS_EXIST);
            }
            watchItems.add(WatchBrowseItem.createWatch(info, pathEquals(currentWatchPath, filePath)));
        }
        watchItems.add(WatchBrowseItem.createAdd(getApplication().getString(R.string.add_watch_face)));

        List<WatchBrowseItem> backgroundItems = new ArrayList<>();
        for (FatFile file : mWatchManager.getDeviceWatchBgFiles()) {
            backgroundItems.add(WatchBrowseItem.createBackground(file, pathEquals(currentBgPath, file.getPath())));
        }
        backgroundItems.add(WatchBrowseItem.createAdd(getApplication().getString(R.string.add_watch_background)));
        return new WatchBrowseData(watchItems, backgroundItems);
    }

    private boolean pathEquals(String first, String second) {
        return null != first && null != second && first.equalsIgnoreCase(second);
    }
}
