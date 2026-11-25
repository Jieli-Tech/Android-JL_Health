package com.jieli.watchtesttool.data.bean.streaming;

import android.os.Parcel;

import androidx.annotation.NonNull;

import com.jieli.jl_rcsp.constant.RcspConstant;
import com.jieli.jl_rcsp.model.command.streaming.peripheral.PeripheralInfo;

/**
 * MicState
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/4/20
 * note: 麦克风状态
 */
public class MicState extends PeripheralState {

    /**
     * 编码算法
     */
    private int audioType = -1;
    /**
     * 采样率
     */
    private int sampleRate;

    public MicState(@NonNull PeripheralInfo info) {
        super(info);
    }

    public int getAudioType() {
        return audioType;
    }

    public MicState setAudioType(int audioType) {
        this.audioType = audioType;
        return this;
    }

    public int getSampleRate() {
        return sampleRate;
    }

    public MicState setSampleRate(int sampleRate) {
        this.sampleRate = sampleRate;
        return this;
    }

    @Override
    public String toString() {
        return "MicState{" +
                "info=" + getInfo() +
                ", state=" + getState() +
                ", audioType=" + RcspConstant.printAudioType(audioType) +
                ", sampleRate=" + sampleRate +
                '}';
    }


    @Override
    public int describeContents() {
        return 0;
    }

    @Override
    public void writeToParcel(Parcel dest, int flags) {
        super.writeToParcel(dest, flags);
        dest.writeInt(this.audioType);
        dest.writeInt(this.sampleRate);
    }

    protected MicState(Parcel in) {
        super(in);
        this.audioType = in.readInt();
        this.sampleRate = in.readInt();
    }

    public static final Creator<MicState> CREATOR = new Creator<MicState>() {
        @Override
        public MicState createFromParcel(Parcel source) {
            return new MicState(source);
        }

        @Override
        public MicState[] newArray(int size) {
            return new MicState[size];
        }
    };
}
