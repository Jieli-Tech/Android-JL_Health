package com.jieli.watchtesttool.ui.test;

import android.bluetooth.BluetoothDevice;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;

import com.jieli.jl_fatfs.interfaces.OnFatFileProgressListener;
import com.jieli.jl_filebrowse.FileBrowseManager;
import com.jieli.jl_filebrowse.bean.SDCardBean;
import com.jieli.jl_rcsp.constant.WatchError;
import com.jieli.jl_rcsp.interfaces.watch.OnWatchCallback;
import com.jieli.jl_rcsp.model.WatchConfigure;
import com.jieli.jl_rcsp.model.device.DeviceConfiguration;
import com.jieli.jl_rcsp.model.device.DeviceInfo;
import com.jieli.jl_rcsp.model.device.configuration.WatchConfiguration;
import com.jieli.jl_rcsp.model.device.settings.v0.NetworkInfo;
import com.jieli.watchtesttool.R;
import com.jieli.watchtesttool.data.bean.device.WatchOpData;
import com.jieli.watchtesttool.tool.bluetooth.BluetoothViewModel;
import com.jieli.watchtesttool.tool.config.ConfigHelper;
import com.jieli.watchtesttool.tool.stress.StressTestConfig;
import com.jieli.watchtesttool.tool.stress.StressTestConfigItem;
import com.jieli.watchtesttool.tool.test.ITestTask;
import com.jieli.watchtesttool.tool.watch.WatchManager;
import com.jieli.watchtesttool.ui.function.navigation.engine.NaviProviders;
import com.jieli.watchtesttool.ui.function.navigation.model.MapProvider;
import com.jieli.watchtesttool.util.AppUtil;
import com.jieli.watchtesttool.util.WLog;
import com.jieli.watchtesttool.util.WatchTestConstant;

import java.io.File;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 设备功能页逻辑
 * @since 2021/4/23
 */
public class DeviceFunctionViewModel extends BluetoothViewModel {

    /**
     * 判断存储器是否支持音乐传输。
     * <p>
     * 音乐传输仅支持 USB、SD(SD0/SD1)、Flash2(Flash2/Flash3) 类型的存储器，
     * 不支持 Flash1 与 LineIn。
     *
     * @param sdCardBean 存储器
     * @return true - 支持音乐传输
     */
    public static boolean isSupportMusicTransferStorage(@Nullable SDCardBean sdCardBean) {
        if (null == sdCardBean) return false;
        int type = sdCardBean.getType();
        return type == SDCardBean.USB || type == SDCardBean.SD || type == SDCardBean.FLASH_2;
    }

    /**
     * @return 当前在线的、支持音乐传输的存储器列表
     */
    public static List<SDCardBean> getOnlineMusicTransferStorages() {
        List<SDCardBean> list = new ArrayList<>();
        for (SDCardBean sdCardBean : FileBrowseManager.getInstance().getOnlineDev()) {
            if (isSupportMusicTransferStorage(sdCardBean)) {
                list.add(sdCardBean);
            }
        }
        return list;
    }

    @NonNull
    public final BluetoothDevice device;

    public final MutableLiveData<Integer> mWatchSysStatusMLD = new MutableLiveData<>();
    public final MutableLiveData<WatchOpData> mWatchRestoreSysMLD = new MutableLiveData<>();
    public final MutableLiveData<BluetoothDevice> mWatchUpdateExceptionMLD = new MutableLiveData<>();
    public final MutableLiveData<BluetoothDevice> mMandatoryUpgradeMLD = new MutableLiveData<>();
    public final MutableLiveData<NetworkInfo> mNetworkExceptionMLD = new MutableLiveData<>();
    public final MutableLiveData<List<DeviceFunction>> mTestFunctionsMLD = new MutableLiveData<>();

    private final List<StressTestItem> mStressTestItems = new ArrayList<>();
    private ITestTask mTestTask;

