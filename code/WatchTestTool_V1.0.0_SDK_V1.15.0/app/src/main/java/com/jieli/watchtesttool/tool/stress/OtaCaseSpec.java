package com.jieli.watchtesttool.tool.stress;

import com.jieli.jl_rcsp.model.device.DeviceInfo;
import com.jieli.watchtesttool.tool.test.ITestTask;
import com.jieli.watchtesttool.tool.upgrade.OTAManager;
import com.jieli.watchtesttool.tool.upgrade.auto.ReConnectTask;
import com.jieli.watchtesttool.tool.upgrade.auto.UpdateParam;
import com.jieli.watchtesttool.tool.upgrade.auto.UpdateTask;
import com.jieli.watchtesttool.ui.test.DeviceFunction;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc OTA 循环升级压测用例
 * @since 2026/10/21
 */
public class OtaCaseSpec extends StressTestCaseSpec {

    private static final long serialVersionUID = 1L;

    /**
     * 单次 OTA 压测至少需要 1 个文件
     */
    public static final int MIN_SINGLE_FILE_COUNT = 1;
    /**
     * 多次 OTA 循环压测至少需要 2 个文件
     */
    public static final int MIN_MULTI_FILE_COUNT = 2;

    private final ArrayList<String> otaFilePaths;

    public OtaCaseSpec(String name, int count, List<String> otaFilePaths) {
        super(DeviceFunction.FUNC_UPGRADE, name, count);
        this.otaFilePaths = null == otaFilePaths ? new ArrayList<>() : new ArrayList<>(otaFilePaths);
    }

    public List<String> getOtaFilePaths() {
        return new ArrayList<>(otaFilePaths);
    }

    /**
     * @return 当前次数要求的最少升级文件数量
     */
    public int getMinFileCount() {
        return getCount() > 1 ? MIN_MULTI_FILE_COUNT : MIN_SINGLE_FILE_COUNT;
    }

    @Override
    public String getSummary() {
        return getName() + " ×" + getCount() + "（" + otaFilePaths.size() + " 个文件循环）";
    }

    @Override
    public void validate(TaskBuildContext context) {
        if (otaFilePaths.size() < getMinFileCount()) {
            throw new IllegalArgumentException("OTA 压测需要至少 " + getMinFileCount() + " 个升级文件");
        }
        for (String filePath : otaFilePaths) {
            File file = new File(filePath);
            if (!file.exists() || !file.isFile()) {
                throw new IllegalArgumentException("OTA 文件不存在: " + filePath);
            }
        }
        if (null == context.getOtaManager()) {
            throw new IllegalStateException("OTA 功能初始化失败");
        }
        DeviceInfo deviceInfo = context.getWatchManager().getDeviceInfo();
        if (null == deviceInfo) {
            throw new IllegalArgumentException("设备未连接，无法进行 OTA 压测");
        }
        if (deviceInfo.isMandatoryUpgrade()) {
            throw new IllegalArgumentException("设备处于强制升级状态，无法进行 OTA 循环压测");
        }
    }

    @Override
    public List<ITestTask> createIterationTasks(TaskBuildContext context, int iteration) {
        OTAManager otaManager = context.getOtaManager();
        if (null == otaManager) {
            throw new IllegalStateException("OTA 功能初始化失败");
        }
        if (otaFilePaths.isEmpty()) {
            throw new IllegalStateException("未选择 OTA 升级文件");
        }
        String filePath = otaFilePaths.get(iteration % otaFilePaths.size());
        UpdateParam param = new UpdateParam(filePath, new OtaStressUpdateListener(otaManager));
        param.setShowTime(true);
        List<ITestTask> tasks = new ArrayList<>(2);
        UpdateTask updateTask = new UpdateTask(context.getWatchManager(), otaManager, param);
        updateTask.setTestCase(buildOtaTestCase(iteration));
        tasks.add(updateTask);
        ReConnectTask reconnectTask = new ReConnectTask(context.getWatchManager(), context.getDeviceAddress());
        reconnectTask.setTestCase("OTA升级完成后回连设备，等待设备系统初始化");
        tasks.add(reconnectTask);
        return Collections.unmodifiableList(tasks);
    }

    private String buildOtaTestCase(int iteration) {
        if (iteration == 0) {
            StringBuilder names = new StringBuilder();
            for (String path : otaFilePaths) {
                if (names.length() > 0) names.append("、");
                names.append(new File(path).getName());
            }
            return String.format(Locale.getDefault(),
                    "使用所选的%d个OTA文件循环升级设备，升级完成后回连设备。文件: %s",
                    otaFilePaths.size(), names);
        }
        String filePath = otaFilePaths.get(iteration % otaFilePaths.size());
        return String.format(Locale.getDefault(),
                "使用OTA文件(%s)升级设备，升级完成后回连设备", new File(filePath).getName());
    }
}
