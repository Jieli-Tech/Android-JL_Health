package com.jieli.watchtesttool.ui.widget.stream.tool;

import androidx.annotation.NonNull;

import com.jieli.jl_rcsp.constant.RcspConstant;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * StreamStatistics
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/4/30
 * note: 流媒体统计
 */
public class StreamStatistics {

    private static final int STATS_INTERVAL_MS = 1000;

    private final AtomicInteger videoFrameCount = new AtomicInteger(0);
    private final AtomicInteger audioFrameCount = new AtomicInteger(0);
    private final AtomicLong videoBytes = new AtomicLong(0);
    private final AtomicLong audioBytes = new AtomicLong(0);
    private final AtomicLong startTime = new AtomicLong(0);

    private final AtomicInteger videoWidth = new AtomicInteger(0);
    private final AtomicInteger videoHeight = new AtomicInteger(0);
    private final AtomicInteger targetFps = new AtomicInteger(0);
    private final AtomicInteger audioSampleRate = new AtomicInteger(0);
    private final AtomicInteger currentCodec = new AtomicInteger(0);

    private final AtomicInteger decodeTime = new AtomicInteger(0);
    private final AtomicInteger renderTime = new AtomicInteger(0);

    private final AtomicInteger droppedFrames = new AtomicInteger(0);
    private final AtomicInteger receivedFrames = new AtomicInteger(0);
    private final AtomicInteger renderedFrames = new AtomicInteger(0);

    private final AtomicInteger bufferQueueSize = new AtomicInteger(0);

    private long lastCalcTime = 0;
    private int lastVideoCount = 0;
    private int lastDroppedCount = 0;
    private int currentFps = 0;
    private int dropRate = 0;


    /**
     * 重置所有统计数据
     */
    public void reset() {
        videoFrameCount.set(0);
        audioFrameCount.set(0);
        videoBytes.set(0);
        audioBytes.set(0);
        startTime.set(System.currentTimeMillis());
        videoWidth.set(0);
        videoHeight.set(0);
        targetFps.set(0);
        audioSampleRate.set(0);
        currentCodec.set(0);
        decodeTime.set(0);
        renderTime.set(0);
        droppedFrames.set(0);
        receivedFrames.set(0);
        renderedFrames.set(0);
        bufferQueueSize.set(0);
        lastCalcTime = 0;
        lastVideoCount = 0;
        lastDroppedCount = 0;
        currentFps = 0;
        dropRate = 0;
    }

    /**
     * 记录视频帧
     *
     * @param frameSize 帧大小(字节)
     * @param timestamp 时间戳
     */
    public void recordVideoFrame(int frameSize, long timestamp) {
        videoFrameCount.incrementAndGet();
        videoBytes.addAndGet(frameSize);
        calculateFps();
    }

    /**
     * 记录音频帧
     *
     * @param frameSize 帧大小(字节)
     * @param timestamp 时间戳
     */
    public void recordAudioFrame(int frameSize, long timestamp) {
        audioFrameCount.incrementAndGet();
        audioBytes.addAndGet(frameSize);
    }

    /**
     * 记录接收到帧
     */
    public void recordFrameReceived() {
        receivedFrames.incrementAndGet();
    }

    /**
     * 记录丢帧
     *
     * @param count 丢帧数量
     */
    public void recordFrameDropped(int count) {
        droppedFrames.addAndGet(count);
        calculateDropRate();
    }

    /**
     * 记录渲染帧
     */
    public void recordFrameRendered() {
        renderedFrames.incrementAndGet();
    }

    /// 设置参数

    /**
     * 设置视频分辨率
     *
     * @param width  宽度
     * @param height 高度
     */
    public void setVideoResolution(int width, int height) {
        videoWidth.set(width);
        videoHeight.set(height);
    }

    /**
     * 设置目标帧率
     *
     * @param fps 目标帧率
     */
    public void setVideoFps(int fps) {
        targetFps.set(fps);
    }

    /**
     * 设置音频采样率
     */
    public void setAudioSampleRate(int sampleRate) {
        audioSampleRate.set(sampleRate);
    }

    /**
     * 设置当前编码格式
     */
    public void setCurrentCodec(int codec) {
        currentCodec.set(codec);
    }

    /**
     * 设置解码耗时
     *
     * @param timeMs 毫秒
     */
    public void setDecodeTime(int timeMs) {
        decodeTime.set(timeMs);
    }

    /**
     * 设置渲染耗时
     *
     * @param timeMs 毫秒
     */

    public void setRenderTime(int timeMs) {
        renderTime.set(timeMs);
    }

    /**
     * 设置缓冲队列大小
     */
    public void setBufferQueueSize(int size) {
        bufferQueueSize.set(size);
    }

    /**
     * 获取视频帧总数
     */
    public int getVideoFrameCount() {
        return videoFrameCount.get();
    }

    /**
     * 获取音频帧总数
     */
    public int getAudioFrameCount() {
        return audioFrameCount.get();
    }

    /**
     * 获取接收的视频字节数
     */
    public long getVideoBytesReceived() {
        return videoBytes.get();
    }

    /**
     * 获取接收的音频字节数
     */
    public long getAudioBytesReceived() {
        return audioBytes.get();
    }