    public DeviceFunctionViewModel(@NonNull BluetoothDevice device) {
        this.device = device;
        mWatchManager.registerOnWatchCallback(mOnWatchCallback);
    }

    @Override
    protected void destroy() {
        if (null != mTestTask) {
            mTestTask.stopTest();
            mTestTask = null;
        }
        super.destroy();
        mWatchManager.unregisterOnWatchCallback(mOnWatchCallback);
    }

    public WatchManager getWatchManager() {
        return mWatchManager;
    }

    public void disconnectDevice() {
        mBluetoothHelper.disconnectDevice(device);
    }

    public void setTestTask(ITestTask testTask) {
        mTestTask = testTask;
    }

    public void clearTestTask() {
        mTestTask = null;
    }

    /**
     * 根据设备配置生成可用测试功能项
     */
    public List<DeviceFunction> buildTestFunctions() {
        DeviceCapability capability = resolveCapability();
        List<DeviceFunction> list = new ArrayList<>();
        if (capability.isSupportBigFileTransfer) {
            list.add(new DeviceFunction(DeviceFunction.FUNC_FILE_TRANSFER, getString(R.string.func_file_transfer)));
            if (capability.hasMusicTransferStorage) {
                list.add(new DeviceFunction(DeviceFunction.FUNC_MUSIC_TRANSFER, getString(R.string.func_music_transfer)));
            }
            if (capability.isSupportContacts) {
                list.add(new DeviceFunction(DeviceFunction.FUNC_CONTACTS, getString(R.string.func_contacts)));
            }
        }
        if (capability.isSupportFileBrowse) {
            list.add(new DeviceFunction(DeviceFunction.FUNC_FILE_BROWSE, getString(R.string.func_file_browse)));
        }
        if (capability.isSupportDialOp) {
            list.add(new DeviceFunction(DeviceFunction.FUNC_WATCH_BROWSE, getString(R.string.func_watch_browse)));
        }
        if (capability.isSupportSmallFileTransfer) {
            list.add(new DeviceFunction(DeviceFunction.FUNC_SMALL_FILE_TRANSFER, getString(R.string.func_small_file_transfer)));
        }
        if (capability.isSupportOTA) {
            list.add(new DeviceFunction(DeviceFunction.FUNC_UPGRADE, getString(R.string.func_upgrade)));
            if (capability.isSupportNetworkOTA) {
                list.add(new DeviceFunction(DeviceFunction.FUNC_NETWORK_UPDATE, getString(R.string.func_network_update)));
            }
        }
        if (capability.isWatchMode) {
            if (capability.isSupportSyncWeather) {
                list.add(new DeviceFunction(DeviceFunction.FUNC_WEATHER_SYNC, getString(R.string.func_weather_sync)));
            }
            if (capability.isSupportSyncMsg) {
                list.add(new DeviceFunction(DeviceFunction.FUNC_MESSAGE_SYNC, getString(R.string.func_message_sync)));
            }
        }
        if (capability.isSupportRecord) {
            list.add(new DeviceFunction(DeviceFunction.FUNC_RECORD_TEST, getString(R.string.func_record_test)));
        }
        if (capability.isSupportStreamingTransfer) {
            list.add(new DeviceFunction(DeviceFunction.FUNC_STREAMING_CTRL, getString(R.string.streaming_transmission)));
            list.add(new DeviceFunction(DeviceFunction.FUNC_PUSH_STREAMING, getString(R.string.push_streaming)));
            if (NaviProviders.isEnabled(MapProvider.AMAP)) {
                list.add(new DeviceFunction(DeviceFunction.FUNC_NAVIGATION_AMAP, getString(R.string.func_navigation_mirror)));
            }
            if (NaviProviders.isEnabled(MapProvider.BAIDU)) {
                list.add(new DeviceFunction(DeviceFunction.FUNC_NAVIGATION_BAIDU, getString(R.string.func_navigation_mirror_baidu)));
            }
        }
        return list;
    }

