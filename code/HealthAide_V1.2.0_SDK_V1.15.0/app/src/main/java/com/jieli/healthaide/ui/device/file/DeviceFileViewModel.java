package com.jieli.healthaide.ui.device.file;

import android.bluetooth.BluetoothDevice;
import android.os.Handler;
import android.os.Looper;

import androidx.lifecycle.MutableLiveData;

import com.jieli.component.utils.ToastUtil;
import com.jieli.healthaide.HealthApplication;
import com.jieli.healthaide.R;
import com.jieli.healthaide.ui.device.file.model.MusicPlayInfo;
import com.jieli.healthaide.ui.device.watch.WatchViewModel;
import com.jieli.healthaide.util.CalendarUtil;
import com.jieli.jl_filebrowse.FileBrowseConstant;
import com.jieli.jl_filebrowse.FileBrowseManager;
import com.jieli.jl_filebrowse.bean.FileStruct;
import com.jieli.jl_filebrowse.bean.Folder;
import com.jieli.jl_filebrowse.bean.SDCardBean;
import com.jieli.jl_filebrowse.interfaces.DeleteCallback;
import com.jieli.jl_filebrowse.interfaces.FileObserver;
import com.jieli.jl_filebrowse.interfaces.SimpleFileObserver;
import com.jieli.jl_filebrowse.util.DeviceChoseUtil;
import com.jieli.jl_rcsp.constant.AttrAndFunCode;
import com.jieli.jl_rcsp.interfaces.OnOperationCallback;
import com.jieli.jl_rcsp.interfaces.rcsp.OnRcspEventListener;
import com.jieli.jl_rcsp.model.base.BaseError;
import com.jieli.jl_rcsp.model.device.DeviceInfo;
import com.jieli.jl_rcsp.model.device.MusicNameInfo;
import com.jieli.jl_rcsp.model.device.MusicStatusInfo;
import com.jieli.jl_rcsp.model.device.PlayModeInfo;
import com.jieli.jl_rcsp.tool.BooleanRcspActionCallback;
import com.jieli.jl_rcsp.util.CommandBuilder;
import com.jieli.jl_rcsp.util.JL_Log;

import java.util.ArrayList;
import java.util.List;

/**
 * @author : chensenhua
 * @e-mail : chensenhua@zh-jieli.com
 * @date : 3/15/21 5:42 PM
 * @desc :
 */
public class DeviceFileViewModel extends WatchViewModel implements FileObserver {
    public static final String DOWNLOAD_DIR = "download";
    static final int STATE_START = 0;
    static final int STATE_END = 1;//单次读取完成
    static final int STATE_FAILED = 2;
    static final int STATE_FINISH = 3;//改目录读取完成

    private static final long MUSIC_INFO_RETRY_INTERVAL = 400L;
    private static final int MUSIC_INFO_MAX_RETRY_COUNT = 6;
    private static final long MUSIC_CONTROL_TIMEOUT = 1500L;

    private final FileBrowseManager mFileBrowseManager = FileBrowseManager.getInstance();

    MutableLiveData<List<SDCardBean>> SDCardsMutableLiveData = new MutableLiveData<>();
    MutableLiveData<Folder> currentFolderMutableLiveData = new MutableLiveData<>();
    MutableLiveData<List<FileStruct>> filesMutableLiveData = new MutableLiveData<>(new ArrayList<>());
    MutableLiveData<Integer> readStateMutableLiveData = new MutableLiveData<>();
    MutableLiveData<MusicPlayInfo> musicPlayInfoLiveData = new MutableLiveData<>();
    /**
     * 当前浏览的存储器下线事件
     */
    MutableLiveData<Boolean> sdCardOfflineMutableLiveData = new MutableLiveData<>();

    private final Handler mHandler = new Handler(Looper.getMainLooper());

