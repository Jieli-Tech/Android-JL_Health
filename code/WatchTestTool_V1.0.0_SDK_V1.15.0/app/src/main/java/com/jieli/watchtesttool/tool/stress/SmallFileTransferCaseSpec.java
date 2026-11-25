package com.jieli.watchtesttool.tool.stress;

import com.jieli.jl_rcsp.model.command.file_op.SmallFileTransferCmd;
import com.jieli.watchtesttool.tool.test.ITestTask;
import com.jieli.watchtesttool.ui.test.DeviceFunction;

import java.util.Collections;
import java.util.List;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 小文件读取压测用例
 * @since 2026/10/21
 */
public class SmallFileTransferCaseSpec extends StressTestCaseSpec {

    private static final long serialVersionUID = 1L;

    private static final byte[] TEST_TYPES = new byte[]{
            SmallFileTransferCmd.TYPE_SPORTS_RECORD,
            SmallFileTransferCmd.TYPE_HEART_RATE,
            SmallFileTransferCmd.TYPE_BLOOD_OXYGEN,
            SmallFileTransferCmd.TYPE_SLEEP,
            SmallFileTransferCmd.TYPE_STEP
    };

    public SmallFileTransferCaseSpec(String name, int count) {
        super(DeviceFunction.FUNC_SMALL_FILE_TRANSFER, name, count);
    }

    @Override
    public String getSummary() {
        return getName() + " ×" + getCount();
    }

    @Override
    public void validate(TaskBuildContext context) {
        if (null == context.getWatchManager().getDeviceInfo()) {
            throw new IllegalArgumentException("设备未连接，无法进行小文件传输压测");
        }
        if (!context.getWatchManager().isSupportSmallFileTransfer()) {
            throw new IllegalArgumentException("设备不支持小文件传输功能");
        }
    }

    @Override
    public List<ITestTask> createIterationTasks(TaskBuildContext context, int iteration) {
        byte type = TEST_TYPES[(int) (Math.random() * TEST_TYPES.length)];
        return Collections.singletonList(new SmallFileTransferTask(context.getWatchManager(), type));
    }
}
