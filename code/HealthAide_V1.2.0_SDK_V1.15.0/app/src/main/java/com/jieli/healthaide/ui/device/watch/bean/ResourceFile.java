package com.jieli.healthaide.ui.device.watch.bean;

import android.os.Parcel;
import android.os.Parcelable;

import androidx.annotation.NonNull;

import com.jieli.healthaide.util.FileUtil;

import java.io.File;
import java.util.Objects;

/**
 * ResourceFile
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/2/5
 * note: 资源文件
 */
public class ResourceFile implements Parcelable {
    /**
     * 文件路径
     */
    @NonNull
    private final String filePath;
    /**
     * 文件名称
     */
    @NonNull
    private final String fileName;
    /**
     * 文件大小
     */
    private long fileSize;
    /**
     * 资源类型
     */
    private int resourceType;

    public ResourceFile(@NonNull String filePath) {
        this.filePath = filePath;
        File file = new File(filePath);
        if (file.exists()) {
            this.fileName = file.getName();
            this.fileSize = file.length();
        } else {
            this.fileName = FileUtil.getFileNameByPath(filePath);
            this.fileSize = 0;
        }
    }

    protected ResourceFile(Parcel in) {
        filePath = Objects.requireNonNull(in.readString());
        fileName = Objects.requireNonNull(in.readString());
        fileSize = in.readLong();
        resourceType = in.readInt();
    }

    @Override
    public void writeToParcel(Parcel dest, int flags) {
        dest.writeString(filePath);
        dest.writeString(fileName);
        dest.writeLong(fileSize);
        dest.writeInt(resourceType);
    }

    @Override
    public int describeContents() {
        return 0;
    }

    public static final Creator<ResourceFile> CREATOR = new Creator<ResourceFile>() {
        @Override
        public ResourceFile createFromParcel(Parcel in) {
            return new ResourceFile(in);
        }

        @Override
        public ResourceFile[] newArray(int size) {
            return new ResourceFile[size];
        }
    };

    @NonNull
    public String getFilePath() {
        return filePath;
    }

    @NonNull
    public String getFileName() {
        return fileName;
    }

    public long getFileSize() {
        return fileSize;
    }

    public void setFileSize(long fileSize) {
        this.fileSize = fileSize;
    }

    public int getResourceType() {
        return resourceType;
    }

    public void setResourceType(int resourceType) {
        this.resourceType = resourceType;
    }

    public boolean isGif() {
        return FileUtil.isGif(filePath);
    }
}
