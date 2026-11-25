package com.jieli.watchtesttool.tool.stress;

import com.jieli.jl_filebrowse.bean.SDCardBean;
import com.jieli.watchtesttool.tool.test.ITestTask;
import com.jieli.watchtesttool.tool.test.filetask.FileTransferTask;
import com.jieli.watchtesttool.ui.test.DeviceFunction;
import com.jieli.watchtesttool.util.AppUtil;
import com.jieli.watchtesttool.util.WatchTestConstant;

import java.io.File;
import java.util.Collections;
import java.util.List;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 音乐传输压测用例
 * @since 2026/10/21
 */
public class MusicTransferCaseSpec extends StressTestCaseSpec {

    private static final long serialVersionUID = 1L;

    private final int sdCardIndex;

    public MusicTransferCaseSpec(String name, int count, int sdCardIndex) {
        super(DeviceFunction.FUNC_MUSIC_TRANSFER, name, count);
        this.sdCardIndex = sdCardIndex;
    }

    public int getSdCardIndex() {
        return sdCardIndex;
    }

    @Override
    public String getSummary() {
        return getName() + " ×" + getCount();
    }

    @Override
    public void validate(TaskBuildContext context) {
        if (null == context.getSdCard(sdCardIndex)) {
            throw new IllegalArgumentException("未找到可用的存储器，无法进行音乐传输压测");
        }
        String path = AppUtil.createFilePath(context.getAppContext(), WatchTestConstant.DIR_MUSIC);
        File[] files = null == path ? null : new File(path).listFiles();
        if (null == files || files.length == 0) {
            throw new IllegalArgumentException("音乐测试文件夹为空，请先导入音乐文件");
        }
    }

    @Override
    public List<ITestTask> createIterationTasks(TaskBuildContext context, int iteration) throws Exception {
        SDCardBean sdCardBean = context.getSdCard(sdCardIndex);
        if (null == sdCardBean) {
            throw new IllegalStateException("未找到可用的存储器");
        }
        return Collections.singletonList(new FileTransferTask.RandomMusicFactory(sdCardBean).create());
    }
}
