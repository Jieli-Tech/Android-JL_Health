package com.jieli.watchtesttool.ui.widget.stream.recorder;

/**
 * OnRecordListener
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/5/21
 * note: 录像监听器
 */
public interface OnRecordListener {
    /**
     * 回调录制开始
     */
    void onRecordStart();

    /**
     * 回调录制进度
     *
     * @param frameCount 帧数
     * @param duration   时长
     */
    void onRecordProgress(int frameCount, long duration);

    /**
     * 回调录制结束
     *
     * @param code     结果码
     * @param message  描述信息
     * @param filePath 输出文件路径
     */
    void onRecordStop(int code, String message, String filePath);
}
