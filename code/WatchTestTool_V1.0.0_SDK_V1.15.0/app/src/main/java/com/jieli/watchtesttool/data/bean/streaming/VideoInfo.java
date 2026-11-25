package com.jieli.watchtesttool.data.bean.streaming;

import androidx.annotation.NonNull;

/**
 * VideoInfo
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/5/28 14:42
 * note: 视频信息
 */
public class VideoInfo {

    /**
     * 视频路径
     */
    @NonNull
    private final String filePath;
    /**
     * 容器格式，如 "mov,mp4,m4a,3gp,3g2,mj2"
     */
    private String formatName;
    /**
     * 时长（秒）
     */
    private double duration;
    /**
     * 总比特率 (bps)
     */
    private long bitRate;
    /**
     * 视频流索引
     */
    private int videoStreamIndex;
    /**
     * 视频编码，如 "h264", "mpeg4"
     */
    private String videoCodec;
    /**
     * 分辨率-宽度
     */
    private int width;
    /**
     * 分辨率-高度
     */
    private int height;
    /**
     * 平均帧率
     */
    private double fps;
    /**
     * 像素格式，如 "yuvj422p"
     */
    private String pixelFormat;
    /**
     * 视频流比特率 (bps)
     */
    private long videoBitRate;
    /**
     * 音频流索引
     */
    private int audioStreamIndex;
    /**
     * 音频编码，如 "aac", "mp3"
     */
    private String audioCodec;
    /**
     * 采样率 (Hz)
     */
    private int sampleRate;
    /**
     * 声道数
     */
    private int channels;

    public VideoInfo(@NonNull String filePath) {
        this.filePath = filePath;
    }

    @NonNull
    public String getFilePath() {
        return filePath;
    }

    public String getFormatName() {
        return formatName;
    }

    public VideoInfo setFormatName(String formatName) {
        this.formatName = formatName;
        return this;
    }

    public double getDuration() {
        return duration;
    }

    public VideoInfo setDuration(double duration) {
        this.duration = duration;
        return this;
    }

    public long getBitRate() {
        return bitRate;
    }

    public VideoInfo setBitRate(long bitRate) {
        this.bitRate = bitRate;
        return this;
    }

    public int getVideoStreamIndex() {
        return videoStreamIndex;
    }

    public VideoInfo setVideoStreamIndex(int videoStreamIndex) {
        this.videoStreamIndex = videoStreamIndex;
        return this;
    }

    public String getVideoCodec() {
        return videoCodec;
    }

    public VideoInfo setVideoCodec(String videoCodec) {
        this.videoCodec = videoCodec;
        return this;
    }

    public int getWidth() {
        return width;
    }

    public VideoInfo setWidth(int width) {
        this.width = width;
        return this;
    }

    public int getHeight() {
        return height;
    }

    public VideoInfo setHeight(int height) {
        this.height = height;
        return this;
    }

    public double getFps() {
        return fps;
    }

    public VideoInfo setFps(double fps) {
        this.fps = fps;
        return this;
    }

    public String getPixelFormat() {
        return pixelFormat;
    }

    public VideoInfo setPixelFormat(String pixelFormat) {
        this.pixelFormat = pixelFormat;
        return this;
    }

    public long getVideoBitRate() {
        return videoBitRate;
    }

    public VideoInfo setVideoBitRate(long videoBitRate) {
        this.videoBitRate = videoBitRate;
        return this;
    }

    public int getAudioStreamIndex() {
        return audioStreamIndex;
    }

    public VideoInfo setAudioStreamIndex(int audioStreamIndex) {
        this.audioStreamIndex = audioStreamIndex;
        return this;
    }

    public String getAudioCodec() {
        return audioCodec;
    }

    public VideoInfo setAudioCodec(String audioCodec) {
        this.audioCodec = audioCodec;
        return this;
    }

    public int getSampleRate() {
        return sampleRate;
    }

    public VideoInfo setSampleRate(int sampleRate) {
        this.sampleRate = sampleRate;
        return this;
    }

    public int getChannels() {
        return channels;
    }

    public VideoInfo setChannels(int channels) {
        this.channels = channels;
        return this;
    }

    @Override
    public String toString() {
        return "VideoInfo{" +
                "filePath='" + filePath + '\'' +
                ",\nformatName='" + formatName + '\'' +
                ", duration=" + duration +
                ", bitRate=" + bitRate +
                ", videoStreamIndex=" + videoStreamIndex +
                ",\nvideoCodec='" + videoCodec + '\'' +
                ", width=" + width +
                ", height=" + height +
                ", fps=" + fps +
                ", pixelFormat='" + pixelFormat + '\'' +
                ", videoBitRate=" + videoBitRate +
                ",\naudioStreamIndex=" + audioStreamIndex +
                ", audioCodec='" + audioCodec + '\'' +
                ", sampleRate=" + sampleRate +
                ", channels=" + channels +
                '}';
    }
}
