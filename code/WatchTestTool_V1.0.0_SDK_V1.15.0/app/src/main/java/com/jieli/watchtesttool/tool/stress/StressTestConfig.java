package com.jieli.watchtesttool.tool.stress;

import java.util.ArrayList;
import java.util.List;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 压测用例配置（按设备地址保存/导入/导出）
 * @since 2026/10/21
 */
public class StressTestConfig {

    public static final int VERSION = 1;
    public static final int DEFAULT_INTERVAL_MS = 3000;
    public static final int DEFAULT_ROUNDS = 1;
    public static final int MAX_ROUNDS = 999;

    private int version = VERSION;
    private String deviceAddress = "";
    private String deviceName = "";
    private int intervalMs = DEFAULT_INTERVAL_MS;
    private int rounds = DEFAULT_ROUNDS;
    private List<StressTestConfigItem> items = new ArrayList<>();

    public StressTestConfig() {
    }

    public int getVersion() {
        return version;
    }

    public void setVersion(int version) {
        this.version = version;
    }

    public String getDeviceAddress() {
        return deviceAddress;
    }

    public void setDeviceAddress(String deviceAddress) {
        this.deviceAddress = null == deviceAddress ? "" : deviceAddress;
    }

    public String getDeviceName() {
        return deviceName;
    }

    public void setDeviceName(String deviceName) {
        this.deviceName = null == deviceName ? "" : deviceName;
    }

    public int getIntervalMs() {
        return Math.max(0, intervalMs);
    }

    public void setIntervalMs(int intervalMs) {
        this.intervalMs = Math.max(0, intervalMs);
    }

    public int getRounds() {
        return Math.max(1, Math.min(MAX_ROUNDS, rounds));
    }

    public void setRounds(int rounds) {
        this.rounds = Math.max(1, Math.min(MAX_ROUNDS, rounds));
    }

    public List<StressTestConfigItem> getItems() {
        return null == items ? new ArrayList<>() : new ArrayList<>(items);
    }

    public void setItems(List<StressTestConfigItem> items) {
        this.items = null == items ? new ArrayList<>() : new ArrayList<>(items);
    }

    public boolean isEmpty() {
        return null == items || items.isEmpty();
    }
}