    /**
     * 获取视频宽度
     */
    public int getVideoWidth() {
        return videoWidth.get();
    }

    /**
     * 获取视频高度
     */
    public int getVideoHeight() {
        return videoHeight.get();
    }

    /**
     * 获取目标帧率
     */
    public int getVideoFps() {
        return targetFps.get();
    }

    /**
     * 获取当前实时帧率
     */
    public int getCurrentFps() {
        return currentFps;
    }

    /**
     * 获取音频采样率
     */
    public int getAudioSampleRate() {
        return audioSampleRate.get();
    }

    /**
     * 获取当前编码格式
     */
    public int getCurrentCodec() {
        return currentCodec.get();
    }

    /**
     * 获取解码耗时(ms)
     */
    public int getDecodeTime() {
        return decodeTime.get();
    }

    /**
     * 获取渲染耗时(ms)
     */
    public int getRenderTime() {
        return renderTime.get();
    }

    /**
     * 获取丢帧总数
     */
    public int getDroppedFrameCount() {
        return droppedFrames.get();
    }

    /**
     * 获取接收帧总数
     */
    public int getReceivedFrameCount() {
        return receivedFrames.get();
    }

    /**
     * 获取渲染帧总数
     */
    public int getRenderedFrameCount() {
        return renderedFrames.get();
    }

    /**
     * 获取丢帧速率(帧/秒)
     */
    public int getDropRate() {
        return dropRate;
    }

    /**
     * 获取缓冲队列大小
     */
    public int getBufferQueueSize() {
        return bufferQueueSize.get();
    }

    /**
     * 获取播放时长(ms)
     */
    public long getDuration() {
        long start = startTime.get();
        return start == 0 ? 0 : System.currentTimeMillis() - start;
    }

    /**
     * 获取丢帧百分比
     *
     * @return 0-100
     */
    public float getDropRatePercent() {
        int received = receivedFrames.get();
        return received == 0 ? 0 : (droppedFrames.get() * 100.0f) / received;
    }

    /**
     * 获取编码格式名称
     *
     * @return "JPEG"/"H264"/"Unknown"
     */
    public String getCodecName() {
        return RcspConstant.printVideoType(currentCodec.get());
    }

    /**
     * 获取视频分辨率字符串
     *
     * @return 如"1920x1080"或"N/A"
     */
    public String getVideoSizeString() {
        int w = videoWidth.get();
        int h = videoHeight.get();
        return (w > 0 && h > 0) ? w + "x" + h : "N/A";
    }

    /**
     * 获取码率字符串
     *
     * @param bytes    字节数
     * @param duration 时长(ms)
     * @return 如"2048 Kbps"或"2 Mbps"
     */
    public String getBitrateString(long bytes, long duration) {
        if (duration <= 0) return "N/A";
        long kbps = (bytes * 8) / duration;
        return kbps > 1024 ? (kbps / 1024) + " Mbps" : kbps + " Kbps";
    }

    /**
     * 获取视频码率字符串
     */
    public String getVideoBitrateString() {
        return getBitrateString(videoBytes.get(), getDuration());
    }

    /**
     * 获取音频码率字符串
     */
    public String getAudioBitrateString() {
        return getBitrateString(audioBytes.get(), getDuration());
    }

    /**
     * 获取播放时长字符串
     *
     * @return 如"02:35"
     */
    public String getDurationString() {
        long seconds = getDuration() / 1000;
        return String.format("%02d:%02d", seconds / 60, seconds % 60);
    }

    /**
     * 获取帧率统计信息
     *
     * @return FrameRateInfo
     */
    @NonNull
    public FrameRateInfo getFrameRateInfo() {
        FrameRateInfo info = new FrameRateInfo();
        info.currentFps = currentFps;
        info.targetFps = targetFps.get();
        info.receivedFrames = receivedFrames.get();
        info.renderedFrames = renderedFrames.get();
        info.droppedFrames = droppedFrames.get();
        info.dropRate = dropRate;
        info.dropRatePercent = getDropRatePercent();
        info.bufferQueueSize = bufferQueueSize.get();
        return info;
    }


    private void calculateFps() {
        long now = System.currentTimeMillis();
        if (lastCalcTime == 0) {
            lastCalcTime = now;
            lastVideoCount = videoFrameCount.get();
            return;
        }

        long elapsed = now - lastCalcTime;
        if (elapsed >= STATS_INTERVAL_MS) {
            int currentCount = videoFrameCount.get();
            currentFps = (int) ((currentCount - lastVideoCount) * 1000 / elapsed);
            lastCalcTime = now;
            lastVideoCount = currentCount;
        }
    }

    private void calculateDropRate() {
        long now = System.currentTimeMillis();
        if (lastCalcTime == 0) {
            lastDroppedCount = droppedFrames.get();
            return;
        }

        long elapsed = now - lastCalcTime;
        if (elapsed >= STATS_INTERVAL_MS) {
            int currentDropped = droppedFrames.get();
            int droppedDelta = currentDropped - lastDroppedCount;
            dropRate = (int) (droppedDelta * 1000 / elapsed);
            lastDroppedCount = currentDropped;
        }
    }
}
