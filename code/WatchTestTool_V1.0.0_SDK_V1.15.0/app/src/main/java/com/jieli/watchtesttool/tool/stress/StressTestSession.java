package com.jieli.watchtesttool.tool.stress;

import androidx.annotation.Nullable;

import com.jieli.watchtesttool.tool.test.TestError;

import java.util.ArrayList;
import java.util.List;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 压测运行会话：维护进度、结果与报告数据
 * @since 2026/10/21
 */
public class StressTestSession {

    private final StressTestPlan plan;
    private final StressRunLog runLog;
    private final List<StressCaseResult> caseResults = new ArrayList<>();

    private boolean started;
    private boolean finished;
    private long startTime;
    private long endTime;
    private StressReportResult reportResult;
    private int currentCaseIndex = -1;
    private int currentIteration = -1;

    public StressTestSession(StressTestPlan plan, StressRunLog runLog) {
        this.plan = plan;
        this.runLog = runLog;
        for (StressTestCaseSpec spec : plan.getCases()) {
            caseResults.add(new StressCaseResult(spec, plan.getRounds()));
        }
    }

    public StressTestPlan getPlan() {
        return plan;
    }

    public StressRunLog getRunLog() {
        return runLog;
    }

    public synchronized List<StressCaseResult> getCaseResults() {
        return new ArrayList<>(caseResults);
    }

    /**
     * 设置用例的测试用例描述（来自实际执行的任务）。
     */
    public synchronized void setTestCase(int caseIndex, String testCase) {
        if (caseIndex < 0 || caseIndex >= caseResults.size()) return;
        caseResults.get(caseIndex).setTestCase(testCase);
    }

    public synchronized boolean isStarted() {
        return started;
    }

    public synchronized boolean isFinished() {
        return finished;
    }

    public synchronized long getStartTime() {
        return startTime;
    }

    public synchronized long getEndTime() {
        return endTime;
    }

    @Nullable
    public synchronized StressReportResult getReportResult() {
        return reportResult;
    }

    public synchronized int getCurrentCaseIndex() {
        return currentCaseIndex;
    }

    public synchronized int getCurrentIteration() {
        return currentIteration;
    }

    public synchronized String getCurrentCaseName() {
        if (currentCaseIndex < 0 || currentCaseIndex >= caseResults.size()) return "";
        return caseResults.get(currentCaseIndex).getSpec().getName();
    }

    public synchronized int getCompletedIterations() {
        int completed = 0;
        for (StressCaseResult result : caseResults) {
            completed += result.getCompletedCount();
        }
        return completed;
    }

    public synchronized int getTotalIterations() {
        return plan.getTotalIterations();
    }

    public synchronized long getElapsedMs() {
        if (startTime <= 0) return 0;
        long end = finished ? endTime : System.currentTimeMillis();
        return Math.max(0, end - startTime);
    }

    public synchronized void start() {
        if (started) return;
        started = true;
        startTime = System.currentTimeMillis();
        runLog.write("压测开始：" + plan.getSummary());
    }

    /**
     * 队列即将开始执行一个新任务时调用。
     *
     * @param caseIndex 用例索引
     * @param iteration 用例内的全局迭代序号（跨测试轮次累加，从 0 开始）
     */
    public synchronized void onTaskStart(int caseIndex, int iteration) {
        if (finished || caseIndex < 0 || caseIndex >= caseResults.size()) return;
        if (!started) start();
        long now = System.currentTimeMillis();
        if (currentCaseIndex >= 0 && currentCaseIndex < caseResults.size()) {
            StressCaseResult current = caseResults.get(currentCaseIndex);
            if (caseIndex != currentCaseIndex) {
                //切换到下一个用例，说明上一个用例当前迭代已完成
                current.setCompletedCount(Math.max(current.getCompletedCount(), currentIteration + 1));
                if (current.getCompletedCount() >= current.getTargetCount()) {
                    current.setStatus(StressCaseStatus.SUCCESS);
                    if (current.getEndTime() == 0) current.setEndTime(now);
                }
            } else if (iteration != currentIteration) {
                //同一用例进入下一次迭代，说明上一次迭代已完成
                current.setCompletedCount(Math.max(current.getCompletedCount(), iteration));
            }
        }
        StressCaseResult result = caseResults.get(caseIndex);
        if (result.getStartTime() == 0) {
            result.setStartTime(now);
            runLog.write("开始用例：" + result.getSpec().getSummary());
        }
        result.setStatus(StressCaseStatus.RUNNING);
        currentCaseIndex = caseIndex;
        currentIteration = iteration;
    }

