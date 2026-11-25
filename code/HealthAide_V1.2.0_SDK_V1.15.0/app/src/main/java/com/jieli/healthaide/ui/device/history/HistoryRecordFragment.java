package com.jieli.healthaide.ui.device.history;

import android.Manifest;
import android.bluetooth.BluetoothDevice;
import android.content.Context;
import android.os.Build;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.lifecycle.ViewModelProvider;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.jieli.bluetooth_connect.util.BluetoothUtil;
import com.jieli.healthaide.HealthApplication;
import com.jieli.healthaide.R;
import com.jieli.healthaide.databinding.FragmentHistoryRecordBinding;
import com.jieli.healthaide.tool.net.NetworkStateHelper;
import com.jieli.healthaide.ui.base.BaseFragment;
import com.jieli.healthaide.ui.device.bean.DeviceHistoryRecord;
import com.jieli.healthaide.ui.device.watch.WatchViewModel;
import com.jieli.healthaide.ui.dialog.RequireBluetoothDialog;
import com.jieli.healthaide.ui.dialog.RequireGPSDialog;
import com.jieli.healthaide.util.CalendarUtil;
import com.jieli.healthaide.util.HealthUtil;
import com.jieli.healthaide.util.HttpErrorUtil;
import com.jieli.healthaide.util.PermissionUtil;
import com.jieli.jl_health_http.model.WatchProduct;
import com.jieli.jl_rcsp.constant.StateCode;
import com.jieli.jl_rcsp.model.device.settings.v0.DialExpandInfo;
import com.jieli.jl_rcsp.util.JL_Log;

import permissions.dispatcher.NeedsPermission;
import permissions.dispatcher.OnNeverAskAgain;
import permissions.dispatcher.OnPermissionDenied;
import permissions.dispatcher.OnShowRationale;
import permissions.dispatcher.PermissionRequest;
import permissions.dispatcher.RuntimePermissions;

/**
 * 历史记录操作界面
 */
@RuntimePermissions
public class HistoryRecordFragment extends BaseFragment {

    private FragmentHistoryRecordBinding mBinding;
    private HistoryRecordViewModel mViewModel;

    private static final int ACTION_RECONNECT = 1;
    private static final int ACTION_DELETE = 2;
    public final static String KEY_HISTORY_RECORD = "history_record";
    private boolean isDeleteOk = false;  //是否删除设备记录
    private int mPendingBtAction = 0;    //等待用户开启蓝牙后继续的操作，0表示无

