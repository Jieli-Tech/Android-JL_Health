package com.jieli.watchtesttool.tool.test.filetask;

import androidx.annotation.NonNull;

import com.jieli.jl_fatfs.FatFsErrCode;
import com.jieli.jl_filebrowse.FileBrowseConstant;
import com.jieli.jl_filebrowse.FileBrowseManager;
import com.jieli.jl_filebrowse.bean.FileStruct;
import com.jieli.jl_filebrowse.bean.Folder;
import com.jieli.jl_filebrowse.bean.SDCardBean;
import com.jieli.jl_filebrowse.interfaces.DeleteCallback;
import com.jieli.jl_filebrowse.interfaces.FileObserver;
import com.jieli.jl_rcsp.constant.WatchError;
import com.jieli.jl_rcsp.impl.RcspOpImpl;
import com.jieli.jl_rcsp.interfaces.OnOperationCallback;
import com.jieli.jl_rcsp.model.base.BaseError;
import com.jieli.jl_rcsp.task.TaskListener;
import com.jieli.jl_rcsp.task.TransferTask;
import com.jieli.jl_rcsp.util.JL_Log;
import com.jieli.jl_rcsp.util.RcspUtil;
import com.jieli.jl_rcsp.util.WatchUtil;
import com.jieli.watchtesttool.R;
import com.jieli.watchtesttool.WatchApplication;
import com.jieli.watchtesttool.tool.config.ConfigHelper;
import com.jieli.watchtesttool.tool.test.AbstractTestTask;
import com.jieli.watchtesttool.tool.test.ITaskFactory;
import com.jieli.watchtesttool.tool.test.ITestTask;
import com.jieli.watchtesttool.tool.test.TestError;
import com.jieli.watchtesttool.tool.watch.WatchManager;
import com.jieli.watchtesttool.util.AppUtil;
import com.jieli.watchtesttool.util.WatchTestConstant;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * @author : chensenhua
 * @e-mail : chensenhua@zh-jieli.com
 * @date : 4/23/21
 * @desc : 文件传输
 */
public class FileTransferTask extends AbstractTestTask implements TaskListener {

    public static final String DIR_DOWNLOAD = "download";

    public static boolean isTargetFolder(Folder folder) {
        if (null == folder) return false;
        return DIR_DOWNLOAD.equalsIgnoreCase(folder.getName());
    }

    @NonNull
    public static String getFileSuffix(String fileName) {
        if (null == fileName) return "";
        int index = fileName.lastIndexOf(".");
        if (index != -1) {
            return fileName.substring(index);
        }
        return "";
    }

    @NonNull
    private final RcspOpImpl rcspOp;
    @NonNull
    private final TransferTask transferTask;
    private String sizeString;
    private long currentTime = 0;
    private final SDCardBean sdCardBean;

    public FileTransferTask(@NonNull RcspOpImpl rcspOp, SDCardBean sdCardBean, String path) {
        this.rcspOp = rcspOp;
        transferTask = createTask(rcspOp, sdCardBean);
        transferTask.setListener(this);
        transferTask.setPath(path);
        this.sdCardBean = sdCardBean;
    }

    protected TransferTask createTask(RcspOpImpl rcspOp, SDCardBean sdCardBean) {
        TransferTask.Param param = new TransferTask.Param();
        param.isOtherEncode = ConfigHelper.getInstance().isUseOtherEncode(); //设置是否使用其他编码方式 -- true
        if (param.isOtherEncode) {
            param.encodeType = ConfigHelper.getInstance().getEncodeName();  //设置编码方式 - Unicode编码方式(StandardCharsets.UTF_16LE.displayName();)
        }
        param.devHandler = sdCardBean.getDevHandler();
        param.useFlash = sdCardBean.getType() == SDCardBean.FLASH;
        return new TransferTask(rcspOp, "", param);
    }

    @Override
    public void startTest() {
        //NOTE: 如果Flash支持传输长文件名文件，注释下面的判断条件
        //如果是flash设备，则不能传输长文件名文件
        /*if (sdCardBean.getType() == SDCardBean.FLASH) {
            String path = transferTask.getPath();
            File file = new File(path);
            String name = file.getName();
            try {
                byte[] nameData = file.getName().getBytes("gbk");
                if (nameData.length > 12) {
                    new Handler(Looper.getMainLooper())
                            .postDelayed(() -> next(new TestError(-1, "flash设备不能传输长文件名文件.\nname = " + name)), 1000);
                    return;
                }
            } catch (UnsupportedEncodingException e) {
                e.printStackTrace();
            }
        }*/
        transferTask.start();
    }

    @Override
    public void stopTest() {
        transferTask.cancel((byte) 0x00);
    }

    @Override
    public void onBegin() {
        float size = new File(transferTask.getPath()).length();
        size = size / 1024.0f / 1024.0f;
        currentTime = System.currentTimeMillis();
        sizeString = String.format(Locale.getDefault(), "%.2fM", size);
        onTestLog("----文件传输开始----路径: " + transferTask.getPath());
//        String name = "a{|}b<c()\"\"df~jk.#$+/efg.1::23hijhlm-^]op\\[qr?@s>=<;:w.-。，rr.txt";

    }

