package com.jieli.watchtesttool.ui.device;

import android.Manifest;
import android.bluetooth.BluetoothDevice;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.jieli.bluetooth_connect.util.BluetoothUtil;
import com.jieli.bluetooth_connect.util.ConnectUtil;
import com.jieli.jl_rcsp.constant.StateCode;
import com.jieli.watchtesttool.R;
import com.jieli.watchtesttool.data.bean.device.DeviceConnection;
import com.jieli.watchtesttool.data.bean.Event;
import com.jieli.watchtesttool.data.bean.HistoryDevice;
import com.jieli.watchtesttool.data.bean.device.ScanDevice;
import com.jieli.watchtesttool.databinding.FragmentDeviceBinding;
import com.jieli.watchtesttool.ui.ContentActivity;
import com.jieli.watchtesttool.ui.base.BaseFragment;
import com.jieli.watchtesttool.ui.test.DeviceFunctionFragment;
import com.jieli.watchtesttool.ui.widget.dialog.TipsDialog;
import com.jieli.watchtesttool.ui.widget.dialog.WaitingDialog;
import com.jieli.watchtesttool.util.AppUtil;
import com.jieli.watchtesttool.util.WatchTestConstant;

import java.util.ArrayList;

import permissions.dispatcher.NeedsPermission;
import permissions.dispatcher.OnPermissionDenied;
import permissions.dispatcher.OnShowRationale;
import permissions.dispatcher.PermissionRequest;
import permissions.dispatcher.RuntimePermissions;

/**
 * 设备页：我的设备 + 可连接设备
 *
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 */
@RuntimePermissions
public class DeviceFragment extends BaseFragment {

    /**
     * 防止重复进入测试页
     */
    private final static long NAVIGATE_LOCK_TIME = 2000L;

    private FragmentDeviceBinding mBinding;
    private DeviceViewModel mViewModel;

    private ScanDeviceAdapter mScanDeviceAdapter;
    private HistoryDeviceAdapter mHistoryDeviceAdapter;

    private WaitingDialog mWaitingDialog;
    private final Handler mHandler = new Handler(Looper.getMainLooper());

    private boolean isNavigating;
    private boolean isCheckedInitialConnection;
    private boolean isResumed;