    /**
     * 任务队列构建失败时调用。此时所有用例都未执行，除失败用例外的用例标记为未执行。
     *
     * @param caseIndex 构建失败的用例索引
     * @param message   错误信息
     */
    public synchronized void finishBuildFailure(int caseIndex, String message) {
        if (finished) return;
        if (!started) start();
        finished = true;
        long now = System.currentTimeMillis();
        endTime = now;
        int failedIndex = caseIndex;
        if (failedIndex < 0 || failedIndex >= caseResults.size()) {
            failedIndex = 0;
        }
        reportResult = StressReportResult.FAIL;
        for (int i = 0; i < caseResults.size(); i++) {
            StressCaseResult result = caseResults.get(i);
            if (i == failedIndex) {
                result.setStatus(StressCaseStatus.FAILED);
                result.setErrorCode(TestError.ERR_FAILED);
                result.setMessage(message);
                result.setStartTime(now);
                result.setEndTime(now);
            } else {
                result.setCompletedCount(0);
                result.setStatus(StressCaseStatus.SKIPPED);
            }
        }
        currentCaseIndex = failedIndex;
        runLog.write("压测任务创建失败：" + message);
        runLog.write("压测结束：" + reportResult + "，已完成 0/" + getTotalIterations() + " 次");
        runLog.close();
    }

    /**
     * 结束本次压测。
     *
     * @param error    队列最终结果，成功时为 {@link TestError#ERR_SUCCESS}
     * @param canceled 是否用户主动取消
     */
    public synchronized void finish(TestError error, boolean canceled) {
        if (finished) return;
        finished = true;
        long now = System.currentTimeMillis();
        endTime = now;
        if (!started) {
            started = true;
            startTime = now;
        }
        if (canceled) {
            reportResult = StressReportResult.CANCELED;
            applyCurrentFailure(TestError.ERR_USER_STOP, "用户取消测试", true, now);
        } else if (null == error || error.code == TestError.ERR_SUCCESS) {
            reportResult = StressReportResult.PASS;
            markAllSuccess(now);
        } else {
            reportResult = StressReportResult.FAIL;
            applyCurrentFailure(error.code, error.msg, false, now);
        }
        runLog.write("压测结束：" + reportResult + "，已完成 " + getCompletedIterations()
                + "/" + getTotalIterations() + " 次，耗时 " + getElapsedMs() + "ms");
        runLog.close();
    }

    private void markAllSuccess(long now) {
        for (StressCaseResult result : caseResults) {
            result.setCompletedCount(result.getTargetCount());
            result.setStatus(StressCaseStatus.SUCCESS);
            if (result.getStartTime() == 0) result.setStartTime(startTime);
            result.setEndTime(now);
            result.setErrorCode(0);
            result.setMessage("");
        }
    }

    private void applyCurrentFailure(int code, String message, boolean canceled, long now) {
        int failedIndex = currentCaseIndex;
        if (failedIndex < 0 || failedIndex >= caseResults.size()) {
            failedIndex = 0;
        }
        for (int i = 0; i < caseResults.size(); i++) {
            StressCaseResult result = caseResults.get(i);
            if (i < failedIndex) {
                result.setStatus(StressCaseStatus.SUCCESS);
                if (result.getStartTime() == 0) result.setStartTime(startTime);
                if (result.getEndTime() == 0) result.setEndTime(now);
            } else if (i == failedIndex) {
                result.setStatus(canceled ? StressCaseStatus.CANCELED : StressCaseStatus.FAILED);
                result.setErrorCode(code);
                result.setMessage(message);
                if (result.getStartTime() == 0) result.setStartTime(startTime);
                result.setEndTime(now);
                runLog.write("用例失败：" + result.getSpec().getName() + "，错误码: " + code + "，" + message);
            } else {
                //后续用例：保留前面轮次已完成的进度，未执行过的标记为未执行
                int completed = result.getCompletedCount();
                if (completed > 0) {
                    if (result.getStartTime() == 0) result.setStartTime(startTime);
                    if (result.getEndTime() == 0) result.setEndTime(now);
                }
                result.setStatus(completed > 0 && completed >= result.getTargetCount()
                        ? StressCaseStatus.SUCCESS : StressCaseStatus.SKIPPED);
            }
        }
        currentCaseIndex = failedIndex;
    }
}
