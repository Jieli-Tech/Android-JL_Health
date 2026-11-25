package com.jieli.watchtesttool.ui.settings;

import android.bluetooth.BluetoothDevice;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.jieli.bluetooth_connect.bean.history.HistoryRecord;
import com.jieli.bluetooth_connect.impl.BluetoothManager;
import com.jieli.bluetooth_connect.util.JL_Log;
import com.jieli.watchtesttool.WatchApplication;
import com.jieli.watchtesttool.tool.bluetooth.BluetoothHelper;
import com.jieli.watchtesttool.tool.config.ConfigHelper;
import com.jieli.watchtesttool.tool.watch.WatchManager;

import java.util.List;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 设置页逻辑：配置读写
 * @since 2026/10/20
 */
public class SettingsViewModel extends ViewModel {
    private final static String TAG = "SettingsViewModel";

    private final ConfigHelper mConfigHelper = ConfigHelper.getInstance();
    private final Object mSaveLock = new Object();

    /**
     * 保存结果
     */
    public final MutableLiveData<SaveResult> mSaveResultMLD = new MutableLiveData<>();

    private volatile boolean isSaving;
    /**
     * 保存过程中产生的待保存配置
     */
    private ConfigState mPendingState;

    public ConfigState load() {
        return ConfigState.from(mConfigHelper);
    }

    public void save(ConfigState newState) {
        if (null == newState) return;
        synchronized (mSaveLock) {
            if (isSaving) {
                mPendingState = newState;
                return;
            }
            isSaving = true;
        }
        new Thread(() -> {
            ConfigState state = newState;
            boolean changed = false;
            boolean connectionChanged = false;
            while (true) {
                SaveResult result = applyConfig(ConfigState.from(mConfigHelper), state);
                changed |= result.isChanged();
                connectionChanged |= result.isConnectionChanged();
                synchronized (mSaveLock) {
                    if (null == mPendingState) {
                        isSaving = false;
                        break;
                    }
                    state = mPendingState;
                    mPendingState = null;
                }
            }
            if (connectionChanged) applyConnectionConfig();
            if (changed) mSaveResultMLD.postValue(new SaveResult(true, connectionChanged));
        }).start();
    }

    private SaveResult applyConfig(ConfigState oldState, ConfigState newState) {
        boolean changed = false;
        boolean connectionChanged = false;
        if (oldState.isSppConnectWay() != newState.isSppConnectWay()) {
            JL_Log.d(TAG, "saveConfig", "old spp way : " + oldState.isSppConnectWay()
                    + ", new spp way : " + newState.isSppConnectWay());
            mConfigHelper.setSppConnectWay(newState.isSppConnectWay());
            final BluetoothManager btOp = BluetoothHelper.getInstance().getBluetoothOp();
            List<HistoryRecord> historyRecords = btOp.getHistoryRecordList();
            JL_Log.d(TAG, "saveConfig", "clear before. size : " + (null == historyRecords ? 0 : historyRecords.size()));
            btOp.clearHistoryRecords();
            SystemClock.sleep(100);
            historyRecords = btOp.getHistoryRecordList();
            JL_Log.d(TAG, "saveConfig", "clear after. size : " + (null == historyRecords ? 0 : historyRecords.size()));
            changed = true;
            connectionChanged = true;
        }
        if (oldState.getBleMtu() != newState.getBleMtu()) {
            mConfigHelper.setBleMtu(newState.getBleMtu());
            changed = true;
            connectionChanged = true;
        }
        if (oldState.isFilterDevice() != newState.isFilterDevice()) {
            mConfigHelper.setFilterDevice(newState.isFilterDevice());
            changed = true;
            connectionChanged = true;
        }
        if (oldState.isUseDeviceAuth() != newState.isUseDeviceAuth()) {
            mConfigHelper.setUseDeviceAuth(newState.isUseDeviceAuth());
            changed = true;
            connectionChanged = true;
        }
        if (oldState.isWatchMode() != newState.isWatchMode()) {
            mConfigHelper.setWorkingMode(newState.isWatchMode() ? WatchManager.FUNC_WATCH : WatchManager.FUNC_FILE_BROWSE);
            changed = true;
        }
        if (oldState.isStressTestMode() != newState.isStressTestMode()) {
            mConfigHelper.setStressTestMode(newState.isStressTestMode());
            changed = true;
        }
        if (oldState.isTestRecord() != newState.isTestRecord()) {
            mConfigHelper.setTestRecord(newState.isTestRecord());
            changed = true;
        }
        return new SaveResult(changed, connectionChanged);
    }

    /**
     * 连接配置已修改：更新蓝牙配置项并断开当前设备，使配置在下次连接时生效
     */
    private void applyConnectionConfig() {
        BluetoothHelper.getInstance().getBluetoothOp().setBluetoothOption(WatchApplication.createBluetoothOption());
        new Handler(Looper.getMainLooper()).post(() -> {
            BluetoothHelper helper = BluetoothHelper.getInstance();
            BluetoothDevice device = helper.getConnectedBtDevice();
            if (null != device) {
                helper.disconnectDevice(device);
            }
        });
    }

    /**
     * 配置保存结果
     */
    public static class SaveResult {
        private final boolean changed;
        private final boolean connectionChanged;

        public SaveResult(boolean changed, boolean connectionChanged) {
            this.changed = changed;
            this.connectionChanged = connectionChanged;
        }

        /**
         * @return true - 配置有变更
         */
        public boolean isChanged() {
            return changed;
        }

        /**
         * @return true - 连接配置有变更
         */
        public boolean isConnectionChanged() {
            return connectionChanged;
        }
    }
}