    public static DeviceFragment newInstance() {
        return new DeviceFragment();
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        mBinding = FragmentDeviceBinding.inflate(inflater, container, false);
        mBinding.srlDeviceRefresh.setColorSchemeColors(ContextCompat.getColor(requireContext(), android.R.color.black),
                ContextCompat.getColor(requireContext(), android.R.color.darker_gray),
                ContextCompat.getColor(requireContext(), android.R.color.black),
                ContextCompat.getColor(requireContext(), android.R.color.background_light));
        mBinding.srlDeviceRefresh.setProgressBackgroundColorSchemeColor(Color.WHITE);
        mBinding.srlDeviceRefresh.setSize(SwipeRefreshLayout.DEFAULT);
        return mBinding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        mViewModel = new ViewModelProvider(this).get(DeviceViewModel.class);
        initUI();
        addObserver();
        if (!ConnectUtil.isHasLocationPermission(requireContext())) {
            DeviceFragmentPermissionsDispatcher.checkAppRequestPermissionsWithPermissionCheck(this);
        } else {
            scanDevice(true);
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        isResumed = true;
        //从功能页返回后立即解除跳转锁，避免短时间内再次进入时点击无响应
        isNavigating = false;
        if (mViewModel == null) return;
        mViewModel.getHistoryList();
        if (!isCheckedInitialConnection) {
            isCheckedInitialConnection = true;
            //应用启动时设备可能已经自动连接，直接进入测试页
            if (mViewModel.isConnected()) {
                openTestPage();
                return;
            }
        }
        if (hasBtPermission()
                && ConnectUtil.isHasLocationPermission(requireContext())
                && !mViewModel.isScanning()
                && !mViewModel.isConnecting()) {
            scanDevice(false);
        }
    }

    @Override
    public void onPause() {
        super.onPause();
        isResumed = false;
        if (mViewModel != null) {
            mViewModel.stopScan();
        }
        dismissWaitingDialog();
    }

    @Override
    public void onDestroyView() {
        mHandler.removeCallbacksAndMessages(null);
        super.onDestroyView();
        mBinding = null;
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        DeviceFragmentPermissionsDispatcher.onRequestPermissionsResult(this, requestCode, grantResults);
    }

    @NeedsPermission({
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.ACCESS_FINE_LOCATION
    })
    public void checkAppRequestPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            DeviceFragmentPermissionsDispatcher.requestBluetoothPermissionWithPermissionCheck(this);
        } else {
            scanDevice(true);
        }
    }

    @OnShowRationale({
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.ACCESS_FINE_LOCATION
    })
    public void appPermissionsShowRationale(@NonNull PermissionRequest request) {
        request.proceed();
    }

    @OnPermissionDenied({
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.ACCESS_FINE_LOCATION
    })
    public void appPermissionsDenied() {
        showTips(getString(R.string.user_denies_permissions, getString(R.string.app_name)));
    }

    @NeedsPermission({
            Manifest.permission.BLUETOOTH_CONNECT,
            Manifest.permission.BLUETOOTH_SCAN
    })
    @RequiresApi(Build.VERSION_CODES.S)
    public void requestBluetoothPermission() {
        scanDevice(true);
    }

    @OnShowRationale({
            Manifest.permission.BLUETOOTH_CONNECT,
            Manifest.permission.BLUETOOTH_SCAN
    })
    @RequiresApi(Build.VERSION_CODES.S)
    public void bluetoothPermissionShowRationale(@NonNull PermissionRequest request) {
        request.proceed();
    }

    @OnPermissionDenied({
            Manifest.permission.BLUETOOTH_CONNECT,
            Manifest.permission.BLUETOOTH_SCAN
    })
    @RequiresApi(Build.VERSION_CODES.S)
    public void bluetoothPermissionDenied() {
        showTips(getString(R.string.user_denies_permissions, getString(R.string.app_name)));
    }

    private void initUI() {
        mBinding.viewDeviceTopbar.tvTitle.setText(R.string.tab_device);
        mBinding.viewDeviceTopbar.tvLeft.setVisibility(View.GONE);
        mBinding.srlDeviceRefresh.setOnRefreshListener(() -> {
            scanDevice(true);
            mHandler.postDelayed(() -> {
                if (mBinding != null) mBinding.srlDeviceRefresh.setRefreshing(false);
            }, 800);
        });

        mBinding.rvMyDevices.setLayoutManager(new LinearLayoutManager(requireContext()));
        mHistoryDeviceAdapter = new HistoryDeviceAdapter();
        mBinding.rvMyDevices.setAdapter(mHistoryDeviceAdapter);
        mHistoryDeviceAdapter.setOnItemClickListener((adapter, view, position) -> {
            HistoryDevice item = mHistoryDeviceAdapter.getItem(position);
            if (null != item) clickHistoryDevice(item);
        });
        mHistoryDeviceAdapter.setOnItemLongClickListener((adapter, view, position) -> {
            HistoryDevice item = mHistoryDeviceAdapter.getItem(position);
            if (null != item && item.getConnection() == StateCode.CONNECTION_OK) {
                showDisconnectDialog(item.getDevice(), item.getDisplayName());
                return true;
            }
            return false;
        });
        mHistoryDeviceAdapter.setOnItemChildClickListener((adapter, view, position) -> {
            HistoryDevice item = mHistoryDeviceAdapter.getItem(position);
            if (null != item) tryRemoveHistory(item);
        });

        mBinding.rvScanDevices.setLayoutManager(new LinearLayoutManager(requireContext()));
        mScanDeviceAdapter = new ScanDeviceAdapter();
        mBinding.rvScanDevices.setAdapter(mScanDeviceAdapter);
        mScanDeviceAdapter.setOnItemClickListener((adapter, view, position) -> {
            ScanDevice item = mScanDeviceAdapter.getItem(position);
            if (null != item) clickScanDevice(item);
        });
        mScanDeviceAdapter.setOnItemLongClickListener((adapter, view, position) -> {
            ScanDevice item = mScanDeviceAdapter.getItem(position);
            if (null != item && item.getConnectStatus() == StateCode.CONNECTION_OK) {
                showDisconnectDialog(item.getDevice(), AppUtil.getDeviceName(item.getDevice()));
                return true;
            }
            return false;
        });
    }

    private void addObserver() {
        mViewModel.mBtAdapterStatusMLD.observe(getViewLifecycleOwner(), enabled -> {
            if (!enabled) {
                resetScanDeviceList();
            } else if (!mViewModel.isScanning()) {
                scanDevice(false);
            }
        });
        mViewModel.mScanStatusMLD.observe(getViewLifecycleOwner(), scanning -> {
            if (null == mBinding) return;
            mBinding.pbDeviceScanStatus.setVisibility(scanning ? View.VISIBLE : View.INVISIBLE);
            if (scanning) {
                resetScanDeviceList();
            }
        });
        mViewModel.mScanDeviceMLD.observe(getViewLifecycleOwner(), this::updateScanDeviceList);
        mViewModel.mDeviceStateMLD.observe(getViewLifecycleOwner(), this::handleDeviceState);
        mViewModel.mHistoryListMLD.observe(getViewLifecycleOwner(), list -> {
            if (null == mBinding) return;
            boolean hasHistory = null != list && !list.isEmpty();
            mBinding.groupMyDevices.setVisibility(hasHistory ? View.VISIBLE : View.GONE);
            mHistoryDeviceAdapter.setNewInstance(null == list ? new ArrayList<>() : new ArrayList<>(list));
        });
        mViewModel.mDeviceReadyMLD.observe(getViewLifecycleOwner(), event -> {
            BluetoothDevice device = getEventContent(event);
            if (null != device) {
                dismissWaitingDialog();
                mViewModel.getHistoryList();
                openTestPage();
            }
        });
        mViewModel.mTipMsgMLD.observe(getViewLifecycleOwner(), msg -> {
            if (!TextUtils.isEmpty(msg)) {
                dismissWaitingDialog();
                showTips(msg);
            }
        });
    }

    private BluetoothDevice getEventContent(Event<BluetoothDevice> event) {
        return null == event ? null : event.getContentIfNotHandled();
    }

    private void handleDeviceState(DeviceConnection data) {
        if (null == data || null == mBinding) return;
        BluetoothDevice device = data.getDevice();
        int status = data.getStatus();
        mScanDeviceAdapter.updateScanDeviceConnectStatus(device, status);
        if (null != device) {
            mHistoryDeviceAdapter.updateConnection(device.getAddress(), status);
        }
        if (status == StateCode.CONNECTION_CONNECTING) {
            showWaitingDialog();
        } else {
            dismissWaitingDialog();
            if (status == StateCode.CONNECTION_DISCONNECT) {
                mViewModel.getHistoryList();
            }
        }
    }

    private void scanDevice(boolean isUser) {
        if (null == mBinding) return;
        if (ConnectUtil.isHasLocationPermission(requireContext()) && hasBtPermission()) {
            if (BluetoothUtil.isBluetoothEnable()) {
                mViewModel.startScan();
            } else if (isUser) {
                //高版本系统不允许应用主动打开蓝牙，跳转到系统蓝牙设置页由用户操作
                openBluetoothSettings();
            }
        } else if (isUser) {
            DeviceFragmentPermissionsDispatcher.checkAppRequestPermissionsWithPermissionCheck(this);
        }
    }

    private void openBluetoothSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
        } catch (ActivityNotFoundException e) {
            try {
                startActivity(new Intent(Settings.ACTION_SETTINGS));
            } catch (ActivityNotFoundException ex) {
                showTips(getString(R.string.open_bluetooth_settings_failed));
            }
        }
    }

    private boolean hasBtPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return ConnectUtil.isHasScanPermission(requireContext())
                    && ConnectUtil.isHasConnectPermission(requireContext());
        }
        return true;
    }

    private void clickScanDevice(ScanDevice scanDevice) {
        if (scanDevice.getConnectStatus() == StateCode.CONNECTION_OK) {
            openTestPage();
            return;
        }
        if (mViewModel.isConnecting()) {
            showTips(getString(R.string.connecting_tips));
            return;
        }
        mViewModel.stopScan();
        mViewModel.connectScanDevice(scanDevice);
        showWaitingDialog();
    }

    private void clickHistoryDevice(HistoryDevice historyDevice) {
        if (historyDevice.getConnection() == StateCode.CONNECTION_OK) {
            openTestPage();
            return;
        }
        if (historyDevice.getConnection() == StateCode.CONNECTION_CONNECTING || mViewModel.isConnecting()) {
            showTips(getString(R.string.connecting_tips));
            return;
        }
        showWaitingDialog();
        mViewModel.reconnectHistory(historyDevice);
    }

    private void openTestPage() {
        if (!isFragmentValid() || !isResumed || isNavigating) return;
        BluetoothDevice device = mViewModel.getConnectedDevice();
        if(!mViewModel.isConnected() || null == device) return;
        mViewModel.stopScan();
        Bundle bundle = new Bundle();
        bundle.putParcelable(WatchTestConstant.KEY_BLUETOOTH_DEVICE, device);
        //只有真正启动了页面才加锁，否则重复打开判断会吞掉本次点击，造成无响应
        if (!ContentActivity.startContentActivity(requireContext(),
                DeviceFunctionFragment.class.getCanonicalName(), bundle)) {
            return;
        }
        isNavigating = true;
        mHandler.postDelayed(() -> isNavigating = false, NAVIGATE_LOCK_TIME);
    }

    private void updateScanDeviceList(ScanDevice scanDevice) {
        if (null == mScanDeviceAdapter || null == scanDevice || !isFragmentValid()) return;
        BluetoothDevice device = scanDevice.getDevice();
        int status = mViewModel.getDeviceConnection(device);
        scanDevice.setConnectStatus(status);
        ScanDevice item = mScanDeviceAdapter.getItemByDevice(device);
        if (null != item) {
            item.setConnectStatus(status);
            mScanDeviceAdapter.notifyItemChanged(mScanDeviceAdapter.getItemPosition(item));
        } else {
            mScanDeviceAdapter.addData(scanDevice);
        }
    }

    private void resetScanDeviceList() {
        if (mScanDeviceAdapter == null || isDetached() || !isAdded()) return;
        mScanDeviceAdapter.setNewInstance(new ArrayList<>());
    }

    private void showDisconnectDialog(BluetoothDevice device, String deviceName) {
        if (null == device) return;
        String name = TextUtils.isEmpty(deviceName) ? device.getAddress() : deviceName;
        new TipsDialog.Builder()
                .title(getString(R.string.tips))
                .content(getString(R.string.disconnect_device_tips, name))
                .cancelBtn(getString(R.string.cancel), (dialog, view, data) -> dialog.dismiss())
                .confirmBtn(getString(R.string.sure), (dialog, view, data) -> {
                    dialog.dismiss();
                    mViewModel.disconnectDevice(device);
                })
                .build().show(getChildFragmentManager(), "disconnect_device_dialog");
    }

    private void tryRemoveHistory(HistoryDevice historyDevice) {
        if (historyDevice.getConnection() == StateCode.CONNECTION_OK) {
            showTips(getString(R.string.remove_connected_device_tips));
            return;
        }
        new TipsDialog.Builder()
                .title(getString(R.string.remove_device))
                .content(getString(R.string.remove_device_confirm, historyDevice.getDisplayName()))
                .cancelBtn(getString(R.string.cancel), (dialog, view, data) -> dialog.dismiss())
                .confirmBtn(getString(R.string.sure), (dialog, view, data) -> {
                    dialog.dismiss();
                    mViewModel.removeHistory(historyDevice);
                })
                .build().show(getChildFragmentManager(), "remove_device_dialog");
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
}
