package com.jieli.watchtesttool.ui.settings;

import com.jieli.watchtesttool.tool.config.ConfigHelper;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 应用配置快照
 * @since 2026/10/20
 */
public class ConfigState {
    private boolean sppConnectWay;
    private int bleMtu;
    private boolean filterDevice;
    private boolean useDeviceAuth;
    private boolean watchMode;
    private boolean stressTestMode;
    private boolean testRecord;

    public static ConfigState from(ConfigHelper helper) {
        ConfigState state = new ConfigState();
        state.setSppConnectWay(helper.isSPPConnectWay());
        state.setBleMtu(helper.getBleMtu());
        state.setFilterDevice(helper.isFilterDevice());
        state.setUseDeviceAuth(helper.isUseDeviceAuth());
        state.setWatchMode(helper.isWatchMode());
        state.setStressTestMode(helper.isStressTestMode());
        state.setTestRecord(helper.isTestRecord());
        return state;
    }

    public boolean isSppConnectWay() {
        return sppConnectWay;
    }

    public ConfigState setSppConnectWay(boolean sppConnectWay) {
        this.sppConnectWay = sppConnectWay;
        return this;
    }

    public int getBleMtu() {
        return bleMtu;
    }

    public ConfigState setBleMtu(int bleMtu) {
        this.bleMtu = bleMtu;
        return this;
    }

    public boolean isFilterDevice() {
        return filterDevice;
    }

    public ConfigState setFilterDevice(boolean filterDevice) {
        this.filterDevice = filterDevice;
        return this;
    }

    public boolean isUseDeviceAuth() {
        return useDeviceAuth;
    }

    public ConfigState setUseDeviceAuth(boolean useDeviceAuth) {
        this.useDeviceAuth = useDeviceAuth;
        return this;
    }

    public boolean isWatchMode() {
        return watchMode;
    }

    public ConfigState setWatchMode(boolean watchMode) {
        this.watchMode = watchMode;
        return this;
    }

    public boolean isStressTestMode() {
        return stressTestMode;
    }

    public ConfigState setStressTestMode(boolean stressTestMode) {
        this.stressTestMode = stressTestMode;
        return this;
    }

    public boolean isTestRecord() {
        return testRecord;
    }

    public ConfigState setTestRecord(boolean testRecord) {
        this.testRecord = testRecord;
        return this;
    }
}