    public void refreshTestFunctions() {
        mTestFunctionsMLD.postValue(buildTestFunctions());
    }

    /**
     * 获取压测功能列表，并保留已有的勾选状态与次数。
     */
    public List<StressTestItem> obtainStressTestItems() {
        List<StressTestItem> available = buildStressTestItems();
        synchronized (mStressTestItems) {
            List<StressTestItem> merged = new ArrayList<>();
            for (StressTestItem item : available) {
                StressTestItem cache = findStressItem(item.getFunctionId());
                if (null != cache) {
                    item.setCount(cache.getCount());
                    item.setSelected(cache.isSelected());
                    item.setSelectedOrder(cache.getSelectedOrder());
                    item.setOtaFilePaths(filterExistingFiles(cache.getOtaFilePaths(), WatchTestConstant.DIR_UPDATE));
                    item.setFilePaths(filterExistingFiles(cache.getFilePaths(), WatchTestConstant.DIR_TRANSFER));
                    item.setStorageIndex(cache.getStorageIndex());
                    item.setStorageName(cache.getStorageName());
                }
                merged.add(item);
            }
            mStressTestItems.clear();
            mStressTestItems.addAll(merged);
            normalizeSelectionOrderLocked();
            return new ArrayList<>(mStressTestItems);
        }
    }

    public List<StressTestItem> getStressTestItems() {
        synchronized (mStressTestItems) {
            return new ArrayList<>(mStressTestItems);
        }
    }

    /**
     * @return 已勾选的压测功能，按勾选先后顺序排列
     */
    public List<StressTestItem> getSelectedStressTestItems() {
        synchronized (mStressTestItems) {
            normalizeSelectionOrderLocked();
            List<StressTestItem> selected = new ArrayList<>();
            for (StressTestItem item : mStressTestItems) {
                if (item.isSelected()) selected.add(item);
            }
            selected.sort(Comparator.comparingInt(StressTestItem::getSelectedOrder));
            return selected;
        }
    }

    /**
     * 设置压测功能的勾选状态。勾选时追加到已选列表末尾，取消勾选时重排序号。
     */
    public void setStressItemSelected(@Nullable StressTestItem item, boolean selected) {
        if (null == item) return;
        synchronized (mStressTestItems) {
            StressTestItem target = findStressItem(item.getFunctionId());
            if (null == target) target = item;
            if (selected) {
                if (!target.isSelected()) {
                    int maxOrder = 0;
                    for (StressTestItem data : mStressTestItems) {
                        if (data.isSelected()) {
                            maxOrder = Math.max(maxOrder, data.getSelectedOrder());
                        }
                    }
                    target.setSelected(true);
                    target.setSelectedOrder(maxOrder + 1);
                }
            } else {
                target.setSelected(false);
                target.setSelectedOrder(0);
            }
            normalizeSelectionOrderLocked();
        }
    }

    /**
     * 按当前勾选状态重新整理选中顺序，保证序号从 1 开始连续排列。
     */
    public void normalizeStressSelectionOrder() {
        synchronized (mStressTestItems) {
            normalizeSelectionOrderLocked();
        }
    }

    private void normalizeSelectionOrderLocked() {
        List<StressTestItem> selected = new ArrayList<>();
        for (StressTestItem item : mStressTestItems) {
            if (item.isSelected()) selected.add(item);
        }
        selected.sort((a, b) -> {
            int orderA = a.getSelectedOrder() > 0 ? a.getSelectedOrder() : Integer.MAX_VALUE;
            int orderB = b.getSelectedOrder() > 0 ? b.getSelectedOrder() : Integer.MAX_VALUE;
            if (orderA != orderB) return Integer.compare(orderA, orderB);
            return Integer.compare(mStressTestItems.indexOf(a), mStressTestItems.indexOf(b));
        });
        int order = 1;
        for (StressTestItem item : selected) {
            item.setSelectedOrder(order++);
        }
        for (StressTestItem item : mStressTestItems) {
            if (!item.isSelected()) item.setSelectedOrder(0);
        }
    }