    private SDCardBean mTargetSdCard;
    private boolean isPageVisible;
    private boolean isSdCardOffline;
    private int mMusicInfoRetryCount;
    private boolean isRequestingMusicInfo;
    private boolean isControllingMusic;
    //收到过设备音乐模式的信息（即设备确实进入了音乐模式），用于退出页面时兜底切回蓝牙模式
    private boolean mPlayedDeviceMusic;
    private final Runnable mRetryMusicInfoTask = new Runnable() {
        @Override
        public void run() {
            if (mMusicInfoRetryCount >= MUSIC_INFO_MAX_RETRY_COUNT) return;
            mMusicInfoRetryCount++;
            requestMusicInfo(false);
            if (mMusicInfoRetryCount < MUSIC_INFO_MAX_RETRY_COUNT) {
                mHandler.postDelayed(this, MUSIC_INFO_RETRY_INTERVAL);
            }
        }
    };
    private final Runnable mMusicControlTimeoutTask = new Runnable() {
        @Override
        public void run() {
            isControllingMusic = false;
        }
    };


    public DeviceFileViewModel() {
        super();
        mTargetSdCard = DeviceChoseUtil.getTargetDev();
        mFileBrowseManager.addFileObserver(this);
        SDCardsMutableLiveData.postValue(mFileBrowseManager.getOnlineDev());
        mWatchManager.registerOnRcspEventListener(onRcspEventListener);
        DeviceInfo deviceInfo = mWatchManager.getDeviceInfo(mWatchManager.getConnectedDevice());
        MusicPlayInfo musicPlayInfo = new MusicPlayInfo();
        if (deviceInfo != null) {
            musicPlayInfo.setDeviceMode(deviceInfo.getCurFunction());
            musicPlayInfo.setMusicNameInfo(deviceInfo.getMusicNameInfo());
            musicPlayInfo.setMusicStatusInfo(deviceInfo.getMusicStatusInfo());
            musicPlayInfo.setPlayModeInfo(deviceInfo.getPlayModeInfo());
            //没有缓存信息则读取
            if (deviceInfo.getCurFunction() == AttrAndFunCode.SYS_INFO_FUNCTION_MUSIC && musicPlayInfo.getMusicNameInfo() == null) {
                getMusicInfo();
            }
        }
        //跳转到
        musicPlayInfoLiveData.postValue(musicPlayInfo);
        //以设备当前模式为准，避免使用缓存的旧模式
        requestDeviceMode();
    }


    //自动跳转到下载目录
    private void browToDownLoadDir(SDCardBean sdCardBean) {

        Folder current = mFileBrowseManager.getCurrentReadFile(sdCardBean);
        if (current == null) {
            return;
        }

        // 返回根目录
        //遍历父文件夹，直到父文件夹是选中文件夹。
        while (current.getParent() != null) {
            mFileBrowseManager.backBrowse(sdCardBean, false);
            current = mFileBrowseManager.getCurrentReadFile(sdCardBean);
        }

        List<FileStruct> childs = current.getChildFileStructs();
        FileStruct downloadDir = Util.getDownloadDir(childs);
        if (downloadDir != null) {
            append(sdCardBean, downloadDir);
        } else if (!current.isLoadFinished(false)) {
            SimpleFileObserver simpleFileObserver = new SimpleFileObserver() {
                @Override
                public void onSdCardStatusChange(List<SDCardBean> onLineCards) {
                    super.onSdCardStatusChange(onLineCards);
                    mFileBrowseManager.removeFileObserver(this);
                }

                @Override
                public void onFileReadStop(boolean isEnd) {
                    super.onFileReadStop(isEnd);
                    mFileBrowseManager.addFileObserver(DeviceFileViewModel.this);
                    mFileBrowseManager.removeFileObserver(this);
                    browToDownLoadDir(sdCardBean);
                }

                @Override
                public void onFileReadFailed(int reason) {
                    super.onFileReadFailed(reason);
                    mFileBrowseManager.addFileObserver(DeviceFileViewModel.this);
                    mFileBrowseManager.removeFileObserver(this);
                }
            };
            mFileBrowseManager.addFileObserver(simpleFileObserver);
            int ret = mFileBrowseManager.loadMore(sdCardBean);
            if (ret == FileBrowseConstant.SUCCESS) {
                mFileBrowseManager.removeFileObserver(this);
            } else {
                mFileBrowseManager.removeFileObserver(simpleFileObserver);
            }
        } else {
            readStateMutableLiveData.postValue(STATE_FINISH);
        }

    }


