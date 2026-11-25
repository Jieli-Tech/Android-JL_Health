package com.jieli.watchtesttool.ui.test;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;

import com.jieli.jl_filebrowse.FileBrowseManager;
import com.jieli.watchtesttool.BuildConfig;
import com.jieli.watchtesttool.tool.stress.StressBuildException;
import com.jieli.watchtesttool.tool.stress.StressCaseResult;
import com.jieli.watchtesttool.tool.stress.StressReportResult;
import com.jieli.watchtesttool.tool.stress.StressRunLog;
import com.jieli.watchtesttool.tool.stress.StressTaskBuilder;
import com.jieli.watchtesttool.tool.stress.StressTestPlan;
import com.jieli.watchtesttool.tool.stress.StressTestSession;
import com.jieli.watchtesttool.tool.test.INextTask;
import com.jieli.watchtesttool.tool.test.ITestTask;
import com.jieli.watchtesttool.tool.test.OnTaskChangeCallback;
import com.jieli.watchtesttool.tool.test.TestError;
import com.jieli.watchtesttool.tool.test.TestTaskQueue;
import com.jieli.watchtesttool.tool.watch.WatchManager;
import com.jieli.watchtesttool.util.WLog;

import java.io.File;
import java.util.List;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 压测执行逻辑：任务队列、进度、结果统计
 * @since 2026/10/21
 */
public class StressTestViewModel extends ViewModel implements INextTask, OnTaskChangeCallback {

    private static final long OTA_RELEASE_DELAY = 3000L;
    private static final long LOG_REFRESH_DELAY = 200L;
    /**
     * 停止测试时等待当前任务结束的超时时间
     */
    private static final long STOP_TIMEOUT = 60 * 1000L;

    private final Context appContext;
    private final StressTestPlan plan;
    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private final StressTestSession session;
    private final StressTaskBuilder.BuiltQueue builtQueue;

    public final MutableLiveData<RunProgress> mProgressMLD = new MutableLiveData<>();
    public final MutableLiveData<String> mLogMLD = new MutableLiveData<>();
    public final MutableLiveData<Boolean> mFinishedMLD = new MutableLiveData<>(false);
    public final MutableLiveData<Boolean> mStoppingMLD = new MutableLiveData<>(false);
    public final MutableLiveData<List<StressCaseResult>> mResultsMLD = new MutableLiveData<>();

    private volatile boolean finished;
    private volatile boolean released;
    private volatile boolean stopRequested;
    private boolean started;
    private String pendingLog;
    private boolean logScheduled;

    private final Runnable logRefreshTask = () -> {
        String log;
        synchronized (this) {
            log = pendingLog;
            logScheduled = false;
        }
        if (null != log) {
            mLogMLD.setValue(log);
        }
    };
    private final Runnable releaseTask = this::releaseResources;
    private final Runnable stopTimeoutTask = this::handleStopTimeout;

    public StressTestViewModel(@NonNull Context appContext, @NonNull StressTestPlan plan) {
        this.appContext = appContext.getApplicationContext();
        this.plan = plan;
        File logDir = new File(this.appContext.getCacheDir(), "stress_test");
        StressRunLog runLog = new StressRunLog(logDir);
        session = new StressTestSession(plan, runLog);
        StressTaskBuilder.BuiltQueue queue = null;
        StressBuildException buildError = null;
        try {
            queue = new StressTaskBuilder().build(plan, this.appContext, WatchManager.getInstance(),
                    FileBrowseManager.getInstance().getOnlineDev());
        } catch (StressBuildException e) {
            buildError = e;
        }
        builtQueue = queue;
        if (null != queue) {
            for (int i = 0; i < plan.getCases().size(); i++) {
                session.setTestCase(i, queue.getTestCase(i));
            }
        }
        if (null != buildError) {
            finished = true;
            session.finishBuildFailure(buildError.getCaseIndex(), buildError.getMessage());
            mFinishedMLD.setValue(true);
            mResultsMLD.setValue(session.getCaseResults());
            releaseResources();
        }
    }

    public StressTestPlan getPlan() {
        return plan;
    }

    public StressTestSession getSession() {
        return session;
    }

    public long getStartTime() {
        return session.getStartTime();
    }

    public long getElapsedMs() {
        return session.getElapsedMs();
    }

    @Nullable
    public StressReportResult getReportResult() {
        return session.getReportResult();
    }

    public boolean isFinished() {
        return finished;
    }

    /**
     * @return true - 已请求停止，正在等待当前测试任务结束
     */
    public boolean isStopping() {
        return stopRequested && !finished;
    }

    public void start() {
        if (finished || started || null == builtQueue) return;
        started = true;
        WLog.configureLog(appContext, BuildConfig.DEBUG, true);
        TestTaskQueue queue = builtQueue.getQueue();
        queue.setINextTask(this);
        queue.setOnTaskChangeCallback(this);
        queue.setOnTestLogCallback(this);
        session.start();
        publishProgress(null, 0, 0);
        queue.startTest();
    }

