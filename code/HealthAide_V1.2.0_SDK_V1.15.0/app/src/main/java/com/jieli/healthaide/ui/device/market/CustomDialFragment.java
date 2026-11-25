package com.jieli.healthaide.ui.device.market;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;

import androidx.activity.result.ActivityResult;
import androidx.activity.result.ActivityResultCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.GridLayoutManager;

import com.jieli.healthaide.R;
import com.jieli.healthaide.data.constant.Config;
import com.jieli.healthaide.databinding.FragmentCustomDialsBinding;
import com.jieli.healthaide.tool.aiui.AIManager;
import com.jieli.healthaide.tool.customdial.model.CustomDialInfo;
import com.jieli.healthaide.ui.ContentActivity;
import com.jieli.healthaide.ui.CropPhotoActivity;
import com.jieli.healthaide.ui.TrimVideoActivity;
import com.jieli.healthaide.ui.device.bean.WatchInfo;
import com.jieli.healthaide.ui.device.bean.WatchOpData;
import com.jieli.healthaide.ui.device.market.adapter.CustomDialAdapter;
import com.jieli.healthaide.ui.device.market.bean.MultiItem;
import com.jieli.healthaide.ui.device.market.customdial.DialPreviewFragment;
import com.jieli.healthaide.ui.device.market.customdial.SelectResourceFragment;
import com.jieli.healthaide.ui.device.watch.CustomWatchBgViewModel;
import com.jieli.healthaide.ui.device.watch.WatchViewModel;
import com.jieli.healthaide.ui.dialog.SelectResourceTypeDialog;
import com.jieli.healthaide.util.CustomDialUtil;
import com.jieli.healthaide.util.HealthConstant;
import com.jieli.healthaide.util.HealthUtil;
import com.jieli.healthaide.util.UIHelper;
import com.jieli.healthaide.util.UriTool;
import com.jieli.jl_fatfs.FatFsErrCode;
import com.jieli.jl_rcsp.constant.WatchError;
import com.jieli.jl_rcsp.interfaces.rcsp.OnActionCallback;
import com.jieli.jl_rcsp.model.base.BaseError;
import com.jieli.jl_rcsp.util.JL_Log;
import com.jieli.jl_rcsp.util.RcspUtil;
import com.yalantis.ucrop.UCrop;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * @ClassName: CustomDialFragment
 * @Description: 自定义表盘
 * @Author: ZhangHuanMing
 * @CreateDate: 2023/10/11 10:59
 */
public class CustomDialFragment extends SelectResourceFragment {

    private final OnEventListener mEventListener;

    /**
     * UI布局
     */
    private FragmentCustomDialsBinding mBinding;
    /**
     * 逻辑实现
     */
    private CustomWatchBgViewModel mViewModel;
    /**
     * 适配器
     */
    private CustomDialAdapter mAdapter;

    /**
     * 操作的自定义表盘信息
     */
    private CustomDialInfo customDialInfo;

