package com.jieli.healthaide.util.video.model;

import android.text.TextUtils;

import androidx.annotation.NonNull;

/**
 * ConvertGifConfig
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/3/14
 * note: 视频转码GIF配置
 */
public class ConvertGifConfig {
    /**
     * 输入视频文件路径
     */
    @NonNull
    private final String videoPath;
    /**
     * 输出GIF文件路径
     */
    @NonNull
    private final String outputGifPath;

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
    /**
     * 持续时长
     */
    private float duration = 0f;

    public ConvertGifConfig(@NonNull String videoPath, @NonNull String outputGifPath) {
        this.videoPath = videoPath;
        this.outputGifPath = outputGifPath;
    }

    @NonNull
    public String getVideoPath() {
        return videoPath;
    }

    @NonNull
    public String getOutputGifPath() {
        return outputGifPath;
    }

    public int getTargetWidth() {
        return targetWidth;
    }

    public ConvertGifConfig setTargetWidth(int targetWidth) {
        this.targetWidth = targetWidth;
        return this;
    }

    public int getTargetHeight() {
        return targetHeight;
    }

    public ConvertGifConfig setTargetHeight(int targetHeight) {
        this.targetHeight = targetHeight;
        return this;
    }

    public int getFrameRate() {
        return frameRate;
    }

    public ConvertGifConfig setFrameRate(int frameRate) {
        this.frameRate = frameRate;
        return this;
    }

    public float getDuration() {
        return duration;
    }

    public ConvertGifConfig setDuration(float duration) {
        this.duration = duration;
        return this;
    }

    public String buildCommand() {
        StringBuffer cmdBuilder = new StringBuffer();
        // 输入文件
        cmdBuilder.append("-i ").append(videoPath).append(" ");
        // 持续时长(-t)
        if (duration > 0) {
            cmdBuilder.append("-t ").append(duration).append(" ");
        }
        StringBuffer filterBuilder = new StringBuffer();
        if (frameRate > 0) {
            int rate = Math.min(frameRate, 15); //GIF最高帧率不能超过15
            filterBuilder.append("\"fps=").append(rate);
        }
        if (targetWidth > 0 && targetHeight > 0) {
            if (filterBuilder.length() > 0) {
                filterBuilder.append(",");
            } else {
                filterBuilder.append("\"");
            }
            filterBuilder.append("scale=").append(targetWidth).append(":").append(targetHeight).append(":flags=lanczos");
        }
        if (filterBuilder.length() > 0) {
            filterBuilder.append("\"");
        }
        String filter = filterBuilder.toString();
        if (!TextUtils.isEmpty(filter)) {
            cmdBuilder.append("-vf ").append(filter).append(" ");
        }
        // 覆盖输出文件
        cmdBuilder.append("-y ");
        // 输出路径
        cmdBuilder.append(outputGifPath);
        return cmdBuilder.toString();
    }

    @Override
    public String toString() {
        return "ConvertGifConfig{" +
                "videoPath='" + videoPath + '\'' +
                ",\noutputGifPath='" + outputGifPath + '\'' +
                ",\ntargetWidth=" + targetWidth +
                ", targetHeight=" + targetHeight +
                ", frameRate=" + frameRate +
                '}';
    }
}