    public static HistoryRecordFragment newInstance() {
        return new HistoryRecordFragment();
    }

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        mBinding = FragmentHistoryRecordBinding.inflate(inflater, container, false);
        return mBinding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        final Bundle bundle = getArguments();
        final DeviceHistoryRecord record = null == bundle ? null : bundle.getParcelable(KEY_HISTORY_RECORD);
        if (null == record) {
            finish();
            return;
        }
        JL_Log.d(tag, "onViewCreated", "" + record);
        mViewModel = new ViewModelProvider(this, new HistoryRecordViewModel.HistoryRecordViewModelFactory(this))
                .get(HistoryRecordViewModel.class);
        mViewModel.historyRecord = record;
        initUI();
        addObserver();
        updateImageView(mBinding.ivHistoryDeviceProduct, null, record.getDialExpandInfo());
//        mViewModel.getHistoryProductMsg();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        HistoryRecordFragmentPermissionsDispatcher.onRequestPermissionsResult(this, requestCode, grantResults);
    }

    @Override
    public void onResume() {
        super.onResume();
        // 从系统蓝牙设置返回：蓝牙已打开则继续被中断的操作
        final int action = mPendingBtAction;
        if (action == 0) return;
        mPendingBtAction = 0;
        if (!BluetoothUtil.isBluetoothEnable()) {
            if (action == ACTION_RECONNECT) {
                showTips(getString(R.string.history_connect_failed));
            }
            return;
        }
        checkPermissionAllow(action);
    }


    private void initUI() {
        final DeviceHistoryRecord record = mViewModel.historyRecord;
        mBinding.clHistoryDeviceTopbar.tvTopbarLeft.setOnClickListener(v -> finish());
        mBinding.tvHistoryDeviceReconnect.setOnClickListener(v -> {
            checkPermissionAllow(ACTION_RECONNECT);
        });
        mBinding.tvHistoryDeviceDelete.setOnClickListener(v -> {
            checkPermissionAllow(ACTION_DELETE);
        });
        mBinding.clHistoryDeviceTopbar.tvTopbarTitle.setText(record.getHistoryRecord().getName());

        updateReconnectUI(mViewModel.isConnectedDevice(HealthUtil.getRemoteDevice(record.getHistoryRecord().getAddress())));
    }

    private void addObserver() {
        mViewModel.mRecordGoneMLD.observe(getViewLifecycleOwner(), aBoolean ->
                //延时执行，防止受到删除设备的影响
                uiHandler.postDelayed(() -> {
                    if (isDeleteOk) return;
                    showTips(getString(R.string.history_is_gone));
                    finish();
                }, 1000));
        mViewModel.mConnectionDataMLD.observe(getViewLifecycleOwner(), deviceConnection -> {
            BluetoothDevice cacheDevice = HealthUtil.getRemoteDevice(mViewModel.historyRecord.getHistoryRecord().getAddress());
            if (mViewModel.isMatchDevice(deviceConnection.getDevice(), cacheDevice)) {
                updateReconnectUI(deviceConnection.isConnected());
            }
        });
        mViewModel.mRemoveResultMLD.observe(getViewLifecycleOwner(), historyRemoveResult -> {
            dismissWaitDialog();
            if (historyRemoveResult.isResult()) {
                isDeleteOk = true;
                showTips(getString(R.string.remove_history_success));
                finish();
            } else {
                showTips(getString(R.string.remove_history_failed));
            }
        });
        mViewModel.mHistoryConnectStatusMLD.observe(getViewLifecycleOwner(), historyConnectStatus -> {
            if (historyConnectStatus.getConnectStatus() == StateCode.CONNECTION_CONNECTING) {
                showWaitDialog(true);
            } else {
                dismissWaitDialog();
                if (historyConnectStatus.getConnectStatus() == StateCode.CONNECTION_OK) {
                    showTips(R.string.history_connect_ok);
                    finish();
                } else {
                    showTips(R.string.history_connect_failed);
                }
            }
        });
        mViewModel.getOpResultMLD().observe(getViewLifecycleOwner(), opResult -> {
            if (null == opResult || opResult.getOp() != WatchViewModel.OP_REQUEST_PRODUCT_MSG)
                return;
            if (null == mViewModel.historyRecord) return;
            if (opResult.isSuccess()) {
                WatchProduct product = (WatchProduct) opResult.getResult();
                if (null == product) return;
                updateImageView(mBinding.ivHistoryDeviceProduct, product.getIcon(), mViewModel.historyRecord.getDialExpandInfo());
            } else {
                if (!NetworkStateHelper.getInstance().getNetWorkStateModel().isAvailable()) {
                    showTips(HttpErrorUtil.getNetworkErrorTips());
                } else {
                    JL_Log.e(tag, "OpResultMLD", "request message error: " + opResult.getMessage());
                }
            }
        });
    }

    private void checkPermissionAllow(int action) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !PermissionUtil.hasBtScanPermissions(requireContext())) {
            showPermissionDialog(Manifest.permission.BLUETOOTH_CONNECT, (permission ->
                    HistoryRecordFragmentPermissionsDispatcher.requestBtPermissionWithPermissionCheck(this, action)));
            return;
        }
        if (!BluetoothUtil.isBluetoothEnable()) {
            //Android 13 起无法由 App 直接开蓝牙，只能提示用户后跳系统蓝牙设置
            new RequireBluetoothDialog.Builder(action == ACTION_DELETE ? R.string.remove_history : R.string.reconnect_history)
                    .setOnResultListener(isAllow -> {
                        if (isAllow) {
                            mPendingBtAction = action;
                        }
                    })
                    .build()
                    .show(getChildFragmentManager(), RequireBluetoothDialog.class.getCanonicalName());
            return;
        }
        if (action == ACTION_RECONNECT) {
            if (PermissionUtil.isBtScanNeedsLocation() && !PermissionUtil.isHasLocationPermission(requireContext())) {
                showPermissionDialog(Manifest.permission.ACCESS_COARSE_LOCATION, (permission ->
                        HistoryRecordFragmentPermissionsDispatcher.reconnectHistoryWithPermissionCheck(this)));
            } else {
                doReconnectHistory();
            }
        } else if (action == ACTION_DELETE) {
            showWaitDialog(true);
            mViewModel.removeHistory();
        }
    }

    private void updateReconnectUI(boolean isConnected) {
        mBinding.tvHistoryDeviceReconnect.setVisibility(isConnected ? View.INVISIBLE : View.VISIBLE);
    }

    private void updateImageView(@NonNull ImageView imageView, String url, DialExpandInfo dialExpandInfo) {
        boolean isCircular = null == dialExpandInfo || dialExpandInfo.isCircular();
        int failedRes = isCircular ? R.drawable.ic_watch_big : R.drawable.ic_product_round_rectangle;
        if (null == url) {
            imageView.setImageResource(failedRes);
            return;
        }
        final Context context = HealthApplication.getAppViewModel().getApplication();
        JL_Log.d(tag, "updateImageView", "url = " + url);
        boolean isGif = url.endsWith(".gif");
        if (isGif) {
            Glide.with(context).asGif().load(url)
                    .diskCacheStrategy(DiskCacheStrategy.RESOURCE)
                    .placeholder(failedRes)
                    .error(failedRes)
                    .into(imageView);
        } else {
            Glide.with(context).load(url)
                    .diskCacheStrategy(DiskCacheStrategy.ALL)
                    .placeholder(failedRes)
                    .error(failedRes)
                    .into(imageView);
        }
    }

    @NeedsPermission({
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.ACCESS_FINE_LOCATION,
    })
    public void reconnectHistory() {
        doReconnectHistory();
    }

    private void doReconnectHistory() {
        if (PermissionUtil.isBtScanNeedsLocation() && !PermissionUtil.checkGpsProviderEnable(getContext())) {
            showOpenGPSDialog();
            return;
        }
        mViewModel.reconnectHistory(mViewModel.historyRecord);
    }

    @OnShowRationale({
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.ACCESS_FINE_LOCATION,
    })
    public void showRelationForLocationPermission(PermissionRequest request) {
        showRequireGPSPermissionDialog(request);
    }

    @OnPermissionDenied({
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.ACCESS_FINE_LOCATION,
    })
    public void onLocationDenied() {
        showTips(getString(R.string.user_denies_permissions, getString(R.string.app_name)));
    }

    @OnNeverAskAgain({
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.ACCESS_FINE_LOCATION,
    })
    public void onLocationNeverAskAgain() {
        showTips(getString(R.string.user_denies_permissions, getString(R.string.app_name)));
    }

    @RequiresApi(api = Build.VERSION_CODES.S)
    @NeedsPermission({Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT})
    public void requestBtPermission(int action) {
        checkPermissionAllow(action);
    }

    @RequiresApi(api = Build.VERSION_CODES.S)
    @OnShowRationale({Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT})
    public void showRelationForBtPermission(PermissionRequest request) {
        request.proceed();
    }

    @RequiresApi(api = Build.VERSION_CODES.S)
    @OnPermissionDenied({Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT})
    public void onBtDenied() {
        showTips(CalendarUtil.formatString("%s%s%s", getString(R.string.permissions_tips_02),
                getString(R.string.permission_bluetooth), getString(R.string.permission)));
    }

    @RequiresApi(api = Build.VERSION_CODES.S)
    @OnNeverAskAgain({Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT})
    public void onBtNeverAskAgain() {
        showPermissionSettingDialog(Manifest.permission.BLUETOOTH_CONNECT);
    }

    private void showOpenGPSDialog() {
        showGPSDialog(null, true);
    }

    private void showRequireGPSPermissionDialog(PermissionRequest request) {
        showGPSDialog(request, false);
    }

    private void showGPSDialog(PermissionRequest request, boolean isLocationService) {
        RequireGPSDialog requireGPSDialog = new RequireGPSDialog(RequireGPSDialog.VIEW_TYPE_DEVICE, request);
        requireGPSDialog.setLocationService(isLocationService);
        requireGPSDialog.setCancelable(true);
        requireGPSDialog.show(getChildFragmentManager(), RequireGPSDialog.class.getCanonicalName());
    }
}