    /**
     * 设置页面是否可见。
     * 只有页面在前台时才上报存储器下线事件，避免后台页面恢复后又收到旧事件重复提示、退出。
     *
     * @param visible 页面是否可见
     */
    public void setPageVisible(boolean visible) {
        isPageVisible = visible;
    }

    public void getCurrentInfo(SDCardBean sdCardBean) {
        Folder folder = mFileBrowseManager.getCurrentReadFile(sdCardBean);
        if (folder == null) return;
        if (folder.getName().equalsIgnoreCase(DOWNLOAD_DIR) && folder.getLevel() == 1) {
            currentFolderMutableLiveData.postValue(folder);
            onFileReceiver(folder.getChildFileStructs());
            if (!folder.isLoadFinished(false) && folder.getChildFileStructs().size() < 1) {
                loadMore(sdCardBean);
            } else if (folder.isLoadFinished(false)) {
                readStateMutableLiveData.postValue(STATE_FINISH);
            }
            return;
        }
        loadMore(sdCardBean);
    }


    public void append(SDCardBean sdCardBean, FileStruct fileStruct) {
        //清除download目录
        int ret = mFileBrowseManager.appenBrowse(fileStruct, sdCardBean);
        if (ret == FileBrowseConstant.ERR_READING) {
            ToastUtil.showToastShort(R.string.msg_read_file_err_reading);
        } else if (ret == FileBrowseConstant.ERR_OFFLINE) {
            ToastUtil.showToastShort(R.string.msg_read_file_err_offline);
        } else if (ret == FileBrowseConstant.ERR_BEYOND_MAX_DEPTH) {
            ToastUtil.showToastShort(R.string.msg_read_file_err_beyond_max_depth);
        } else if (ret == FileBrowseConstant.SUCCESS) {
            filesMutableLiveData.setValue(new ArrayList<>());
            currentFolderMutableLiveData.setValue(mFileBrowseManager.getCurrentReadFile(sdCardBean));
        }
    }


    public void back(SDCardBean sdCardBean, FileStruct fileStruct) {
        Folder current = mFileBrowseManager.getCurrentReadFile(sdCardBean);
        if (current == null) {
            return;
        }
        //当前文件返回
        if (current.getFileStruct().getCluster() == fileStruct.getCluster()) {
            return;
        }
        //遍历父文件夹，直到父文件夹是选中文件夹。
        while (current.getParent() != null && current.getParent().getFileStruct().getCluster() != fileStruct.getCluster()) {
            mFileBrowseManager.backBrowse(sdCardBean, false);
            current = mFileBrowseManager.getCurrentReadFile(sdCardBean);
        }
        //清空文件列表
        filesMutableLiveData.setValue(new ArrayList<>());
        mFileBrowseManager.backBrowse(sdCardBean, true);
        currentFolderMutableLiveData.postValue(mFileBrowseManager.getCurrentReadFile(sdCardBean));
    }

    public void play(SDCardBean sdCardBean, FileStruct fileStruct) {
        if (mFileBrowseManager.isReading()) {
            ToastUtil.showToastShort(R.string.msg_read_file_err_reading);
            return;
        }
        //点击当前播放的文件时，作为暂停/继续播放处理
        if (isDeviceInMusicMode() && isCurrentMusicFile(fileStruct)) {
            playOrPauseMusic();
            return;
        }
        //播放命令本身会让设备切到音乐模式并播放，无需先下发切模式命令
        mFileBrowseManager.playFile(fileStruct, sdCardBean);
    }

