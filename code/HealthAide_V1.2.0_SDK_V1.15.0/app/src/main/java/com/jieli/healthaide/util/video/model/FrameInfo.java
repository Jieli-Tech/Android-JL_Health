package com.jieli.healthaide.util.video.model;

import android.graphics.Bitmap;
import android.text.TextUtils;

/**
 * FrameInfo
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/3/4
 * note: 视频帧信息
 */
public class FrameInfo {

    /**
     * 时间戳(单位: 毫秒)
     */
    private final long timestamp;
    /**
     * 帧间隔时长(单位: 毫秒)
     */
    private final long interval;

    /**
     * 是否是关键帧
     */
    private final boolean isKeyFrame;

    /**
     * 提取出的图片
     * <p>
     * 如果该字段为null，说明图片已被保存
     * </p>
     */
    private Bitmap bitmap;

    /**
     * 图片保存路径
     * <p>
     * 如果该字段有值，说明Bitmap已被回收
     * </p>
     */
    private String filePath;

    public FrameInfo(long timestamp, long interval, boolean isKeyFrame, Bitmap bitmap) {
        this.timestamp = timestamp;
        this.interval = interval;
        this.isKeyFrame = isKeyFrame;
        this.bitmap = bitmap;
    }

    public long getTimestamp() {
        return timestamp;
    }

    public long getInterval() {
        return interval;
    }

    public boolean isKeyFrame() {
        return isKeyFrame;
    }

    public Bitmap getBitmap() {
        return bitmap;
    }

    public String getFilePath() {
        return filePath;
    }

    public void setFilePath(String filePath) {
        this.filePath = filePath;
        if (!TextUtils.isEmpty(filePath)) {
            if (null != bitmap && !bitmap.isRecycled()) {
                bitmap.recycle();
                bitmap = null;
            }
        }
    }

    @Override
    public String toString() {
        return "FrameInfo{" +
                "timestamp=" + timestamp +
                ", interval=" + interval +
                ", isKeyFrame=" + isKeyFrame +
                ", bitmap=" + bitmap +
                ", filePath='" + filePath + '\'' +
                '}';
    }
}
