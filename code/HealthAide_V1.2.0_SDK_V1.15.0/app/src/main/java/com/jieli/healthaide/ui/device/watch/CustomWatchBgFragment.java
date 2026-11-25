package com.jieli.healthaide.ui.device.watch;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.ImageView;

import androidx.activity.result.ActivityResult;
import androidx.activity.result.ActivityResultCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.ViewModelProvider;

import com.jieli.component.utils.ValueUtil;
import com.jieli.healthaide.R;
import com.jieli.healthaide.data.constant.Config;
import com.jieli.healthaide.databinding.FragmentCustomWatchBgBinding;
import com.jieli.healthaide.tool.aiui.AIManager;
import com.jieli.healthaide.tool.customdial.model.CustomDialInfo;
import com.jieli.healthaide.ui.ContentActivity;
import com.jieli.healthaide.ui.CropPhotoActivity;
import com.jieli.healthaide.ui.TrimVideoActivity;
import com.jieli.healthaide.ui.device.bean.WatchInfo;
import com.jieli.healthaide.ui.device.bean.WatchOpData;
import com.jieli.healthaide.ui.device.market.customdial.DialPreviewFragment;
import com.jieli.healthaide.ui.device.market.customdial.SelectResourceFragment;
import com.jieli.healthaide.ui.dialog.SelectResourceTypeDialog;
import com.jieli.healthaide.util.CustomDialUtil;
import com.jieli.healthaide.util.HealthConstant;
import com.jieli.healthaide.util.HealthUtil;
import com.jieli.healthaide.util.UriTool;
import com.jieli.jl_fatfs.FatFsErrCode;
import com.jieli.jl_fatfs.utils.FatUtil;
import com.jieli.jl_rcsp.interfaces.rcsp.OnActionCallback;
import com.jieli.jl_rcsp.model.base.BaseError;
import com.jieli.jl_rcsp.model.device.settings.v0.DialExpandInfo;
import com.jieli.jl_rcsp.util.JL_Log;
import com.jieli.jl_rcsp.util.RcspUtil;
import com.yalantis.ucrop.UCrop;

import java.io.File;
import java.util.List;

/**
 * 自定义表盘背景界面
 */
public class CustomWatchBgFragment extends SelectResourceFragment {

    private FragmentCustomWatchBgBinding mBinding;
    private CustomWatchBgViewModel mViewModel;

    private WatchInfo watchInfo;

    /**
     * 操作的自定义表盘信息
     */
    private CustomDialInfo customDialInfo;

