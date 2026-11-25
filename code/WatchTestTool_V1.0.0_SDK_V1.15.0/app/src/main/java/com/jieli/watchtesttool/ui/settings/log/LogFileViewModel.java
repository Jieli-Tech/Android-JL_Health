package com.jieli.watchtesttool.ui.settings.log;

import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.jieli.jl_rcsp.util.JL_Log;
import com.jieli.watchtesttool.WatchApplication;
import com.jieli.watchtesttool.data.bean.result.OpResult;
import com.jieli.watchtesttool.util.FileUtil;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 日志文件管理逻辑
 * @since 2026/10/20
 */
public class LogFileViewModel extends ViewModel {

    public final static int OP_DELETE_FILE = 1;
    public final static int OP_DELETE_FOLDER = 2;

    /**
     * 只展示大于1KB的txt日志
     */
    private final static long MIN_FILE_SIZE = 1024;

    private final String tag = getClass().getSimpleName();

    public final MutableLiveData<List<File>> mLogFilesMLD = new MutableLiveData<>();
    public final MutableLiveData<OpResult<Boolean>> mOpResMLD = new MutableLiveData<>();

    public String getLogFileDirPath() {
        String path = WatchApplication.getWatchApplication().getLogFileDir();
        return null == path ? "" : path;
    }

    public void readLogFiles() {
        List<File> files = new ArrayList<>();
        String dirPath = getLogFileDirPath();
        if (!dirPath.isEmpty()) {
            File folder = new File(dirPath);
            File[] array = folder.listFiles();
            if (null != array) {
                for (File file : array) {
                    if (null == file || !file.isFile() || file.length() < MIN_FILE_SIZE) continue;
                    if (file.getName().toLowerCase(Locale.ROOT).endsWith(".txt")) {
                        files.add(file);
                    }
                }
            }
        }
        Collections.sort(files, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        JL_Log.d(tag, "readLogFiles", "size : " + files.size());
        mLogFilesMLD.postValue(files);
    }

    public void deleteFile(String filePath) {
        if (FileUtil.deleteFile(filePath)) {
            readLogFiles();
            return;
        }
        OpResult<Boolean> result = new OpResult<>(OP_DELETE_FILE, OpResult.ERR_FAIL,
                "Failed to delete file.\nfilePath : " + filePath);
        result.setResult(false);
        mOpResMLD.postValue(result);
    }

    public void clearLog() {
        String dirPath = getLogFileDirPath();
        if (!dirPath.isEmpty() && FileUtil.deleteFile(new File(dirPath))) {
            mLogFilesMLD.postValue(new ArrayList<>());
            return;
        }
        OpResult<Boolean> result = new OpResult<>(OP_DELETE_FOLDER, OpResult.ERR_FAIL,
                "Failed to delete folder.\nfilePath : " + dirPath);
        result.setResult(false);
        mOpResMLD.postValue(result);
    }
}