    /**
     * 退出音乐管理界面时，把设备切回蓝牙模式
     */
    public void exitMusicMode() {
        if (!isDeviceInMusicMode()) return;
        mPlayedDeviceMusic = false;
        mWatchManager.sendRcspCommand(CommandBuilder.buildSwitchBtModeCmd(),
                new BooleanRcspActionCallback(tag, "switchBtMode", new OnOperationCallback<Boolean>() {
                    @Override
                    public void onSuccess(Boolean result) {
                    }

                    @Override
                    public void onFailed(BaseError error) {
                    }
                }));
    }

    private boolean isMusicMode() {
        DeviceInfo deviceInfo = mWatchManager.getDeviceInfo(mWatchManager.getConnectedDevice());
        return null != deviceInfo && deviceInfo.getCurFunction() == AttrAndFunCode.SYS_INFO_FUNCTION_MUSIC;
    }

    /**
     * 设备是否处于音乐模式。
     * mPlayedDeviceMusic 只由设备上报的音乐信息置位，不根据下发命令的结果推定，
     * 用于兼容不上报模式变化、无法通过 curFunction 判断的固件。
     */
    private boolean isDeviceInMusicMode() {
        return mPlayedDeviceMusic || isMusicMode();
    }

    /**
     * 读取设备当前工作模式。
     * 模式只能以设备返回的值为准，不能由App本地推定。
     */
    private void requestDeviceMode() {
        mWatchManager.sendRcspCommand(CommandBuilder.buildGetPublicSysInfoCmd(0x01 << AttrAndFunCode.SYS_INFO_ATTR_CUR_MODE_TYPE),
                new BooleanRcspActionCallback(tag, "getDeviceMode", new OnOperationCallback<Boolean>() {
                    @Override
                    public void onSuccess(Boolean result) {
                    }

                    @Override
                    public void onFailed(BaseError error) {
                    }
                }));
    }

    /**
     * 判断点击的文件是否为设备当前的音乐文件（播放中或暂停中）
     */
    private boolean isCurrentMusicFile(FileStruct fileStruct) {
        if (null == fileStruct) return false;
        MusicPlayInfo info = getMusicPlayInfo();
        MusicNameInfo nameInfo = info.getMusicNameInfo();
        MusicStatusInfo statusInfo = info.getMusicStatusInfo();
        return null != nameInfo && null != statusInfo
                && nameInfo.getCluster() == fileStruct.getCluster()
                && statusInfo.getCurrentDev() == fileStruct.getDevIndex();
    }

    /**
     * 暂停/继续播放设备音乐
     */
    private void playOrPauseMusic() {
        if (isControllingMusic) return;
        isControllingMusic = true;
        mHandler.postDelayed(mMusicControlTimeoutTask, MUSIC_CONTROL_TIMEOUT);
        mWatchManager.sendRcspCommand(CommandBuilder.buildPlayOrPauseCmd(),
                new BooleanRcspActionCallback(tag, "playOrPauseMusic", new OnOperationCallback<Boolean>() {
                    @Override
                    public void onSuccess(Boolean result) {
                        requestMusicInfo(false);
                    }

                    @Override
                    public void onFailed(BaseError error) {
                        resetMusicControlState();
                        ToastUtil.showToastShort(R.string.play_or_pause_music_failed);
                    }
                }));
    }

    private void resetMusicControlState() {
        mHandler.removeCallbacks(mMusicControlTimeoutTask);
        isControllingMusic = false;
    }

    public void delete(SDCardBean sdCardBean, FileStruct fileStruct) {
        if (mFileBrowseManager.isReading()) {
            ToastUtil.showToastShort(R.string.msg_read_file_err_reading);
            return;
        }
        List<FileStruct> list = new ArrayList<>();
        list.add(fileStruct);
        mFileBrowseManager.deleteFile(sdCardBean, list, false, new DeleteCallback() {
            @Override
            public void onSuccess(FileStruct fileStruct) {
                ToastUtil.showToastShort(HealthApplication.getAppViewModel().getApplication().getString(R.string.execution_succeeded));
                cleanDownloadCache(sdCardBean); //更新下载音乐缓存
            }

            @Override
            public void onError(int code, FileStruct fileStruct) {
                //ToastUtil.showToastShort("删除失败");
                ToastUtil.showToastShort(CalendarUtil.formatString("%s: %d", HealthApplication.getAppViewModel().getApplication().getString(R.string.failed_reason), code));
            }

            @Override
            public void onFinish() {

            }
        });

    }