    /**
     * 应用导入或本地保存的压测配置。
     *
     * @return 成功应用的用例数量
     */
    public int applyStressConfig(StressTestConfig config) {
        if (null == config) return 0;
        prepareStressConfigSelectionOrder(config);
        int applied = 0;
        for (StressTestConfigItem configItem : config.getItems()) {
            if (applyStressConfigItem(configItem)) {
                applied++;
            }
        }
        normalizeStressSelectionOrder();
        return applied;
    }

    /**
     * 为配置中已勾选但缺少序号的用例，按其在配置列表中的顺序补充序号。
     */
    public void prepareStressConfigSelectionOrder(StressTestConfig config) {
        if (null == config) return;
        int order = 0;
        for (StressTestConfigItem configItem : config.getItems()) {
            if (null == configItem || !configItem.isSelected()) continue;
            if (configItem.getSelectedOrder() <= 0) {
                configItem.setSelectedOrder(++order);
            } else {
                order = Math.max(order, configItem.getSelectedOrder());
            }
        }
    }

    /**
     * 应用单个压测配置项。
     *
     * @return true 表示当前设备支持该功能并已应用
     */
    public boolean applyStressConfigItem(StressTestConfigItem configItem) {
        if (null == configItem) return false;
        synchronized (mStressTestItems) {
            StressTestItem item = findStressItem(configItem.getFunctionId());
            if (null == item) return false;
            item.setCount(configItem.getCount());
            item.setOtaFilePaths(filterExistingFiles(configItem.getOtaFilePaths(), WatchTestConstant.DIR_UPDATE));
            item.setFilePaths(filterExistingFiles(configItem.getFilePaths(), WatchTestConstant.DIR_TRANSFER));
            item.setStorageIndex(configItem.getStorageIndex());
            item.setStorageName(configItem.getStorageName());
            item.setSelected(configItem.isSelected());
            item.setSelectedOrder(configItem.getSelectedOrder());
            return true;
        }
    }

    public StressTestConfig buildStressConfig(int intervalMs, int rounds) {
        StressTestConfig config = new StressTestConfig();
        config.setDeviceAddress(device.getAddress());
        config.setDeviceName(AppUtil.getDeviceName(device));
        config.setIntervalMs(intervalMs);
        config.setRounds(rounds);
        synchronized (mStressTestItems) {
            normalizeSelectionOrderLocked();
            //已勾选项按选择顺序排在前面，便于配置列表下标与测试序号一致
            List<StressTestItem> ordered = new ArrayList<>();
            List<StressTestItem> unselected = new ArrayList<>();
            for (StressTestItem item : mStressTestItems) {
                if (item.isSelected()) {
                    ordered.add(item);
                } else {
                    unselected.add(item);
                }
            }
            ordered.sort(Comparator.comparingInt(StressTestItem::getSelectedOrder));
            ordered.addAll(unselected);
            List<StressTestConfigItem> items = new ArrayList<>();
            for (StressTestItem item : ordered) {
                StressTestConfigItem configItem = new StressTestConfigItem();
                configItem.setFunctionId(item.getFunctionId());
                configItem.setName(item.getName());
                configItem.setCount(item.getCount());
                configItem.setSelected(item.isSelected());
                configItem.setOtaFilePaths(item.getOtaFilePaths());
                configItem.setFilePaths(item.getFilePaths());
                configItem.setStorageIndex(item.getStorageIndex());
                configItem.setStorageName(item.getStorageName());
                configItem.setSelectedOrder(item.getSelectedOrder());
                items.add(configItem);
            }
            config.setItems(items);
        }
        return config;
    }

