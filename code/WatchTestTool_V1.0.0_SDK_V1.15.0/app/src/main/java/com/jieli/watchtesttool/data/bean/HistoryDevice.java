package com.jieli.watchtesttool.data.bean;

import android.bluetooth.BluetoothDevice;
import android.text.TextUtils;

import com.jieli.bluetooth_connect.bean.history.HistoryRecord;
import com.jieli.jl_rcsp.constant.StateCode;
import com.jieli.watchtesttool.util.AppUtil;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 历史设备
 * @since 2026/10/20
 */
public class HistoryDevice {
    private final HistoryRecord record;
    private final BluetoothDevice device;

    private int connection = StateCode.CONNECTION_DISCONNECT;
    /**
     * 是否在附近（本次扫描中发现）
     */
    private boolean nearby;

    public HistoryDevice(HistoryRecord record) {
        this.record = record;
        this.device = AppUtil.getRemoteDevice(record.getAddress());
    }

    public HistoryRecord getRecord() {
        return record;
    }

    public BluetoothDevice getDevice() {
        return device;
    }

    public int getConnection() {
        return connection;
    }

    public HistoryDevice setConnection(int connection) {
        this.connection = connection;
        return this;
    }

    public boolean isNearby() {
        return nearby;
    }

    public HistoryDevice setNearby(boolean nearby) {
        this.nearby = nearby;
        return this;
    }

    public String getAddress() {
        return record.getAddress();
    }

    public String getDisplayName() {
        String name = record.getName();
        if (TextUtils.isEmpty(name)) {
            name = getAddress();
        }
        return name;
    }

    public boolean isMatchAddress(String address) {
        return null != address && (address.equalsIgnoreCase(record.getAddress())
                || address.equalsIgnoreCase(record.getBleAddress())
                || address.equalsIgnoreCase(record.getClassicAddress()));
    }
}
