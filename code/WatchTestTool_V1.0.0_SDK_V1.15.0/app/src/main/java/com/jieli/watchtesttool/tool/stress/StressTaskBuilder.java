package com.jieli.watchtesttool.tool.stress;

import android.content.Context;

import androidx.annotation.Nullable;

import com.jieli.jl_filebrowse.bean.SDCardBean;
import com.jieli.watchtesttool.tool.test.ITestTask;
import com.jieli.watchtesttool.tool.test.TestTaskQueue;
import com.jieli.watchtesttool.tool.upgrade.OTAManager;
import com.jieli.watchtesttool.tool.watch.WatchManager;

import java.util.ArrayList;
import java.util.List;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 把压测计划展开为可执行任务队列
 * @since 2026/10/21
 */
public class StressTaskBuilder {

    /**
     * @param plan          压测计划
     * @param appContext    应用上下文
     * @param watchManager  手表管理器
     * @param sdCardList    在线存储器列表
     * @return 构建结果
     * @throws StressBuildException 用例校验或任务创建失败
     */
    public BuiltQueue build(StressTestPlan plan, Context appContext, WatchManager watchManager,
                            List<SDCardBean> sdCardList) throws StressBuildException {
        if (null == plan || plan.isEmpty()) {
            throw new StressBuildException(-1, "未选择压测功能");
        }
        Context context = appContext.getApplicationContext();
        OTAManager otaManager = null;
        try {
            if (hasOtaCase(plan)) {
                otaManager = new OTAManager(context);
            }
            TaskBuildContext buildContext = new TaskBuildContext(context, watchManager, otaManager,
                    plan.getDeviceAddress(), sdCardList);
            List<ITestTask> taskList = new ArrayList<>();
            List<TaskMeta> metas = new ArrayList<>();
            List<StressTestCaseSpec> cases = plan.getCases();
            List<String> caseTestCases = new ArrayList<>();
            for (StressTestCaseSpec spec : cases) {
                caseTestCases.add(spec.getSummary());
            }
            //先完成全部用例的校验，避免部分用例已验证后才发现后续用例资源不可用
            for (int caseIndex = 0; caseIndex < cases.size(); caseIndex++) {
                StressTestCaseSpec spec = cases.get(caseIndex);
                try {
                    spec.validate(buildContext);
                } catch (Exception e) {
                    throw new StressBuildException(caseIndex, e.getMessage(), e);
                }
            }
            for (int round = 0; round < plan.getRounds(); round++) {
                for (int caseIndex = 0; caseIndex < cases.size(); caseIndex++) {
                    StressTestCaseSpec spec = cases.get(caseIndex);
                    for (int iteration = 0; iteration < spec.getCount(); iteration++) {
                        int globalIteration = round * spec.getCount() + iteration;
                        List<ITestTask> tasks;
                        try {
                            tasks = spec.createIterationTasks(buildContext, globalIteration);
                        } catch (Exception e) {
                            throw new StressBuildException(caseIndex, e.getMessage(), e);
                        }
                        if (null == tasks || tasks.isEmpty()) {
                            throw new StressBuildException(caseIndex, "创建压测任务失败: " + spec.getName());
                        }
                        if (globalIteration == 0) {
                            String testCase = tasks.get(0).getTestCase();
                            if (null != testCase && !testCase.isEmpty()) {
                                caseTestCases.set(caseIndex, testCase);
                            }
                        }
                        for (ITestTask task : tasks) {
                            taskList.add(task);
                            metas.add(new TaskMeta(caseIndex, globalIteration));
                        }
                    }
                }
            }
            if (taskList.isEmpty()) {
                throw new StressBuildException(-1, "压测任务为空");
            }
            TestTaskQueue queue = new TestTaskQueue(taskList.size());
            queue.delayTask = plan.getIntervalMs();
            for (ITestTask task : taskList) {
                queue.add(task);
            }
            return new BuiltQueue(queue, metas, caseTestCases, plan.getTotalIterations(), otaManager);
        } catch (StressBuildException e) {
            if (null != otaManager) otaManager.release();
            throw e;
        } catch (Exception e) {
            if (null != otaManager) otaManager.release();
            throw new StressBuildException(-1, "创建压测任务失败: " + e.getMessage(), e);
        }
    }

    private boolean hasOtaCase(StressTestPlan plan) {
        for (StressTestCaseSpec spec : plan.getCases()) {
            if (spec instanceof OtaCaseSpec) return true;
        }
        return false;
    }

    /**
     * 任务在压测计划中的位置信息
     */
    public static class TaskMeta {
        private final int caseIndex;
        private final int iteration;

        public TaskMeta(int caseIndex, int iteration) {
            this.caseIndex = caseIndex;
            this.iteration = iteration;
        }

        public int getCaseIndex() {
            return caseIndex;
        }

        public int getIteration() {
            return iteration;
        }
    }

    /**
     * 构建结果
     */
    public static class BuiltQueue {
        private final TestTaskQueue queue;
        private final List<TaskMeta> metas;
        private final List<String> caseTestCases;
        private final int totalIterations;
        private final OTAManager otaManager;

        public BuiltQueue(TestTaskQueue queue, List<TaskMeta> metas, List<String> caseTestCases,
                          int totalIterations, @Nullable OTAManager otaManager) {
            this.queue = queue;
            this.metas = new ArrayList<>(metas);
            this.caseTestCases = new ArrayList<>(caseTestCases);
            this.totalIterations = totalIterations;
            this.otaManager = otaManager;
        }

        public TestTaskQueue getQueue() {
            return queue;
        }

        public List<TaskMeta> getMetas() {
            return new ArrayList<>(metas);
        }

        @Nullable
        public TaskMeta getTaskMeta(int index) {
            if (index < 0 || index >= metas.size()) return null;
            return metas.get(index);
        }

        public String getTestCase(int caseIndex) {
            if (caseIndex < 0 || caseIndex >= caseTestCases.size()) return "";
            return caseTestCases.get(caseIndex);
        }

        public int getTotalIterations() {
            return totalIterations;
        }

        @Nullable
        public OTAManager getOtaManager() {
            return otaManager;
        }

        public void release() {
            if (null != otaManager) {
                otaManager.release();
            }
        }
    }
}