    public void loadMore(SDCardBean sdCardBean) {
        Folder folder = mFileBrowseManager.getCurrentReadFile(sdCardBean);
        if (folder == null || !folder.getName().equalsIgnoreCase(DOWNLOAD_DIR) || folder.getLevel() != 1) {
            browToDownLoadDir(sdCardBean);
            return;
        }
        int ret = mFileBrowseManager.loadMore(sdCardBean);
        if (ret == FileBrowseConstant.ERR_LOAD_FINISHED) {
            if (filesMutableLiveData.getValue() != null && filesMutableLiveData.getValue().isEmpty()) {
                filesMutableLiveData.setValue(Util.filter(folder.getChildFileStructs()));
            }
            readStateMutableLiveData.postValue(STATE_FINISH);
        } else if (ret == FileBrowseConstant.ERR_READING) {
            readStateMutableLiveData.postValue(STATE_END);
        } else if (ret != FileBrowseConstant.SUCCESS) {
            readStateMutableLiveData.postValue(STATE_FAILED);
        }
    }


    public void cleanDownloadCache(SDCardBean sdCardBean) {
        filesMutableLiveData.setValue(new ArrayList<>());
        loadMore(sdCardBean);
    }

    public void getMusicInfo() {
        requestMusicInfo(true);
    }

    /**
     * 播放成功后，设备需要一点时间才会准备好音乐状态信息。
     * 这里轮询获取，直到拿到播放状态或达到重试上限，避免用户点击两次才同步播放状态。
     */
    private void startMusicInfoRetry() {
        stopMusicInfoRetry();
        getMusicInfo();
        mHandler.postDelayed(mRetryMusicInfoTask, MUSIC_INFO_RETRY_INTERVAL);
    }

    private void stopMusicInfoRetry() {
        mHandler.removeCallbacks(mRetryMusicInfoTask);
        mMusicInfoRetryCount = 0;
    }

    private void requestMusicInfo(boolean showFailedTips) {
        if (isRequestingMusicInfo) return;
        isRequestingMusicInfo = true;
        mWatchManager.sendRcspCommand(CommandBuilder.buildGetMusicSysInfoCmd(),
                new BooleanRcspActionCallback(tag, "getMusicInfo", new OnOperationCallback<Boolean>() {
                    @Override
                    public void onSuccess(Boolean result) {
                        isRequestingMusicInfo = false;
                    }

                    @Override
                    public void onFailed(BaseError error) {
                        isRequestingMusicInfo = false;
                        if (showFailedTips) {
                            ToastUtil.showToastShort(R.string.get_music_info_failed);
                        }
                    }
                }));
    }

    @Override
    protected void onCleared() {
        stopMusicInfoRetry();
        resetMusicControlState();
        mFileBrowseManager.removeFileObserver(this);
        mWatchManager.unregisterOnRcspEventListener(onRcspEventListener);
        super.onCleared();
    }

    @Override
    public void onFileReceiver(List<FileStruct> fileStructs) {
        JL_Log.d(tag, "onFileReceiver", "");
        List<FileStruct> list = filesMutableLiveData.getValue() == null ? new ArrayList<>() : filesMutableLiveData.getValue();
        list.addAll(Util.filter(fileStructs));
        filesMutableLiveData.postValue(list);
    }

    @Override
    public void onFileReadStop(boolean isEnd) {
        if (isEnd) {
            readStateMutableLiveData.postValue(STATE_FINISH);
        } else {
            readStateMutableLiveData.postValue(STATE_END);
        }
    }

    @Override
    public void onFileReadStart() {
        readStateMutableLiveData.postValue(STATE_START);
    }

    @Override
    public void onFileReadFailed(int reason) {
        readStateMutableLiveData.postValue(STATE_FAILED);

    }

