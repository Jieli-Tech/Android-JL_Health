package com.jieli.watchtesttool.ui.test;

import android.bluetooth.BluetoothDevice;
import android.content.Context;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.lifecycle.Observer;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.jieli.bluetooth_connect.util.BluetoothUtil;
import com.jieli.jl_fatfs.utils.FatUtil;
import com.jieli.jl_filebrowse.FileBrowseManager;
import com.jieli.jl_filebrowse.bean.SDCardBean;
import com.jieli.jl_rcsp.constant.JLChipFlag;
import com.jieli.jl_rcsp.constant.StateCode;
import com.jieli.jl_rcsp.constant.WatchError;
import com.jieli.jl_rcsp.model.WatchConfigure;
import com.jieli.jl_rcsp.model.device.DeviceConfiguration;
import com.jieli.jl_rcsp.model.device.DeviceInfo;
import com.jieli.jl_rcsp.util.JL_Log;
import com.jieli.watchtesttool.R;
import com.jieli.watchtesttool.data.bean.device.DeviceConnection;
import com.jieli.watchtesttool.data.bean.device.WatchOpData;
import com.jieli.watchtesttool.databinding.FragmentDeviceFunctionBinding;
import com.jieli.watchtesttool.databinding.ViewDeviceFunctionNormalBinding;
import com.jieli.watchtesttool.databinding.ViewDeviceFunctionStressBinding;
import com.jieli.watchtesttool.tool.config.ConfigHelper;
import com.jieli.watchtesttool.tool.stress.ContactsCaseSpec;
import com.jieli.watchtesttool.tool.stress.FileTransferCaseSpec;
import com.jieli.watchtesttool.tool.stress.InsertWatchBgCaseSpec;
import com.jieli.watchtesttool.tool.stress.InsertWatchCaseSpec;
import com.jieli.watchtesttool.tool.stress.MessageSyncCaseSpec;
import com.jieli.watchtesttool.tool.stress.MusicTransferCaseSpec;
import com.jieli.watchtesttool.tool.stress.OtaCaseSpec;
import com.jieli.watchtesttool.tool.stress.SmallFileTransferCaseSpec;
import com.jieli.watchtesttool.tool.stress.StressTestCaseSpec;
import com.jieli.watchtesttool.tool.stress.StressTestConfig;
import com.jieli.watchtesttool.tool.stress.StressTestConfigItem;
import com.jieli.watchtesttool.tool.stress.StressTestConfigStore;
import com.jieli.watchtesttool.tool.stress.StressTestPlan;
import com.jieli.watchtesttool.tool.stress.WeatherSyncCaseSpec;
import com.jieli.watchtesttool.tool.test.ITaskFactory;
import com.jieli.watchtesttool.tool.test.ITestTask;
import com.jieli.watchtesttool.tool.test.LogDialog;
import com.jieli.watchtesttool.tool.test.RandomTaskFactory;
import com.jieli.watchtesttool.tool.test.TestTaskQueue;
import com.jieli.watchtesttool.tool.test.contacts.NewContestTestTask;
import com.jieli.watchtesttool.tool.test.fattask.FatFileTestTask;
import com.jieli.watchtesttool.tool.test.filetask.FileTransferTask;
import com.jieli.watchtesttool.tool.test.message.SyncDeviceLogcatTask;
import com.jieli.watchtesttool.tool.watch.WatchManager;
import com.jieli.watchtesttool.ui.ContentActivity;
import com.jieli.watchtesttool.ui.base.BaseFragment;
import com.jieli.watchtesttool.ui.function.file.FilesFragment;
import com.jieli.watchtesttool.ui.function.file.small.SmallFileFragment;
import com.jieli.watchtesttool.ui.function.message.msg.SyncMessageFragment;
import com.jieli.watchtesttool.ui.function.message.weather.SyncWeatherFragment;
import com.jieli.watchtesttool.ui.function.navigation.NavigationFragment;
import com.jieli.watchtesttool.ui.function.navigation.engine.INaviProvider;
import com.jieli.watchtesttool.ui.function.navigation.engine.NaviProviders;
import com.jieli.watchtesttool.ui.function.navigation.model.MapProvider;
import com.jieli.watchtesttool.ui.function.ota.NetworkOtaFragment;
import com.jieli.watchtesttool.ui.function.record.RecordTestFragment;
import com.jieli.watchtesttool.ui.function.streaming.PushStreamingFragment;
import com.jieli.watchtesttool.ui.function.streaming.StreamingCtrlFragment;
import com.jieli.watchtesttool.ui.function.upgrade.UpgradeFragment;
import com.jieli.watchtesttool.ui.function.watch.WatchBrowseFragment;
import com.jieli.watchtesttool.ui.widget.dialog.InputDialog;
import com.jieli.watchtesttool.ui.widget.dialog.ResultDialog;
import com.jieli.watchtesttool.ui.widget.dialog.TipsDialog;
import com.jieli.watchtesttool.ui.widget.dialog.WaitingDialog;
import com.jieli.watchtesttool.util.AppUtil;
import com.jieli.watchtesttool.util.FileUtil;
import com.jieli.watchtesttool.util.WatchTestConstant;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 设备功能页（原 MainActivity）
 *
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 */
public class DeviceFunctionFragment extends BaseFragment {