    /**
     * 用户主动停止测试。
     * 若当前有任务正在执行，先等待该任务结束，再展示测试结果，保证设备状态与界面一致。
     */
    public void stop() {
        if (finished || stopRequested) return;
        stopRequested = true;
        mStoppingMLD.setValue(true);
        TestTaskQueue queue = null == builtQueue ? null : builtQueue.getQueue();
        boolean hasRunningTask = null != queue && queue.isTaskRunning();
        if (null != queue) {
            queue.stopTest();
        }
        if (!hasRunningTask) {
            //没有正在执行的任务，直接结束
            finalizeTest(new TestError(TestError.ERR_USER_STOP), true);
            return;
        }
        uiHandler.removeCallbacks(stopTimeoutTask);
        uiHandler.postDelayed(stopTimeoutTask, STOP_TIMEOUT);
    }

    @Override
    public void onTaskChange(ITestTask task, int index) {
        if (finished || stopRequested || null == builtQueue) return;
        StressTaskBuilder.TaskMeta meta = builtQueue.getTaskMeta(index);
        if (null == meta) return;
        final String taskName = null == task ? "" : task.getName();
        uiHandler.post(() -> {
            if (finished || stopRequested) return;
            session.onTaskStart(meta.getCaseIndex(), meta.getIteration());
            publishProgress(taskName, meta.getCaseIndex(), meta.getIteration());
        });
    }

    @Override
    public void onLog(String log) {
        if (null == log) return;
        session.getRunLog().write(log);
        if (finished) return;
        boolean schedule;
        synchronized (this) {
            pendingLog = log;
            schedule = !logScheduled;
            logScheduled = true;
        }
        if (schedule) {
            uiHandler.postDelayed(logRefreshTask, LOG_REFRESH_DELAY);
        }
    }

    @Override
    public void next(TestError error) {
        uiHandler.post(() -> {
            if (finished) return;
            finalizeTest(error, stopRequested);
        });
    }

    @Override
    protected void onCleared() {
        super.onCleared();
        uiHandler.removeCallbacksAndMessages(null);
        if (!finished) {
            finished = true;
            stopRequested = true;
            session.finish(new TestError(TestError.ERR_USER_STOP), true);
            if (null != builtQueue) {
                builtQueue.getQueue().stopTest();
            }
        }
        releaseResources();
    }

    private void finalizeTest(@Nullable TestError error, boolean canceled) {
        if (finished) return;
        finished = true;
        uiHandler.removeCallbacks(stopTimeoutTask);
        mStoppingMLD.setValue(false);
        TestError result = canceled ? new TestError(TestError.ERR_USER_STOP) : error;
        session.finish(result, canceled);
        mFinishedMLD.setValue(true);
        mResultsMLD.setValue(session.getCaseResults());
        releaseResources();
    }

    /**
     * 等待当前任务结束时出现异常（任务无法取消或未回调），兜底结束测试。
     */
    private void handleStopTimeout() {
        if (finished) return;
        session.getRunLog().write("停止等待超时，结束界面显示，设备可能仍在处理当前操作");
        finished = true;
        mStoppingMLD.setValue(false);
        session.finish(new TestError(TestError.ERR_USER_STOP), true);
        mFinishedMLD.setValue(true);
        mResultsMLD.setValue(session.getCaseResults());
        uiHandler.removeCallbacks(releaseTask);
        uiHandler.postDelayed(releaseTask, OTA_RELEASE_DELAY);
    }

    private void publishProgress(@Nullable String taskName, int caseIndex, int iteration) {
        List<StressCaseResult> results = session.getCaseResults();
        if (caseIndex < 0 || caseIndex >= results.size()) {
            mProgressMLD.setValue(new RunProgress(null, taskName, 0, 0,
                    session.getCompletedIterations(), session.getTotalIterations()));
            return;
        }
        StressCaseResult result = results.get(caseIndex);
        mProgressMLD.setValue(new RunProgress(result.getSpec().getName(), taskName, iteration + 1,
                result.getTargetCount(), session.getCompletedIterations(), session.getTotalIterations()));
    }

    private void releaseResources() {
        if (released) return;
        released = true;
        if (null != builtQueue) {
            builtQueue.release();
        }
        WLog.configureLog(appContext, BuildConfig.DEBUG, BuildConfig.DEBUG);
    }

    /**
     * 压测进度
     */
    public static class RunProgress {
        private final String caseName;
        private final String taskName;
        private final int iteration;
        private final int caseCount;
        private final int completedIterations;
        private final int totalIterations;

        public RunProgress(String caseName, String taskName, int iteration, int caseCount,
                           int completedIterations, int totalIterations) {
            this.caseName = null == caseName ? "" : caseName;
            this.taskName = null == taskName ? "" : taskName;
            this.iteration = iteration;
            this.caseCount = caseCount;
            this.completedIterations = completedIterations;
            this.totalIterations = totalIterations;
        }

        public String getCaseName() {
            return caseName;
        }

        public String getTaskName() {
            return taskName;
        }

        public int getIteration() {
            return iteration;
        }

        public int getCaseCount() {
            return caseCount;
        }

        public int getCompletedIterations() {
            return completedIterations;
        }

        public int getTotalIterations() {
            return totalIterations;
        }
    }

    public static class Factory implements ViewModelProvider.Factory {
        private final Context appContext;
        private final StressTestPlan plan;

        public Factory(Context appContext, StressTestPlan plan) {
            this.appContext = appContext;
            this.plan = plan;
        }

        @NonNull
        @Override
        public <T extends ViewModel> T create(@NonNull Class<T> modelClass) {
            return (T) new StressTestViewModel(appContext, plan);
        }
    }
}