    @Override
    public void onSdCardStatusChange(List<SDCardBean> onLineCards) {
        //存储器热插拔时同步列表，文件容器页据此刷新页签
        SDCardsMutableLiveData.postValue(onLineCards);
        handleSdCardStatusChange(onLineCards);
    }


    @Override
    public void OnFlayCallback(boolean success) {
        if (!success) return;
        startMusicInfoRetry();
    }

    /**
     * 处理存储器状态变化。
     * 当前浏览的存储器被拔出后页面已经没有内容，需要提示并退出。
     *
     * @param onLineCards 在线存储器列表
     */
    private void handleSdCardStatusChange(List<SDCardBean> onLineCards) {
        SDCardBean target = DeviceChoseUtil.getTargetDev();
        if (null != target) {
            if (null != mTargetSdCard && !onLineCards.contains(mTargetSdCard)) {
                //当前浏览的存储器已经下线，即使还有其他存储器在线也要提示
                notifySdCardOffline();
                return;
            }
            //存储器在线，更新记录，兼容页面打开后才插入存储器的场景
            mTargetSdCard = target;
            isSdCardOffline = false;
            return;
        }
        //设备上没有可用的SD卡/U盘
        notifySdCardOffline();
    }

    private void notifySdCardOffline() {
        if (isSdCardOffline) return;
        //页面打开时就没有可用存储器，不需要提示退出
        if (null == mTargetSdCard) return;
        isSdCardOffline = true;
        if (isPageVisible) {
            sdCardOfflineMutableLiveData.postValue(true);
        }
    }

    private MusicPlayInfo getMusicPlayInfo() {
        MusicPlayInfo info = musicPlayInfoLiveData.getValue();
        if (info == null) {
            info = new MusicPlayInfo();
        }
        return info;
    }

    private final OnRcspEventListener onRcspEventListener = new OnRcspEventListener() {
        @Override
        public void onMusicNameChange(BluetoothDevice device, MusicNameInfo nameInfo) {
            //设备能上报音乐信息，说明当前处于音乐模式
            mPlayedDeviceMusic = true;
            MusicPlayInfo info = getMusicPlayInfo();
            info.setMusicNameInfo(nameInfo);
            info.setDeviceMode(AttrAndFunCode.SYS_INFO_FUNCTION_MUSIC);
            musicPlayInfoLiveData.postValue(info);
        }

        @Override
        public void onPlayModeChange(BluetoothDevice device, PlayModeInfo playModeInfo) {
            MusicPlayInfo info = getMusicPlayInfo();
            info.setPlayModeInfo(playModeInfo);
            musicPlayInfoLiveData.postValue(info);
        }

        @Override
        public void onMusicStatusChange(BluetoothDevice device, MusicStatusInfo statusInfo) {
            //设备能上报音乐信息，说明当前处于音乐模式
            mPlayedDeviceMusic = true;
            MusicPlayInfo info = getMusicPlayInfo();
            info.setMusicStatusInfo(statusInfo);
            info.setDeviceMode(AttrAndFunCode.SYS_INFO_FUNCTION_MUSIC);
            musicPlayInfoLiveData.postValue(info);
            if (statusInfo.isPlay()) {
                stopMusicInfoRetry();
            }
        }

        @Override
        public void onDeviceModeChange(BluetoothDevice device, int mode) {
            JL_Log.d(tag, "onDeviceModeChange", "mode : " + mode);
            if (mode != AttrAndFunCode.SYS_INFO_FUNCTION_MUSIC) {
                mPlayedDeviceMusic = false;
            }
            MusicPlayInfo info = getMusicPlayInfo();
            info.setDeviceMode(mode);
            musicPlayInfoLiveData.postValue(info);
            //设备处于音乐模式时，补充读取一次音乐信息
            if (mode == AttrAndFunCode.SYS_INFO_FUNCTION_MUSIC && info.getMusicNameInfo() == null) {
                getMusicInfo();
            }
        }
    };

}
