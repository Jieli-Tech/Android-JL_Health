package com.jieli.healthaide.ui.device.market;

import android.annotation.SuppressLint;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.GridLayoutManager;

import com.jieli.bluetooth_connect.util.ConnectUtil;
import com.jieli.healthaide.R;
import com.jieli.healthaide.data.constant.Config;
import com.jieli.healthaide.databinding.FragmentDialListBinding;
import com.jieli.healthaide.ui.ContentActivity;
import com.jieli.healthaide.ui.base.DeviceCtrlFragment;
import com.jieli.healthaide.ui.device.adapter.WatchAdapter;
import com.jieli.healthaide.ui.device.bean.WatchInfo;
import com.jieli.healthaide.ui.device.bean.WatchOpData;
import com.jieli.healthaide.ui.device.market.bean.DialListMsg;
import com.jieli.healthaide.ui.device.watch.WatchViewModel;
import com.jieli.healthaide.ui.dialog.LoadingAnimDialog;
import com.jieli.healthaide.ui.widget.CustomLoadMoreView;
import com.jieli.healthaide.util.CalendarUtil;
import com.jieli.healthaide.util.HealthConstant;
import com.jieli.healthaide.util.HttpErrorUtil;
import com.jieli.jl_fatfs.FatFsErrCode;
import com.jieli.jl_fatfs.model.FatFile;
import com.jieli.jl_health_http.model.WatchFileMsg;
import com.jieli.jl_rcsp.util.JL_Log;

/**
 * 表盘列表界面
 */
public class DialListFragment extends DeviceCtrlFragment {
    private FragmentDialListBinding mBinding;
    private DialShopViewModel mViewModel;
    private WatchAdapter mAdapter;
    private int dialType;
    private PaymentBroadReceiver mReceiver;

    private LoadingAnimDialog loadingDialog;

    public static final String EXTRA_DIAL_TYPE = "dial_type";

    private final ActivityResultLauncher<Intent> dialListLauncher = registerForActivityResult(new ActivityResultContracts.StartActivityForResult(),
            result -> {
                mViewModel.listWatchList();
            });

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {
        mBinding = FragmentDialListBinding.inflate(inflater, container, false);
        return mBinding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable @org.jetbrains.annotations.Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        final Bundle bundle = getArguments();
        dialType = null == bundle ? -1 : bundle.getInt(EXTRA_DIAL_TYPE, -1);
        if (dialType == -1) {
            finish();
            return;
        }
        mViewModel = new ViewModelProvider(this).get(DialShopViewModel.class);
        if (!mViewModel.isConnected()) {
            finish();
            return;
        }
        initUI();
        addObserver();
        registerCustomReceiver();
        mViewModel.listWatchList();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        unregisterCustomReceiver();
        dismissLoadingDialog();
    }

    @Override
    public WatchViewModel getWatchViewModel() {
        return mViewModel;
    }

