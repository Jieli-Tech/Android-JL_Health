package com.jieli.watchtesttool.tool.stress;

import androidx.annotation.NonNull;

import com.jieli.watchtesttool.tool.test.ITestTask;

import java.io.Serializable;
import java.util.List;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 压测用例配置基类，按功能类型派生子类
 * @since 2026/10/21
 */
public abstract class StressTestCaseSpec implements Serializable {

    private static final long serialVersionUID = 1L;

    private final int functionId;
    private final String name;
    private final int count;

    protected StressTestCaseSpec(int functionId, String name, int count) {
        this.functionId = functionId;
        this.name = null == name ? "" : name;
        this.count = Math.max(1, Math.min(999, count));
    }

    public final int getFunctionId() {
        return functionId;
    }

    public final String getName() {
        return name;
    }

    public final int getCount() {
        return count;
    }

    /**
     * @return 测试内容摘要，用于列表与测试报告
     */
    public abstract String getSummary();

    /**
     * 启动前校验用例所需的资源。
     *
     * @param context 任务构建上下文
     */
    public abstract void validate(TaskBuildContext context);

    /**
     * 创建一次迭代所需的任务。多数功能只有 1 个任务，OTA 为升级 + 回连 2 个任务。
     *
     * @param context   任务构建上下文
     * @param iteration 当前迭代序号，从 0 开始
     * @return 本次迭代的任务列表
     * @throws Exception 任务创建失败
     */
    public abstract List<ITestTask> createIterationTasks(TaskBuildContext context, int iteration) throws Exception;

    @NonNull
    @Override
    public String toString() {
        return getSummary();
    }
}