    private final ActivityResultLauncher<Intent> cropPhotoLauncher = registerForActivityResult(new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() != Activity.RESULT_OK) return;
                handleCropPhoto(result.getData());
            });

    private final ActivityResultLauncher<Intent> trimVideoLauncher = registerForActivityResult(new ActivityResultContracts.StartActivityForResult(),
            result -> {
                final int resultCode = result.getResultCode();
                final Intent data = result.getData();
                JL_Log.d(tag, "trimVideoLauncher", "resultCode : " + RcspUtil.formatInt(resultCode));
                if (resultCode != Activity.RESULT_OK) {
                    if (resultCode == Activity.RESULT_CANCELED) {
                        /// 目前都是复制的视频文件，取消先删除。
                        /// 后续可以判断是否需要删除原文件
                        Uri uri = null == data ? null : data.getParcelableExtra(HealthConstant.KEY_RESOURCE_URI);
                        if (null == uri) return;
                        String videoPath = UriTool.getPath(requireContext(), uri);
                        if (TextUtils.isEmpty(videoPath)) return;
                        com.jieli.component.utils.FileUtil.deleteFile(new File(videoPath));
                    }
                    return;
                }
                handleTrimVideo(data);
            });

    private final ActivityResultLauncher<Intent> dialPreviewLauncher = registerForActivityResult(new ActivityResultContracts.StartActivityForResult(),
            new ActivityResultCallback<ActivityResult>() {
                @Override
                public void onActivityResult(ActivityResult result) {
                    if (result.getResultCode() != Activity.RESULT_OK || null == result.getData())
                        return;
                    Intent intent = result.getData();
                    CustomDialInfo dialInfo = intent.getParcelableExtra(HealthConstant.KEY_CUSTOM_DIAL_INFO);
                    if (null == dialInfo) return;
                    setCustomDialInfo(dialInfo);
                    int op = intent.getIntExtra(DialPreviewFragment.KEY_OPERATION, 0);
                    boolean isTransferResource = intent.getBooleanExtra(DialPreviewFragment.KEY_TRANSFER_RESOURCE, false);
                    if (op == DialPreviewFragment.OP_CREATE || op == DialPreviewFragment.OP_MODIFY) {
                        if (isTransferResource) {
                            mViewModel.enableCustomBg(dialInfo);
                        } else {
                            mViewModel.saveCustomDialInfo(dialInfo);
                        }
                    }
                }
            });


    public static CustomDialFragment newInstance(OnEventListener listener) {
        return new CustomDialFragment(listener);
    }

    public CustomDialFragment(OnEventListener listener) {
        super(false, false);
        mEventListener = listener;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        mBinding = FragmentCustomDialsBinding.inflate(inflater, container, false);
        return mBinding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        mViewModel = new ViewModelProvider(this).get(CustomWatchBgViewModel.class);
        initUI();
        addObserver();
        mViewModel.listWatchList();
    }

    @Override
    protected String getOutputDirPath(int resourceType) {
        return CustomDialUtil.getOutputDirPath(requireContext(), getUID(), mViewModel.getMac(), resourceType);
    }

    @Override
    public WatchViewModel getWatchViewModel() {
        return mViewModel;
    }

    @Override
    protected void addObserver() {
        super.addObserver();
        mViewModel.mCustomBgStatusMLD.observe(getViewLifecycleOwner(), customBgStatus -> {
            switch (customBgStatus.getStatus()) {
                case CustomWatchBgViewModel.CustomBgStatus.STATUS_START:
                    requireActivity().getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                    showUpdateResourceDialog(customBgStatus.getFilePath(), 0);
                    break;
                case CustomWatchBgViewModel.CustomBgStatus.STATUS_PROGRESS:
                    showUpdateResourceDialog(customBgStatus.getFilePath(), Math.round(customBgStatus.getProgress()));
                    break;
                case CustomWatchBgViewModel.CustomBgStatus.STATUS_END:
                    requireActivity().getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                    dismissUpdateResourceDialog();
                    int resId = customBgStatus.isResult() ? R.drawable.ic_success_green : R.drawable.ic_fail_yellow;
                    String message = customBgStatus.getMessage();
                    if (customBgStatus.isResult()) {
                        message = getString(R.string.set_custom_bg_success);
                        if (null != mEventListener)
                            mEventListener.onChangeCustomBg(customBgStatus.getFilePath());
                    } else if (customBgStatus.getCode() == FatFsErrCode.RES_TOO_BIG) {
                        message = getString(R.string.not_enough_space);
                    }
                    showResultDialog(customBgStatus.isResult(), resId, message);
                    break;
            }
        });
        mViewModel.mWatchOpDataMLD.observe(getViewLifecycleOwner(), data -> {
            if (data.getOp() != WatchOpData.OP_DELETE_FILE) return;
            switch (data.getState()) {
                case WatchOpData.STATE_START:
                    showWaitDialog();
                    break;
                case WatchOpData.STATE_PROGRESS:
                    break;
                case WatchOpData.STATE_END:
                    dismissWaitDialog();
                    if (data.getResult() != FatFsErrCode.RES_OK) {
                        showTips(WatchError.getErrorDesc(data.getResult()));
                    }
                    break;
            }
        });
        mViewModel.mCurrentWatchMLD.observe(getViewLifecycleOwner(), this::updateCustomBg);
        mViewModel.cacheDialChangeMLD.observe(getViewLifecycleOwner(), opResult -> {
            final CustomDialInfo dialInfo = opResult.getResult();
            if (null == dialInfo) return;
            JL_Log.d(tag, "cacheDialChangeMLD", "" + opResult);
            loadCustomDial();
        });
    }

    private void initUI() {
        mBinding.tvDeviceDialsBtn.setOnClickListener(v -> {
            mAdapter.setEditMode(!mAdapter.isEditMode());
            updateEditState();
        });

        mBinding.rvMyDialContainer.setLayoutManager(new GridLayoutManager(requireContext(), 3));
        mAdapter = new CustomDialAdapter();
        mBinding.rvMyDialContainer.setAdapter(mAdapter);
        mAdapter.setOnItemChildClickListener((adapter, view, position) -> {
            if (position == 0) { //添加自定义表盘
                tryToSelectResource();
                return;
            }
            MultiItem<CustomDialInfo> item = mAdapter.getItemOrNull(position);
            if (null == item || item.getItemType() != CustomDialAdapter.ITEM_DIAL_BG) return;
            CustomDialInfo dialInfo = item.getData();
            if (null == dialInfo) return;
            final int viewId = view.getId();
            setCustomDialInfo(dialInfo);
            if (viewId == R.id.iv_image) {  //编辑自定义背景
                if (mAdapter.isEditMode()) return;
                goToDialPreview(DialPreviewFragment.OP_MODIFY, dialInfo, false);
            } else if (viewId == R.id.btn_op) { //使用状态
                if (mAdapter.isEditMode()) return;
                mViewModel.enableCustomBg(dialInfo);
            } else if (viewId == R.id.btn_delete_dial) { //删除自定义表盘
                mViewModel.deleteCustomDial(dialInfo);
            }
        });
        updateEditState();
    }

    private void setCustomDialInfo(CustomDialInfo customDialInfo) {
        this.customDialInfo = customDialInfo;
    }

    private void updateCustomBg(WatchInfo info) {
        if (null == info || !isFragmentValid()) return;
        mAdapter.setDialExpandInfo(mViewModel.getDialExpandInfo(mViewModel.getConnectedDevice()));
        mViewModel.requestFreeSize();
        loadCustomDial();
    }

    private void loadCustomDial() {
        List<MultiItem<CustomDialInfo>> list = new ArrayList<>();
        list.add(new MultiItem<>(CustomDialAdapter.ITEM_ADD_DIAL_BG));
        List<CustomDialInfo> infos = mViewModel.readCustomDialList();
        for (CustomDialInfo info : infos) {
            list.add(new MultiItem<CustomDialInfo>(CustomDialAdapter.ITEM_DIAL_BG)
                    .setData(info));
        }
        JL_Log.d(tag, "loadCustomDial", "size : " + list.size());
        if (list.size() <= 1) {
            if (mAdapter.isEditMode()) {
                mAdapter.setEditMode(false);
            }
            UIHelper.gone(mBinding.tvDeviceDialsBtn);
        } else {
            UIHelper.show(mBinding.tvDeviceDialsBtn);
        }
        mAdapter.setList(list);
    }

    private void updateEditState() {
        mBinding.tvDeviceDialsBtn.setText(mAdapter.isEditMode() ? getString(R.string.finish) : getString(R.string.manager));
    }

    private void tryToSelectResource() {
        if (mViewModel.isSupportDynamicDial()) { //支持动态表盘功能
            showSelectResourceTypeDialog();
            return;
        }
        showSelectResourceWayDialog(CustomDialInfo.RESOURCE_TYPE_BITMAP);
    }

    private void showSelectResourceTypeDialog() {
        if (!isFragmentValid()) return;
        new SelectResourceTypeDialog.Builder(mViewModel.isSupportGif(), mViewModel.isSupportVideo(),
                resType -> {
                    CustomDialInfo dialInfo = new CustomDialInfo()
                            .setUid(getUID())
                            .setMac(mViewModel.getMac())
                            .setResourceType(resType)
                            .setUpdateTime(HealthUtil.getCurrentTime());
                    setCustomDialInfo(dialInfo);
                    if (resType == CustomDialInfo.RESOURCE_TYPE_GIF) {//动态相册
                        //跳转到动态相册
                        goToDialPreview(DialPreviewFragment.OP_CREATE, dialInfo, false);
                    } else {
                        showSelectResourceWayDialog(resType);
                    }
                }).build().show(getChildFragmentManager(), SelectResourceTypeDialog.class.getSimpleName());
    }

    private void showSelectResourceWayDialog(int resourceType) {
        if (!isFragmentValid()) return;
        if (null == customDialInfo) {
            CustomDialInfo dialInfo = new CustomDialInfo()
                    .setUid(getUID())
                    .setMac(mViewModel.getMac())
                    .setResourceType(resourceType);
            setCustomDialInfo(dialInfo);
        }
        showSelectResourceWayDialog(resourceType, new OnActionCallback<List<Uri>>() {
            @Override
            public void onSuccess(List<Uri> result) {
                if (null == result || result.isEmpty() || null == customDialInfo) return;
                final int resourceType = customDialInfo.getResourceType();
                final Uri fileUri = result.get(0);
                String filePath = UriTool.getPath(requireContext(), fileUri);
                customDialInfo.setSrcFilePath(filePath);
                String cropFileName = CustomDialUtil.getCropFileName(resourceType, filePath);
                String cropFilePath = getOutputDirPath(resourceType) + File.separator + cropFileName;
                JL_Log.d(tag, "showSelectResourceWayDialog", "src file path : " + filePath + ",\n crop file path : " + cropFilePath);
                if (resourceType == CustomDialInfo.RESOURCE_TYPE_BITMAP) {//裁剪图像
                    goToCropPhoto(fileUri, cropFilePath);
                } else if (resourceType == CustomDialInfo.RESOURCE_TYPE_GIF_VIDEO || resourceType == CustomDialInfo.RESOURCE_TYPE_VIDEO) {
                    //视频剪辑
                    goToTrimVideo(resourceType, fileUri, cropFilePath);
                }
            }

            @Override
            public void onFail(BaseError error) {
                setCustomDialInfo(null);
                JL_Log.w(tag, "showSelectResourceWayDialog", "Failed to select resource. " + error);
            }
        });
    }

    private void handleCropPhoto(Intent data) {
        if (data == null || !isFragmentValid() || null == customDialInfo) return;
        if (AIManager.isInit() && AIManager.getInstance().isAIDialRunning()) return;
        Uri uri = UCrop.getOutput(data);
        if (uri == null) return;
        //裁剪文件路径
        String cropFilePath = UriTool.getPath(requireContext(), uri);
        JL_Log.d(tag, "handleCropPhoto", "cropFilePath : " + cropFilePath);
        customDialInfo.setDisplayFilePath(cropFilePath);
        goToDialPreview(DialPreviewFragment.OP_CREATE, customDialInfo, true);
    }

    private void handleTrimVideo(Intent data) {
        if (data == null || !isFragmentValid() || null == customDialInfo) return;
        if (AIManager.isInit() && AIManager.getInstance().isAIDialRunning()) return;
        long startTime = data.getLongExtra(HealthConstant.KEY_START_TIME, 0);
        long duration = data.getLongExtra(HealthConstant.KEY_DURATION, 0);
        String cropFilePath = data.getStringExtra(HealthConstant.KEY_OUTPUT_PATH);
        JL_Log.d(tag, "handleTrimVideo", "startTime : " + startTime + ", duration : " + duration
                + ", cropFilePath : " + cropFilePath);
        customDialInfo.setDisplayFilePath(cropFilePath).setStartTime(startTime);
        if (duration > 0) {
            customDialInfo.setDuration(duration);
        }
        goToDialPreview(DialPreviewFragment.OP_CREATE, customDialInfo, true);
    }

    private void goToCropPhoto(Uri uri, String outputPath) {
        CropPhotoActivity.start(requireContext(), CropPhotoActivity.CROP_TYPE_WATCH_BG, uri, outputPath,
                mViewModel.getScreenWidth(), mViewModel.getScreenHeight(),
                mViewModel.isCircular(), mViewModel.getRadius(), cropPhotoLauncher);
    }

    private void goToTrimVideo(@CustomDialInfo.ResourceType int resType, Uri uri, String outputPath) {
        long maxDuration = mViewModel.getMaxDuration() * 1000L;
        long endTime = Config.MIN_DURATION_SECOND * 1000L + (maxDuration - Config.MIN_DURATION_SECOND * 1000L) / 2;
        TrimVideoActivity.start(requireContext(), uri, outputPath,
                resType == CustomDialInfo.RESOURCE_TYPE_GIF_VIDEO,
                mViewModel.getScreenWidth(), mViewModel.getScreenHeight(),
                mViewModel.getMaxFrameRate(), maxDuration,
                0, endTime, mViewModel.getDeviceFreeSize(), trimVideoLauncher);
    }

    private void goToDialPreview(int op, CustomDialInfo customDialInfo, boolean isModifyCfg) {
        if (null == customDialInfo) return;
        Bundle bundle = new Bundle();
        bundle.putInt(DialPreviewFragment.KEY_OPERATION, op);
        bundle.putParcelable(HealthConstant.KEY_CUSTOM_DIAL_INFO, customDialInfo.cloneMySelf());
        bundle.putLong(HealthConstant.KEY_DEVICE_FREE_SIZE, mViewModel.getDeviceFreeSize());
        bundle.putBoolean(DialPreviewFragment.KEY_MODIFY_CONFIG, isModifyCfg);
        ContentActivity.startContentActivityForResult(this, DialPreviewFragment.class.getCanonicalName(), bundle, dialPreviewLauncher);
    }


    public interface OnEventListener {

        void onChangeCustomBg(String filePath);
    }
}
