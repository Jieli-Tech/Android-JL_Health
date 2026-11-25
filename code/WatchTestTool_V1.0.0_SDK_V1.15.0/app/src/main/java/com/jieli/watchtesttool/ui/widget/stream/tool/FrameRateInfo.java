package com.jieli.watchtesttool.ui.widget.stream.tool;

import androidx.annotation.NonNull;

/**
 * FrameRateInfo
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/4/30
 * note: 帧率统计信息
 */
public class FrameRateInfo {
    /**
     * 当前帧率
     */
    public int currentFps;
    /**
     * 目标帧率
     */
    public int targetFps;
    /**
     * 接收到的帧数
     */
    public int receivedFrames;
    /**
     * 渲染的帧数
     */
    public int renderedFrames;
    /***
     * 丢帧数
     */
    public int droppedFrames;
    /**
     * 丢帧率
     */
    public int dropRate;
    /**
     * 丢帧率百分比
     */
    public float dropRatePercent;
    /**
     * 缓冲队列大小
     */
    public int bufferQueueSize;

    @NonNull
    @Override
    public String toString() {
        return String.format("FPS: %d/%d, Received: %d, Rendered: %d, Dropped: %d (%.1f%%), Buffer: %d",
                currentFps, targetFps, receivedFrames, renderedFrames, droppedFrames, dropRatePercent, bufferQueueSize);
    }
}
