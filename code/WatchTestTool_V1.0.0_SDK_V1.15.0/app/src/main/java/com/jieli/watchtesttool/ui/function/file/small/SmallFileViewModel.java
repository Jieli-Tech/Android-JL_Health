package com.jieli.watchtesttool.ui.function.file.small;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.jieli.jl_rcsp.task.SimpleTaskListener;
import com.jieli.jl_rcsp.task.smallfile.AddFileTask;
import com.jieli.jl_rcsp.task.smallfile.DeleteFileTask;
import com.jieli.jl_rcsp.task.smallfile.QueryFileTask;
import com.jieli.jl_rcsp.task.smallfile.ReadFileTask;
import com.jieli.jl_rcsp.task.smallfile.UpdateFileTask;
import com.jieli.watchtesttool.R;
import com.jieli.watchtesttool.tool.watch.WatchManager;
import com.jieli.watchtesttool.ui.function.file.small.cache.SmallFileCache;
import com.jieli.watchtesttool.ui.function.file.small.model.SmallFileContent;
import com.jieli.watchtesttool.ui.function.file.small.model.SmallFileField;
import com.jieli.watchtesttool.ui.function.file.small.model.SmallFileItem;
import com.jieli.watchtesttool.ui.function.file.small.model.SmallFileListData;
import com.jieli.watchtesttool.ui.function.file.small.parser.SmallFileParser;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 小文件传输界面
 * @since 2026/10/26
 */
public class SmallFileViewModel extends AndroidViewModel {
    private final WatchManager mWatchManager = WatchManager.getInstance();

    private final MutableLiveData<SmallFileListData> mFilesMLD = new MutableLiveData<>();
    private final MutableLiveData<SmallFileContent> mContentMLD = new MutableLiveData<>();
    private final MutableLiveData<Integer> mMessageMLD = new MutableLiveData<>();
    private final MutableLiveData<Boolean> mUpdateResultMLD = new MutableLiveData<>();
    private final MutableLiveData<Boolean> mLoadingMLD = new MutableLiveData<>();
    private final MutableLiveData<Boolean> mDownloadingMLD = new MutableLiveData<>();

    private final Map<Byte, List<SmallFileItem>> mFileCache = new HashMap<>();
    private final Set<Byte> mQueryingTypes = new HashSet<>();

    private int mReadToken;
    private int mDownloadCount;

    public SmallFileViewModel(@NonNull Application application) {
        super(application);
    }

    public LiveData<SmallFileListData> getFilesMLD() {
        return mFilesMLD;
    }

    public LiveData<SmallFileContent> getContentMLD() {
        return mContentMLD;
    }

    public LiveData<Integer> getMessageMLD() {
        return mMessageMLD;
    }

    public LiveData<Boolean> getUpdateResultMLD() {
        return mUpdateResultMLD;
    }

    public LiveData<Boolean> getLoadingMLD() {
        return mLoadingMLD;
    }

    public LiveData<Boolean> getDownloadingMLD() {
        return mDownloadingMLD;
    }

    /**
     * 标记修改结果已消费
     */
    public void consumeUpdateResult() {
        mUpdateResultMLD.setValue(null);
    }

    /**
     * 标记读取结果已消费，避免界面重建后重复弹窗
     */
    public void consumeContent() {
        mContentMLD.setValue(null);
    }

    /**
     * 标记提示信息已消费，避免界面重建后重复提示
     */
    public void consumeMessage() {
        mMessageMLD.setValue(null);
    }

    /**
     * 查询指定类型的小文件列表（优先使用缓存）
     *
     * @param type 文件类型
     */
    public void queryFiles(byte type) {
        queryFiles(type, false);
    }

    /**
     * 查询指定类型的小文件列表
     *
     * @param type  文件类型
     * @param force 是否强制刷新
     */
    public void queryFiles(byte type, boolean force) {
        List<SmallFileItem> cache = mFileCache.get(type);
        if (null != cache) {
            mFilesMLD.postValue(new SmallFileListData(type, new ArrayList<>(cache)));
        }
        if (!force && null != cache) return;
        if (mQueryingTypes.contains(type)) return;
        mQueryingTypes.add(type);
        mLoadingMLD.postValue(true);
        QueryFileTask task = new QueryFileTask(mWatchManager, new QueryFileTask.Param(type));
        task.setListener(new SimpleTaskListener() {
            @Override
            public void onFinish() {
                List<SmallFileItem> items = new ArrayList<>();
                List<QueryFileTask.File> files = task.getFiles();
                if (null != files) {
                    for (QueryFileTask.File file : files) {
                        boolean downloaded = SmallFileCache.isDownloaded(file.type, file.id, file.size);
                        items.add(SmallFileItem.createFile(file.type, file.id, file.size, downloaded));
                    }
                }
                items.add(SmallFileItem.createAdd(type));
                mFileCache.put(type, items);
                mFilesMLD.postValue(new SmallFileListData(type, new ArrayList<>(items)));
                finishQuery(type);
            }

            @Override
            public void onError(int code, String msg) {
                if (null == mFileCache.get(type)) {
                    List<SmallFileItem> items = new ArrayList<>();
                    items.add(SmallFileItem.createAdd(type));
                    mFilesMLD.postValue(new SmallFileListData(type, items));
                }
                mMessageMLD.postValue(R.string.small_file_query_failed);
                finishQuery(type);
            }
        });
        task.start();
    }

