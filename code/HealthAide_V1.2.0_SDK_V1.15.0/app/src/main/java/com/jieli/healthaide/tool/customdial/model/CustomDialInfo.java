package com.jieli.healthaide.tool.customdial.model;

import android.os.Parcel;
import android.os.Parcelable;

import androidx.annotation.IntDef;
import androidx.annotation.NonNull;

import com.jieli.healthaide.util.FormatUtil;
import com.jieli.jl_rcsp.util.RcspUtil;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.util.Objects;

/**
 * @ClassName: CustomDialInfo
 * @Description: 自定义表盘信息
 * @Author: ZhangHuanMing
 * @CreateDate: 2023/10/11 15:27
 */
public class CustomDialInfo implements Parcelable {

    /**
     * 图片资源
     */
    public static final int RESOURCE_TYPE_BITMAP = 0;
    /**
     * GIF相册资源
     */
    public static final int RESOURCE_TYPE_GIF = 1;
    /**
     * GIF视频资源
     */
    public static final int RESOURCE_TYPE_GIF_VIDEO = 2;
    /**
     * 视频资源(AVI、ANI、MP4)
     */
    public static final int RESOURCE_TYPE_VIDEO = 3;

    @Retention(RetentionPolicy.SOURCE)
    @IntDef(value = {
            RESOURCE_TYPE_BITMAP,
            RESOURCE_TYPE_GIF,
            RESOURCE_TYPE_GIF_VIDEO,
            RESOURCE_TYPE_VIDEO,
    })
    public @interface ResourceType {

    }

    /**
     * 打印资源类型
     *
     * @param resourceType int 资源类型
     * @return String 输出信息
     */
    public static String printfResourceType(@ResourceType int resourceType) {
        switch (resourceType) {
            case RESOURCE_TYPE_BITMAP:
                return "RESOURCE_TYPE_BITMAP(0)";
            case RESOURCE_TYPE_GIF:
                return "RESOURCE_TYPE_GIF(1)";
            case RESOURCE_TYPE_GIF_VIDEO:
                return "RESOURCE_TYPE_GIF_VIDEO(2)";
            case RESOURCE_TYPE_VIDEO:
                return "RESOURCE_TYPE_VIDEO(3)";
            default:
                return "Unknown Type : " + RcspUtil.formatInt(resourceType);
        }
    }

    /**
     * 用户Id
     */
    @NonNull
    private String uid;

    /**
     * 设备地址
     */
    @NonNull
    private String mac;

    /**
     * 资源类型
     */
    @ResourceType
    private int resourceType;

    /**
     * 原始资源路径
     * <p>
     *     若{@link #resourceType} 是 {@link #RESOURCE_TYPE_GIF}, 该字段为【文件夹】;<br/>
     *     反之，该字段为【文件】
     * </p>
     */
    private String srcFilePath;

    /**
     * 展示资源路径
     */
    private String displayFilePath;

    /**
     * 表盘背景文件路径
     */
    private String binFilePath;

    /**
     * 表盘背景文件CRC
     */
    private short binFileCrc;

    /**
     * 视频开始时间戳(单位: 毫秒)
     */
    private long startTime;

    /**
     * 文件持续时长(单位:毫秒)
     */
    private long duration;

    /**
     * 上一次使用时间
     */
    private long updateTime;


    public CustomDialInfo() {
        this("", "", RESOURCE_TYPE_BITMAP, "", "", "", (short) 0, 0, 0, 0);
    }

    public CustomDialInfo(@NonNull String uid, @NonNull String mac, @ResourceType int resourceType,
                          String srcFilePath, String displayFilePath, String binFilePath,
                          short binFileCrc, long startTime, long duration, long updateTime) {
        this.uid = uid;
        this.mac = mac;
        this.resourceType = resourceType;
        this.srcFilePath = srcFilePath;
        this.displayFilePath = displayFilePath;
        this.binFilePath = binFilePath;
        this.binFileCrc = binFileCrc;
        this.startTime = startTime;
        this.duration = duration;
        this.updateTime = updateTime;
    }

    protected CustomDialInfo(Parcel in) {
        uid = Objects.requireNonNull(in.readString());
        mac = Objects.requireNonNull(in.readString());
        resourceType = in.readInt();
        srcFilePath = in.readString();
        displayFilePath = in.readString();
        binFilePath = in.readString();
        binFileCrc = (short) in.readInt();
        startTime = in.readLong();
        duration = in.readLong();
        updateTime = in.readLong();
    }