    @Override
    protected void addObserver() {
        super.addObserver();
        mViewModel.mWatchListMLD.observe(getViewLifecycleOwner(), watchInfos -> mViewModel.loadServerDialList(dialType, 1));
        mViewModel.watchListResultMLD.observe(getViewLifecycleOwner(), watchListResult -> {
            mAdapter.getLoadMoreModule().setEnableLoadMore(true);
            JL_Log.d(tag, "watchListResultMLD", "query server ===> " + watchListResult);
            if (watchListResult.isOk()) {
                mAdapter.setList(mViewModel.mergeWatchList(dialType));
                DialListMsg dialListMsg = watchListResult.getResult();
                if (dialListMsg.isLoadFinish()) {
                    mAdapter.getLoadMoreModule().loadMoreEnd(true);
                } else {
                    mAdapter.getLoadMoreModule().loadMoreComplete();
                }
            } else {
                if (mViewModel.isNetworkNotAvailable()) {
                    showTips(HttpErrorUtil.getNetworkErrorTips());
                } else {
                    JL_Log.w(tag, "watchListResultMLD", "query server failed. " + watchListResult);
                }
                mAdapter.getLoadMoreModule().loadMoreFail();
            }
        });
        mViewModel.deleteResultMLD.observe(getViewLifecycleOwner(), booleanResult -> {
            if (booleanResult.getResult()) {
                showTips(getString(R.string.execution_succeeded));
                mViewModel.listWatchList();
            } else {
                String text = CalendarUtil.formatString("删除购买记录失败, code=%d, %s", booleanResult.getCode(), booleanResult.getMessage());
                JL_Log.w(tag, "deleteResultMLD", text);
                showTips(CalendarUtil.formatString("%s:%d", getString(R.string.failed_reason), booleanResult.getCode()));
            }
        });

        mViewModel.mWatchOpDataMLD.observe(getViewLifecycleOwner(), watchOpData -> {
            if (watchOpData.getOp() == WatchOpData.OP_CREATE_FILE || watchOpData.getOp() == WatchOpData.OP_REPLACE_FILE) {
                String tips;
                switch (watchOpData.getState()) {
                    case WatchOpData.STATE_START:
                        tips = watchOpData.getOp() == WatchOpData.OP_CREATE_FILE ? getString(R.string.download_dial) : getString(R.string.update_dial);
                        tips = CalendarUtil.formatString("%s %d%%", tips, 0);
                        JL_Log.d(tag, "WatchOpDataMLD", tips);
                        showLoadingDialog(tips);
                        break;
                    case WatchOpData.STATE_PROGRESS:
                        int progress = Math.round(watchOpData.getProgress());
                        tips = watchOpData.getOp() == WatchOpData.OP_CREATE_FILE ? getString(R.string.download_dial) : getString(R.string.update_dial);
                        tips = CalendarUtil.formatString("%s %d%%", tips, progress);
                        JL_Log.d(tag, "WatchOpDataMLD", tips);
                        showLoadingDialog(tips);
                        break;
                    case WatchOpData.STATE_END:
                        dismissLoadingDialog();
                        JL_Log.d(tag, "WatchOpDataMLD", "End : " + watchOpData);
                        if (watchOpData.getResult() == FatFsErrCode.RES_OK) {
                            mViewModel.listWatchList();
                        } else {
                            showTips(ConnectUtil.formatString("%s %s", getString(R.string.ai_operation_failed), watchOpData.getMessage()));
                        }
                        break;
                }
            }
        });
    }

    private void initUI() {
        mBinding.viewDialListTopbar.tvTopbarTitle.setText(getTopBarTitle());
        mBinding.viewDialListTopbar.tvTopbarLeft.setOnClickListener(v -> requireActivity().finish());
        if (Config.DELETE_DIAL_RECORD && dialType == HealthConstant.DIAL_TYPE_RECORD) {
            mBinding.viewDialListTopbar.tvTopbarRight.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, R.drawable.ic_contact_menu_delete, 0);
            mBinding.viewDialListTopbar.tvTopbarRight.setOnClickListener(v -> mViewModel.deletePaymentRecord());
        }