    @Override
    public void onProgress(int i) {
        int space = (int) (System.currentTimeMillis() - currentTime) / 1000;
        onTestLog("----传输进度----" + i + "\nsize = " + sizeString + "\t\ttime = " + space + "s"
                + "\nname = " + new File(transferTask.getPath()).getName());
    }

    @Override
    public void onFinish() {
        int space = (int) (System.currentTimeMillis() - currentTime) / 1000;
        next(new TestError(0, "文件传输结束: size = " + sizeString + "\ttime = " + space + "s"));

    }

    @Override
    public void onError(int i, String s) {
        if (i == FatFsErrCode.RES_TOO_BIG || i == WatchError.ERR_SPACE_TO_UPDATE
                || i == WatchError.ERR_FAT_TOO_BIG) {
            JL_Log.d(tag, "onError", RcspUtil.formatString("code : %s, %s.\nTry to delete file.",
                    RcspUtil.formatInt(i), s));
            // 随机删除文件
            randomDeleteFile(new OnOperationCallback<Boolean>() {
                @Override
                public void onSuccess(Boolean result) {
                    JL_Log.d(tag, "randomDeleteFile", "Files deleted successfully. Continue testing.");
                    startTest();
                }

                @Override
                public void onFailed(BaseError error) {
                    String msg = String.format(Locale.getDefault(), "文件传输异常:%d, 描述:%s", i, s);
                    next(new TestError(i, msg));
                }
            });
            return;
        }
        String msg = String.format(Locale.getDefault(), ":文件传输异常:%d, 描述:%s", i, s);
        next(new TestError(i, msg));
    }

    @Override
    public void onCancel(int reason) {
        next(new TestError(-1, "取消文件传输"));
    }


    private void randomDeleteFile(OnOperationCallback<Boolean> callback) {
        if (null == sdCardBean) {
            WatchUtil.callbackOperationFailed(tag, "randomDeleteFile", callback,
                    new BaseError(WatchError.ERR_OP_FAILED, "No SDCardBean."));
            return;
        }
        final Folder folder = FileBrowseManager.getInstance().getCurrentReadFile(sdCardBean);
        if (null == folder) {
            WatchUtil.callbackOperationFailed(tag, "randomDeleteFile", callback,
                    new BaseError(WatchError.ERR_OP_FAILED, "No Cache Folder. " + sdCardBean));
            return;
        }
        Folder targetFolder = folder;
        while (!isTargetFolder(targetFolder) && targetFolder.getParent() != null) {
            targetFolder = targetFolder.getParent();
        }
        List<FileStruct> files = targetFolder.getChildFileStructs();
        int fileNum = null == files ? 0 : files.size();
        boolean isLoadFinished = targetFolder.isLoadFinished(false);
        if (fileNum == 0 || !isLoadFinished) {
            if (isLoadFinished) { //文件夹已加载完成，但没有文件
                targetFolder.setLoadFinished(false); //重置已加载完成
            }
            JL_Log.d(tag, "randomDeleteFile", RcspUtil.formatString("Cache file count : %d. try to list files.", fileNum));
            tryToListFiles(targetFolder, new OnOperationCallback<Folder>() {
                @Override
                public void onSuccess(Folder result) {
                    tryToDeleteFile(result, callback);
                }

                @Override
                public void onFailed(BaseError error) {
                    if (null != callback) {
                        callback.onFailed(error);
                    }
                }
            });
            return;
        }
        tryToDeleteFile(targetFolder, callback);
    }

    private void tryToListFiles(@NonNull Folder folder, OnOperationCallback<Folder> callback) {
        FileBrowseManager.getInstance().addFileObserver(new FileObserver() {
            @Override
            public void onFileReceiver(List<FileStruct> fileStructs) {

            }

            @Override
            public void onFileReadStop(boolean isEnd) {
                FileBrowseManager.getInstance().removeFileObserver(this);
                if (null != callback) {
                    callback.onSuccess(folder);
                }
            }

            @Override
            public void onFileReadStart() {

            }

            @Override
            public void onFileReadFailed(int reason) {
                FileBrowseManager.getInstance().removeFileObserver(this);
                WatchUtil.callbackOperationFailed(tag, "tryToListFiles", callback,
                        new BaseError(reason, WatchError.ERR_OP_FAILED, WatchError.getErrorDesc(WatchError.ERR_OP_FAILED)));
            }

            @Override
            public void onSdCardStatusChange(List<SDCardBean> onLineCards) {

            }

            @Override
            public void OnFlayCallback(boolean success) {

            }
        });
        int ret = FileBrowseManager.getInstance().listFiles(folder, 1);
        switch (ret) {
            case FileBrowseConstant.SUCCESS:
                break;
            case FileBrowseConstant.ERR_LOAD_FINISHED:
                if (null != callback) {
                    callback.onSuccess(folder);
                }
                break;
            default:
                WatchUtil.callbackOperationFailed(tag, "tryToListFiles", callback,
                        new BaseError(ret, WatchError.getErrorDesc(ret)));
                break;
        }
    }

