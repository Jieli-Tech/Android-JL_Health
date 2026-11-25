package com.jieli.watchtesttool.ui.settings;

import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.ViewModelProvider;

import com.jieli.bluetooth_connect.constant.BluetoothConstant;
import com.jieli.component.utils.SystemUtil;
import com.jieli.component.utils.ToastUtil;
import com.jieli.jl_rcsp.constant.WatchConstant;
import com.jieli.jl_rcsp.util.JL_Log;
import com.jieli.watchtesttool.BuildConfig;
import com.jieli.watchtesttool.R;
import com.jieli.watchtesttool.WatchApplication;
import com.jieli.watchtesttool.databinding.FragmentSettingsBinding;
import com.jieli.watchtesttool.ui.ContentActivity;
import com.jieli.watchtesttool.ui.base.BaseFragment;
import com.jieli.watchtesttool.ui.settings.log.LogFileFragment;
import com.jieli.watchtesttool.util.FileUtil;

import java.util.Locale;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 设置页（原 ConfigDialog）
 * @since 2024/12/27
 */
public class SettingsFragment extends BaseFragment {

    private FragmentSettingsBinding mBinding;
    private SettingsViewModel mViewModel;

    public static SettingsFragment newInstance() {
        return new SettingsFragment();
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        mBinding = FragmentSettingsBinding.inflate(inflater, container, false);
        return mBinding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        mViewModel = new ViewModelProvider(this).get(SettingsViewModel.class);
        initUI();
        addObserver();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        mBinding = null;
    }

    private void initUI() {
        mBinding.viewSettingsTopbar.tvTitle.setText(R.string.tab_settings);
        mBinding.viewSettingsTopbar.tvLeft.setVisibility(View.GONE);

        initVersionInfo();
        initConfigValues();
        initListener();
    }

    private void initVersionInfo() {
        String appVersion = String.format(Locale.ENGLISH, "%s(%d)",
                SystemUtil.getVersionName(requireContext()), SystemUtil.getVersion(requireContext()));
        JL_Log.d(tag, "APP version : " + appVersion);
        mBinding.viewAppVersion.tvTitle.setText(R.string.app_version);
        mBinding.viewAppVersion.tvValue.setText(appVersion);

        String libVersion = String.format(Locale.ENGLISH, "%s(%d)",
                BluetoothConstant.getLibVersionName(), BluetoothConstant.getLibVersionCode());
        mBinding.viewLibBtVersion.tvTitle.setText(R.string.lib_bt_version);
        mBinding.viewLibBtVersion.tvValue.setText(libVersion);

        String watchLibVersion = String.format(Locale.ENGLISH, "%s(%d)",
                WatchConstant.getLibVersionName(), WatchConstant.getLibVersionCode());
        mBinding.viewLibWatchVersion.tvTitle.setText(R.string.lib_watch_version);
        mBinding.viewLibWatchVersion.tvValue.setText(watchLibVersion);

        mBinding.viewLogPath.tvTitle.setText(R.string.log_save_path);
        if (BuildConfig.DEBUG) {
            String logDir = WatchApplication.getWatchApplication().getLogFileDir();
            String displayPath = FileUtil.formatFilePath(logDir);
            if (displayPath.startsWith("/")) {
                displayPath = displayPath.substring(1);
            }
            //路径较长，允许多行显示，避免内容被截断
            mBinding.viewLogPath.tvValue.setSingleLine(false);
            mBinding.viewLogPath.tvValue.setMaxLines(3);
            mBinding.viewLogPath.tvValue.setEllipsize(TextUtils.TruncateAt.END);
            mBinding.viewLogPath.tvValue.setText(displayPath);
            mBinding.viewLogPath.ivArrow.setVisibility(View.VISIBLE);
            mBinding.viewLogPath.getRoot().setOnClickListener(v ->
                    ContentActivity.startContentActivity(requireContext(), LogFileFragment.class.getCanonicalName()));
        } else {
            mBinding.tvLogInfo.setVisibility(View.GONE);
            mBinding.llLogInfo.setVisibility(View.GONE);
        }
    }

