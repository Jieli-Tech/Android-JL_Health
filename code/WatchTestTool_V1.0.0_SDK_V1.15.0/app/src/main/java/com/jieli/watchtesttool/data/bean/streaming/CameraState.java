package com.jieli.watchtesttool.data.bean.streaming;

import android.os.Parcel;

import androidx.annotation.NonNull;

import com.jieli.jl_rcsp.constant.RcspConstant;
import com.jieli.jl_rcsp.model.command.streaming.peripheral.PeripheralInfo;

/**
 * CameraState
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/4/20
 * note: 摄像头状态
 */
public class CameraState extends PeripheralState {

    /**
     * 编码格式
     */
    private int codec;
    /**
     * 帧率
     */
    private int fps;

    public CameraState(@NonNull PeripheralInfo info) {
        super(info);
    }

    public int getCodec() {
        return codec;
    }

    public CameraState setCodec(int codec) {
        this.codec = codec;
        return this;
    }

    public int getFps() {
        return fps;
    }

    public CameraState setFps(int fps) {
        this.fps = fps;
        return this;
    }

    @Override
    public String toString() {
        return "CameraState{" +
                "info=" + getInfo() +
                ", state=" + getState() +
                ", codec=" + RcspConstant.printVideoType(codec) +
                ", fps=" + fps +
                '}';
    }

    @Override
    public int describeContents() {
        return 0;
    }

    @Override
    public void writeToParcel(Parcel dest, int flags) {
        super.writeToParcel(dest, flags);
        dest.writeInt(this.codec);
        dest.writeInt(this.fps);
    }

    protected CameraState(Parcel in) {
        super(in);
        this.codec = in.readInt();
        this.fps = in.readInt();
    }

    public static final Creator<CameraState> CREATOR = new Creator<CameraState>() {
        @Override
        public CameraState createFromParcel(Parcel source) {
            return new CameraState(source);
        }

        @Override
        public CameraState[] newArray(int size) {
            return new CameraState[size];
        }
    };
}