    private List<StressTestItem> buildStressTestItems() {
        DeviceCapability capability = resolveCapability();
        List<StressTestItem> list = new ArrayList<>();
        if (!capability.isDeviceInfoValid) {
            return list;
        }
        if (capability.isSupportBigFileTransfer) {
            list.add(new StressTestItem(DeviceFunction.FUNC_FILE_TRANSFER,
                    getString(R.string.stress_func_file_transfer)));
            if (capability.hasMusicTransferStorage && hasMusicFiles()) {
                list.add(new StressTestItem(DeviceFunction.FUNC_MUSIC_TRANSFER,
                        getString(R.string.stress_func_music_transfer)));
            }
        }
        if (capability.isSupportContacts) {
            list.add(new StressTestItem(DeviceFunction.FUNC_CONTACTS, getString(R.string.stress_func_contacts)));
        }
        if (capability.isSupportDialOp) {
            list.add(new StressTestItem(DeviceFunction.FUNC_INSERT_WATCH, getString(R.string.stress_func_insert_watch)));
            list.add(new StressTestItem(DeviceFunction.FUNC_INSERT_WATCH_BG, getString(R.string.stress_func_insert_watch_bg)));
        }
        if (capability.isSupportOTA) {
            list.add(new StressTestItem(DeviceFunction.FUNC_UPGRADE, getString(R.string.stress_func_ota)));
        }
        if (capability.isSupportSmallFileTransfer) {
            list.add(new StressTestItem(DeviceFunction.FUNC_SMALL_FILE_TRANSFER,
                    getString(R.string.stress_func_small_file_transfer)));
        }
        if (capability.isWatchMode && capability.isSupportSyncMsg) {
            list.add(new StressTestItem(DeviceFunction.FUNC_MESSAGE_SYNC,
                    getString(R.string.stress_func_message_sync)));
        }
        if (capability.isWatchMode && capability.isSupportSyncWeather) {
            list.add(new StressTestItem(DeviceFunction.FUNC_WEATHER_SYNC,
                    getString(R.string.stress_func_weather_sync)));
        }
        return list;
    }

    private StressTestItem findStressItem(int functionId) {
        for (StressTestItem item : mStressTestItems) {
            if (item.getFunctionId() == functionId) {
                return item;
            }
        }
        return null;
    }

    /**
     * 过滤不存在的文件。导入的方案可能来自其他安装路径，按文件名在指定目录中重新查找。
     *
     * @param filePaths 文件路径列表
     * @param fallbackDir 找不到文件时用于按文件名重新查找的子目录
     */
    private List<String> filterExistingFiles(List<String> filePaths, String fallbackDir) {
        List<String> list = new ArrayList<>();
        if (null == filePaths) return list;
        String dirPath = AppUtil.createFilePath(getContext(), fallbackDir);
        for (String path : filePaths) {
            if (null == path) continue;
            File file = new File(path);
            if (file.isFile()) {
                list.add(file.getAbsolutePath());
            } else if (null != dirPath) {
                File target = new File(dirPath, file.getName());
                if (target.isFile()) {
                    list.add(target.getAbsolutePath());
                }
            }
        }
        return list;
    }

    private boolean hasMusicFiles() {
        String path = AppUtil.createFilePath(getContext(), WatchTestConstant.DIR_MUSIC);
        if (null == path) return false;
        File[] files = new File(path).listFiles();
        if (null == files) return false;
        for (File file : files) {
            if (null != file && file.isFile()) return true;
        }
        return false;
    }

