package com.jieli.watchtesttool.tool.stress;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 单个压测用例的运行结果
 * @since 2026/10/21
 */
public class StressCaseResult {

    private final StressTestCaseSpec spec;
    private final int targetCount;
    private int completedCount;
    private StressCaseStatus status = StressCaseStatus.PENDING;
    private long startTime;
    private long endTime;
    private int errorCode;
    private String message = "";
    private String testCase;

    public StressCaseResult(StressTestCaseSpec spec) {
        this(spec, 1);
    }

    public StressCaseResult(StressTestCaseSpec spec, int rounds) {
        this.spec = spec;
        this.targetCount = spec.getCount() * Math.max(1, rounds);
        this.testCase = spec.getSummary();
    }

    public StressTestCaseSpec getSpec() {
        return spec;
    }

    /**
     * @return 该用例需要执行的总次数（单次次数 × 测试轮次）
     */
    public int getTargetCount() {
        return targetCount;
    }

    /**
     * @return 测试用例描述，来源于实际执行的 ITestTask
     */
    public String getTestCase() {
        return null == testCase ? "" : testCase;
    }

    public void setTestCase(String testCase) {
        if (null != testCase && !testCase.isEmpty()) {
            this.testCase = testCase;
        }
    }

    public int getCompletedCount() {
        return completedCount;
    }

    public void setCompletedCount(int completedCount) {
        this.completedCount = Math.max(0, Math.min(targetCount, completedCount));
    }

    public StressCaseStatus getStatus() {
        return status;
    }

    public void setStatus(StressCaseStatus status) {
        this.status = status;
    }

    public long getStartTime() {
        return startTime;
    }

    public void setStartTime(long startTime) {
        this.startTime = startTime;
    }

    public long getEndTime() {
        return endTime;
    }

    public void setEndTime(long endTime) {
        this.endTime = endTime;
    }

    public int getErrorCode() {
        return errorCode;
    }

    public void setErrorCode(int errorCode) {
        this.errorCode = errorCode;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = null == message ? "" : message;
    }
}