    private void finishQuery(byte type) {
        mQueryingTypes.remove(type);
        mLoadingMLD.postValue(!mQueryingTypes.isEmpty());
    }

    /**
     * 读取小文件内容
     *
     * @param item 文件条目
     */
    public void readFile(SmallFileItem item) {
        startReadFile(item, true);
    }

    /**
     * 下载小文件内容到本地缓存
     *
     * @param item 文件条目
     */
    public void downloadFile(SmallFileItem item) {
        startReadFile(item, false);
    }

    private void startReadFile(SmallFileItem item, boolean forEdit) {
        int failedRes = forEdit ? R.string.small_file_read_failed
                : R.string.small_file_download_failed;
        if (null == item || item.getSize() <= 0) {
            mMessageMLD.postValue(failedRes);
            return;
        }
        if (!forEdit) {
            mDownloadCount++;
            mDownloadingMLD.postValue(true);
        }
        try {
            final int readToken = ++mReadToken;
            ReadFileTask task = new ReadFileTask(mWatchManager,
                    new ReadFileTask.Param(item.getFileType(), item.getId(), item.getSize(), 0));
            task.setListener(new SimpleTaskListener() {
                @Override
                public void onFinish() {
                    if (forEdit && readToken != mReadToken) return;
                    byte[] data = task.getReadData();
                    boolean saved = SmallFileCache.write(item.getFileType(), item.getId(), data);
                    if (forEdit) {
                        List<SmallFileField> fields = SmallFileParser.parse(getApplication(),
                                item.getFileType(), data);
                        mContentMLD.postValue(new SmallFileContent(item.getFileType(), item.getId(),
                                item.getSize(), data, fields));
                        return;
                    }
                    if (saved) {
                        mMessageMLD.postValue(R.string.small_file_download_success);
                    } else {
                        mMessageMLD.postValue(R.string.small_file_download_failed);
                    }
                    finishDownload();
                    queryFiles(item.getFileType(), true);
                }

                @Override
                public void onError(int code, String msg) {
                    if (forEdit && readToken != mReadToken) return;
                    mMessageMLD.postValue(failedRes);
                    if (!forEdit) {
                        finishDownload();
                    }
                }
            });
            task.start();
        } catch (RuntimeException e) {
            mMessageMLD.postValue(failedRes);
            if (!forEdit) {
                finishDownload();
            }
        }
    }

    private void finishDownload() {
        mDownloadCount = Math.max(0, mDownloadCount - 1);
        mDownloadingMLD.postValue(mDownloadCount > 0);
    }

    /**
     * 新增小文件
     *
     * @param type 文件类型
     */
    public void addFile(byte type) {
        byte[] data = SmallFileParser.createDefaultData(type);
        try {
            AddFileTask task = new AddFileTask(mWatchManager, new AddFileTask.Param(type, data));
            task.setListener(new SimpleTaskListener() {
                @Override
                public void onFinish() {
                    QueryFileTask.File file = task.getFile();
                    if (null != file) {
                        SmallFileCache.write(file.type, file.id, data);
                    }
                    mMessageMLD.postValue(R.string.small_file_add_success);
                    queryFiles(type, true);
                }

                @Override
                public void onError(int code, String msg) {
                    mMessageMLD.postValue(R.string.small_file_add_failed);
                }
            });
            task.start();
        } catch (RuntimeException e) {
            mMessageMLD.postValue(R.string.small_file_add_failed);
        }
    }

    /**
     * 覆盖修改小文件
     *
     * @param content 小文件内容
     * @param data    修改后的数据
     */
    public void updateFile(SmallFileContent content, byte[] data) {
        if (null == content || null == data) return;
        try {
            UpdateFileTask task = new UpdateFileTask(mWatchManager,
                    new UpdateFileTask.Param(content.getType(), content.getId(), data));
            task.setListener(new SimpleTaskListener() {
                @Override
                public void onFinish() {
                    if (!SmallFileCache.write(content.getType(), content.getId(), data)) {
                        SmallFileCache.delete(content.getType(), content.getId());
                    }
                    mMessageMLD.postValue(R.string.small_file_update_success);
                    mUpdateResultMLD.postValue(true);
                }

                @Override
                public void onError(int code, String msg) {
                    mMessageMLD.postValue(R.string.small_file_update_failed);
                    mUpdateResultMLD.postValue(false);
                }
            });
            task.start();
        } catch (RuntimeException e) {
            mMessageMLD.postValue(R.string.small_file_update_failed);
            mUpdateResultMLD.postValue(false);
        }
    }

    /**
     * 删除小文件
     *
     * @param item 文件条目
     */
    public void deleteFile(SmallFileItem item) {
        if (null == item) return;
        try {
            DeleteFileTask task = new DeleteFileTask(mWatchManager,
                    new DeleteFileTask.Param(item.getFileType(), item.getId()));
            task.setListener(new SimpleTaskListener() {
                @Override
                public void onFinish() {
                    SmallFileCache.delete(item.getFileType(), item.getId());
                    mMessageMLD.postValue(R.string.delete_file_success);
                    queryFiles(item.getFileType(), true);
                }

                @Override
                public void onError(int code, String msg) {
                    mMessageMLD.postValue(R.string.delete_file_failure);
                }
            });
            task.start();
        } catch (RuntimeException e) {
            mMessageMLD.postValue(R.string.delete_file_failure);
        }
    }
}