        mBinding.rvDialListContainer.setLayoutManager(new GridLayoutManager(requireContext(), 3));
        mAdapter = new WatchAdapter();
        mAdapter.setBanEditCustomBg(true);
        mAdapter.setDialExpandInfo(mViewModel.getDialExpandInfo(mViewModel.getConnectedDevice()));
        mAdapter.setOnItemChildClickListener((adapter, view, position) -> {
            WatchInfo watchInfo = mAdapter.getItem(position);
            if (null == watchInfo || view.getId() != R.id.tv_item_watch_btn) return;
            final WatchFileMsg watchFileMsg = watchInfo.getServerFile();
            final int status = watchInfo.getStatus();
            boolean hasUpdate = watchInfo.hasUpdate();
            boolean isFreeDial = null == watchFileMsg || watchFileMsg.getPrice() <= 0;
            switch (status) {
                case WatchInfo.WATCH_STATUS_NOT_PAYMENT: { //未付款状态
                    if (isFreeDial) {
                        mViewModel.dialPayByFree(watchInfo);
                    } else {
                        toDialDetailFragment(watchInfo, false);
                    }
                    break;
                }
                case WatchInfo.WATCH_STATUS_NONE_EXIST: { //已付款未传输到设备端
                    if (isFreeDial) {
                        mViewModel.downloadDial(watchInfo);
                    } else {
                        toDialDetailFragment(watchInfo, true);
                    }
                    break;
                }
                case WatchInfo.WATCH_STATUS_EXIST: {
                    if (hasUpdate) { //表盘需要更新
                        toDialDetailFragment(watchInfo, true);
                    } else {
                        final FatFile deviceFile = watchInfo.getWatchFile();
                        final String dialDevicePath = null == deviceFile ? "" : deviceFile.getPath();
                        if (TextUtils.isEmpty(dialDevicePath)) {
                            showTips(getString(R.string.operation_failed, "Enable Dial"));
                            return;
                        }
                        mViewModel.enableCurrentWatch(dialDevicePath);
                    }
                    break;
                }
                case WatchInfo.WATCH_STATUS_USING: {
                    if (hasUpdate) { //表盘需要更新
                        toDialDetailFragment(watchInfo, true);
                    }
                    break;
                }
            }
        });
        mAdapter.setOnItemClickListener(((adapter, view, position) -> {
            WatchInfo watchInfo = mAdapter.getItem(position);
            if (null == watchInfo) return;
            toDialDetailFragment(watchInfo, false);
        }));
        mBinding.rvDialListContainer.setAdapter(mAdapter);
        mAdapter.setEmptyView(R.layout.view_no_payment_record);
        mAdapter.getLoadMoreModule().setLoadMoreView(new CustomLoadMoreView());
        mAdapter.getLoadMoreModule().setOnLoadMoreListener(() -> uiHandler.postDelayed(() -> mViewModel.loadServerDialList(dialType), 300));
        mAdapter.getLoadMoreModule().setAutoLoadMore(true);
        mAdapter.getLoadMoreModule().setEnableLoadMoreIfNotFullPage(true);
    }

    private String getTopBarTitle() {
        String title = "";
        switch (dialType) {
            case HealthConstant.DIAL_TYPE_FREE:
                title = getString(R.string.free_dial);
                break;
            case HealthConstant.DIAL_TYPE_PAY:
                title = getString(R.string.pay_dial);
                break;
            case HealthConstant.DIAL_TYPE_RECORD:
                title = getString(R.string.purchase_record);
                break;
        }
        return title;
    }

    private void showLoadingDialog(String content) {
        if (!isFragmentValid()) return;
        if (null == loadingDialog) {
            loadingDialog = new LoadingAnimDialog.Builder()
                    .setContent(content)
                    .build();
        }
        if (!loadingDialog.isShow()) {
            loadingDialog.show(getChildFragmentManager(), LoadingAnimDialog.class.getSimpleName());
        } else {
            loadingDialog.updateUI(content);
        }
    }

    private void dismissLoadingDialog() {
        if (!isFragmentValid()) return;
        if (null != loadingDialog) {
            if (loadingDialog.isShow()) {
                loadingDialog.dismiss();
            }
            loadingDialog = null;
        }
    }

    private void toDialDetailFragment(WatchInfo watchInfo, boolean autoClick) {
        Bundle bundle = new Bundle();
        bundle.putParcelable(HealthConstant.EXTRA_WATCH_INFO, watchInfo);
        bundle.putBoolean(DialDetailFragment.EXTRA_AUTO_EXECUTE, autoClick);
        ContentActivity.startContentActivityForResult(DialListFragment.this, DialDetailFragment.class.getCanonicalName(),
                bundle, dialListLauncher);
    }

    @SuppressLint("WrongConstant")
    private void registerCustomReceiver() {
        if (null == mReceiver) {
            IntentFilter filter = new IntentFilter(HealthConstant.ACTION_PAYMENT_SUCCESS);
            mReceiver = new PaymentBroadReceiver();
            ContextCompat.registerReceiver(requireContext(), mReceiver, filter, ContextCompat.RECEIVER_EXPORTED);
        }
    }

    private void unregisterCustomReceiver() {
        if (null != mReceiver) {
            requireContext().unregisterReceiver(mReceiver);
            mReceiver = null;
        }
    }

    private class PaymentBroadReceiver extends BroadcastReceiver {

        @Override
        public void onReceive(Context context, Intent intent) {
            if (null == intent) return;
            String action = intent.getAction();
            JL_Log.i(tag, "onReceive", "action = " + action);
            if (HealthConstant.ACTION_PAYMENT_SUCCESS.equals(action)) {
                WatchInfo watchInfo = intent.getParcelableExtra(HealthConstant.EXTRA_WATCH_INFO);
                JL_Log.i(tag, "onReceive", "watchInfo : " + watchInfo);
                if (watchInfo != null) {
                    mViewModel.updatePayList(watchInfo);
                }
            }
        }
    }
}