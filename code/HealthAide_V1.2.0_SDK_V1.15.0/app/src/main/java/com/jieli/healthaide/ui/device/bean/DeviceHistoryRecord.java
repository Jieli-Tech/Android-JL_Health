package com.jieli.healthaide.ui.device.bean;

import android.bluetooth.BluetoothDevice;
import android.os.Parcel;
import android.os.Parcelable;

import com.jieli.bluetooth_connect.bean.history.HistoryRecord;
import com.jieli.healthaide.data.constant.Annotations;
import com.jieli.jl_rcsp.constant.StateCode;
import com.jieli.jl_rcsp.model.device.settings.v0.DialExpandInfo;

import org.jetbrains.annotations.NotNull;

import java.util.Objects;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 设备连接记录
 * @since 2021/3/10
 */
public final class DeviceHistoryRecord implements Parcelable {
    private HistoryRecord historyRecord;
    private BluetoothDevice connectedDev;
    private DialExpandInfo dialExpandInfo;
    private String productUrl;

    @Annotations.ConnectionState
    private int status;
    private int battery;
    private int source;
    private String serverId;


    public final static int SOURCE_LOCAL = 0;
    public final static int SOURCE_SERVER = 1;

    public DeviceHistoryRecord(@NotNull HistoryRecord record) {
        setHistoryRecord(record);
    }

    protected DeviceHistoryRecord(Parcel in) {
        historyRecord = in.readParcelable(HistoryRecord.class.getClassLoader());
        connectedDev = in.readParcelable(BluetoothDevice.class.getClassLoader());
        dialExpandInfo = in.readParcelable(DialExpandInfo.class.getClassLoader());
        productUrl = in.readString();
        status = in.readInt();
        battery = in.readInt();
        source = in.readInt();
        serverId = in.readString();
    }

    public static final Creator<DeviceHistoryRecord> CREATOR = new Creator<DeviceHistoryRecord>() {
        @Override
        public DeviceHistoryRecord createFromParcel(Parcel in) {
            return new DeviceHistoryRecord(in);
        }

        @Override
        public DeviceHistoryRecord[] newArray(int size) {
            return new DeviceHistoryRecord[size];
        }
    };

    @NotNull
    public HistoryRecord getHistoryRecord() {
        return historyRecord;
    }

    public DeviceHistoryRecord setHistoryRecord(@NotNull HistoryRecord historyRecord) {
        this.historyRecord = historyRecord;
        return this;
    }

    public BluetoothDevice getConnectedDev() {
        return connectedDev;
    }

    public DeviceHistoryRecord setConnectedDev(BluetoothDevice connectedDev) {
        this.connectedDev = connectedDev;
        return this;
    }

    public DialExpandInfo getDialExpandInfo() {
        return dialExpandInfo;
    }

    public DeviceHistoryRecord setDialExpandInfo(DialExpandInfo dialExpandInfo) {
        this.dialExpandInfo = dialExpandInfo;
        return this;
    }

    @Annotations.ConnectionState
    public int getStatus() {
        return status;
    }

    public DeviceHistoryRecord setStatus(@Annotations.ConnectionState int status) {
        this.status = status;
        return this;
    }

    public int getBattery() {
        return battery;
    }

    public DeviceHistoryRecord setBattery(int battery) {
        this.battery = battery;
        return this;
    }

    public String getProductUrl() {
        return productUrl;
    }

    public DeviceHistoryRecord setProductUrl(String productUrl) {
        this.productUrl = productUrl;
        return this;
    }

    public int getSource() {
        return source;
    }

    public DeviceHistoryRecord setSource(int source) {
        this.source = source;
        return this;
    }

    public String getServerId() {
        return serverId;
    }

    public DeviceHistoryRecord setServerId(String serverId) {
        this.serverId = serverId;
        return this;
    }

    public boolean isConnected() {
        return status == StateCode.CONNECTION_OK;
    }

    public boolean isDisconnected() {
        return status == StateCode.CONNECTION_DISCONNECT;
    }

    public boolean isConnecting() {
        return status == StateCode.CONNECTION_CONNECTING;
    }

    @Override
    public String toString() {
        return "DeviceHistoryRecord{" +
                "historyRecord=" + historyRecord +
                ",\nconnectedDev=" + connectedDev +
                ", dialExpandInfo=" + dialExpandInfo +
                ",\nproductUrl='" + productUrl + '\'' +
                ", serverId='" + serverId + '\'' +
                ",\nstatus=" + StateCode.printConnectionState(status) +
                ", battery=" + battery +
                ", source=" + source +
                '}';
    }

    @Override
    public int describeContents() {
        return 0;
    }

    @Override
    public void writeToParcel(Parcel dest, int flags) {
        dest.writeParcelable(historyRecord, flags);
        dest.writeParcelable(connectedDev, flags);
        dest.writeParcelable(dialExpandInfo, flags);
        dest.writeString(productUrl);
        dest.writeInt(status);
        dest.writeInt(battery);
        dest.writeInt(source);
        dest.writeString(serverId);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        DeviceHistoryRecord record = (DeviceHistoryRecord) o;
        return source == record.source &&
                Objects.equals(historyRecord, record.historyRecord);
    }

    @Override
    public int hashCode() {
        return Objects.hash(historyRecord, source);
    }
}
