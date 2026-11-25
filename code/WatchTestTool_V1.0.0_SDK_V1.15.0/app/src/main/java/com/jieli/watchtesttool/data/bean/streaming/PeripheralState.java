package com.jieli.watchtesttool.data.bean.streaming;

import android.os.Parcelable;

import androidx.annotation.NonNull;

import com.jieli.jl_rcsp.model.command.streaming.peripheral.PeripheralInfo;

import java.util.Objects;

/**
 * PeripheralState
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/4/20
 * note: 外设状态
 */
public class PeripheralState implements Parcelable {

    /**
     * 外设信息
     */
    @NonNull
    private final PeripheralInfo info;
    /**
     * 播放状态
     */
    private int state;
    /**
     * 传输会议ID
     */
    private int index;
    /**
     * 是否正在录像
     */
    private boolean isRecording;

    public PeripheralState(@NonNull PeripheralInfo info) {
        this.info = info;
    }

    @NonNull
    public PeripheralInfo getInfo() {
        return info;
    }

    public int getState() {
        return state;
    }

    public PeripheralState setState(int state) {
        this.state = state;
        return this;
    }

    public int getIndex() {
        return index;
    }

    public PeripheralState setIndex(int index) {
        this.index = index;
        return this;
    }

    public boolean isRecording() {
        return isRecording;
    }

    public PeripheralState setRecording(boolean recording) {
        isRecording = recording;
        return this;
    }

    @Override
    public String toString() {
        return "PeripheralState{" +
                "info=" + info +
                ", state=" + state +
                ", index=" + index +
                ", isRecording=" + isRecording +
                '}';
    }

    @Override
    public int describeContents() {
        return 0;
    }

    @Override
    public void writeToParcel(android.os.Parcel dest, int flags) {
        dest.writeParcelable(this.info, flags);
        dest.writeInt(this.state);
    }

    protected PeripheralState(android.os.Parcel in) {
        this.info = Objects.requireNonNull(in.readParcelable(PeripheralInfo.class.getClassLoader()));
        this.state = in.readInt();
    }

    public static final Creator<PeripheralState> CREATOR = new Creator<PeripheralState>() {
        @Override
        public PeripheralState createFromParcel(android.os.Parcel source) {
            return new PeripheralState(source);
        }

        @Override
        public PeripheralState[] newArray(int size) {
            return new PeripheralState[size];
        }
    };
}
