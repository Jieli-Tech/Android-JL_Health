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

import androidx.activity.result.ActivityResult;
import androidx.activity.result.ActivityResultCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.GridLayoutManager;

import com.jieli.bluetooth_connect.util.ConnectUtil;
import com.jieli.healthaide.R;
import com.jieli.healthaide.databinding.FragmentDialShopBinding;
import com.jieli.healthaide.ui.ContentActivity;
import com.jieli.healthaide.ui.base.BaseFragment;
import com.jieli.healthaide.ui.device.bean.WatchInfo;
import com.jieli.healthaide.ui.device.bean.WatchOpData;
import com.jieli.healthaide.ui.device.market.adapter.DialShopAdapter;
import com.jieli.healthaide.ui.device.market.bean.DialShopItem;
import com.jieli.healthaide.ui.device.market.bean.HeadEntity;
import com.jieli.healthaide.ui.dialog.LoadingAnimDialog;
import com.jieli.healthaide.util.CalendarUtil;
import com.jieli.healthaide.util.HealthConstant;
import com.jieli.healthaide.util.HttpErrorUtil;
import com.jieli.jl_fatfs.FatFsErrCode;
import com.jieli.jl_fatfs.model.FatFile;
import com.jieli.jl_health_http.model.WatchFileMsg;
import com.jieli.jl_rcsp.util.JL_Log;

import java.util.ArrayList;
import java.util.List;

/**
 * 表盘商城
 */
public class DialShopFragment extends BaseFragment {
    private final DialShopViewModel mViewModel;
    private FragmentDialShopBinding mBinding;
    private DialShopAdapter mAdapter;

    private PaymentBroadReceiver mReceiver;

    private LoadingAnimDialog loadingDialog;

    private final ActivityResultLauncher<Intent> dialListLauncher = registerForActivityResult(new ActivityResultContracts.StartActivityForResult(),
            new ActivityResultCallback<ActivityResult>() {
                @Override
                public void onActivityResult(ActivityResult o) {
                    mViewModel.listWatchList();
                }
            });


    public static DialShopFragment newInstance(DialShopViewModel viewModel) {
        return new DialShopFragment(viewModel);
    }

    public DialShopFragment(DialShopViewModel viewModel) {
        mViewModel = viewModel;
    }

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {
        mBinding = FragmentDialShopBinding.inflate(inflater, container, false);
        return mBinding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable @org.jetbrains.annotations.Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        initUI();
        observeCallback();
        registerCustomReceiver();
        mViewModel.listWatchList();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        unregisterCustomReceiver();
        dismissLoadingDialog();
    }

    private void initUI() {
        mBinding.rvShopContainer.setLayoutManager(new GridLayoutManager(requireContext(), 3));
        mAdapter = new DialShopAdapter();
        mAdapter.setDialExpandInfo(mViewModel.getDialExpandInfo(mViewModel.getConnectedDevice()));
        mAdapter.setOnItemChildClickListener((adapter, view, position) -> {
            DialShopItem item = mAdapter.getItem(position);
            if (null == item) return;
            if (view.getId() == R.id.tv_head_value) {
                if (!item.isHeader() || !(item.getObject() instanceof HeadEntity)) return;
                HeadEntity entity = (HeadEntity) item.getObject();
                if (entity.isHasValue()) {
                    switch (entity.getType()) {
                        case HeadEntity.HEAD_TYPE_FREE:    //跳转到免费表盘
                            toDialListFragment(HealthConstant.DIAL_TYPE_FREE);
                            break;
                        case HeadEntity.HEAD_TYPE_PAY:     //跳转到付费表盘
                            toDialListFragment(HealthConstant.DIAL_TYPE_PAY);
                            break;
                    }
                }
                return;
            }
            if (item.isHeader() || !(item.getObject() instanceof WatchInfo)) return;
            WatchInfo watchInfo = (WatchInfo) item.getObject();
            if (view.getId() == R.id.tv_item_watch_btn) { //操作按钮
                final WatchFileMsg watchFileMsg = watchInfo.getServerFile();
                final int status = watchInfo.getStatus();
                boolean hasUpdate = watchInfo.hasUpdate();
                boolean isFreeDial = null == watchFileMsg || watchFileMsg.getPrice() <= 0;
                switch (status) {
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
                    case WatchInfo.WATCH_STATUS_NONE_EXIST: {//已付款未传输到设备端
                        if (isFreeDial) {
                            mViewModel.downloadDial(watchInfo);
                        } else {
                            toDialDetailFragment(watchInfo, true);
                        }
                        break;
                    }
                    case WatchInfo.WATCH_STATUS_NOT_PAYMENT: { //未付款状态
                        if (isFreeDial) {
                            mViewModel.dialPayByFree(watchInfo);
                        } else {
                            toDialDetailFragment(watchInfo, false);
                        }
                        break;
                    }
                }
            } else if (view.getId() == R.id.iv_item_watch_delete) { //删除按钮
                mViewModel.deleteWatch(watchInfo);
            }
        });
        mAdapter.setOnItemClickListener((adapter, view, position) -> {
            DialShopItem item = mAdapter.getItem(position);
            if (null == item || item.isHeader() || !(item.getObject() instanceof WatchInfo)) return;
            WatchInfo watchInfo = (WatchInfo) item.getObject();
            toDialDetailFragment(watchInfo, false);
        });
        mBinding.rvShopContainer.setAdapter(mAdapter);
    }

