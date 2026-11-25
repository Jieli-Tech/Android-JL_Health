package com.jieli.watchtesttool.tool.stress;

import com.jieli.jl_rcsp.model.command.file_op.SmallFileTransferCmd;
import com.jieli.jl_rcsp.task.TaskListener;
import com.jieli.jl_rcsp.task.smallfile.AddFileTask;
import com.jieli.jl_rcsp.task.smallfile.QueryFileTask;
import com.jieli.jl_rcsp.task.smallfile.ReadFileTask;
import com.jieli.watchtesttool.R;
import com.jieli.watchtesttool.WatchApplication;
import com.jieli.watchtesttool.tool.test.AbstractTestTask;
import com.jieli.watchtesttool.tool.test.TestError;
import com.jieli.watchtesttool.tool.watch.WatchManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 小文件读取压测任务：查询指定类型文件 -> 随机读取；无文件时先创建一个1KB测试文件
 * @since 2026/10/21
 */
public class SmallFileTransferTask extends AbstractTestTask implements TaskListener {

    private static final int FILE_SIZE = 1024;
    private static final int STAGE_QUERY = 0;
    private static final int STAGE_ADD = 1;
    private static final int STAGE_READ = 2;

    private final WatchManager mWatchManager;
    private final byte mType;
    private final String mTypeName;
    private final Random mRandom = new Random();

    private QueryFileTask mQueryTask;
    private AddFileTask mAddTask;
    private ReadFileTask mReadTask;
    private int mStage = STAGE_QUERY;
    private volatile boolean mStopped;
    private boolean mFinished;

    public SmallFileTransferTask(WatchManager watchManager, byte type) {
        mWatchManager = watchManager;
        mType = type;
        mTypeName = getTypeName(type);
    }

    @Override
    public void startTest() {
        if (mFinished || mStopped) return;
        if (null == mWatchManager.getDeviceInfo()) {
            finish(new TestError(TestError.ERR_DEVICE_NOT_CONNECT));
            return;
        }
        onTestLog("开始读取" + mTypeName + "小文件");
        startQuery();
    }

    @Override
    public void stopTest() {
        mStopped = true;
        try {
            switch (mStage) {
                case STAGE_QUERY:
                    if (null != mQueryTask) mQueryTask.cancel((byte) 0);
                    break;
                case STAGE_ADD:
                    if (null != mAddTask) mAddTask.cancel((byte) 0);
                    break;
                case STAGE_READ:
                    if (null != mReadTask) mReadTask.cancel((byte) 0);
                    break;
            }
        } catch (Exception e) {
            onTestLog("取消小文件读取失败: " + e.getMessage());
        }
    }

    @Override
    public String getName() {
        return WatchApplication.getWatchApplication().getString(R.string.func_small_file_transfer);
    }

    @Override
    public String getTestCase() {
        return "随机读取小文件数据（运动记录/心率数据/血氧数据/睡眠数据/步数数据），无数据时先创建1KB测试文件";
    }

    private void startQuery() {
        mStage = STAGE_QUERY;
        try {
            mQueryTask = new QueryFileTask(mWatchManager, new QueryFileTask.Param(mType));
            mQueryTask.setListener(this);
            mQueryTask.start();
        } catch (Exception e) {
            finish(new TestError(TestError.ERR_FAILED, "查询" + mTypeName + "小文件失败: " + e.getMessage()));
        }
    }

    private void startAddFile() {
        mStage = STAGE_ADD;
        onTestLog("未找到" + mTypeName + "小文件，创建" + FILE_SIZE + "字节测试文件");
        try {
            mAddTask = new AddFileTask(mWatchManager, new AddFileTask.Param(mType, new byte[FILE_SIZE]));
            mAddTask.setListener(this);
            mAddTask.start();
        } catch (Exception e) {
            finish(new TestError(TestError.ERR_FAILED, "创建" + mTypeName + "小文件失败: " + e.getMessage()));
        }
    }

    private void startReadFile(QueryFileTask.File file) {
        mStage = STAGE_READ;
        onTestLog("读取" + mTypeName + "小文件: id = " + file.id + ", size = " + file.size);
        try {
            mReadTask = new ReadFileTask(mWatchManager,
                    new ReadFileTask.Param(file.type, file.id, file.size, 0));
            mReadTask.setListener(this);
            mReadTask.start();
        } catch (Exception e) {
            finish(new TestError(TestError.ERR_FAILED, "读取" + mTypeName + "小文件失败: " + e.getMessage()));
        }
    }

    private QueryFileTask.File pickFile(List<QueryFileTask.File> files) {
        if (null == files || files.isEmpty()) return null;
        List<QueryFileTask.File> validFiles = new ArrayList<>();
        for (QueryFileTask.File file : files) {
            if (null != file && file.size > 0) {
                validFiles.add(file);
            }
        }
        if (validFiles.isEmpty()) return null;
        return validFiles.get(mRandom.nextInt(validFiles.size()));
    }

    private void finish(TestError error) {
        if (mFinished) return;
        mFinished = true;
        next(error);
    }

    private static String getTypeName(byte type) {
        switch (type) {
            case SmallFileTransferCmd.TYPE_SPORTS_RECORD:
                return "运动记录";
            case SmallFileTransferCmd.TYPE_HEART_RATE:
                return "心率数据";
            case SmallFileTransferCmd.TYPE_BLOOD_OXYGEN:
                return "血氧数据";
            case SmallFileTransferCmd.TYPE_SLEEP:
                return "睡眠数据";
            case SmallFileTransferCmd.TYPE_STEP:
                return "步数数据";
            default:
                return "小文件";
        }
    }

    @Override
    public void onBegin() {
        onTestLog(mTypeName + "小文件操作开始");
    }

    @Override
    public void onProgress(int progress) {
        if (progress % 10 == 0) {
            onTestLog(mTypeName + "小文件操作进度: " + progress);
        }
    }

    @Override
    public void onFinish() {
        if (mStopped) {
            finish(new TestError(TestError.ERR_USER_STOP, "用户取消小文件读取"));
            return;
        }
        switch (mStage) {
            case STAGE_QUERY: {
                QueryFileTask.File file = null == mQueryTask ? null : pickFile(mQueryTask.getFiles());
                if (null == file) {
                    startAddFile();
                } else {
                    startReadFile(file);
                }
                break;
            }
            case STAGE_ADD: {
                QueryFileTask.File file = null == mAddTask ? null : mAddTask.getFile();
                if (null == file) {
                    finish(new TestError(TestError.ERR_FAILED, "创建" + mTypeName + "小文件失败"));
                } else {
                    startReadFile(file);
                }
                break;
            }
            case STAGE_READ: {
                byte[] data = null == mReadTask ? null : mReadTask.getReadData();
                int size = null == data ? 0 : data.length;
                onTestLog("读取" + mTypeName + "小文件完成，数据长度: " + size);
                finish(new TestError(TestError.ERR_SUCCESS,
                        "小文件读取完成: " + mTypeName + "，长度: " + size));
                break;
            }
        }
    }

    @Override
    public void onError(int code, String msg) {
        finish(new TestError(code, "小文件" + mTypeName + "操作失败: " + msg));
    }

    @Override
    public void onCancel(int reason) {
        finish(new TestError(TestError.ERR_USER_STOP, "用户取消小文件读取"));
    }
}
