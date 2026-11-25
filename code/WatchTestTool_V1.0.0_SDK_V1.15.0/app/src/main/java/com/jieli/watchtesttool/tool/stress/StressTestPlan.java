package com.jieli.watchtesttool.tool.stress;

import androidx.annotation.NonNull;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 压测计划
 * @since 2026/10/21
 */
public class StressTestPlan implements Serializable {

    private static final long serialVersionUID = 1L;

    private final String deviceName;
    private final String deviceAddress;
    private final int intervalMs;
    private final int rounds;
    private final ArrayList<StressTestCaseSpec> cases;

    public StressTestPlan(String deviceName, String deviceAddress, int intervalMs,
                          @NonNull List<StressTestCaseSpec> cases) {
        this(deviceName, deviceAddress, intervalMs, 1, cases);
    }

    public StressTestPlan(String deviceName, String deviceAddress, int intervalMs, int rounds,
                          @NonNull List<StressTestCaseSpec> cases) {
        this.deviceName = null == deviceName ? "" : deviceName;
        this.deviceAddress = null == deviceAddress ? "" : deviceAddress;
        this.intervalMs = Math.max(0, intervalMs);
        this.rounds = Math.max(1, Math.min(StressTestConfig.MAX_ROUNDS, rounds));
        this.cases = new ArrayList<>(cases);
    }

    public String getDeviceName() {
        return deviceName;
    }

    public String getDeviceAddress() {
        return deviceAddress;
    }

    public int getIntervalMs() {
        return intervalMs;
    }

    /**
     * @return 测试轮次：选中的用例序列重复执行的次数
     */
    public int getRounds() {
        return rounds;
    }

    public List<StressTestCaseSpec> getCases() {
        return new ArrayList<>(cases);
    }

    public boolean isSingleCase() {
        return cases.size() == 1;
    }

    public boolean isEmpty() {
        return cases.isEmpty();
    }

    public int getTotalIterations() {
        int total = 0;
        for (StressTestCaseSpec spec : cases) {
            total += spec.getCount();
        }
        return total * rounds;
    }

    public String getSummary() {
        StringBuilder builder = new StringBuilder();
        for (StressTestCaseSpec spec : cases) {
            if (builder.length() > 0) {
                builder.append("；");
            }
            builder.append(spec.getSummary());
        }
        if (rounds > 1) {
            builder.append(" ×").append(rounds).append("轮");
        }
        return builder.toString();
    }
}