    private DeviceCapability resolveCapability() {
        DeviceCapability capability = new DeviceCapability();
        ConfigHelper configHelper = ConfigHelper.getInstance();
        WatchManager manager = mWatchManager;
        DeviceInfo deviceInfo = manager.getDeviceInfo(device);
        if (null == deviceInfo) {
            return capability;
        }
        capability.isDeviceInfoValid = true;
        capability.isWatchMode = configHelper.isWatchMode();
        capability.isSupportRecord = configHelper.isTestRecord();
        capability.hasOnlineStorage = FileBrowseManager.getInstance().isInit()
                && !FileBrowseManager.getInstance().getOnlineDev().isEmpty();
        capability.hasMusicTransferStorage = FileBrowseManager.getInstance().isInit()
                && !getOnlineMusicTransferStorages().isEmpty();
        DeviceConfiguration deviceCfg = deviceInfo.isSupportDevConfigure() ? manager.getDeviceConfiguration(device) : null;
        if (deviceCfg == null && capability.isWatchMode && manager.isWatchSystemInit(device)) {
            deviceCfg = manager.getWatchConfigure(device);
        }
        boolean isSupportBigFileTransfer = false;
        boolean isSupportContacts = false;
        boolean isSupportFileBrowse = false;
        boolean isSupportDialOp = false;
        boolean isSupportSmallFileTransfer = deviceInfo.isContactsTransferBySmallFile();
        boolean isSupportOTA = true;
        boolean isSupportNetworkOTA = false;
        boolean isSupportSyncMsg = false;
        boolean isSupportSyncWeather = false;
        boolean isSupportStreamingTransfer = false;
        if (deviceCfg instanceof WatchConfiguration) {
            WatchConfiguration watchCfg = (WatchConfiguration) deviceCfg;
            isSupportBigFileTransfer = watchCfg.getExpandFunction().isSupportMusicTransfer();
            isSupportContacts = watchCfg.getExpandFunction().isSupportContacts();
            isSupportFileBrowse = watchCfg.getExpandFunction().isSupportFileBrowse();
            isSupportDialOp = watchCfg.getBasicFunction().isSupportDialOp();
            isSupportOTA = watchCfg.getBasicFunction().isSupportOTA();
            isSupportNetworkOTA = watchCfg.getExpandFunction().isSupportNetworkModule();
            isSupportSyncMsg = watchCfg.getExpandFunction().isSupportMessageSync();
            isSupportSyncWeather = watchCfg.getExpandFunction().isSupportWeatherSync();
            isSupportStreamingTransfer = watchCfg.getExpandFunction().isSupportStreamingTransmission();
        } else if (deviceCfg instanceof WatchConfigure) {
            WatchConfigure watchCfg = (WatchConfigure) deviceCfg;
            isSupportBigFileTransfer = watchCfg.getFunctionOption().isSupportMusicTransfer();
            isSupportContacts = watchCfg.getFunctionOption().isSupportContacts();
            isSupportFileBrowse = watchCfg.getFunctionOption().isSupportFileBrowse();
            isSupportDialOp = watchCfg.getNecessaryFunc().isSupportDialOp();
            isSupportOTA = watchCfg.getNecessaryFunc().isSupportOTA();
            isSupportNetworkOTA = watchCfg.getFunctionOption().isSupportNetworkModule();
            isSupportSyncMsg = watchCfg.getFunctionOption().isSupportMessageSync();
            isSupportSyncWeather = watchCfg.getFunctionOption().isSupportWeatherSync();
            isSupportStreamingTransfer = watchCfg.getFunctionOption().isSupportStreamingTransmission();
        }
        if (!isSupportBigFileTransfer) {
            isSupportBigFileTransfer = deviceInfo.isGetFileByNameWithDev()
                    || deviceInfo.isSupportPackageCrc16();
        }
        if (!isSupportFileBrowse) {
            isSupportFileBrowse = capability.hasOnlineStorage;
        }
        if (isSupportDialOp && !capability.isWatchMode) {
            isSupportDialOp = false;
        }
        if (isSupportSmallFileTransfer && !capability.isWatchMode) {
            isSupportSmallFileTransfer = false;
        }
        capability.isSupportBigFileTransfer = isSupportBigFileTransfer;
        capability.isSupportContacts = isSupportContacts;
        capability.isSupportFileBrowse = isSupportFileBrowse;
        capability.isSupportDialOp = isSupportDialOp;
        capability.isSupportSmallFileTransfer = isSupportSmallFileTransfer;
        capability.isSupportOTA = isSupportOTA;
        capability.isSupportNetworkOTA = isSupportNetworkOTA;
        capability.isSupportSyncMsg = isSupportSyncMsg;
        capability.isSupportSyncWeather = isSupportSyncWeather;
        capability.isSupportStreamingTransfer = isSupportStreamingTransfer;
        return capability;
    }

