package com.jieli.watchtesttool.tool.stress;

import com.jieli.jl_filebrowse.bean.SDCardBean;
import com.jieli.watchtesttool.tool.test.ITestTask;
import com.jieli.watchtesttool.tool.test.filetask.FileTransferTask;
import com.jieli.watchtesttool.ui.test.DeviceFunction;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 文件传输压测用例：循环传输指定的本地文件
 * @since 2026/10/22
 */
public class FileTransferCaseSpec extends StressTestCaseSpec {

    private static final long serialVersionUID = 1L;

    private final int storageIndex;
    private final ArrayList<String> filePaths;

    public FileTransferCaseSpec(String name, int count, int storageIndex, List<String> filePaths) {
        super(DeviceFunction.FUNC_FILE_TRANSFER, name, count);
        this.storageIndex = storageIndex;
        this.filePaths = null == filePaths ? new ArrayList<>() : new ArrayList<>(filePaths);
    }

    public int getStorageIndex() {
        return storageIndex;
    }

    public List<String> getFilePaths() {
        return new ArrayList<>(filePaths);
    }

    @Override
    public String getSummary() {
        return getName() + " ×" + getCount() + "（" + filePaths.size() + " 个文件循环）";
    }

    @Override
    public void validate(TaskBuildContext context) {
        if (null == context.getWatchManager().getDeviceInfo()) {
            throw new IllegalArgumentException("设备未连接，无法进行文件传输压测");
        }
        if (null == context.findSdCardByIndex(storageIndex)) {
            throw new IllegalArgumentException("未找到可用的存储器，无法进行文件传输压测");
        }
        if (filePaths.isEmpty()) {
            throw new IllegalArgumentException("未选择要传输的文件");
        }
        for (String filePath : filePaths) {
            File file = new File(filePath);
            if (!file.exists() || !file.isFile()) {
                throw new IllegalArgumentException("传输文件不存在: " + filePath);
            }
        }
    }

    @Override
    public List<ITestTask> createIterationTasks(TaskBuildContext context, int iteration) throws Exception {
        SDCardBean sdCardBean = context.findSdCardByIndex(storageIndex);
        if (null == sdCardBean) {
            throw new IllegalStateException("未找到可用的存储器");
        }
        if (filePaths.isEmpty()) {
            throw new IllegalStateException("未选择要传输的文件");
        }
        String filePath = filePaths.get(iteration % filePaths.size());
        return Collections.singletonList(new FileTransferTask.Factory(sdCardBean, filePath).create());
    }
}
