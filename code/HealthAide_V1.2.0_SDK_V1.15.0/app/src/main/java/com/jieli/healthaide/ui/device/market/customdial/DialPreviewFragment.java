package com.jieli.healthaide.ui.device.market.customdial;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.SeekBar;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.ViewModelProvider;

import com.jieli.component.utils.ValueUtil;
import com.jieli.healthaide.HealthApplication;
import com.jieli.healthaide.R;
import com.jieli.healthaide.data.constant.Config;
import com.jieli.healthaide.databinding.FragmentDialPreviewBinding;
import com.jieli.healthaide.tool.aiui.AIManager;
import com.jieli.healthaide.tool.aiui.model.StateResult;
import com.jieli.healthaide.tool.customdial.model.CustomDialInfo;
import com.jieli.healthaide.ui.ContentActivity;
import com.jieli.healthaide.ui.CropPhotoActivity;
import com.jieli.healthaide.ui.TrimVideoActivity;
import com.jieli.healthaide.ui.base.BaseActivity;
import com.jieli.healthaide.ui.base.DeviceCtrlFragment;
import com.jieli.healthaide.ui.device.watch.CustomWatchBgViewModel;
import com.jieli.healthaide.ui.device.watch.WatchViewModel;
import com.jieli.healthaide.util.CustomDialUtil;
import com.jieli.healthaide.util.FileUtil;
import com.jieli.healthaide.util.HealthConstant;
import com.jieli.healthaide.util.HealthUtil;
import com.jieli.healthaide.util.UIHelper;
import com.jieli.healthaide.util.UriTool;
import com.jieli.jl_dialog.Jl_Dialog;
import com.jieli.jl_rcsp.constant.WatchError;
import com.jieli.jl_rcsp.interfaces.OnOperationCallback;
import com.jieli.jl_rcsp.model.base.BaseError;
import com.jieli.jl_rcsp.util.JL_Log;
import com.jieli.jl_rcsp.util.RcspUtil;
import com.jieli.jl_rcsp.util.WatchUtil;
import com.yalantis.ucrop.UCrop;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * DialPreviewFragment
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/2/6
 * note: 表盘预览界面
 */
public class DialPreviewFragment extends DeviceCtrlFragment {

    public static final int OP_CREATE = 1;
    public static final int OP_MODIFY = 2;

    public static final String KEY_OPERATION = "operation";
    public static final String KEY_TRANSFER_RESOURCE = "transfer_resource";

    public static final String KEY_MODIFY_CONFIG = "modify_config";

    private static final int MSG_UPDATE_DURATION = 1234;

    private FragmentDialPreviewBinding binding;
    private CustomWatchBgViewModel viewModel;
    private ResourceViewModel resourceViewModel;

    private final ExecutorService service = Executors.newSingleThreadExecutor();

    /**
     * 操作码
     */
    private int op;
    /**
     * 自定义表盘信息
     */
    private CustomDialInfo customDialInfo;
    /**
     * 设备剩余空间
     */
    private long freeSize;
    /**
     * 是否暂停播放
     */
    private boolean isPause;

    /**
     * 是否修改过资源
     */
    private boolean isModifyConfig;
    /**
     * 备份目录
     */
    private String backupDirPath;
    /**
     * 显示的GIF文件路径
     */
    private String displayGifPath;

    private final Handler uiHandler = new Handler(Looper.getMainLooper(), msg -> {
        if (msg.what == MSG_UPDATE_DURATION) {
            int duration = msg.arg1;
            if (duration != customDialInfo.getDuration()) {
                CustomDialInfo dialInfo = customDialInfo.cloneMySelf();
                dialInfo.setDuration(duration);
                isModifyConfig = true;
                updateCustomInfo(dialInfo, true);
            }
        }
        return true;
    });