    private String getString(int resId) {
        return getContext().getString(resId);
    }

    private final OnWatchCallback mOnWatchCallback = new OnWatchCallback() {

        @Override
        public void onRcspInit(BluetoothDevice device, boolean isInit) {
            if (isInit && !ConfigHelper.getInstance().isWatchMode()) {
                mWatchSysStatusMLD.postValue(WatchError.ERR_NONE);
            }
        }

        @Override
        public void onWatchSystemInit(int i) {
            mWatchSysStatusMLD.postValue(i);
        }

        @Override
        public void onWatchSystemException(BluetoothDevice device, int sysStatus) {
            WLog.e(tag, "onWatchSystemException", "device = " + AppUtil.printBtDeviceInfo(device) + ", sysStatus : " + sysStatus);
            if (sysStatus != 0 && isConnectedDevice(device)) {
                mWatchManager.restoreWatchSystem(new OnFatFileProgressListener() {
                    @Override
                    public void onStart(String filePath) {
                        WatchOpData watchOpData = new WatchOpData();
                        watchOpData.setOp(WatchOpData.OP_RESTORE_SYS);
                        watchOpData.setState(WatchOpData.STATE_START);
                        watchOpData.setFilePath(filePath);
                        mWatchRestoreSysMLD.setValue(watchOpData);
                    }

                    @Override
                    public void onProgress(float progress) {
                        WatchOpData watchOpData = new WatchOpData();
                        watchOpData.setOp(WatchOpData.OP_RESTORE_SYS);
                        watchOpData.setState(WatchOpData.STATE_PROGRESS);
                        watchOpData.setProgress(progress);
                        mWatchRestoreSysMLD.setValue(watchOpData);
                    }

                    @Override
                    public void onStop(int result) {
                        WatchOpData watchOpData = new WatchOpData();
                        watchOpData.setOp(WatchOpData.OP_RESTORE_SYS);
                        watchOpData.setState(WatchOpData.STATE_END);
                        watchOpData.setResult(result);
                        mWatchRestoreSysMLD.setValue(watchOpData);
                    }
                });
            }
        }

        @Override
        public void onResourceUpdateUnfinished(BluetoothDevice device) {
            mWatchUpdateExceptionMLD.postValue(device);
        }

        @Override
        public void onMandatoryUpgrade(BluetoothDevice device) {
            mMandatoryUpgradeMLD.postValue(device);
        }

        @Override
        public void onNetworkModuleException(BluetoothDevice device, NetworkInfo info) {
            mNetworkExceptionMLD.postValue(info);
        }
    };

    private static class DeviceCapability {
        private boolean isDeviceInfoValid;
        private boolean isWatchMode;
        private boolean isSupportBigFileTransfer;
        private boolean isSupportContacts;
        private boolean isSupportFileBrowse;
        private boolean isSupportDialOp;
        private boolean isSupportSmallFileTransfer;
        private boolean isSupportOTA;
        private boolean isSupportNetworkOTA;
        private boolean isSupportSyncMsg;
        private boolean isSupportSyncWeather;
        private boolean isSupportRecord;
        private boolean isSupportStreamingTransfer;
        private boolean hasOnlineStorage;
        private boolean hasMusicTransferStorage;
    }

    public static class Factory implements ViewModelProvider.Factory {
        @NonNull
        private final BluetoothDevice device;

        public Factory(@NonNull BluetoothDevice device) {
            this.device = device;
        }

        @NonNull
        @Override
        public <T extends ViewModel> T create(@NonNull Class<T> modelClass) {
            return (T) new DeviceFunctionViewModel(device);
        }
    }
}
