package com.jieli.healthaide.util.video.model;

import androidx.annotation.NonNull;

import com.jieli.jl_rcsp.util.RcspUtil;

import java.util.Locale;

/**
 * VideoTrimConfig
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/3/4
 * note: 截取视频配置
 */
public class VideoTrimConfig {

    /**
     * 将秒数转换为 HH:MM:SS.ms 格式
     */
    public static String formatTime(double seconds) {
        long hours = (long) (seconds / 3600);
        long minutes = (long) ((seconds % 3600) / 60);
        double secs = seconds % 60;
        return String.format(Locale.US, "%02d:%02d:%06.3f", hours, minutes, secs);
    }


    /**
     * 输入视频路径
     */
    @NonNull
    private final String inputPath;
    /**
     * 输出视频路径
     */
    @NonNull
    private final String outputPath;

    /// 截取时间区域
    /**
     * 开始时间戳(单位: 秒)
     */
    private double startTime;
    /**
     * 结束时间戳(单位: 秒)
     */
    private double endTime;

    /**
     * 目标宽度
     */
    private int targetWidth;
    /**
     * 目标高度
     */
    private int targetHeight;

    /**
     * 帧率
     */
    private int frameRate = 0;

    /// 质量配置
    /**
     * 质量控制值
     */
    private int qualityValue = 8;

    public VideoTrimConfig(@NonNull String inputPath, @NonNull String outputPath) {
        this.inputPath = inputPath;
        this.outputPath = outputPath;
    }

    @NonNull
    public String getInputPath() {
        return inputPath;
    }

    @NonNull
    public String getOutputPath() {
        return outputPath;
    }

    public double getStartTime() {
        return startTime;
    }

    public VideoTrimConfig setStartTime(double startTime) {
        this.startTime = startTime;
        return this;
    }

    public double getEndTime() {
        return endTime;
    }

    public VideoTrimConfig setEndTime(double endTime) {
        this.endTime = endTime;
        return this;
    }


    public int getTargetWidth() {
        return targetWidth;
    }

    public VideoTrimConfig setTargetWidth(int targetWidth) {
        this.targetWidth = targetWidth;
        return this;
    }

    public int getTargetHeight() {
        return targetHeight;
    }

    public VideoTrimConfig setTargetHeight(int targetHeight) {
        this.targetHeight = targetHeight;
        return this;
    }

    public int getFrameRate() {
        return frameRate;
    }

    public VideoTrimConfig setFrameRate(int frameRate) {
        this.frameRate = frameRate;
        return this;
    }

    public int getQualityValue() {
        return qualityValue;
    }

    public VideoTrimConfig setQualityValue(int qualityValue) {
        this.qualityValue = qualityValue;
        return this;
    }

    public double getDuration() {
        return endTime - startTime;
    }

    public String buildCommand() {
        StringBuffer cmdBuilder = new StringBuffer();
        // 输入文件
        cmdBuilder.append("-i ").append(inputPath).append(" ");
        // 时间裁剪参数 (-ss 和 -t)
        cmdBuilder.append("-ss ").append(formatTime(startTime)).append(" ");
        cmdBuilder.append("-t ").append(formatTime(getDuration())).append(" ");
        // 构建视频滤镜链 (-vf)
        if (targetWidth > 0 && targetHeight > 0) {
            // 确保宽高是偶数 (H.264/H.265 要求)
            int w = (targetWidth / 2) * 2;
            int h = (targetHeight / 2) * 2;

            //铺满，有变形的问题
            String filter = w <= h ? "scale=" + w + ":-1" + ":flags=lanczos"
                    : "scale=-1:" + h + ":flags=lanczos";
            //居中, 有黑边的问题
            String filter2 = "scale=" + w + ":" + h + ":force_original_aspect_ratio=decrease:flags=lanczos," +
                    "pad=" + w + ":" + h + ":(ow-iw)/2:(oh-ih)/2";
            //先居中裁剪，再缩放比例
            double rateWH = (double) w / h;
            double rateHW = (double) h / w;
            String filter3 = RcspUtil.formatString("crop='if(gt(iw/ih,%f),ih*%f,iw):if(gt(iw/ih,%f),ih,iw*%f):(iw-ow)/2:(ih-oh)/2',scale=%d:%d:flags=lanczos",
                    rateWH, rateWH, rateWH, rateHW, w, h);
            cmdBuilder.append("-vf \"").append(filter3).append("\" ");
        }
        // 帧率设置
        if (frameRate > 0) {
            cmdBuilder.append("-r ").append(frameRate).append(" ");
        }
        // 质量设置
        if (qualityValue >= 2 && qualityValue <= 31) {
            cmdBuilder.append("-c:v mpeg4 ");
            cmdBuilder.append("-q:v ").append(qualityValue).append(" ");
        }

        // 音频处理 (直接复制，不重新编码)
        cmdBuilder.append("-c:a copy ");
        cmdBuilder.append("-pix_fmt yuv420p ");
        // 覆盖输出文件
        cmdBuilder.append("-y ");
        // 输出路径
        cmdBuilder.append(outputPath);
        return cmdBuilder.toString();
    }

    @Override
    public String toString() {
        return "VideoTrimConfig{" +
                "inputPath='" + inputPath + '\'' +
                ",\noutputPath='" + outputPath + '\'' +
                ",\nstartTime=" + startTime +
                ", endTime=" + endTime +
                ", targetWidth=" + targetWidth +
                ", targetHeight=" + targetHeight +
                ", frameRate=" + frameRate +
                ", qualityValue=" + qualityValue +
                '}';
    }
}