    private static final int MIN_TEST_COUNT = 1;
    private static final int MAX_TEST_COUNT = 999;
    private static final int MAX_INTERVAL_SECOND = 60;
    private static final SimpleDateFormat PLAN_FILE_TIME_FORMAT = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US);

    private FragmentDeviceFunctionBinding mBinding;
    private ViewDeviceFunctionNormalBinding mNormalBinding;
    private ViewDeviceFunctionStressBinding mStressBinding;
    private DeviceFunctionViewModel mViewModel;
    private DeviceFunctionAdapter mAdapter;
    private StressTestItemAdapter mStressAdapter;

    private WaitingDialog mWaitingDialog;
    private ResultDialog mResultDialog;
    private TipsDialog mNotifyDialog;
    private int mNotifyType = -1;

    private SyncDeviceLogcatTask mSyncDevLogTask;

    private final StressTestConfigStore mConfigStore = new StressTestConfigStore();
    private ExecutorService mFileExecutor;

    private boolean mStressMode;
    private boolean mStressConfigLoaded;
    private int mIntervalMs = StressTestConfig.DEFAULT_INTERVAL_MS;
    private int mRounds = StressTestConfig.DEFAULT_ROUNDS;
    private boolean mDeviceInfoExpanded = true;
    private String mPendingPlanJson;
    private StressTestConfig mLoadedConfig;
    private final Set<Integer> mAppliedConfigFunctions = new HashSet<>();

    private final ActivityResultLauncher<String[]> mImportPlanLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), this::handleImportPlanResult);
    private final ActivityResultLauncher<String> mExportPlanLauncher =
            registerForActivityResult(new ActivityResultContracts.CreateDocument("application/json"),
                    this::handleExportPlanResult);
    private final ActivityResultLauncher<String[]> mImportOtaFileLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenMultipleDocuments(),
                    this::handleImportedOtaFiles);
    private final ActivityResultLauncher<String[]> mImportTransferFileLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenMultipleDocuments(),
                    this::handleImportedTransferFiles);

    public static DeviceFunctionFragment newInstance() {
        return new DeviceFunctionFragment();
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        mBinding = FragmentDeviceFunctionBinding.inflate(inflater, container, false);
        return mBinding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        Bundle bundle = getArguments();
        BluetoothDevice device = bundle == null ? null : (BluetoothDevice) bundle.getParcelable(WatchTestConstant.KEY_BLUETOOTH_DEVICE);
        if (null == device) {
            finish();
            return;
        }
        mViewModel = new ViewModelProvider(this, new DeviceFunctionViewModel.Factory(device)).get(DeviceFunctionViewModel.class);
        mFileExecutor = Executors.newSingleThreadExecutor();
        mNormalBinding = mBinding.viewNormalContent;
        mStressBinding = mBinding.viewStressContent;
        initUI();
        addObserver();
        mStressMode = ConfigHelper.getInstance().isStressTestMode();
        updateModeUI();
        if (mStressMode) {
            loadStressConfigIfNeeded();
        } else {
            mViewModel.refreshTestFunctions();
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        requireActivity().getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (mViewModel != null) {
            boolean stressMode = ConfigHelper.getInstance().isStressTestMode();
            if (stressMode != mStressMode) {
                mStressMode = stressMode;
                updateModeUI();
            }
            if (mStressMode) {
                if (mViewModel.getStressTestItems().isEmpty()) {
                    mStressConfigLoaded = false;
                }
                refreshStressItems();
                loadStressConfigIfNeeded();
            } else {
                mViewModel.refreshTestFunctions();
                updateDeviceInfo();
            }
        }
    }

    @Override
    public void onPause() {
        super.onPause();
        requireActivity().getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        saveStressConfig();
    }

    @Override
    public void onDestroyView() {
        dismissWaitingDialog();
        dismissResultDialog();
        dismissNotifyDialog();
        if (mSyncDevLogTask != null) {
            mSyncDevLogTask.setINextTask(null);
            mSyncDevLogTask = null;
        }
        if (mFileExecutor != null) {
            mFileExecutor.shutdownNow();
            mFileExecutor = null;
        }
        if (mNormalBinding != null) {
            mNormalBinding.rvDeviceFunctions.setAdapter(null);
        }
        if (mStressBinding != null) {
            mStressBinding.rvStressFunctions.setAdapter(null);
        }
        removeObservers();
        super.onDestroyView();
        mBinding = null;
        mNormalBinding = null;
        mStressBinding = null;
        mAdapter = null;
        mStressAdapter = null;
    }

    private void initUI() {
        mBinding.viewTopbar.tvTitle.setText(AppUtil.getDeviceName(mViewModel.device));
        mBinding.viewTopbar.tvDesc.setVisibility(View.VISIBLE);
        mBinding.viewTopbar.tvDesc.setText(mViewModel.device.getAddress());
        mBinding.viewTopbar.tvLeft.setOnClickListener(v -> finish());
        mBinding.viewTopbar.tvRight.setText(R.string.stress_test_plan_short);
        mBinding.viewTopbar.tvRight.setOnClickListener(v -> showPlanManageDialog());

        mNormalBinding.llDeviceInfoHeader.setOnClickListener(v -> toggleDeviceInfo());
        updateDeviceInfoState();

        mNormalBinding.rvDeviceFunctions.setLayoutManager(new LinearLayoutManager(requireContext()));
        mAdapter = new DeviceFunctionAdapter();
        mNormalBinding.rvDeviceFunctions.setAdapter(mAdapter);
        mAdapter.setOnItemClickListener((adapter, view, position) -> {
            DeviceFunctionListItem item = mAdapter.getItem(position);
            if (item instanceof DeviceFunctionGroup) {
                mAdapter.toggleGroup((DeviceFunctionGroup) item);
            } else if (item instanceof DeviceFunctionEntry) {
                onTestFunctionClick(((DeviceFunctionEntry) item).getFunction());
            }
        });

        mStressBinding.rvStressFunctions.setLayoutManager(new LinearLayoutManager(requireContext()));
        mStressAdapter = new StressTestItemAdapter();
        mStressBinding.rvStressFunctions.setAdapter(mStressAdapter);
        mStressAdapter.setOnItemClickListener((adapter, view, position) -> {
            StressTestItem item = mStressAdapter.getItem(position);
            if (null == item) return;
            mViewModel.setStressItemSelected(item, !item.isSelected());
            mStressAdapter.notifySelectionChanged();
            saveStressConfig();
        });
        mStressAdapter.setOnItemChildClickListener((adapter, view, position) -> {
            StressTestItem item = mStressAdapter.getItem(position);
            if (null == item) return;
            int id = view.getId();
            if (id == R.id.cb_stress_select) {
                mViewModel.setStressItemSelected(item, !item.isSelected());
                mStressAdapter.notifySelectionChanged();
                saveStressConfig();
            } else if (id == R.id.tv_stress_function_count) {
                showCountDialog(item);
            } else if (id == R.id.tv_stress_function_storage) {
                if (item.getFunctionId() == DeviceFunction.FUNC_FILE_TRANSFER) {
                    showTransferStorageSelectDialog(item);
                }
            } else if (id == R.id.tv_stress_function_action) {
                if (item.getFunctionId() == DeviceFunction.FUNC_UPGRADE) {
                    showOtaFileSelectDialog(item, null);
                } else if (item.getFunctionId() == DeviceFunction.FUNC_FILE_TRANSFER) {
                    showTransferFileSelectDialog(item, null);
                }
            }
        });

        mStressBinding.llStressIntervalRow.setOnClickListener(v -> showIntervalDialog());
        mStressBinding.llStressRoundsRow.setOnClickListener(v -> showRoundsDialog());
        mStressBinding.btnStartStressTest.setOnClickListener(v -> startStressTest());
        updateIntervalText();
        updateRoundsText();
    }

    private final Observer<DeviceConnection> connectionObserver = connection -> {
        if (BluetoothUtil.deviceEquals(mViewModel.device, connection.getDevice())) {
            if (connection.getStatus() != StateCode.CONNECTION_OK) {
                finish();
            }
        }
    };

    private void addObserver() {
        mViewModel.mConnectionDataMLD.observeForever(connectionObserver);
        mViewModel.mWatchSysStatusMLD.observe(getViewLifecycleOwner(), status -> {
            if (status == WatchError.ERR_NONE) {
                if (mStressMode) {
                    refreshStressItems();
                }
                updateDeviceInfo();
                final DeviceInfo deviceInfo = mViewModel.getWatchManager().getDeviceInfo();
                if (null != deviceInfo && deviceInfo.isSupportReadErrorMSg()) { //支持读取异常信息功能
                    readDeviceLog();
                }
            }
        });
        mViewModel.mWatchRestoreSysMLD.observe(getViewLifecycleOwner(), this::handleWatchOpData);
        mViewModel.mWatchUpdateExceptionMLD.observe(getViewLifecycleOwner(), device ->
                showNotifyDialog(getString(R.string.resource_unfinished_tips), UpgradeFragment.OTA_FLAG_RESOURCE));
        mViewModel.mMandatoryUpgradeMLD.observe(getViewLifecycleOwner(), device ->
                showNotifyDialog(getString(R.string.firmware_mandatory_upgrade), UpgradeFragment.OTA_FLAG_FIRMWARE));
        mViewModel.mNetworkExceptionMLD.observe(getViewLifecycleOwner(), info -> {
            if (null != info && info.isMandatoryOTA()) {
                showNotifyDialog(getString(R.string.network_module_ota_upgrade_tips), UpgradeFragment.OTA_FLAG_NETWORK);
            }
        });
        mViewModel.mTestFunctionsMLD.observe(getViewLifecycleOwner(), functions ->
                mAdapter.setFunctions(null == functions ? new ArrayList<>() : new ArrayList<>(functions)));
    }

    private void removeObservers() {
        if (null == mViewModel) return;
        mViewModel.mConnectionDataMLD.removeObserver(connectionObserver);
    }

    private void updateModeUI() {
        if (null == mBinding || null == mNormalBinding || null == mStressBinding) return;
        String desc = mViewModel.device.getAddress();
        if (mStressMode) {
            desc = desc + " · " + getString(R.string.stress_test);
        }
        mBinding.viewTopbar.tvDesc.setText(desc);
        mBinding.viewTopbar.tvRight.setVisibility(mStressMode ? View.VISIBLE : View.GONE);
        mNormalBinding.getRoot().setVisibility(mStressMode ? View.GONE : View.VISIBLE);
        mStressBinding.getRoot().setVisibility(mStressMode ? View.VISIBLE : View.GONE);
        if (mStressMode) {
            refreshStressItems();
        } else {
            mViewModel.refreshTestFunctions();
            updateDeviceInfo();
        }
    }

    private void toggleDeviceInfo() {
        mDeviceInfoExpanded = !mDeviceInfoExpanded;
        updateDeviceInfoState();
    }

    private void updateDeviceInfoState() {
        if (null == mNormalBinding) return;
        mNormalBinding.llDeviceInfoContent.setVisibility(mDeviceInfoExpanded ? View.VISIBLE : View.GONE);
        mNormalBinding.ivDeviceInfoArrow.animate()
                .rotation(mDeviceInfoExpanded ? 90f : 0f)
                .setDuration(150)
                .start();
    }

    private void updateDeviceInfo() {
        if (null == mNormalBinding || null == mViewModel) return;
        WatchManager manager = mViewModel.getWatchManager();
        DeviceInfo deviceInfo = manager.getDeviceInfo(mViewModel.device);
        DeviceConfiguration configuration = null;
        if (null != deviceInfo && deviceInfo.isSupportDevConfigure()) {
            configuration = manager.getDeviceConfiguration(mViewModel.device);
        }
        if (null == configuration && ConfigHelper.getInstance().isWatchMode()
                && manager.isWatchSystemInit(mViewModel.device)) {
            configuration = manager.getWatchConfigure(mViewModel.device);
        }
        String deviceType = null;
        if (null != configuration) {
            deviceType = getConfigurationTypeName(configuration.getType());
        }
        if (null == deviceType && null != deviceInfo) {
            deviceType = getSdkTypeName(deviceInfo.getSdkType());
        }
        if (null == deviceType) {
            deviceType = getString(R.string.device_type_unknown);
        }
        String firmware = "-";
        String sdkFlag = "-";
        String productInfo = "-";
        String otaWay = "-";
        String otaStatus = "-";
        if (null != deviceInfo) {
            String versionName = deviceInfo.getVersionName();
            int versionCode = deviceInfo.getVersionCode();
            if (!TextUtils.isEmpty(versionName)) {
                firmware = String.format(Locale.US, "%s(%d)", versionName, versionCode);
            } else if (versionCode != 0) {
                firmware = String.valueOf(versionCode);
            }
            sdkFlag = JLChipFlag.printSDKType(deviceInfo.getSdkType());
            productInfo = buildProductInfo(deviceInfo);
            otaWay = deviceInfo.isSupportDoubleBackup()
                    ? getString(R.string.ota_mode_double) : getString(R.string.ota_mode_single);
            otaStatus = deviceInfo.isMandatoryUpgrade()
                    ? getString(R.string.ota_status_mandatory) : getString(R.string.ota_status_normal);
        }
        mNormalBinding.tvDeviceTypeInfo.setText(getString(R.string.device_info_type, deviceType));
        mNormalBinding.tvDeviceFirmwareInfo.setText(getString(R.string.device_info_firmware, firmware));
        mNormalBinding.tvDeviceSdkInfo.setText(getString(R.string.device_info_sdk, sdkFlag));
        mNormalBinding.tvDeviceProductInfo.setText(getString(R.string.device_info_product, productInfo));
        mNormalBinding.tvDeviceOtaWayInfo.setText(getString(R.string.device_info_ota_way, otaWay));
        mNormalBinding.tvDeviceOtaStatusInfo.setText(getString(R.string.device_info_ota_status, otaStatus));
    }

    private String getConfigurationTypeName(int type) {
        switch (type) {
            case DeviceConfiguration.FLAG_WATCH:
                return getString(R.string.device_type_watch);
            case DeviceConfiguration.FLAG_TWS_HEADSET:
                return getString(R.string.device_type_tws);
            case DeviceConfiguration.FLAG_SOUND_BOX:
                return getString(R.string.device_type_soundbox);
            case DeviceConfiguration.FLAG_DONGLE:
                return getString(R.string.device_type_dongle);
            default:
                return null;
        }
    }

    private String getSdkTypeName(int sdkType) {
        switch (sdkType) {
            case JLChipFlag.JL_CHIP_FLAG_695X_WATCH:
            case JLChipFlag.JL_CHIP_FLAG_701X_WATCH:
            case JLChipFlag.JL_CHIP_FLAG_707N_WATCH:
            case JLChipFlag.JL_CHIP_FLAG_681N_WATCH:
                return getString(R.string.device_type_watch);
            case JLChipFlag.JL_CHIP_FLAG_693X_TWS_HEADSET:
            case JLChipFlag.JL_CHIP_FLAG_697X_TWS_HEADSET:
                return getString(R.string.device_type_tws);
            case JLChipFlag.JL_CHIP_FLAG_692X_AI_SOUNDBOX:
            case JLChipFlag.JL_CHIP_FLAG_692X_ST_SOUNDBOX:
            case JLChipFlag.JL_CHIP_FLAG_696X_SOUNDBOX:
            case JLChipFlag.JL_CHIP_FLAG_696X_TWS_SOUNDBOX:
                return getString(R.string.device_type_soundbox);
            case JLChipFlag.JL_CHIP_FLAG_695X_CHARGINGBIN:
                return getString(R.string.device_type_charging_bin);
            case JLChipFlag.JL_CHIP_FLAG_695X_SOUND_CARD:
                return getString(R.string.device_type_sound_card);
            case JLChipFlag.JL_CHIP_FLAG_MANIFEST_EARPHONE:
                return getString(R.string.device_type_earphone);
            case JLChipFlag.JL_COLOR_SCREEN_CHARGING_CASE:
                return getString(R.string.device_type_color_screen_charging_case);
            case JLChipFlag.JL_CHIP_FLAG_DONGLE_SDK:
                return getString(R.string.device_type_dongle);
            case JLChipFlag.JL_CHIP_FLAG_POWER_BANK_SDK:
                return getString(R.string.device_type_power_bank);
            case JLChipFlag.COMMON_SDK:
                return getString(R.string.device_type_common);
            default:
                return getString(R.string.device_type_unknown);
        }
    }

    private String buildProductInfo(DeviceInfo deviceInfo) {
        StringBuilder builder = new StringBuilder();
        String projectCode = deviceInfo.getProjectCode();
        if (!TextUtils.isEmpty(projectCode)) {
            builder.append(getString(R.string.device_product_project_code, projectCode));
        }
        int vid = deviceInfo.getVid();
        int pid = deviceInfo.getPid();
        int uid = deviceInfo.getUid();
        if (vid != 0 || pid != 0 || uid != 0) {
            if (builder.length() > 0) builder.append("\n");
            builder.append(String.format(Locale.US, "VID: 0x%04X  PID: 0x%04X  UID: 0x%04X", vid, pid, uid));
        }
        String customVersion = deviceInfo.getCustomVersionMsg();
        if (!TextUtils.isEmpty(customVersion)) {
            if (builder.length() > 0) builder.append("\n");
            builder.append(getString(R.string.device_product_custom_version, customVersion));
        }
        return builder.length() == 0 ? "-" : builder.toString();
    }

    private void refreshStressItems() {
        if (null == mStressAdapter || null == mViewModel) return;
        mViewModel.obtainStressTestItems();
        applyLoadedConfigToItems();
        mViewModel.normalizeStressSelectionOrder();
        mStressAdapter.setNewInstance(mViewModel.getStressTestItems());
    }

    private void applyLoadedConfigToItems() {
        if (null == mLoadedConfig) return;
        mViewModel.prepareStressConfigSelectionOrder(mLoadedConfig);
        for (StressTestConfigItem configItem : mLoadedConfig.getItems()) {
            if (mAppliedConfigFunctions.contains(configItem.getFunctionId())) continue;
            if (mViewModel.applyStressConfigItem(configItem)) {
                mAppliedConfigFunctions.add(configItem.getFunctionId());
            }
        }
    }

    private void updateIntervalText() {
        if (null == mStressBinding) return;
        mStressBinding.tvStressInterval.setText(getString(R.string.stress_test_interval_value, mIntervalMs / 1000));
    }

    private void updateRoundsText() {
        if (null == mStressBinding) return;
        mStressBinding.tvStressRounds.setText(getString(R.string.stress_test_rounds_value, mRounds));
    }

    private void onTestFunctionClick(DeviceFunction function) {
        switch (function.getId()) {
            case DeviceFunction.FUNC_FILE_TRANSFER:
                showDevSelectDialog(this::startFileTransferTest);
                break;
            case DeviceFunction.FUNC_MUSIC_TRANSFER:
                showDevSelectDialog(DeviceFunctionViewModel.getOnlineMusicTransferStorages(), sdCardBean -> {
                    try {
                        ITestTask task = new TestTaskQueue.Factory(1,
                                new FileTransferTask.RandomMusicFactory(sdCardBean)).create();
                        startTaskWithDialog(task);
                    } catch (Exception e) {
                        showTips(getString(R.string.create_test_task_failed) + e.getMessage());
                    }
                });
                break;
            case DeviceFunction.FUNC_CONTACTS:
                runSingleTest(new NewContestTestTask.Factory(requireContext().getApplicationContext()));
                break;
            case DeviceFunction.FUNC_FILE_BROWSE:
                showDevSelectDialog(sdCardBean -> {
                    Bundle args = new Bundle();
                    args.putInt(FilesFragment.KEY_SDCARDBEAD_INDEX, sdCardBean.getIndex());
                    ContentActivity.startContentActivity(requireContext(), FilesFragment.class.getCanonicalName(), args);
                });
                break;
            case DeviceFunction.FUNC_INSERT_WATCH:
                runSingleTest(new FatFileTestTask.Factory(false));
                break;
            case DeviceFunction.FUNC_INSERT_WATCH_BG:
                runSingleTest(new FatFileTestTask.Factory(true));
                break;
            case DeviceFunction.FUNC_WATCH_BROWSE:
                if (checkDeviceIsDisconnected()) return;
                ContentActivity.startContentActivity(requireContext(), WatchBrowseFragment.class.getCanonicalName());
                break;
            case DeviceFunction.FUNC_RANDOM_TEST:
                startRandomTest();
                break;
            case DeviceFunction.FUNC_SMALL_FILE_TRANSFER:
                ContentActivity.startContentActivity(requireContext(), SmallFileFragment.class.getCanonicalName());
                break;
            case DeviceFunction.FUNC_UPGRADE:
                if (checkDeviceIsDisconnected()) return;
                ContentActivity.startContentActivity(requireContext(), UpgradeFragment.class.getCanonicalName());
                break;
            case DeviceFunction.FUNC_NETWORK_UPDATE:
                startNetworkUpdate();
                break;
            case DeviceFunction.FUNC_WEATHER_SYNC:
                if (checkDeviceIsDisconnected()) return;
                ContentActivity.startContentActivity(requireContext(), SyncWeatherFragment.class.getCanonicalName());
                break;
            case DeviceFunction.FUNC_MESSAGE_SYNC:
                if (checkDeviceIsDisconnected()) return;
                ContentActivity.startContentActivity(requireContext(), SyncMessageFragment.class.getCanonicalName());
                break;
            case DeviceFunction.FUNC_RECORD_TEST:
                if (checkDeviceIsDisconnected()) return;
                ContentActivity.startContentActivity(requireContext(), RecordTestFragment.class.getCanonicalName());
                break;
            case DeviceFunction.FUNC_STREAMING_CTRL:
                if (checkDeviceIsDisconnected()) return;
                ContentActivity.startContentActivity(requireContext(), StreamingCtrlFragment.class.getCanonicalName());
                break;
            case DeviceFunction.FUNC_PUSH_STREAMING:
                if (checkDeviceIsDisconnected()) return;
                ContentActivity.startContentActivity(requireContext(), PushStreamingFragment.class.getCanonicalName());
                break;
            case DeviceFunction.FUNC_NAVIGATION_AMAP:
                if (checkDeviceIsDisconnected()) return;
                tryToNavigationFragment(MapProvider.AMAP);
                break;
            case DeviceFunction.FUNC_NAVIGATION_BAIDU:
                if (checkDeviceIsDisconnected()) return;
                tryToNavigationFragment(MapProvider.BAIDU);
                break;
        }
    }

    private void runSingleTest(ITaskFactory factory) {
        try {
            ITestTask task = new TestTaskQueue.Factory(1, factory).create();
            startTaskWithDialog(task);
        } catch (Exception e) {
            showTips(getString(R.string.create_test_task_failed) + e.getMessage());
        }
    }

    private void startRandomTest() {
        List<SDCardBean> list = FileBrowseManager.getInstance().getOnlineDev();
        if (list.isEmpty()) {
            showTips(getString(R.string.msg_read_file_err_offline));
            return;
        }
        try {
            ITestTask task = new RandomTaskFactory(list.get(0), 1).create();
            startTaskWithDialog(task);
        } catch (Exception e) {
            showTips(getString(R.string.create_test_task_failed) + e.getMessage());
        }
    }

    private void startNetworkUpdate() {
        if (checkDeviceIsDisconnected()) return;
        final WatchConfigure configure = mViewModel.getWatchManager()
                .getWatchConfigure(mViewModel.getConnectedDevice());
        if (configure != null && configure.getFunctionOption().isSupportNetworkModule()) {
            ContentActivity.startContentActivity(requireContext(), NetworkOtaFragment.class.getCanonicalName());
        } else {
            showTips(getString(R.string.unsupport_func_tips));
        }
    }

    private void startFileTransferTest(SDCardBean sdCardBean) {
        showFileSelect(file -> {
            try {
                ITestTask task = new TestTaskQueue.Factory(1,
                        new FileTransferTask.Factory(sdCardBean, file.getPath())).create();
                startTaskWithDialog(task);
            } catch (Exception e) {
                showTips(getString(R.string.create_test_task_failed) + e.getMessage());
            }
        });
    }

    private void startTaskWithDialog(ITestTask testTask) {
        LogDialog dialog = new LogDialog(testTask, v -> testTask.stopTest());
        dialog.setNextTask(error -> mViewModel.clearTestTask());
        if (testTask instanceof TestTaskQueue) {
            TestTaskQueue queue = (TestTaskQueue) testTask;
            queue.delayTask = 3000;
        }
        mViewModel.setTestTask(testTask);
        dialog.show(getChildFragmentManager(), LogDialog.class.getSimpleName());
        testTask.startTest();
    }

    private void showCountDialog(StressTestItem item) {
        if (null == item || !isFragmentValid()) return;
        new InputDialog.Builder()
                .setTitle(getString(R.string.stress_test_count_title))
                .setHint(getString(R.string.stress_test_count_range))
                .setText(String.valueOf(item.getCount()))
                .setInputType(InputType.TYPE_CLASS_NUMBER)
                .setLimitSize(3)
                .setConfirmClick((dialog, view, data) -> {
                    int count = parseValue(String.valueOf(data), -1);
                    if (count < MIN_TEST_COUNT || count > MAX_TEST_COUNT) {
                        showTips(String.format(Locale.getDefault(), "%s [%d, %d]",
                                getString(R.string.input_value_err), MIN_TEST_COUNT, MAX_TEST_COUNT));
                        return;
                    }
                    StressTestItem target = findStressItem(item.getFunctionId());
                    if (null == target) target = item;
                    target.setCount(count);
                    if (null != mStressAdapter) {
                        int position = mStressAdapter.getData().indexOf(target);
                        if (position >= 0) mStressAdapter.notifyItemChanged(position);
                    }
                    saveStressConfig();
                })
                .build()
                .show(getChildFragmentManager(), "stress_count");
    }

    private void showIntervalDialog() {
        if (!isFragmentValid()) return;
        new InputDialog.Builder()
                .setTitle(getString(R.string.stress_test_interval_title))
                .setHint(getString(R.string.stress_test_interval_range))
                .setText(String.valueOf(mIntervalMs / 1000))
                .setInputType(InputType.TYPE_CLASS_NUMBER)
                .setLimitSize(2)
                .setConfirmClick((dialog, view, data) -> {
                    int second = parseValue(String.valueOf(data), -1);
                    if (second < 0 || second > MAX_INTERVAL_SECOND) {
                        showTips(String.format(Locale.getDefault(), "%s [0, %d]",
                                getString(R.string.input_value_err), MAX_INTERVAL_SECOND));
                        return;
                    }
                    mIntervalMs = second * 1000;
                    updateIntervalText();
                    saveStressConfig();
                })
                .build()
                .show(getChildFragmentManager(), "stress_interval");
    }

    private void showRoundsDialog() {
        if (!isFragmentValid()) return;
        new InputDialog.Builder()
                .setTitle(getString(R.string.stress_test_rounds_title))
                .setHint(getString(R.string.stress_test_rounds_range))
                .setText(String.valueOf(mRounds))
                .setInputType(InputType.TYPE_CLASS_NUMBER)
                .setLimitSize(3)
                .setConfirmClick((dialog, view, data) -> {
                    int rounds = parseValue(String.valueOf(data), -1);
                    if (rounds < MIN_TEST_COUNT || rounds > MAX_TEST_COUNT) {
                        showTips(String.format(Locale.getDefault(), "%s [%d, %d]",
                                getString(R.string.input_value_err), MIN_TEST_COUNT, MAX_TEST_COUNT));
                        return;
                    }
                    mRounds = rounds;
                    updateRoundsText();
                    saveStressConfig();
                })
                .build()
                .show(getChildFragmentManager(), "stress_rounds");
    }

    private int parseValue(String text, int defaultValue) {
        if (TextUtils.isEmpty(text) || !TextUtils.isDigitsOnly(text)) return defaultValue;
        try {
            return Integer.parseInt(text);
        } catch (Exception e) {
            return defaultValue;
        }
    }

    private void startStressTest() {
        if (checkDeviceIsDisconnected()) return;
        List<StressTestItem> selected = mViewModel.getSelectedStressTestItems();
        if (selected.isEmpty()) {
            showTips(getString(R.string.stress_test_select_empty));
            return;
        }
        boolean needMusicStorage = false;
        for (StressTestItem item : selected) {
            if (item.getFunctionId() == DeviceFunction.FUNC_UPGRADE) {
                int minFiles = item.getCount() > 1
                        ? OtaCaseSpec.MIN_MULTI_FILE_COUNT : OtaCaseSpec.MIN_SINGLE_FILE_COUNT;
                if (item.getOtaFileCount() < minFiles) {
                    showTips(getString(R.string.stress_test_ota_min_tip, minFiles));
                    showOtaFileSelectDialog(item, null);
                    return;
                }
            } else if (item.getFunctionId() == DeviceFunction.FUNC_FILE_TRANSFER) {
                if (item.getFileCount() < 1) {
                    showTips(getString(R.string.stress_test_file_min_tip, 1));
                    showTransferFileSelectDialog(item, null);
                    return;
                }
                if (null == findOnlineStorage(item.getStorageIndex())) {
                    showTips(getString(R.string.stress_test_file_storage_tip));
                    showTransferStorageSelectDialog(item);
                    return;
                }
            } else if (item.getFunctionId() == DeviceFunction.FUNC_MUSIC_TRANSFER) {
                needMusicStorage = true;
            }
        }
        if (!needMusicStorage) {
            doStartStressTest(selected, -1);
            return;
        }
        List<SDCardBean> storageList = DeviceFunctionViewModel.getOnlineMusicTransferStorages();
        if (storageList.isEmpty()) {
            showTips(getString(R.string.msg_read_file_err_offline));
            return;
        }
        //压测任务使用完整在线存储器列表构建，索引需要按完整列表计算
        List<SDCardBean> onlineDevices = new ArrayList<>(FileBrowseManager.getInstance().getOnlineDev());
        showDevSelectDialog(storageList,
                sdCardBean -> doStartStressTest(selected, onlineDevices.indexOf(sdCardBean)));
    }

    private void doStartStressTest(List<StressTestItem> selected, int musicSdCardIndex) {
        List<StressTestCaseSpec> caseSpecs = new ArrayList<>();
        for (StressTestItem item : selected) {
            switch (item.getFunctionId()) {
                case DeviceFunction.FUNC_FILE_TRANSFER:
                    caseSpecs.add(new FileTransferCaseSpec(item.getName(), item.getCount(),
                            item.getStorageIndex(), item.getFilePaths()));
                    break;
                case DeviceFunction.FUNC_MUSIC_TRANSFER:
                    caseSpecs.add(new MusicTransferCaseSpec(item.getName(), item.getCount(), musicSdCardIndex));
                    break;
                case DeviceFunction.FUNC_CONTACTS:
                    caseSpecs.add(new ContactsCaseSpec(item.getName(), item.getCount()));
                    break;
                case DeviceFunction.FUNC_INSERT_WATCH:
                    caseSpecs.add(new InsertWatchCaseSpec(item.getName(), item.getCount()));
                    break;
                case DeviceFunction.FUNC_INSERT_WATCH_BG:
                    caseSpecs.add(new InsertWatchBgCaseSpec(item.getName(), item.getCount()));
                    break;
                case DeviceFunction.FUNC_UPGRADE:
                    caseSpecs.add(new OtaCaseSpec(item.getName(), item.getCount(), item.getOtaFilePaths()));
                    break;
                case DeviceFunction.FUNC_SMALL_FILE_TRANSFER:
                    caseSpecs.add(new SmallFileTransferCaseSpec(item.getName(), item.getCount()));
                    break;
                case DeviceFunction.FUNC_MESSAGE_SYNC:
                    caseSpecs.add(new MessageSyncCaseSpec(item.getName(), item.getCount()));
                    break;
                case DeviceFunction.FUNC_WEATHER_SYNC:
                    caseSpecs.add(new WeatherSyncCaseSpec(item.getName(), item.getCount()));
                    break;
            }
        }
        if (caseSpecs.isEmpty()) {
            showTips(getString(R.string.stress_test_select_empty));
            return;
        }
        saveStressConfig();
        StressTestPlan plan = new StressTestPlan(AppUtil.getDeviceName(mViewModel.device),
                mViewModel.device.getAddress(), mIntervalMs, mRounds, caseSpecs);
        StressTestActivity.start(requireContext(), plan);
    }

    private void showOtaFileSelectDialog(StressTestItem item, @Nullable List<String> extraCheckedPaths) {
        if (null == item || !isFragmentValid()) return;
        String dirPath = AppUtil.createFilePath(requireContext(), WatchTestConstant.DIR_UPDATE);
        File dir = null == dirPath ? null : new File(dirPath);
        File[] fileArray = null == dir ? null : dir.listFiles((d, name) -> {
            String lower = name.toLowerCase(Locale.ROOT);
            return lower.endsWith(".ufw") || lower.endsWith(".zip");
        });
        if (null == fileArray || fileArray.length == 0) {
            showOtaEmptyDialog();
            return;
        }
        Arrays.sort(fileArray, Comparator.comparing(File::getName, String.CASE_INSENSITIVE_ORDER));
        String[] names = new String[fileArray.length];
        boolean[] checked = new boolean[fileArray.length];
        Set<String> selectedPaths = new HashSet<>(item.getOtaFilePaths());
        if (null != extraCheckedPaths) {
            selectedPaths.addAll(extraCheckedPaths);
        }
        for (int i = 0; i < fileArray.length; i++) {
            names[i] = fileArray[i].getName();
            checked[i] = selectedPaths.contains(fileArray[i].getAbsolutePath());
        }
        new AlertDialog.Builder(requireContext())
                .setTitle(getString(R.string.stress_test_ota_select_title))
                .setMultiChoiceItems(names, checked, (dialog, which, isChecked) -> checked[which] = isChecked)
                .setPositiveButton(getString(R.string.sure), (dialog, which) -> {
                    List<String> selected = new ArrayList<>();
                    for (int i = 0; i < fileArray.length; i++) {
                        if (checked[i]) selected.add(fileArray[i].getAbsolutePath());
                    }
                    StressTestItem target = findStressItem(DeviceFunction.FUNC_UPGRADE);
                    if (null == target) target = item;
                    target.setOtaFilePaths(selected);
                    if (!selected.isEmpty()) {
                        mViewModel.setStressItemSelected(target, true);
                    }
                    if (null != mStressAdapter) {
                        mStressAdapter.notifySelectionChanged();
                    }
                    saveStressConfig();
                })
                .setNeutralButton(getString(R.string.stress_test_ota_import), (dialog, which) ->
                        mImportOtaFileLauncher.launch(new String[]{"*/*"}))
                .setNegativeButton(getString(R.string.cancel), null)
                .create()
                .show();
    }

    private void showOtaEmptyDialog() {
        if (!isFragmentValid()) return;
        new TipsDialog.Builder()
                .title(getString(R.string.stress_test_ota_select_title))
                .content(getString(R.string.stress_test_ota_empty))
                .cancelBtn(getString(R.string.cancel), (dialog, view, data) -> dialog.dismiss())
                .confirmBtn(getString(R.string.stress_test_ota_import), (dialog, view, data) -> {
                    dialog.dismiss();
                    mImportOtaFileLauncher.launch(new String[]{"*/*"});
                })
                .build()
                .show(getChildFragmentManager(), "stress_ota_empty");
    }

    private void handleImportedOtaFiles(@Nullable List<Uri> uris) {
        if (null == uris || uris.isEmpty() || !isFragmentValid()) return;
        if (!isFileExecutorAvailable()) return;
        final Context appContext = requireContext().getApplicationContext();
        showLoading(getString(R.string.stress_test_importing));
        mFileExecutor.execute(() -> {
            List<String> importedPaths = new ArrayList<>();
            String dirPath = AppUtil.createFilePath(appContext, WatchTestConstant.DIR_UPDATE);
            for (Uri uri : uris) {
                File file = FileUtil.copyFileFromUri(appContext, uri, dirPath, ".ufw", ".zip");
                if (null != file && file.isFile()) {
                    importedPaths.add(file.getAbsolutePath());
                }
            }
            if (!isAdded()) return;
            uiHandler.post(() -> {
                dismissLoading();
                if (importedPaths.isEmpty()) {
                    showTips(getString(R.string.stress_test_import_failed));
                    return;
                }
                StressTestItem otaItem = findStressItem(DeviceFunction.FUNC_UPGRADE);
                if (null == otaItem) {
                    showTips(getString(R.string.unsupport_func_tips));
                    return;
                }
                showOtaFileSelectDialog(otaItem, importedPaths);
            });
        });
    }

    @Nullable
    private SDCardBean findOnlineStorage(int storageIndex) {
        if (storageIndex < 0) return null;
        for (SDCardBean sdCardBean : FileBrowseManager.getInstance().getOnlineDev()) {
            if (null != sdCardBean && sdCardBean.getIndex() == storageIndex) {
                return sdCardBean;
            }
        }
        return null;
    }

    private void showTransferStorageSelectDialog(StressTestItem item) {
        if (null == item || !isFragmentValid()) return;
        List<SDCardBean> list = new ArrayList<>(FileBrowseManager.getInstance().getOnlineDev());
        if (list.isEmpty()) {
            showTips(getString(R.string.msg_read_file_err_offline));
            return;
        }
        if (list.size() == 1) {
            updateTransferStorage(item, list.get(0));
            return;
        }
        String[] names = new String[list.size()];
        for (int i = 0; i < list.size(); i++) {
            names[i] = list.get(i).getName();
        }
        new AlertDialog.Builder(requireContext())
                .setTitle(getString(R.string.stress_test_select_storage))
                .setItems(names, (dialog, which) -> updateTransferStorage(item, list.get(which)))
                .setNegativeButton(getString(R.string.cancel), null)
                .show();
    }

    private void updateTransferStorage(StressTestItem item, SDCardBean sdCardBean) {
        StressTestItem target = findStressItem(DeviceFunction.FUNC_FILE_TRANSFER);
        if (null == target) target = item;
        target.setStorageIndex(sdCardBean.getIndex());
        target.setStorageName(sdCardBean.getName());
        if (null != mStressAdapter) {
            int position = mStressAdapter.getData().indexOf(target);
            if (position >= 0) mStressAdapter.notifyItemChanged(position);
        }
        saveStressConfig();
    }

    private void showTransferFileSelectDialog(StressTestItem item, @Nullable List<String> extraCheckedPaths) {
        if (null == item || !isFragmentValid()) return;
        List<File> files = new ArrayList<>();
        listFile(requireContext().getExternalFilesDir(null), files);
        if (files.isEmpty()) {
            showTransferFileEmptyDialog();
            return;
        }
        files.sort(Comparator.comparing(File::getName, String.CASE_INSENSITIVE_ORDER));
        String[] names = new String[files.size()];
        boolean[] checked = new boolean[files.size()];
        Set<String> selectedPaths = new HashSet<>(item.getFilePaths());
        if (null != extraCheckedPaths) {
            selectedPaths.addAll(extraCheckedPaths);
        }
        for (int i = 0; i < files.size(); i++) {
            names[i] = files.get(i).getName();
            checked[i] = selectedPaths.contains(files.get(i).getAbsolutePath());
        }
        new AlertDialog.Builder(requireContext())
                .setTitle(getString(R.string.stress_test_file_select_title))
                .setMultiChoiceItems(names, checked, (dialog, which, isChecked) -> checked[which] = isChecked)
                .setPositiveButton(getString(R.string.sure), (dialog, which) -> {
                    List<String> selected = new ArrayList<>();
                    for (int i = 0; i < files.size(); i++) {
                        if (checked[i]) selected.add(files.get(i).getAbsolutePath());
                    }
                    StressTestItem target = findStressItem(DeviceFunction.FUNC_FILE_TRANSFER);
                    if (null == target) target = item;
                    target.setFilePaths(selected);
                    if (!selected.isEmpty()) {
                        mViewModel.setStressItemSelected(target, true);
                    }
                    if (null != mStressAdapter) {
                        mStressAdapter.notifySelectionChanged();
                    }
                    saveStressConfig();
                })
                .setNeutralButton(getString(R.string.stress_test_file_import), (dialog, which) ->
                        mImportTransferFileLauncher.launch(new String[]{"*/*"}))
                .setNegativeButton(getString(R.string.cancel), null)
                .create()
                .show();
    }

    private void showTransferFileEmptyDialog() {
        if (!isFragmentValid()) return;
        new TipsDialog.Builder()
                .title(getString(R.string.stress_test_file_select_title))
                .content(getString(R.string.stress_test_file_empty))
                .cancelBtn(getString(R.string.cancel), (dialog, view, data) -> dialog.dismiss())
                .confirmBtn(getString(R.string.stress_test_file_import), (dialog, view, data) -> {
                    dialog.dismiss();
                    mImportTransferFileLauncher.launch(new String[]{"*/*"});
                })
                .build()
                .show(getChildFragmentManager(), "stress_transfer_file_empty");
    }

    private void handleImportedTransferFiles(@Nullable List<Uri> uris) {
        if (null == uris || uris.isEmpty() || !isFragmentValid()) return;
        if (!isFileExecutorAvailable()) return;
        final Context appContext = requireContext().getApplicationContext();
        showLoading(getString(R.string.stress_test_file_importing));
        mFileExecutor.execute(() -> {
            List<String> importedPaths = new ArrayList<>();
            String dirPath = AppUtil.createFilePath(appContext, WatchTestConstant.DIR_TRANSFER);
            for (Uri uri : uris) {
                File file = FileUtil.copyFileFromUri(appContext, uri, dirPath);
                if (null != file && file.isFile()) {
                    importedPaths.add(file.getAbsolutePath());
                }
            }
            if (!isAdded()) return;
            uiHandler.post(() -> {
                dismissLoading();
                if (importedPaths.isEmpty()) {
                    showTips(getString(R.string.stress_test_file_import_failed));
                    return;
                }
                StressTestItem transferItem = findStressItem(DeviceFunction.FUNC_FILE_TRANSFER);
                if (null == transferItem) {
                    showTips(getString(R.string.unsupport_func_tips));
                    return;
                }
                showTransferFileSelectDialog(transferItem, importedPaths);
            });
        });
    }

    private StressTestItem findStressItem(int functionId) {
        for (StressTestItem item : mViewModel.getStressTestItems()) {
            if (item.getFunctionId() == functionId) return item;
        }
        return null;
    }

    private void showPlanManageDialog() {
        if (!isFragmentValid()) return;
        String[] items = new String[]{
                getString(R.string.stress_test_plan_import),
                getString(R.string.stress_test_plan_export)
        };
        new AlertDialog.Builder(requireContext())
                .setTitle(getString(R.string.stress_test_plan))
                .setItems(items, (dialog, which) -> {
                    if (which == 0) {
                        mImportPlanLauncher.launch(new String[]{"application/json", "text/plain", "*/*"});
                    } else {
                        exportStressPlan();
                    }
                })
                .create()
                .show();
    }

    private void exportStressPlan() {
        if (null == mViewModel || mViewModel.getStressTestItems().isEmpty()) {
            showTips(getString(R.string.stress_test_plan_invalid));
            return;
        }
        StressTestConfig config = mViewModel.buildStressConfig(mIntervalMs, mRounds);
        mConfigStore.save(config);
        mPendingPlanJson = mConfigStore.toJson(config);
        if (TextUtils.isEmpty(mPendingPlanJson)) {
            showTips(getString(R.string.stress_test_plan_export_failed,
                    getString(R.string.stress_test_plan_invalid)));
            return;
        }
        String deviceName = sanitizeFileName(AppUtil.getDeviceName(mViewModel.device));
        String fileName = getString(R.string.stress_test_plan_file_name, deviceName,
                PLAN_FILE_TIME_FORMAT.format(new Date()));
        mExportPlanLauncher.launch(fileName);
    }

    private void handleExportPlanResult(@Nullable Uri uri) {
        if (null == uri || TextUtils.isEmpty(mPendingPlanJson) || !isFragmentValid()) {
            mPendingPlanJson = null;
            return;
        }
        if (!isFileExecutorAvailable()) {
            mPendingPlanJson = null;
            return;
        }
        String json = mPendingPlanJson;
        mPendingPlanJson = null;
        final Context appContext = requireContext().getApplicationContext();
        showLoading();
        mFileExecutor.execute(() -> {
            String error = null;
            try (OutputStream outputStream = appContext.getContentResolver().openOutputStream(uri)) {
                if (null == outputStream)
                    throw new IllegalStateException("open output stream failed");
                outputStream.write(json.getBytes(StandardCharsets.UTF_8));
                outputStream.flush();
            } catch (Exception e) {
                error = e.getMessage();
            }
            final String err = error;
            if (!isAdded()) return;
            uiHandler.post(() -> {
                dismissLoading();
                if (null == err) {
                    showTips(getString(R.string.stress_test_plan_export_success));
                } else {
                    showTips(getString(R.string.stress_test_plan_export_failed, err));
                }
            });
        });
    }

    private void handleImportPlanResult(@Nullable Uri uri) {
        if (null == uri || !isFragmentValid()) return;
        if (!isFileExecutorAvailable()) return;
        final Context appContext = requireContext().getApplicationContext();
        final String invalidMessage = appContext.getString(R.string.stress_test_plan_invalid);
        showLoading();
        mFileExecutor.execute(() -> {
            StressTestConfig config = null;
            String error = null;
            try (InputStream inputStream = appContext.getContentResolver().openInputStream(uri)) {
                if (null == inputStream)
                    throw new IllegalStateException("open input stream failed");
                ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
                byte[] buffer = new byte[4096];
                int size;
                while ((size = inputStream.read(buffer)) != -1) {
                    outputStream.write(buffer, 0, size);
                }
                config = mConfigStore.fromJson(outputStream.toString(StandardCharsets.UTF_8.name()));
                if (null == config) error = invalidMessage;
            } catch (Exception e) {
                error = e.getMessage();
            }
            final StressTestConfig importedConfig = config;
            final String err = error;
            if (!isAdded()) return;
            uiHandler.post(() -> {
                dismissLoading();
                if (null == importedConfig) {
                    showTips(getString(R.string.stress_test_plan_import_failed,
                            null == err ? invalidMessage : err));
                    return;
                }
                mViewModel.obtainStressTestItems();
                mLoadedConfig = importedConfig;
                mAppliedConfigFunctions.clear();
                refreshStressItems();
                if (mAppliedConfigFunctions.isEmpty()) {
                    mLoadedConfig = null;
                    mAppliedConfigFunctions.clear();
                    showTips(invalidMessage);
                    return;
                }
                mIntervalMs = Math.max(0, Math.min(MAX_INTERVAL_SECOND * 1000, importedConfig.getIntervalMs()));
                mRounds = Math.max(StressTestConfig.DEFAULT_ROUNDS,
                        Math.min(StressTestConfig.MAX_ROUNDS, importedConfig.getRounds()));
                updateIntervalText();
                updateRoundsText();
                saveStressConfig();
                showTips(getString(R.string.stress_test_plan_import_success));
            });
        });
    }

    private boolean isFileExecutorAvailable() {
        return null != mFileExecutor && !mFileExecutor.isShutdown();
    }

    private void loadStressConfigIfNeeded() {
        if (mStressConfigLoaded || null == mViewModel) return;
        mStressConfigLoaded = true;
        StressTestConfig config = mConfigStore.load(mViewModel.device.getAddress());
        if (null == config) return;
        mLoadedConfig = config;
        mAppliedConfigFunctions.clear();
        mIntervalMs = Math.max(0, Math.min(MAX_INTERVAL_SECOND * 1000, config.getIntervalMs()));
        mRounds = Math.max(StressTestConfig.DEFAULT_ROUNDS,
                Math.min(StressTestConfig.MAX_ROUNDS, config.getRounds()));
        updateIntervalText();
        updateRoundsText();
        refreshStressItems();
    }

    private void saveStressConfig() {
        if (!mStressMode || null == mViewModel) return;
        if (mViewModel.getStressTestItems().isEmpty()) return;
        StressTestConfig config = mViewModel.buildStressConfig(mIntervalMs, mRounds);
        mConfigStore.save(config);
    }

    private String sanitizeFileName(String name) {
        if (TextUtils.isEmpty(name)) return "device";
        return name.replaceAll("[^a-zA-Z0-9._-]", "_");
    }

    private void showDevSelectDialog(OnSelect<SDCardBean> select) {
        showDevSelectDialog(new ArrayList<>(FileBrowseManager.getInstance().getOnlineDev()), select);
    }

    private void showDevSelectDialog(List<SDCardBean> list, OnSelect<SDCardBean> select) {
        if (checkDeviceIsDisconnected()) return;
        JL_Log.d(tag, "showDevSelectDialog : " + list);
        if (null == list || list.isEmpty()) {
            showTips(getString(R.string.msg_read_file_err_offline));
        } else if (list.size() == 1) {
            select.onSelect(list.get(0));
        } else {
            String[] item = new String[list.size()];
            for (int i = 0; i < item.length; i++) {
                item[i] = list.get(i).getName();
            }
            new AlertDialog.Builder(requireContext())
                    .setTitle(getString(R.string.choose_device))
                    .setItems(item, (dialog, which) -> {
                        if (select != null) {
                            select.onSelect(list.get(which));
                        }
                    })
                    .create().show();
        }
    }

    private void showFileSelect(OnSelect<File> onSelect) {
        if (!checkDeviceConnectedAndStorageExist()) return;
        File file = requireContext().getExternalFilesDir(null);
        if (file == null) return;
        List<File> files = new ArrayList<>();
        listFile(file, files);
        String[] names = new String[files.size()];
        for (int i = 0; i < files.size(); i++) {
            names[i] = files.get(i).getName();
        }
        new AlertDialog.Builder(requireContext())
                .setTitle(getString(R.string.choose_file))
                .setItems(names, (dialog, which) -> {
                    if (onSelect != null) {
                        onSelect.onSelect(files.get(which));
                    }
                })
                .create().show();
    }

    private void listFile(File file, List<File> output) {
        if (null == file || !file.exists()) return;
        final File[] fileArray = file.listFiles();
        if (fileArray == null) return;
        for (File f : fileArray) {
            if (f.isDirectory()) {
                listFile(f, output);
            } else {
                output.add(f);
            }
        }
    }

    private boolean checkDeviceIsDisconnected() {
        if (mViewModel.getConnectedDevice() == null) {
            showTips(getString(R.string.device_is_disconnected));
            return true;
        }
        return false;
    }

    private boolean checkDeviceConnectedAndStorageExist() {
        if (checkDeviceIsDisconnected()) return false;
        if (FileBrowseManager.getInstance().getOnlineDev().isEmpty()) {
            showTips(getString(R.string.msg_read_file_err_offline));
            return false;
        }
        return true;
    }

    private void handleWatchOpData(WatchOpData data) {
        if (data.getOp() != WatchOpData.OP_RESTORE_SYS) return;
        switch (data.getState()) {
            case WatchOpData.STATE_START:
                showWaitingDialog();
                break;
            case WatchOpData.STATE_PROGRESS:
                break;
            case WatchOpData.STATE_END:
                dismissWaitingDialog();
                boolean isOk = data.getResult() == 0;
                int res = isOk ? R.drawable.ic_success_green : R.drawable.ic_fail_yellow;
                String text = isOk ? getString(R.string.restore_system_success) : String.format(Locale.ENGLISH, "%s%s",
                        getString(R.string.restore_system_failure), FatUtil.getFatFsErrorCodeMsg(data.getResult()));
                if (isOk) showTips(text);
                showResultDialog(isOk, res, text);
                break;
        }
    }

    private void showWaitingDialog() {
        if (!isFragmentValid()) return;
        if (null == mWaitingDialog) {
            mWaitingDialog = new WaitingDialog();
        }
        if (!mWaitingDialog.isShow()) {
            mWaitingDialog.show(getChildFragmentManager(), WaitingDialog.class.getSimpleName());
        }
    }

    private void dismissWaitingDialog() {
        if (null != mWaitingDialog) {
            if (mWaitingDialog.isShow()) mWaitingDialog.dismiss();
            mWaitingDialog = null;
        }
    }

    private void showResultDialog(boolean result, int res, String text) {
        if (!isFragmentValid()) return;
        dismissResultDialog();
        mResultDialog = new ResultDialog.Builder()
                .setImgId(res)
                .setOk(result)
                .setResult(text)
                .setCancel(false)
                .setBtnText(getString(R.string.sure))
                .create();
        mResultDialog.setOnResultListener((dialog, isOk) -> {
            dismissResultDialog();
            if (!isOk) {
                mViewModel.disconnectDevice();
            }
        });
        mResultDialog.show(getChildFragmentManager(), ResultDialog.class.getSimpleName());
    }

    private void dismissResultDialog() {
        if (null != mResultDialog) {
            if (mResultDialog.isShow()) mResultDialog.dismiss();
            mResultDialog = null;
        }
    }

    private void showNotifyDialog(String content, int type) {
        if (!isFragmentValid()) return;
        if (null == mNotifyDialog || mNotifyType != type) {
            dismissNotifyDialog();
            mNotifyType = type;
            TipsDialog.Builder builder = new TipsDialog.Builder();
            builder.setCancelable(false);
            mNotifyDialog = builder
                    .title(getString(R.string.tips))
                    .content(content)
                    .cancelBtn(getString(R.string.cancel), (dialog, view, data) -> {
                        dismissNotifyDialog();
                        mViewModel.disconnectDevice();
                    })
                    .confirmBtn(getString(R.string.sure), (dialog, view, data) -> {
                        dismissNotifyDialog();
                        if (type == UpgradeFragment.OTA_FLAG_NETWORK) {
                            ContentActivity.startContentActivity(requireContext(), NetworkOtaFragment.class.getCanonicalName());
                            return;
                        }
                        ContentActivity.startContentActivity(requireContext(), UpgradeFragment.class.getCanonicalName());
                    })
                    .build();
        }
        if (!mNotifyDialog.isShow()) {
            mNotifyDialog.show(getChildFragmentManager(), "notify_update_resource");
        }
    }

    private void dismissNotifyDialog() {
        if (null != mNotifyDialog) {
            if (mNotifyDialog.isShow()) mNotifyDialog.dismiss();
            mNotifyDialog = null;
        }
        mNotifyType = -1;
    }

    private void readDeviceLog() {
        if (mSyncDevLogTask != null) return;
        final WatchManager watchManager = mViewModel.getWatchManager();
        mSyncDevLogTask = new SyncDeviceLogcatTask(watchManager);
        mSyncDevLogTask.setINextTask(error -> {
            final String filePath = mSyncDevLogTask.getOutputFilePath();
            mSyncDevLogTask = null;
            if (error.code == WatchError.ERR_FUNC_NOT_SUPPORT) return;
            int res = error.code == 0 ? R.drawable.ic_success_green : R.drawable.ic_fail_yellow;
            if (error.code == 0) {
                if (null == filePath || filePath.isEmpty()) {
                    //没有错误日志
                    return;
                }
                showResultDialog(true, res, getString(R.string.log_file_save_path, filePath));
                return;
            }
            showTips(String.format(Locale.ENGLISH, "读取异常信息失败.\ncode : %d, %s", error.code, error.msg));
        });
        mSyncDevLogTask.startTest();
    }

    /**
     * 弹出地图隐私政策对话框
     */
    private void showPrivacyDialog(MapProvider provider) {
        TipsDialog.Builder builder = new TipsDialog.Builder();
        builder.setCancelable(false);
        builder.title(getString(R.string.navigation_privacy_title))
                .content(getString(provider.getPrivacyContentRes()))
                .cancelBtn(getString(R.string.navigation_privacy_refuse), (dialog, view, data) -> dialog.dismiss())
                .confirmBtn(getString(R.string.navigation_privacy_agree), (dialog, view, data) -> {
                    dialog.dismiss();
                    ConfigHelper.getInstance().setPrivacyAgreed(true);
                    tryToNavigationFragment(provider);
                })
                .build().show(getChildFragmentManager(), "navigation_privacy");
    }

    /**
     * 进入导航投屏：隐私告知 → 厂商鉴权 → 打开界面
     */
    private void tryToNavigationFragment(MapProvider provider) {
        INaviProvider naviProvider = NaviProviders.of(provider);
        if (!ConfigHelper.getInstance().isPrivacyAgreed()) {
            JL_Log.d(tag, "tryToNavigationFragment", "Privacy policy not agreed, show dialog. provider : " + provider);
            naviProvider.applyPrivacy(requireContext(), false);
            showPrivacyDialog(provider);
            return;
        }
        // 已同意隐私政策，告知SDK后继续初始化
        naviProvider.applyPrivacy(requireContext(), true);
        if (!naviProvider.isLicenseRequired()) {
            launchNavigationFragment(provider);
            return;
        }
        naviProvider.setupLicense(requireContext(), ConfigHelper.getInstance().obtainPhoneId(requireContext()),
                (code, message) -> {
                    JL_Log.d(tag, "setupLicense", "provider : " + provider + ", code : " + code + ", message : " + message);
                    if (code == INaviProvider.AUTH_SUCCESS) {
                        launchNavigationFragment(provider);
                    } else {
                        JL_Log.e(tag, "setupLicense", "license auth failed. code : " + code + ", message : " + message);
                        showTips(getString(provider.getLicenseErrorRes()));
                    }
                });
    }

    private void launchNavigationFragment(MapProvider provider) {
        Bundle bundle = new Bundle();
        bundle.putString(NavigationFragment.ARG_PROVIDER, provider.name());
        ContentActivity.startContentActivity(requireContext(), NavigationFragment.class.getCanonicalName(), bundle);
    }

    private interface OnSelect<T> {

        void onSelect(T t);
    }
}