    private void initConfigValues() {
        ConfigState state = mViewModel.load();
        mBinding.swSppConnectWay.setChecked(state.isSppConnectWay());
        mBinding.swFilterDevice.setChecked(state.isFilterDevice());
        mBinding.swUseDeviceAuth.setChecked(state.isUseDeviceAuth());
        mBinding.swTestNonWatch.setChecked(!state.isWatchMode());
        mBinding.swStressTestMode.setChecked(state.isStressTestMode());
        mBinding.swTestRecord.setChecked(state.isTestRecord());
        mBinding.etBleMtu.setText(String.valueOf(state.getBleMtu()));

        updateBleMtu(state.isSppConnectWay());
    }

    private void initListener() {
        mBinding.swSppConnectWay.setOnCheckedChangeListener((buttonView, isChecked) -> {
            updateBleMtu(isChecked);
            saveConfig();
        });
        mBinding.swFilterDevice.setOnCheckedChangeListener((buttonView, isChecked) -> saveConfig());
        mBinding.swUseDeviceAuth.setOnCheckedChangeListener((buttonView, isChecked) -> saveConfig());
        mBinding.swTestNonWatch.setOnCheckedChangeListener((buttonView, isChecked) -> saveConfig());
        mBinding.swStressTestMode.setOnCheckedChangeListener((buttonView, isChecked) -> saveConfig());
        mBinding.swTestRecord.setOnCheckedChangeListener((buttonView, isChecked) -> saveConfig());
        mBinding.etBleMtu.setOnFocusChangeListener((v, hasFocus) -> {
            if (!hasFocus) saveConfig();
        });
    }

    private void addObserver() {
        mViewModel.mSaveResultMLD.observe(getViewLifecycleOwner(), result -> {
            if (null == result || !result.isChanged()) return;
            if (result.isConnectionChanged()) {
                ToastUtil.showToastLong(getString(R.string.connection_config_changed_tips));
            } else {
                ToastUtil.showToastShort(getString(R.string.configuration_saved));
            }
        });
    }

    private void updateBleMtu(boolean isSPPConnectWay) {
        mBinding.llBleMtu.setVisibility(isSPPConnectWay ? View.GONE : View.VISIBLE);
        if (!isSPPConnectWay) {
            mBinding.etBleMtu.setText(String.valueOf(mViewModel.load().getBleMtu()));
        }
    }

    private void saveConfig() {
        if (null == mBinding) return;
        ConfigState state = mViewModel.load();
        state.setSppConnectWay(mBinding.swSppConnectWay.isChecked());
        state.setFilterDevice(mBinding.swFilterDevice.isChecked());
        state.setUseDeviceAuth(mBinding.swUseDeviceAuth.isChecked());
        state.setWatchMode(!mBinding.swTestNonWatch.isChecked());
        state.setStressTestMode(mBinding.swStressTestMode.isChecked());
        state.setTestRecord(mBinding.swTestRecord.isChecked());

        String bleMtuText = mBinding.etBleMtu.getText().toString();
        if (!TextUtils.isEmpty(bleMtuText) && TextUtils.isDigitsOnly(bleMtuText)) {
            int temp = Integer.parseInt(bleMtuText);
            if (temp >= com.jieli.jl_bt_ota.constant.BluetoothConstant.BLE_MTU_MIN
                    && temp <= com.jieli.jl_bt_ota.constant.BluetoothConstant.BLE_MTU_MAX) {
                state.setBleMtu(temp);
            } else {
                mBinding.etBleMtu.setError(String.format(Locale.getDefault(), "%s: [%d, %d]",
                        getString(R.string.input_value_err),
                        com.jieli.jl_bt_ota.constant.BluetoothConstant.BLE_MTU_MIN,
                        com.jieli.jl_bt_ota.constant.BluetoothConstant.BLE_MTU_MAX));
                return;
            }
        }
        mViewModel.save(state);
    }
}