    public static final Creator<CustomDialInfo> CREATOR = new Creator<CustomDialInfo>() {
        @Override
        public CustomDialInfo createFromParcel(Parcel in) {
            return new CustomDialInfo(in);
        }

        @Override
        public CustomDialInfo[] newArray(int size) {
            return new CustomDialInfo[size];
        }
    };

    @Override
    public int describeContents() {
        return 0;
    }

    @Override
    public void writeToParcel(@NonNull Parcel dest, int flags) {
        dest.writeString(uid);
        dest.writeString(mac);
        dest.writeInt(resourceType);
        dest.writeString(srcFilePath);
        dest.writeString(displayFilePath);
        dest.writeString(binFilePath);
        dest.writeInt(binFileCrc);
        dest.writeLong(startTime);
        dest.writeLong(duration);
        dest.writeLong(updateTime);
    }

    @NonNull
    public String getUid() {
        return uid;
    }

    public CustomDialInfo setUid(@NonNull String uid) {
        this.uid = uid;
        return this;
    }

    @NonNull
    public String getMac() {
        return mac;
    }

    public CustomDialInfo setMac(@NonNull String mac) {
        this.mac = mac;
        return this;
    }

    @ResourceType
    public int getResourceType() {
        return resourceType;
    }

    public CustomDialInfo setResourceType(@ResourceType int resourceType) {
        this.resourceType = resourceType;
        return this;
    }

    public String getSrcFilePath() {
        return srcFilePath;
    }

    public CustomDialInfo setSrcFilePath(String srcFilePath) {
        this.srcFilePath = srcFilePath;
        return this;
    }

    public String getDisplayFilePath() {
        return displayFilePath;
    }

    public CustomDialInfo setDisplayFilePath(String displayFilePath) {
        this.displayFilePath = displayFilePath;
        return this;
    }

    public String getBinFilePath() {
        return binFilePath;
    }

    public CustomDialInfo setBinFilePath(String binFilePath) {
        this.binFilePath = binFilePath;
        return this;
    }

    public short getBinFileCrc() {
        return binFileCrc;
    }

    public CustomDialInfo setBinFileCrc(short binFileCrc) {
        this.binFileCrc = binFileCrc;
        return this;
    }

    public long getStartTime() {
        return startTime;
    }

    public CustomDialInfo setStartTime(long startTime) {
        this.startTime = startTime;
        return this;
    }

    public long getDuration() {
        return duration;
    }

    public CustomDialInfo setDuration(long duration) {
        this.duration = duration;
        return this;
    }

    public long getUpdateTime() {
        return updateTime;
    }

    public CustomDialInfo setUpdateTime(long updateTime) {
        this.updateTime = updateTime;
        return this;
    }

    public CustomDialInfo cloneMySelf() {
        return new CustomDialInfo(uid, mac, resourceType, srcFilePath, displayFilePath,
                binFilePath, binFileCrc, startTime, duration, updateTime);
    }

    @Override
    public boolean equals(Object o) {
        if (o == null || getClass() != o.getClass()) return false;
        CustomDialInfo dialInfo = (CustomDialInfo) o;
        return resourceType == dialInfo.resourceType && Objects.equals(uid, dialInfo.uid)
                && Objects.equals(mac, dialInfo.mac) && Objects.equals(srcFilePath, dialInfo.srcFilePath);
    }

    @Override
    public int hashCode() {
        return Objects.hash(uid, mac, resourceType, srcFilePath);
    }

    @Override
    public String toString() {
        return "CustomDialInfo{" +
                "uid='" + uid + '\'' +
                ", mac='" + mac + '\'' +
                ", resourceType=" + printfResourceType(resourceType) +
                ",\nsrcFilePath='" + srcFilePath + '\'' +
                ",\ndisplayFilePath='" + displayFilePath + '\'' +
                ",\nbinFilePath='" + binFilePath + '\'' +
                ", binFileCrc=" + RcspUtil.formatInt(binFileCrc) +
                ", startTime=" + startTime +
                ", duration=" + duration +
                ",\nupdateTime=" + FormatUtil.formatterTime(updateTime) +
                '}';
    }
}