    private void observeCallback() {
        mViewModel.mWatchListMLD.observe(getViewLifecycleOwner(), watchInfos -> handleServerList(true,
                mViewModel.mergeWatchList(HealthConstant.DIAL_TYPE_FREE), false));
        mViewModel.watchListResultMLD.observe(getViewLifecycleOwner(), watchListResult -> {
            if (watchListResult.isOk()) {
                boolean isFree = watchListResult.getDialType() == HealthConstant.DIAL_TYPE_FREE;
                JL_Log.d(tag, "watchListResultMLD", "isFree = " + isFree);
                handleServerList(isFree, mViewModel.mergeWatchList(watchListResult.getDialType()), true);
            } else {
                if (mViewModel.isNetworkNotAvailable()) {
                    showTips(HttpErrorUtil.getNetworkErrorTips());
                } else {
                    JL_Log.w(tag, "watchListResultMLD", "query server failed. " + watchListResult);
                }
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

    private void handleServerList(boolean isFree, List<WatchInfo> dials, boolean isSkip) {
        JL_Log.d(tag, "handleServerList", "isFree : " + isFree + ", dial size = " + dials.size() + ", isSkip = " + isSkip);
        for (WatchInfo info : dials) {
            JL_Log.d(tag, "handleServerList", "" + info);
        }
        if (isFree) { //免费表盘
            if (dials.isEmpty() && !isSkip) {
                mViewModel.loadServerDialList(HealthConstant.DIAL_TYPE_FREE, 1);
                return;
            }
            if (!dials.isEmpty()) {
                List<WatchInfo> watchInfos = new ArrayList<>(dials);
                List<DialShopItem> items = new ArrayList<>();
                HeadEntity entity = new HeadEntity(HeadEntity.HEAD_TYPE_FREE);
                entity.setTitle(getString(R.string.free_dial));
                boolean hasMore = watchInfos.size() >= DialShopViewModel.PAGE_NUM;
                entity.setValue(hasMore ? getString(R.string.more) : "");
                entity.setValueIcon(hasMore ? R.drawable.ic_right_arrow : 0);
                items.add(new DialShopItem(true, entity));
                for (WatchInfo info : watchInfos) {
                    if (items.size() > DialShopViewModel.PAGE_NUM) break;
                    items.add(new DialShopItem(false, info));
                }
                mAdapter.setList(items);
            }
            if (mViewModel.isPayListEmpty()) {
                mViewModel.loadServerDialList(HealthConstant.DIAL_TYPE_PAY, 1);
            } else {
                JL_Log.d(tag, "handleServerList", "request payment dials.");
                handleServerList(false, mViewModel.mergeWatchList(HealthConstant.DIAL_TYPE_PAY), isSkip);
            }
        } else { //付费表盘
            if (dials.isEmpty()) return;
            List<WatchInfo> watchInfos = new ArrayList<>(dials);
            List<WatchInfo> deleteList = new ArrayList<>();
            for (WatchInfo info : watchInfos) {
                if (mAdapter.hasItem(info)) { //判断已有数据，就添加到删除列表
                    deleteList.add(info);
                }
            }
            if (!deleteList.isEmpty()) { //过滤已有数据
                watchInfos.removeAll(deleteList);
                if (watchInfos.isEmpty()) return;
            }
            List<DialShopItem> items = new ArrayList<>();
            HeadEntity entity = new HeadEntity(HeadEntity.HEAD_TYPE_PAY);
            entity.setTitle(getString(R.string.pay_dial));
            boolean hasMore = watchInfos.size() >= DialShopViewModel.PAGE_NUM;
            entity.setValue(hasMore ? getString(R.string.more) : "");
            entity.setValueIcon(hasMore ? R.drawable.ic_right_arrow : 0);
            items.add(new DialShopItem(true, entity));
            for (WatchInfo info : watchInfos) {
                if (items.size() > DialShopViewModel.PAGE_NUM) break;
                items.add(new DialShopItem(false, info));
            }
            mAdapter.addData(items);
        }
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

    private void toDialListFragment(int dialType) {
        Bundle bundle = new Bundle();
        bundle.putInt(DialListFragment.EXTRA_DIAL_TYPE, dialType);
        ContentActivity.startContentActivityForResult(DialShopFragment.this,
                DialListFragment.class.getCanonicalName(), bundle, dialListLauncher);
    }

    private void toDialDetailFragment(WatchInfo watchInfo, boolean autoClick) {
        Bundle bundle = new Bundle();
        bundle.putParcelable(HealthConstant.EXTRA_WATCH_INFO, watchInfo);
        bundle.putBoolean(DialDetailFragment.EXTRA_AUTO_EXECUTE, autoClick);
        ContentActivity.startContentActivityForResult(DialShopFragment.this, DialDetailFragment.class.getCanonicalName(),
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
            JL_Log.d(tag, "onReceive", "action = " + action);
            if (HealthConstant.ACTION_PAYMENT_SUCCESS.equals(action)) {
                WatchInfo watchInfo = intent.getParcelableExtra(HealthConstant.EXTRA_WATCH_INFO);
                JL_Log.d(tag, "ACTION_PAYMENT_SUCCESS", "" + watchInfo);
                if (watchInfo != null) {
                    mViewModel.updatePayList(watchInfo);
                }
            }
        }
    }
}