    private final ActivityResultLauncher<Intent> materialsLauncher = registerForActivityResult(new ActivityResultContracts.StartActivityForResult(),
            result -> {
                Intent intent = result.getData();
                if (result.getResultCode() != Activity.RESULT_OK || null == result.getData())
                    return;
                CustomDialInfo dialInfo = intent.getParcelableExtra(HealthConstant.KEY_CUSTOM_DIAL_INFO);
                if (null == dialInfo) return;
                final boolean isModifyResource = intent.getBooleanExtra(MaterialsFragment.KEY_MODIFY_RESOURCE, false);
                if (isModifyResource) {
                    isModifyConfig = true;
                }
                updateCustomInfo(dialInfo, isModifyResource);
            });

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
                    if (resultCode == Activity.RESULT_CANCELED && op == OP_CREATE) {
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

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {
        binding = FragmentDialPreviewBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        Bundle bundle = getArguments();
        if (null == bundle) {
            finish();
            return;
        }
        op = bundle.getInt(KEY_OPERATION, 0);
        customDialInfo = bundle.getParcelable(HealthConstant.KEY_CUSTOM_DIAL_INFO);
        freeSize = bundle.getLong(HealthConstant.KEY_DEVICE_FREE_SIZE, 0);
        if (op == 0 || null == customDialInfo) {
            finish();
            return;
        }
        isModifyConfig = bundle.getBoolean(KEY_MODIFY_CONFIG, false);
        viewModel = new ViewModelProvider(this).get(CustomWatchBgViewModel.class);
        resourceViewModel = new ViewModelProvider(this).get(ResourceViewModel.class);
        initUI();
        addObserver();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (isVideoDial() && isPause && !binding.vvDisplay.isPlaying()) {
            binding.vvDisplay.start();
            isPause = false;
        }
    }

    @Override
    public void onPause() {
        super.onPause();
        if (isVideoDial() && binding.vvDisplay.isPlaying()) {
            binding.vvDisplay.pause();
            isPause = true;
        }
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        service.shutdown();
        isPause = false;
        if (isVideoDial()) {
            binding.vvDisplay.stopPlayback();
        }
    }

    @Override
    public WatchViewModel getWatchViewModel() {
        return viewModel;
    }

    protected void addObserver() {
        super.addObserver();
        resourceViewModel.getGifProcessStateMLD().observe(getViewLifecycleOwner(), stateResult -> {
            if (stateResult.getState() == StateResult.STATE_START) {
                showWaitDialog();
                return;
            }
            if (stateResult.getState() == StateResult.STATE_IDLE) {
                dismissWaitDialog();
                final String gifFilePath = stateResult.getResult();
                if (!stateResult.isSuccess()) {
                    showTips("GIF generation failed.");
                    customDialInfo.setDisplayFilePath(null);
                    updateCustomDialInfo();
                    return;
                }
                //删除其他GIF文件
                File gifFile = new File(gifFilePath);
                if (gifFile.exists() && gifFile.isFile()) {
                    String gifName = gifFile.getName();
                    File parentFile = gifFile.getParentFile();
                    if (null != parentFile) {
                        File[] files = parentFile.listFiles();
                        if (null != files) {
                            for (File child : files) {
                                if (child.isDirectory()) continue; //跳过文件夹
                                String fileName = child.getName();
                                if (fileName.startsWith(CustomDialUtil.GIF_FILE_PREFIX)
                                        && !TextUtils.equals(fileName, gifName)) {
                                    child.delete(); //删除其他GIF文件
                                }
                            }
                        }
                    }
                }
                customDialInfo.setDisplayFilePath(gifFilePath);
                updateCustomDialInfo();
            }
        });
    }

    private void asyncRun(Runnable runnable) {
        if (null == runnable || service.isShutdown()) return;
        service.submit(runnable);
    }

    private void initUI() {
        if (requireActivity() instanceof BaseActivity) {
            ((BaseActivity) requireActivity()).setOnBackPressIntercept(() -> {
                tryToExit();
                return true;
            });
        }
        int resourceType = customDialInfo.getResourceType();
        String title;
        switch (resourceType) {
            case CustomDialInfo.RESOURCE_TYPE_GIF_VIDEO:
            case CustomDialInfo.RESOURCE_TYPE_VIDEO:
                title = getString(R.string.video_dial);
                break;
            case CustomDialInfo.RESOURCE_TYPE_GIF:
                title = getString(R.string.dynamic_photo_dial);
                break;
            default:
                title = getString(R.string.static_dial);
                break;
        }
        binding.viewTopBar.tvTopbarTitle.setText(title);
        binding.viewTopBar.tvTopbarLeft.setOnClickListener(v -> tryToExit());

        binding.btnSaveAndEnable.setOnClickListener(v -> {
            if (op == OP_CREATE || isModifyConfig) {
                tryToAddResource();
                return;
            }
            goToModifyResourceFragment();
        });

        initDisplayBackground();
        initVideoView();
        initMaterialsUI();

        updateCustomDialInfo();
    }


    private boolean isVideoDial() {
        if (null == customDialInfo) return false;
        int resourceType = customDialInfo.getResourceType();
        return resourceType == CustomDialInfo.RESOURCE_TYPE_GIF_VIDEO ||
                resourceType == CustomDialInfo.RESOURCE_TYPE_VIDEO;
    }

    private boolean isGifDial() {
        if (null == customDialInfo) return false;
        int resourceType = customDialInfo.getResourceType();
        return resourceType == CustomDialInfo.RESOURCE_TYPE_GIF;
    }

    private Context getApplication() {
        return HealthApplication.getAppViewModel().getApplication();
    }

    private String formatSecond(int sec) {
        return RcspUtil.formatString("%ds", sec);
    }

    private void initVideoView() {
        binding.vvDisplay.setOnPreparedListener(mp -> {
            mp.setLooping(true);
            mp.start();
        });
        binding.vvDisplay.setOnCompletionListener(mp -> {

        });
        binding.vvDisplay.setOnErrorListener((mp, what, extra) -> {
            showTips(getString(R.string.tips_play_video_err));
            return true;
        });
    }

    private void initDisplayBackground() {
        boolean isCircular = viewModel.isCircular();
        ViewGroup.LayoutParams lp = binding.flDisplay.getLayoutParams();
        lp.height = ValueUtil.dp2px(requireContext(), isCircular ? 170 : 204);
        binding.flDisplay.setLayoutParams(lp);
        ViewGroup.LayoutParams ivLp = binding.ivDisplay.getLayoutParams();
        ivLp.width = ValueUtil.dp2px(requireContext(), 170);
        ivLp.height = ValueUtil.dp2px(requireContext(), isCircular ? 170 : 204);
        binding.ivDisplay.setLayoutParams(ivLp);
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(ContextCompat.getColor(requireContext(), isVideoDial() ? R.color.gray_E6E6E6 : R.color.text_transparent));
        int radius = viewModel.getRadius();
        if (isCircular) {
            drawable.setShape(GradientDrawable.OVAL);
        } else if (radius > 0) {
            drawable.setShape(GradientDrawable.RECTANGLE);
            int ivWidth = binding.flDisplay.getMeasuredWidth();
            if (ivWidth == 0) {
                ivWidth = binding.flDisplay.getLayoutParams().width;
            }
            int screenWidth = viewModel.getScreenWidth();
            JL_Log.d(tag, "initDisplayBackground", "radius : " + radius + ", screenWidth : " + screenWidth + ", ivWidth : " + ivWidth);
            if (ivWidth > 0 && screenWidth > 0) {
                radius = (int) (radius * ((float) ivWidth / screenWidth));
            } else {
                radius = Math.max(radius, ValueUtil.dp2px(requireContext(), 16));
            }
            JL_Log.d(tag, "initDisplayBackground", "radius : " + radius);
            drawable.setCornerRadius(radius);
        } else {
            drawable.setShape(GradientDrawable.RECTANGLE);
            drawable.setCornerRadius(0f);
        }
        binding.flDisplay.setBackground(drawable);
        binding.flDisplay.setClipToOutline(true);
    }

    private void displayCustomDial() {
        if (!isFragmentValid() || null == customDialInfo) return;
        int resourceType = customDialInfo.getResourceType();
        String filePath = customDialInfo.getDisplayFilePath();
        if (resourceType == CustomDialInfo.RESOURCE_TYPE_VIDEO) {
            UIHelper.gone(binding.ivDisplay);
            UIHelper.show(binding.vvDisplay);
            if (binding.vvDisplay.isPlaying()) {
                binding.vvDisplay.stopPlayback();
            }
            if (!TextUtils.isEmpty(filePath)) {
                binding.vvDisplay.setVideoPath(filePath);
                binding.vvDisplay.start();
            }
            return;
        }
        UIHelper.gone(binding.vvDisplay);
        UIHelper.show(binding.ivDisplay);
        HealthUtil.updateCustomDialUI(getApplication(), binding.ivDisplay, filePath,
                viewModel.getDialExpandInfo(viewModel.getConnectedDevice()));
    }

    private void initMaterialsUI() {
        if (!isFragmentValid() || null == customDialInfo) return;
        boolean isGifDial = isGifDial();
        binding.groupDynamicDialParam.setVisibility(isGifDial ? View.VISIBLE : View.GONE);
        if (!isGifDial) return;
        binding.viewMaterial.getRoot().setBackgroundResource(R.drawable.bg_c6_white_shape);
        updateMaterialsUI(v -> goToMaterialsFragment());
        initDuration();
    }

    private void initDuration() {
        int maxDuration = viewModel.getMaxDuration();
        binding.tvDuration.setText(formatSecond(Config.MIN_DURATION_SECOND));
        binding.tvMin.setText(formatSecond(Config.MIN_DURATION_SECOND));
        binding.tvMax.setText(formatSecond(maxDuration));
        int maxProgress = maxDuration - Config.MIN_DURATION_SECOND;
        binding.sbDuration.setMax(maxProgress);
        binding.sbDuration.setPadding(0, 0, 0, 0);
        binding.sbDuration.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int value = Config.MIN_DURATION_SECOND + progress;
                binding.tvDuration.setText(formatSecond(value));
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {

            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                int value = (Config.MIN_DURATION_SECOND + seekBar.getProgress()) * 1000; //转换成毫秒
                uiHandler.removeMessages(MSG_UPDATE_DURATION);
                uiHandler.sendMessageDelayed(uiHandler.obtainMessage(MSG_UPDATE_DURATION, value, 0), 300);
            }
        });
        int progress = Math.round(customDialInfo.getDuration() / 1000f) - Config.MIN_DURATION_SECOND;
        if (progress <= 0) {
            progress = maxProgress / 2;
        }
        binding.sbDuration.setProgress(progress);
    }

    private void updateMaterialsUI(View.OnClickListener listener) {
        String srcFilePath = customDialInfo.getSrcFilePath();
        boolean isGif = FileUtil.isGif(srcFilePath);
        int size = FileUtil.getFileCount(srcFilePath);
        String text = isGif ? getString(R.string.gif_num, 1) : getString(R.string.photo_num, size);
        UIHelper.updateItemSettingsTextUI(binding.viewMaterial, getString(R.string.materials),
                text, true, false, listener);
    }

    private void updateCustomDialInfo() {
        if (!isFragmentValid() || null == customDialInfo) return;
        displayCustomDial();
        if (customDialInfo.getResourceType() == CustomDialInfo.RESOURCE_TYPE_GIF) {
            updateMaterialsUI(null);
        }
        updateButtonUI();
    }

    private void updateButtonUI() {
        if (null == customDialInfo) return;
        String operation;
        if (op == OP_CREATE || isModifyConfig) {
            operation = getString(R.string.save_and_use);
        } else {
            operation = getString(R.string.re_crop);
        }
        binding.btnSaveAndEnable.setText(operation);
        final String displayFilePath = customDialInfo.getDisplayFilePath();
        if (TextUtils.isEmpty(displayFilePath)) {
            binding.btnSaveAndEnable.setEnabled(false);
            binding.btnSaveAndEnable.setClickable(false);
            binding.btnSaveAndEnable.setBackgroundResource(R.drawable.bg_btn_c24_purple_shape);
            return;
        }
        binding.btnSaveAndEnable.setEnabled(true);
        binding.btnSaveAndEnable.setClickable(true);
        binding.btnSaveAndEnable.setBackgroundResource(R.drawable.bg_btn_purple_gray_1_selector);
    }

    private void goToMaterialsFragment() {
        CustomDialInfo dialInfo = customDialInfo.cloneMySelf();
        long duration = (binding.sbDuration.getProgress() + Config.MIN_DURATION_SECOND) * 1000L;
        dialInfo.setDuration(duration);
        if (op == OP_MODIFY && !isModifyConfig) {
            //备份动态相册的图片文件夹
            backupDialResources(dialInfo, new OnOperationCallback<CustomDialInfo>() {
                @Override
                public void onSuccess(CustomDialInfo result) {
                    onFailed(new BaseError(WatchError.ERR_NONE));
                }

                @Override
                public void onFailed(BaseError error) {
                    requireActivity().runOnUiThread(() -> {
                        Bundle bundle = new Bundle();
                        bundle.putParcelable(HealthConstant.KEY_CUSTOM_DIAL_INFO, dialInfo);
                        ContentActivity.startContentActivityForResult(DialPreviewFragment.this, MaterialsFragment.class.getCanonicalName(),
                                bundle, materialsLauncher);
                    });
                }
            });
            return;
        }
        Bundle bundle = new Bundle();
        bundle.putParcelable(HealthConstant.KEY_CUSTOM_DIAL_INFO, dialInfo);
        ContentActivity.startContentActivityForResult(this, MaterialsFragment.class.getCanonicalName(), bundle, materialsLauncher);
    }

    private void goToModifyResourceFragment() {
        if (!isFragmentValid() || null == customDialInfo) return;
        int resourceType = customDialInfo.getResourceType();
        String filePath = customDialInfo.getSrcFilePath();
        Uri fileUri = Uri.fromFile(new File(filePath));
        if (null == fileUri) return;
        String cropFileName = CustomDialUtil.getCropFileName(resourceType, filePath);
        String outputDirPath = CustomDialUtil.getOutputDirPath(requireContext(), HealthApplication.getAppViewModel().getUid(),
                viewModel.getMac(), resourceType);
        String cropFilePath = outputDirPath + File.separator + cropFileName;
        if (resourceType == CustomDialInfo.RESOURCE_TYPE_BITMAP) {//裁剪图像
            goToCropPhoto(fileUri, cropFilePath);
        } else if (resourceType == CustomDialInfo.RESOURCE_TYPE_GIF_VIDEO || resourceType == CustomDialInfo.RESOURCE_TYPE_VIDEO) {
            //视频剪辑
            goToTrimVideo(fileUri, cropFilePath);
        } else if (resourceType == CustomDialInfo.RESOURCE_TYPE_GIF) {
            //动态相册
            goToMaterialsFragment();
        }
    }

    private void goToCropPhoto(Uri uri, String outputPath) {
        JL_Log.d(tag, "goToCropPhoto", "outputPath : " + outputPath);
        CropPhotoActivity.start(requireContext(), CropPhotoActivity.CROP_TYPE_WATCH_BG, uri, outputPath,
                viewModel.getScreenWidth(), viewModel.getScreenHeight(),
                viewModel.isCircular(), viewModel.getRadius(), cropPhotoLauncher);
    }

    private void goToTrimVideo(Uri uri, String outputPath) {
        if (null == customDialInfo) return;
        JL_Log.d(tag, "goToTrimVideo", " " + customDialInfo);
        long maxDuration = viewModel.getMaxDuration() * 1000L;
        long startTime = customDialInfo.getStartTime();
        long duration = customDialInfo.getDuration() == 0 ? maxDuration : customDialInfo.getDuration();
        TrimVideoActivity.start(requireContext(), uri, outputPath,
                customDialInfo.getResourceType() == CustomDialInfo.RESOURCE_TYPE_GIF_VIDEO,
                viewModel.getScreenWidth(), viewModel.getScreenHeight(),
                viewModel.getMaxFrameRate(), maxDuration, startTime, startTime + duration,
                freeSize, trimVideoLauncher);
    }

    private void handleCropPhoto(Intent data) {
        if (data == null || !isFragmentValid() || null == customDialInfo) return;
        if (AIManager.isInit() && AIManager.getInstance().isAIDialRunning()) return;
        Uri uri = UCrop.getOutput(data);
        if (uri == null) return;
        //裁剪文件路径
        String cropFilePath = UriTool.getPath(requireContext(), uri);
        JL_Log.d(tag, "handleCropPhoto", "cropFilePath : " + cropFilePath);
        isModifyConfig = true;
        customDialInfo.setDisplayFilePath(cropFilePath);
        updateCustomDialInfo();
    }

    private void handleTrimVideo(Intent data) {
        if (data == null || !isFragmentValid() || null == customDialInfo) return;
        if (AIManager.isInit() && AIManager.getInstance().isAIDialRunning()) return;
        long startTime = data.getLongExtra(HealthConstant.KEY_START_TIME, 0);
        long duration = data.getLongExtra(HealthConstant.KEY_DURATION, 0);
        String cropFilePath = data.getStringExtra(HealthConstant.KEY_OUTPUT_PATH);
        JL_Log.d(tag, "handleTrimVideo", "startTime : " + startTime + ", duration : " + duration
                + ", cropFilePath : " + cropFilePath);
        isModifyConfig = true;
        customDialInfo.setDisplayFilePath(cropFilePath).setStartTime(startTime);
        if (duration != 0) {
            customDialInfo.setDuration(duration);
        }
        updateCustomDialInfo();
    }

    private void updateCustomInfo(CustomDialInfo dialInfo, boolean isModifyConfig) {
        if (null == dialInfo || null == customDialInfo) return;
        String srcFilePath = dialInfo.getSrcFilePath();
        customDialInfo = dialInfo;
        if (isModifyConfig) { //生成GIF文件
            float duration = dialInfo.getDuration() / 1000f;
            resourceViewModel.processGif(srcFilePath, duration, viewModel.getMaxFrameRate(),
                    viewModel.getScreenWidth(), viewModel.getScreenHeight(),
                    viewModel.isCircular(), viewModel.getRadius());
            return;
        }
        updateCustomDialInfo();
    }

    private void tryToAddResource() {
        if (null == customDialInfo) return;
        File file = new File(customDialInfo.getDisplayFilePath());
        long fileSize = file.length();
        if (freeSize > 0 && fileSize > freeSize) {
            showBigFileTipsDialog();
            return;
        }
        if (isNeedRestoreResource(customDialInfo)) {
            swapDialResources(customDialInfo, new OnOperationCallback<CustomDialInfo>() {
                @Override
                public void onSuccess(CustomDialInfo result) {
                    onFailed(new BaseError(WatchError.ERR_NONE));
                }

                @Override
                public void onFailed(BaseError error) {
                    requireActivity().runOnUiThread(() -> tryToTransferDial(customDialInfo.cloneMySelf(), true));
                }
            });
            return;
        }
        tryToTransferDial(customDialInfo.cloneMySelf(), true);
    }

    private void tryToTransferDial(@NonNull CustomDialInfo dialInfo, boolean isTransfer) {
        finish(100, () -> {
            Intent intent = new Intent();
            intent.putExtra(KEY_OPERATION, op);
            intent.putExtra(KEY_TRANSFER_RESOURCE, isTransfer);
            intent.putExtra(HealthConstant.KEY_CUSTOM_DIAL_INFO, dialInfo);
            requireActivity().setResult(Activity.RESULT_OK, intent);
        });
    }

    private void tryToExit() {
        if (isModifyConfig) {
            showExitTipDialog();
            return;
        }
        finish(30, () -> requireActivity().setResult(Activity.RESULT_CANCELED));
    }


    private void showExitTipDialog() {
        if (!isFragmentValid()) return;
        Jl_Dialog.builder()
                .title(getString(R.string.tips))
                .content(getString(R.string.tips_exit_dial_edit))
                .left(getString(R.string.not_save))
                .leftClickListener((view, dialogFragment) -> {
                    dialogFragment.dismiss();
                    finish(30, () -> {
                        if (op == OP_CREATE) {
                            CustomDialUtil.releaseCustomDialInfo(customDialInfo);
                        } else {
                            String displayPath = customDialInfo.getDisplayFilePath();
                            if (!TextUtils.isEmpty(displayPath)) {
                                File file = new File(displayPath);
                                if (file.exists() && file.getName().startsWith(CustomDialUtil.CROP_FILE_PREFIX)) {
                                    if (file.delete()) {
                                        customDialInfo.setDisplayFilePath(null);
                                    }
                                }
                            }
                        }
                        if (isNeedRestoreResource(customDialInfo)) {
                            restoreDialResources(customDialInfo);
                        }
                        requireActivity().setResult(Activity.RESULT_CANCELED);
                    });
                })
                .right(getString(R.string.save))
                .rightColor(ContextCompat.getColor(requireContext(), R.color.blue_558CFF))
                .rightClickListener((view, dialogFragment) -> {
                    dialogFragment.dismiss();
                    final CustomDialInfo dialInfo = customDialInfo.cloneMySelf();
                    if (isNeedRestoreResource(dialInfo)) {
                        swapDialResources(dialInfo, new OnOperationCallback<CustomDialInfo>() {
                            @Override
                            public void onSuccess(CustomDialInfo result) {
                                onFailed(new BaseError(WatchError.ERR_NONE));
                            }

                            @Override
                            public void onFailed(BaseError error) {
                                requireActivity().runOnUiThread(() -> tryToTransferDial(dialInfo, false));
                            }
                        });
                        return;
                    }
                    tryToTransferDial(dialInfo, false);
                })
                .cancel(false)
                .build().show(getChildFragmentManager(), "Exit_Tips_Dialog");
    }

    private void showBigFileTipsDialog() {
        if (!isFragmentValid()) return;
        Jl_Dialog.builder()
                .title(getString(R.string.tips))
                .content(getString(R.string.tips_dial_too_big))
                .left(getString(R.string.sure))
                .leftColor(ContextCompat.getColor(requireContext(), R.color.blue_558CFF))
                .leftClickListener((view, dialogFragment) -> dialogFragment.dismiss())
                .cancel(false)
                .build().show(getChildFragmentManager(), "Big_File_Tips_Dialog");
    }

    private boolean isNeedRestoreResource(CustomDialInfo dialInfo) {
        if (null == dialInfo) return false;
        return dialInfo.getResourceType() == CustomDialInfo.RESOURCE_TYPE_GIF &&
                (!TextUtils.isEmpty(backupDirPath) || !TextUtils.isEmpty(displayGifPath));
    }

    private void backupDialResources(CustomDialInfo dialInfo, OnOperationCallback<CustomDialInfo> callback) {
        if (null == dialInfo || dialInfo.getResourceType() != CustomDialInfo.RESOURCE_TYPE_GIF) {
            WatchUtil.callbackOperationFailed(tag, "backupDialResources", callback,
                    new BaseError(WatchError.ERR_INVALID_PARAMETER, "CustomDialInfo is not a valid parameter."));
            return;
        }
        String srcFilePath = dialInfo.getSrcFilePath();
        if (TextUtils.isEmpty(srcFilePath)) {
            WatchUtil.callbackOperationFailed(tag, "backupDialResources", callback,
                    new BaseError(WatchError.ERR_INVALID_PARAMETER, "srcFilePath is null."));
            return;
        }
        File srcFolder = new File(srcFilePath);
        if (!srcFolder.exists() || !srcFolder.isDirectory()) {
            WatchUtil.callbackOperationFailed(tag, "backupDialResources", callback,
                    new BaseError(WatchError.ERR_FAT_NO_FILE, "The source file does not exist or is not a folder."));
            return;
        }
        File parent = srcFolder.getParentFile();
        if (parent == null) parent = srcFolder.getAbsoluteFile().getParentFile();
        if (null == parent) {
            WatchUtil.callbackOperationFailed(tag, "backupDialResources", callback,
                    new BaseError(WatchError.ERR_FAT_NO_FILE, "Missing parent folder. path : " + srcFilePath));
            return;
        }
        String tempDirPath = parent.getPath() + File.separator + CustomDialUtil.DIR_TEMP;
        File tempFolder = new File(tempDirPath);
        if (!tempFolder.exists() && !tempFolder.mkdir()) {
            WatchUtil.callbackOperationFailed(tag, "backupDialResources", callback,
                    new BaseError(WatchError.ERR_IO_EXCEPTION, "Failed to create folder. path : " + tempDirPath));
            return;
        }
        final String tempSrcDirPath = tempDirPath + File.separator + CustomDialUtil.DIR_SRC;
        File tempSrcFolder = new File(tempSrcDirPath);
        if (!tempSrcFolder.exists() && !tempSrcFolder.mkdir()) {
            WatchUtil.callbackOperationFailed(tag, "backupDialResources", callback,
                    new BaseError(WatchError.ERR_IO_EXCEPTION, "Failed to create folder. path : " + tempSrcDirPath));
            return;
        }

        asyncRun(() -> {
            final String displayFilePath = dialInfo.getDisplayFilePath();
            if (!FileUtil.copyFolder(srcFilePath, tempSrcDirPath)) {  //备份源图像序列文件夹
                WatchUtil.callbackOperationFailed(tag, "backupDialResources", callback,
                        new BaseError(WatchError.ERR_OP_FAILED, "Copying folder failed. path : " + tempSrcDirPath));
            } else {
                backupDirPath = dialInfo.getSrcFilePath();
                dialInfo.setSrcFilePath(tempSrcDirPath);
                String fileName = FileUtil.getFileNameByPath(displayFilePath);
                if (FileUtil.isGif(fileName)) { //备份展示的GIF文件
                    String tempGifPath = tempDirPath + File.separator + fileName;
                    if (FileUtil.copyFile(displayFilePath, tempGifPath)) {
                        displayGifPath = displayFilePath;
                        dialInfo.setDisplayFilePath(tempGifPath);
                    }
                }
            }
            JL_Log.d(tag, "backupDialResources", "backup resource successful. \nbackupDirPath : " + backupDirPath
                    + "\ndisplayGifPath : " + displayGifPath + "\nsrcFilePath : " + tempSrcDirPath
                    + "\ndisplayFilePath : " + dialInfo.getDisplayFilePath());
            if (null != callback) {
                callback.onSuccess(dialInfo);
            }
        });
    }

    private void swapDialResources(CustomDialInfo dialInfo, OnOperationCallback<CustomDialInfo> callback) {
        if (null == dialInfo || dialInfo.getResourceType() != CustomDialInfo.RESOURCE_TYPE_GIF) {
            WatchUtil.callbackOperationFailed(tag, "swapDialResources", callback,
                    new BaseError(WatchError.ERR_INVALID_PARAMETER, "CustomDialInfo is not a valid parameter."));
            return;
        }
        asyncRun(() -> {
            final String srcFilePath = dialInfo.getSrcFilePath();
            final String displayFilePath = dialInfo.getDisplayFilePath();
            JL_Log.d(tag, "swapDialResources", "start. srcFilePath : " + srcFilePath
                    + "\n displayFilePath : " + displayFilePath + "\n backupDirPath : " + backupDirPath
                    + "\n displayGifPath : " + displayGifPath);
            boolean ret = TextUtils.isEmpty(backupDirPath);
            if (!ret) {
                ret = TextUtils.isEmpty(srcFilePath);
                if (!ret) {
                    File srcFolder = new File(srcFilePath);
                    if (!srcFolder.exists() || !srcFolder.isDirectory()) {
                        WatchUtil.callbackOperationFailed(tag, "swapDialResources", callback,
                                new BaseError(WatchError.ERR_FAT_NO_FILE, "The source file does not exist or is not a folder."));
                        return;
                    }
                    ret = FileUtil.swapFiles(srcFilePath, backupDirPath);
                }
                if (ret) {
                    dialInfo.setSrcFilePath(backupDirPath);
                    if (!TextUtils.isEmpty(srcFilePath)) {
                        FileUtil.deleteFile(new File(srcFilePath));
                    }
                    backupDirPath = null;
                }
            }
            if (!ret) {
                WatchUtil.callbackOperationFailed(tag, "swapDialResources", callback,
                        new BaseError(WatchError.ERR_OP_FAILED, "Folder swapping failed."));
                return;
            }
            ret = TextUtils.isEmpty(displayGifPath);
            if (!ret) {
                ret = TextUtils.isEmpty(displayFilePath);
                if (!ret) {
                    ret = FileUtil.swapFiles(displayFilePath, displayGifPath);
                }
                if (ret) {
                    dialInfo.setDisplayFilePath(displayGifPath);
                    if (!TextUtils.isEmpty(displayFilePath)) {
                        FileUtil.deleteFile(new File(displayFilePath));
                    }
                    displayGifPath = null;
                }
            }
            if (!ret) {
                WatchUtil.callbackOperationFailed(tag, "swapDialResources", callback,
                        new BaseError(WatchError.ERR_OP_FAILED, "File swapping failed."));
                return;
            }
            JL_Log.d(tag, "swapDialResources", "swapping success. " + dialInfo);
            if (null != callback) {
                callback.onSuccess(dialInfo);
            }
        });
    }


    private void restoreDialResources(CustomDialInfo dialInfo) {
        if (null == dialInfo || dialInfo.getResourceType() != CustomDialInfo.RESOURCE_TYPE_GIF) {
            return;
        }
        final String srcFilePath = dialInfo.getSrcFilePath();
        final String displayFilePath = dialInfo.getDisplayFilePath();
        JL_Log.d(tag, "restoreDialResources", "start. srcFilePath : " + srcFilePath
                + "\n displayFilePath : " + displayFilePath + "\n backupDirPath : " + backupDirPath
                + "\n displayGifPath : " + displayGifPath);
        if (!TextUtils.isEmpty(backupDirPath)) {
            if (!backupDirPath.equalsIgnoreCase(srcFilePath)) {
                dialInfo.setSrcFilePath(backupDirPath);
                if (!TextUtils.isEmpty(srcFilePath)) {
                    FileUtil.deleteFile(new File(srcFilePath));
                }
                backupDirPath = null;
            }
        }
        if (!TextUtils.isEmpty(displayGifPath)) {
            if (!displayGifPath.equalsIgnoreCase(displayFilePath)) {
                dialInfo.setDisplayFilePath(displayGifPath);
                if (!TextUtils.isEmpty(displayFilePath)) {
                    FileUtil.deleteFile(new File(displayFilePath));
                }
                displayGifPath = null;
            }
        }
    }

}