    /**
     * 尝试删除文件
     *
     * <p>
     * <ol>
     *     <li>删除文件优先级</li>
     *     <ol>
     *        <li>优先删除 download文件夹的文件</li>
     *        <li>其次删除 root文件夹的文件</li>
     *      </ol>
     *      <li>删除文件的限制</li>
     *       <ol>
     *        <li>优先删除 输入文件类型的文件</li>
     *        <li>其次删除 tmp临时文件</li>
     *      </ol>
     * </ol>
     * </p>
     *
     * @param folder   文件夹
     * @param callback 操作回调
     */
    private void tryToDeleteFile(@NonNull Folder folder, OnOperationCallback<Boolean> callback) {
        List<FileStruct> files = folder.getChildFileStructs();
        if (null == files) {
            files = new ArrayList<>();
        }
        FileStruct deleteFile = null;
        Folder downloadFolder = null;
        String fileSuffix = getFileSuffix(transferTask.getPath());
        for (FileStruct file : files) {
            String fileName = file.getName();
            if (file.isFile()) { //文件
                String suffix = getFileSuffix(fileName);
                if ((fileSuffix.equalsIgnoreCase(suffix) || ".tmp".equalsIgnoreCase(suffix))) {
                    deleteFile = file;
                    break;
                }
            } else if (DIR_DOWNLOAD.equalsIgnoreCase(fileName)) {
                downloadFolder = new Folder(folder, file);
            }
        }

        if (null == deleteFile) {
            if (null != downloadFolder) {
                tryToListFiles(downloadFolder, new OnOperationCallback<Folder>() {
                    @Override
                    public void onSuccess(Folder result) {
                        tryToDeleteFile(result, callback);
                    }

                    @Override
                    public void onFailed(BaseError error) {
                        if (null != callback) {
                            callback.onFailed(error);
                        }
                    }
                });
                return;
            }
            WatchUtil.callbackOperationFailed(tag, "tryToDeleteFile", callback,
                    new BaseError(WatchError.ERR_FAT_NO_FILE, "No files were found to be deleted."));
            return;
        }
        JL_Log.d(tag, "tryToDeleteFile", "Files to be deleted. " + deleteFile);
        List<FileStruct> list = new ArrayList<>();
        list.add(deleteFile);
        FileBrowseManager.getInstance().deleteFile(sdCardBean, list, sdCardBean.getType() > SDCardBean.USB, new DeleteCallback() {
            @Override
            public void onSuccess(FileStruct fileStruct) {
                if (null != callback) {
                    callback.onSuccess(true);
                }
            }

            @Override
            public void onError(int code, FileStruct fileStruct) {
                WatchUtil.callbackOperationFailed(tag, "tryToDeleteFile", callback,
                        new BaseError(code, WatchError.getErrorDesc(code)));
            }

            @Override
            public void onFinish() {

            }
        });
    }

    public static class RandomMusicFactory implements ITaskFactory {
        private final SDCardBean sdCardBean;

        public RandomMusicFactory(SDCardBean sdCardBean) {
            this.sdCardBean = sdCardBean;
        }

        @Override
        public ITestTask create() throws Exception {
            String path = AppUtil.createFilePath(WatchApplication.getWatchApplication(), WatchTestConstant.DIR_MUSIC);
            File file = new File(path);
            if (!file.exists()) throw new RuntimeException("Not found folder. file path : " + path);
            File[] files = file.listFiles();
            if (null == files) throw new RuntimeException("Not found music. file path : " + path);
            int index = (int) (Math.random() * files.length);
//            index =0;
            File musicFile = files[index];
            FileTransferTask task = new FileTransferTask(WatchManager.getInstance(), sdCardBean, musicFile.getPath());
            task.setTestCase(String.format(Locale.getDefault(),
                    "随机读取测试文件夹(%s)的音乐文件，传输到设备的存储器(%s)",
                    path, null == sdCardBean ? "" : sdCardBean.getName()));
            return task;
        }
    }

    @Override
    public String getName() {
        return WatchApplication.getWatchApplication().getString(R.string.func_music_transfer);
    }

    public static class Factory implements ITaskFactory {
        private final String path;
        private final SDCardBean sdCardBean;

        public Factory(SDCardBean sdCardBean, String path) {
            this.path = path;
            this.sdCardBean = sdCardBean;
        }

        @Override
        public ITestTask create() {
            FileTransferTask task = new FileTransferTask(WatchManager.getInstance(), sdCardBean, path);
            task.setTestCase(String.format(Locale.getDefault(),
                    "传输文件(%s)到设备的存储器(%s)",
                    path, null == sdCardBean ? "" : sdCardBean.getName()));
            return task;
        }
    }
}
