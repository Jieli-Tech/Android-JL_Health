package com.jieli.watchtesttool.tool.stress;

import com.jieli.watchtesttool.tool.test.ITestTask;
import com.jieli.watchtesttool.tool.test.fattask.FatFileTestTask;
import com.jieli.watchtesttool.ui.test.DeviceFunction;

import java.util.Collections;
import java.util.List;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 自定义表盘插入压测用例
 * @since 2026/10/21
 */
public class InsertWatchBgCaseSpec extends StressTestCaseSpec {

    private static final long serialVersionUID = 1L;

    public InsertWatchBgCaseSpec(String name, int count) {
        super(DeviceFunction.FUNC_INSERT_WATCH_BG, name, count);
    }

    @Override
    public String getSummary() {
        return getName() + " ×" + getCount();
    }

    @Override
    public void validate(TaskBuildContext context) {
        if (null == context.getWatchManager().getDeviceInfo()) {
            throw new IllegalArgumentException("设备未连接，无法进行自定义表盘压测");
        }
    }

    @Override
    public List<ITestTask> createIterationTasks(TaskBuildContext context, int iteration) throws Exception {
        return Collections.singletonList(new FatFileTestTask.Factory(true).create());
    }
}