    private final ActivityResultLauncher<Intent> cropPhotoLauncher = registerForActivityResult(new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() != Activity.RESULT_OK || null == result.getData())
                    return;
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
                    JL_Log.d(tag, "dialPreviewLauncher", "result code : " + result.getResultCode());
                    if (result.getResultCode() != Activity.RESULT_OK || null == result.getData())
                        return;
                    Intent intent = result.getData();
                    CustomDialInfo dialInfo = intent.getParcelableExtra(HealthConstant.KEY_CUSTOM_DIAL_INFO);
                    if (null == dialInfo) return;
                    setCustomDialInfo(dialInfo);
                    int op = intent.getIntExtra(DialPreviewFragment.KEY_OPERATION, 0);
                    boolean isTransferResource = intent.getBooleanExtra(DialPreviewFragment.KEY_TRANSFER_RESOURCE, false);
                    if (op == DialPreviewFragment.OP_CREATE) {
                        if (isTransferResource) {
                            mViewModel.enableCustomBg(dialInfo);
                        } else {
                            mViewModel.saveCustomDialInfo(dialInfo);
                        }
                    }
                }
            });

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        mBinding = FragmentCustomWatchBgBinding.inflate(inflater, container, false);
        return mBinding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        final Bundle bundle = getArguments();
        if (null == bundle) {
            finish();
            return;
        }
        watchInfo = bundle.getParcelable(HealthConstant.EXTRA_WATCH_INFO);
        if (watchInfo == null) {
            finish();
            return;
        }
        mViewModel = new ViewModelProvider(this).get(CustomWatchBgViewModel.class);
        initUI();
        addObserver();
        updateDialUI(requireContext(), mBinding.ivDialImg, watchInfo,
                mViewModel.getDialExpandInfo(mViewModel.getConnectedDevice()));
        updateCustomBg(watchInfo);
        mViewModel.requestFreeSize();
    }

    @Override
    public WatchViewModel getWatchViewModel() {
        return mViewModel;
    }

    @Override
    protected String getOutputDirPath(int resourceType) {
        return CustomDialUtil.getOutputDirPath(requireContext(), getUID(), mViewModel.getMac(), resourceType);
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
                        requireActivity().setResult(Activity.RESULT_OK);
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
                        showTips(FatUtil.getFatFsErrorCodeMsg(data.getResult()));
                        finish();
                    } else {
                        requireActivity().setResult(Activity.RESULT_OK);
                    }
                    break;
            }
        });
        mViewModel.mCurrentWatchMLD.observe(getViewLifecycleOwner(), this::updateCustomBg);
    }

    /*@NeedsPermission({Manifest.permission.READ_EXTERNAL_STORAGE,})
    public void choosePhotoFromAlbum() {
        JL_Log.w(tag, "choosePhotoFromAlbum", "");
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT)
                .setType("image/*")
                .addCategory(Intent.CATEGORY_OPENABLE);

        String[] mimeTypes = {"image/jpeg", "image/png"};
        intent.putExtra(Intent.EXTRA_MIME_TYPES, mimeTypes);
        startActivityForResult(intent, REQUEST_CODE_ALBUM);
    }

    @OnShowRationale({Manifest.permission.READ_EXTERNAL_STORAGE,})
    public void showRelationForExternalStoragePermission(PermissionRequest request) {
        showExternalStorageDialog(Manifest.permission.READ_EXTERNAL_STORAGE, request);
        isUserNeverAskAgain = true;
    }

    @OnNeverAskAgain({Manifest.permission.READ_EXTERNAL_STORAGE,})
    public void onExternalStorageNeverAskAgain() {
        if (isUserNeverAskAgain) {
            isUserNeverAskAgain = false;
        } else {
            showExternalStorageDialog(Manifest.permission.READ_EXTERNAL_STORAGE, null);
        }
    }

    @OnPermissionDenied({Manifest.permission.READ_EXTERNAL_STORAGE,})
    public void onExternalStorageDenied() {
        showTips(getString(R.string.user_denies_permissions, getString(R.string.app_name)));
    }*/

    private void initUI() {
        mBinding.viewTopbar.tvTopbarTitle.setText(R.string.current_watch);
        mBinding.viewTopbar.tvTopbarLeft.setOnClickListener(v -> finish());
        mBinding.tvCustomDial.setOnClickListener(v -> tryToSelectResource());
        mBinding.tvRestoreCustomDial.setOnClickListener(v -> mViewModel.restoreCustomBg(watchInfo));
    }

    private void setCustomDialInfo(CustomDialInfo customDialInfo) {
        this.customDialInfo = customDialInfo;
    }

    private void updateDialUI(@NonNull Context context, @NonNull ImageView ivDial, WatchInfo watchInfo, DialExpandInfo dialExpandInfo) {
        boolean isCircular = null == dialExpandInfo || dialExpandInfo.isCircular();
        ViewGroup.LayoutParams lp = ivDial.getLayoutParams();
        lp.height = ValueUtil.dp2px(context, isCircular ? 170 : 204);
        ivDial.setLayoutParams(lp);
        HealthUtil.updateWatchImg(context, ivDial, watchInfo.getBitmapUri(), dialExpandInfo, watchInfo.getBitmapVersion());
    }

    @SuppressLint("UseCompatLoadingForColorStateLists")
    private void updateCustomBg(WatchInfo info) {
        if (null == info || !isFragmentValid()) return;
        boolean isSameDial = isSameWatchInfo(info);
        if (!isSameDial) {
            finish();
            return;
        }
        watchInfo = info;
        boolean hasCustomBgFatPath = info.hasCustomBgFatPath();
        JL_Log.d(tag, "updateCustomBg", "" + info);
        mBinding.tvRestoreCustomDial.setEnabled(hasCustomBgFatPath);
        mBinding.tvRestoreCustomDial.setTextColor(ContextCompat.getColor(requireContext(),
                hasCustomBgFatPath ? R.color.btn_blue_2_gray_selector : R.color.black_242424));
    }

    private boolean isSameWatchInfo(WatchInfo info) {
        if (null == info || null == watchInfo) return false;
        return info.getWatchFile() != null && watchInfo.getWatchFile() != null
                && info.getWatchFile().equals(watchInfo.getWatchFile());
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
                            .setMac(mViewModel.getMac(mViewModel.getConnectedDevice()))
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
                    .setMac(mViewModel.getMac(mViewModel.getConnectedDevice()))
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

    private void goToTrimVideo(@CustomDialInfo.ResourceType int resourceType, Uri uri, String outputPath) {
        long maxDuration = mViewModel.getMaxDuration() * 1000L;
        long endTime = Config.MIN_DURATION_SECOND * 1000L + (maxDuration - Config.MIN_DURATION_SECOND * 1000L) / 2;
        TrimVideoActivity.start(requireContext(), uri, outputPath,
                resourceType == CustomDialInfo.RESOURCE_TYPE_GIF_VIDEO,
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
}