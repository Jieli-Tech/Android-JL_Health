package com.jieli.watchtesttool.ui.function.streaming;

import static com.jieli.watchtesttool.ui.function.streaming.PeripheralStateAdapter.string2VideoCodec;
import static com.jieli.watchtesttool.ui.function.streaming.PeripheralStateAdapter.videoCodecToString;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageProxy;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.google.android.material.tabs.TabLayout;
import com.google.common.util.concurrent.ListenableFuture;
import com.jieli.jl_rcsp.constant.RcspConstant;
import com.jieli.jl_rcsp.constant.StateCode;
import com.jieli.jl_rcsp.model.command.streaming.StreamingCtrlCmd;
import com.jieli.jl_rcsp.model.command.streaming.data.FrameData;
import com.jieli.jl_rcsp.model.command.streaming.data.FrameError;
import com.jieli.jl_rcsp.model.command.streaming.peripheral.LocalDeviceInfo;
import com.jieli.jl_rcsp.model.command.streaming.peripheral.PeripheralInfo;
import com.jieli.jl_rcsp.util.JL_Log;
import com.jieli.jl_rcsp.util.RcspUtil;
import com.jieli.watchtesttool.R;
import com.jieli.watchtesttool.databinding.FragmentPushStreamingBinding;
import com.jieli.watchtesttool.ui.base.BaseActivity;
import com.jieli.watchtesttool.ui.base.BaseFragment;
import com.jieli.watchtesttool.ui.widget.dialog.TipsDialog;
import com.jieli.watchtesttool.util.AppUtil;
import com.jieli.watchtesttool.util.FFmpegUtil;
import com.jieli.watchtesttool.util.FileUtil;
import com.jieli.watchtesttool.util.WatchTestConstant;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import permissions.dispatcher.NeedsPermission;
import permissions.dispatcher.OnPermissionDenied;
import permissions.dispatcher.OnShowRationale;
import permissions.dispatcher.PermissionRequest;
import permissions.dispatcher.PermissionUtils;
import permissions.dispatcher.RuntimePermissions;

/**
 * PushStreamingFragment
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/4/20
 * note: 推送媒体流界面
 */
@RuntimePermissions
public class PushStreamingFragment extends BaseFragment {

    private FragmentPushStreamingBinding binding;
    private PushStreamingViewModel viewModel;
    private SelectFileAdapter adapter;

    private final ExecutorService service = Executors.newSingleThreadExecutor();

    /**
     * 当前是否为摄像头推流模式（与文件模式互斥）
     */
    private boolean isCameraMode = false;
    /**
     * 摄像头预览/分析的执行线程
     */
    private ExecutorService cameraExecutor;
    /**
     * CameraX Provider
     */
    private ProcessCameraProvider cameraProvider;
    /**
     * 当前使用的摄像头：前置/后置
     */
    private int lensFacing = CameraSelector.LENS_FACING_BACK;
    /**
     * 是否正在回滚来源 Tab 的选中状态（避免选择回调递归）
     */
    private boolean isUpdatingSourceTab = false;
    /**
     * 分析用例是否已绑定：只在推流期间绑定，空闲预览时不做逐帧转换，降低耗电
     */
    private boolean isAnalysisBound = false;
    /**
     * 是否已打印本次分析用例的实际出图尺寸（每次重新绑定分析用例时重置）
     * <p>
     * CameraX 未必支持 targetResolution，实际尺寸可能被换成同比例的其它档位，
     * 帧率异常时先看这条日志确认喂给编码器的画面到底多大。
     * </p>
     */
    private volatile boolean isAnalysisSizeLogged = false;
    /**
     * 设备是否支持 H264：摄像头实时链路只有 H264 编码器，不支持时不允许进入摄像头模式
     */
    private boolean isH264Supported = true;

    private final ActivityResultLauncher<Intent> albumLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (null == result || result.getResultCode() != Activity.RESULT_OK) {
                    JL_Log.d(tag, "albumLauncher", "User cancels adding video operation.");
                    return;
                }
                Intent data = result.getData();
                final Uri uri = null == data ? null : data.getData();
                if (null == uri) {
                    showTips(getString(R.string.invalid_video));
                    return;
                }
                String fileName = FileUtil.getFileNameByUri(requireContext(), uri);
                JL_Log.d(tag, "albumLauncher", "Selected video file: " + fileName);
                if (null == fileName || (!fileName.toLowerCase().endsWith(".mp4")
                        && !fileName.toLowerCase().endsWith(".avi"))) {
                    showTips(getString(R.string.invalid_video));
                    return;
                }
                asyncRun(() -> {
                    String outputFilePath = AppUtil.createFilePath(requireActivity(), WatchTestConstant.DIR_STREAMING, WatchTestConstant.DIR_VIDEO)
                            + File.separator + fileName;
                    boolean isSuccess = FileUtil.copyFile(requireActivity(), uri, outputFilePath);
                    requireActivity().runOnUiThread(() -> {
                        if (!isSuccess) {
                            showTips(getString(R.string.tips_add_video_failed));
                            return;
                        }
                        loadVideos();
                    });
                });
            });

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {
        binding = FragmentPushStreamingBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        viewModel = new ViewModelProvider(this).get(PushStreamingViewModel.class);
        initUI();
        addObserver();
    }

    @Override
    public void onDestroy() {
        updateKeepScreenOn(false);
        stopCameraPreview();
        if (null != viewModel) {
            viewModel.releaseCameraStreaming();
        }
        super.onDestroy();
        service.shutdown();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        PushStreamingFragmentPermissionsDispatcher.onRequestPermissionsResult(this, requestCode, grantResults);
    }

    @NeedsPermission(Manifest.permission.READ_EXTERNAL_STORAGE)
    public void requestReadStoragePermissionGrant() {
        dismissPermissionTipsDialog();
        openFileChooser();
    }

    @OnShowRationale(Manifest.permission.READ_EXTERNAL_STORAGE)
    public void onReadStoragePermissionShowRationale(PermissionRequest request) {
        if (null != request) {
            request.proceed();
        }
    }

    @OnPermissionDenied(Manifest.permission.READ_EXTERNAL_STORAGE)
    public void onReadStoragePermissionDenied() {
        dismissPermissionTipsDialog();
        showTips(getString(R.string.user_denies_permissions, getString(R.string.permission_storage)));
    }

    @NeedsPermission(Manifest.permission.CAMERA)
    public void requestCameraPermissionGrant() {
        dismissPermissionTipsDialog();
        startCameraPreview();
    }

    @OnShowRationale(Manifest.permission.CAMERA)
    public void onCameraPermissionShowRationale(PermissionRequest request) {
        if (null != request) {
            request.proceed();
        }
    }

    @OnPermissionDenied(Manifest.permission.CAMERA)
    public void onCameraPermissionDenied() {
        dismissPermissionTipsDialog();
        showTips(getString(R.string.camera_permission_tips));
        revertToFileSource();
    }


    protected void asyncRun(Runnable runnable) {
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

        binding.viewTopBar.tvTitle.setText(getString(R.string.push_streaming));
        binding.viewTopBar.tvLeft.setOnClickListener(v -> tryToExit());

        binding.btnAddFile.setOnClickListener(v -> tryToAddVideo());
        binding.btnTransfer.setOnClickListener(v -> {
            if (viewModel.isTransferring()) {
                viewModel.stopPushStreaming();
                return;
            }
            tryToPushStreaming();
        });

        adapter = new SelectFileAdapter();
        adapter.setOnItemClickListener((baseAdapter, view, position) -> {
            File item = adapter.getItem(position);
            if (null == item || adapter.isSelected(item)) return;
            adapter.updateSelectedItem(item);
        });
        adapter.setOnItemLongClickListener((baseAdapter, view, position) -> {
            File item = adapter.getItem(position);
            if (null == item || adapter.isSelected(item)) return true;
            showDeleteFileTipsDialog(item);
            return true;
        });
        binding.rvFile.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.rvFile.setAdapter(adapter);
        View emptyView = LayoutInflater.from(requireContext()).inflate(R.layout.view_video_empty, binding.rvFile, false);
        adapter.setEmptyView(emptyView);
        initKeyboardHandling();
        initSourceSelector();
    }

    /**
     * 适配质量输入框的键盘交互
     * <p>
     * 1. 输入框原来只有一行文字的高度且没有背景，点击区域很小，补背景/内边距后再叠加
     *    「点击标题也获取焦点」，避免点不中输入框、键盘弹不出来；
     * 2. targetSdk 35 起系统强制 edge-to-edge，{@code adjustResize}/{@code adjustPan} 不再生效，
     *    键盘会直接盖住底部参数区，这里按 IME insets 给根布局让出底部高度。
     * </p>
     */
    private void initKeyboardHandling() {
        binding.tvQuality.setOnClickListener(v -> {
            binding.etQuality.requestFocus();
            InputMethodManager imm = (InputMethodManager) requireContext().getSystemService(Context.INPUT_METHOD_SERVICE);
            if (null != imm) {
                imm.showSoftInput(binding.etQuality, InputMethodManager.SHOW_IMPLICIT);
            }
        });
        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, windowInsets) -> {
            Insets systemBars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
            int bottom = systemBars.bottom;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                // Android 15+ 窗口不会被键盘顶起，需要自己让出 IME 高度
                bottom = Math.max(bottom, windowInsets.getInsets(WindowInsetsCompat.Type.ime()).bottom);
            }
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, bottom);
            return WindowInsetsCompat.CONSUMED;
        });
    }

    /**
     * 初始化「文件 / 摄像头」来源选择
     */
    private void initSourceSelector() {
        binding.tabSource.addTab(binding.tabSource.newTab().setText(R.string.source_file));
        binding.tabSource.addTab(binding.tabSource.newTab().setText(R.string.source_camera));
        binding.tabSource.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override
            public void onTabSelected(TabLayout.Tab tab) {
                setStreamSource(tab.getPosition() == 1);
            }

            @Override
            public void onTabUnselected(TabLayout.Tab tab) {

            }

            @Override
            public void onTabReselected(TabLayout.Tab tab) {

            }
        });
        binding.btnSwitchCamera.setOnClickListener(v -> switchCamera());
        updateSwitchCameraText();
    }

    /**
     * 切换推流来源
     * <p>
     * 文件与摄像头互斥：摄像头模式下隐藏文件列表和文件转码参数，显示预览；
     * 推流过程中不允许切换，避免传输链路与编码源不一致。
     * </p>
     */
    private void setStreamSource(boolean isCamera) {
        if (!isFragmentValid() || isUpdatingSourceTab) return;
        // 已经是目标模式就不用再处理：回调可能异步到达，重复进来会被误判成一次新的切换
        if (isCameraMode == isCamera) return;
        if (viewModel.isTransferring()) {
            showTips(getString(R.string.tips_stop_before_switch_source));
            isUpdatingSourceTab = true;
            TabLayout.Tab tab = binding.tabSource.getTabAt(isCameraMode ? 1 : 0);
            if (null != tab) {
                tab.select();
            }
            isUpdatingSourceTab = false;
            return;
        }
        if (isCamera && !isH264Supported) {
            // 摄像头实时链路只有 H264，设备不支持时退回文件模式
            showTips(getString(R.string.tips_camera_require_h264));
            isUpdatingSourceTab = true;
            TabLayout.Tab tab = binding.tabSource.getTabAt(0);
            if (null != tab) {
                tab.select();
            }
            isUpdatingSourceTab = false;
            return;
        }
        isCameraMode = isCamera;
        applySourceVisibility(isCamera);
        // 切换来源时一定不在推流中（上面已拦截），质量输入框恢复可编辑
        updateTransferParamEditable(false);
        if (isCamera) {
            startCameraPreview();
        } else {
            stopCameraPreview();
        }
    }

    /**
     * 应用来源模式的控件可见性
     */
    private void applySourceVisibility(boolean isCamera) {
        // 用 INVISIBLE 而不是 GONE：TabLayout 的右边界约束依赖这个按钮的位置，GONE 会让 Tab 宽度跳变
        binding.btnAddFile.setVisibility(isCamera ? View.INVISIBLE : View.VISIBLE);
        binding.rvFile.setVisibility(isCamera ? View.GONE : View.VISIBLE);
        binding.flCamera.setVisibility(isCamera ? View.VISIBLE : View.GONE);
        // 编码格式和显示效果两种来源都保留：摄像头链路固定 H264，把下拉框切到 H264 并锁定；
        // 显示效果（fill/center/center_crop）由 ViewModel 的缩放逻辑实现
        binding.groupCodec.setVisibility(View.VISIBLE);
        binding.groupDisplayEffect.setVisibility(View.VISIBLE);
        if (isCamera) {
            selectH264Codec();
            binding.spCodec.setEnabled(false);
            binding.spCodec.setAlpha(0.5f);
            binding.groupYuvFormat.setVisibility(View.GONE);
            // 摄像头推流走 H264 质量区间（18~35），与文件模式选 JPEG 时的文案区分开
            binding.tvQuality.setText(getString(R.string.video_quality));
            binding.etQuality.setHint(getString(R.string.hint_input_video_quality));
        } else {
            binding.spCodec.setEnabled(true);
            binding.spCodec.setAlpha(1.0f);
            String codecName = (String) binding.spCodec.getSelectedItem();
            int codec = null == codecName ? -1 : string2VideoCodec(codecName);
            binding.groupYuvFormat.setVisibility(codec == RcspConstant.VIDEO_TYPE_JPEG
                    ? View.VISIBLE : View.GONE);
        }
    }

    /**
     * 摄像头模式固定 H264：把编码格式下拉框切到 H264（若设备支持）
     */
    private void selectH264Codec() {
        if (!(binding.spCodec.getAdapter() instanceof ArrayAdapter)) return;
        ArrayAdapter<?> adapter = (ArrayAdapter<?>) binding.spCodec.getAdapter();
        String h264 = videoCodecToString(RcspConstant.VIDEO_TYPE_H264);
        for (int i = 0; i < adapter.getCount(); i++) {
            if (h264.equals(String.valueOf(adapter.getItem(i)))) {
                if (binding.spCodec.getSelectedItemPosition() != i) {
                    binding.spCodec.setSelection(i);
                }
                return;
            }
        }
    }

    /**
     * 根据设备上报的编码能力控制摄像头入口
     * <p>
     * 摄像头实时链路只有 H264MediaCodecEncoder。设备不支持 H264 时无法推流，
     * 直接禁用 Tab 并提示，避免用户走到「开始传输」才失败。
     * </p>
     */
    private void updateCameraSourceAvailability(LocalDeviceInfo localDeviceInfo) {
        LocalDeviceInfo.VideoConfiguration videoCfg = null == localDeviceInfo ? null : localDeviceInfo.getVideoCfg();
        boolean supportH264 = false;
        if (null != videoCfg && null != videoCfg.getCodecs()) {
            for (int codec : videoCfg.getCodecs()) {
                if (codec == RcspConstant.VIDEO_TYPE_H264) {
                    supportH264 = true;
                    break;
                }
            }
        }
        isH264Supported = supportH264;
        TabLayout.Tab cameraTab = binding.tabSource.getTabAt(1);
        if (null != cameraTab) {
            cameraTab.view.setEnabled(supportH264);
            cameraTab.view.setAlpha(supportH264 ? 1.0f : 0.5f);
        }
        JL_Log.i(tag, "updateCameraSourceAvailability", "support H264 : " + supportH264);
    }

    /**
     * 相机权限被拒后回退到文件模式
     */
    private void revertToFileSource() {
        if (!isFragmentValid()) return;
        isCameraMode = false;
        isUpdatingSourceTab = true;
        TabLayout.Tab tab = binding.tabSource.getTabAt(0);
        if (null != tab) {
            tab.select();
        }
        isUpdatingSourceTab = false;
        applySourceVisibility(false);
    }

    /**
     * 启动摄像头预览（没有权限时先申请）
     */
    private void startCameraPreview() {
        if (!isFragmentValid() || null != cameraProvider) return;
        if (!PermissionUtils.hasSelfPermissions(requireContext(), Manifest.permission.CAMERA)) {
            PushStreamingFragmentPermissionsDispatcher.requestCameraPermissionGrantWithPermissionCheck(this);
            return;
        }
        if (null == cameraExecutor || cameraExecutor.isShutdown()) {
            cameraExecutor = Executors.newSingleThreadExecutor();
        }
        ListenableFuture<ProcessCameraProvider> future = ProcessCameraProvider.getInstance(requireContext());
        future.addListener(() -> {
            if (!isFragmentValid()) {
                stopCameraPreview();
                return;
            }
            try {
                cameraProvider = future.get();
                // 进入摄像头模式先只开预览，节省空闲耗电；点开始推流后再绑定分析用例
                bindCameraUseCases(false);
            } catch (Exception e) {
                JL_Log.e(tag, "startCameraPreview", "get camera provider failed. " + e);
                showTips(RcspUtil.formatString("%s %s", getString(R.string.open_camera_failed), e.getMessage()));
            }
        }, ContextCompat.getMainExecutor(requireContext()));
    }

    /**
     * 绑定预览与图像分析用例
     * <p>
     * 只有推流期间才绑定 {@link ImageAnalysis}：空闲预览时摄像头仍在出图，若同时跑分析/转换
     * 会白白增加 CPU 与耗电。停止推流后重新只绑预览。
     * </p>
     *
     * @param enableAnalysis true 表示同时绑定图像分析
     */
    private void bindCameraUseCases(boolean enableAnalysis) {
        if (null == cameraProvider || !isFragmentValid()) return;
        if (null == cameraExecutor || cameraExecutor.isShutdown()) {
            cameraExecutor = Executors.newSingleThreadExecutor();
        }
        try {
            Preview preview = new Preview.Builder().build();
            preview.setSurfaceProvider(binding.previewCamera.getSurfaceProvider());
            cameraProvider.unbindAll();
            if (enableAnalysis) {
                // 分析分辨率直接对齐编码尺寸（设备 videoCfg，常见 360x360）：
                // 此前固定 640x480，每帧要多做一次大图拷贝再居中裁剪+缩放，单帧仅格式转换就占到 60ms 量级，
                // 把 15 fps 的推流压到 8 fps 左右。用户没再传尺寸时用 ViewModel 的默认值兜底。
                ImageAnalysis analysis = new ImageAnalysis.Builder()
                        // 只保留最新一帧：编码速度跟不上时丢弃旧帧，避免内存和延迟堆积
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
                        .setTargetResolution(viewModel.getCameraTargetSize())
                        .build();
                analysis.setAnalyzer(cameraExecutor, this::analyzeCameraImage);
                isAnalysisSizeLogged = false;
                CameraSelector selector = new CameraSelector.Builder().requireLensFacing(lensFacing).build();
                cameraProvider.bindToLifecycle(getViewLifecycleOwner(), selector, preview, analysis);
            } else {
                CameraSelector selector = new CameraSelector.Builder().requireLensFacing(lensFacing).build();
                cameraProvider.bindToLifecycle(getViewLifecycleOwner(), selector, preview);
            }
            isAnalysisBound = enableAnalysis;
            JL_Log.i(tag, "bindCameraUseCases", "bind camera success. lensFacing : " + lensFacing
                    + ", analysis : " + enableAnalysis);
        } catch (Exception e) {
            JL_Log.e(tag, "bindCameraUseCases", "bind camera failed. " + e);
            showTips(RcspUtil.formatString("%s %s", getString(R.string.open_camera_failed), e.getMessage()));
        }
    }

    /**
     * 切换前置/后置摄像头
     */
    private void switchCamera() {
        lensFacing = lensFacing == CameraSelector.LENS_FACING_BACK
                ? CameraSelector.LENS_FACING_FRONT : CameraSelector.LENS_FACING_BACK;
        updateSwitchCameraText();
        if (null != cameraProvider) {
            // 保持当前分析用例状态：推流中切摄像头也要继续出帧
            bindCameraUseCases(isAnalysisBound);
        } else if (isCameraMode) {
            startCameraPreview();
        }
    }

    private void updateSwitchCameraText() {
        binding.btnSwitchCamera.setText(lensFacing == CameraSelector.LENS_FACING_BACK
                ? R.string.camera_lens_back : R.string.camera_lens_front);
    }

    /**
     * CameraX 分析回调：画面交给 ViewModel 做限帧、编码和下发
     */
    private void analyzeCameraImage(ImageProxy image) {
        try {
            // 未推流时只保留预览，不做 YUV 拷贝，减少空闲 CPU/耗电
            if (!isCameraMode || !viewModel.isCameraStreaming()) return;
            if (!isAnalysisSizeLogged) {
                isAnalysisSizeLogged = true;
                JL_Log.i(tag, "analyzeCameraImage", "analysis size : " + image.getWidth() + "x" + image.getHeight()
                        + ", rotation : " + image.getImageInfo().getRotationDegrees()
                        + ", target : " + viewModel.getCameraTargetSize());
            }
            // ViewModel 在相机线程完成 YUV 拷贝，编码线程再做旋转/裁剪/缩放，省掉 RGBA Bitmap 中转
            viewModel.pushCameraFrame(image, image.getImageInfo().getRotationDegrees(),
                    lensFacing == CameraSelector.LENS_FACING_FRONT, image.getImageInfo().getTimestamp());
        } catch (Exception e) {
            JL_Log.e(tag, "analyzeCameraImage", "convert camera frame failed. " + e);
        } finally {
            image.close();
        }
    }

    /**
     * 停止摄像头预览并释放分析线程
     */
    private void stopCameraPreview() {
        if (null != cameraProvider) {
            cameraProvider.unbindAll();
            cameraProvider = null;
        }
        if (null != cameraExecutor) {
            cameraExecutor.shutdown();
            cameraExecutor = null;
        }
    }

    private void addObserver() {
        viewModel.mConnectionDataMLD.observe(getViewLifecycleOwner(), connection -> {
            if (connection.getStatus() != StateCode.CONNECTION_OK) {
                finish();
            }
        });
        viewModel.getOpResultMLD().observe(getViewLifecycleOwner(), opResult -> {
            if (null == opResult) return;
            if (!opResult.isSuccess()) {
                showTips(RcspUtil.formatString("%s\n%s : %s, %s : %s",
                        getString(R.string.op_failed, getString(R.string.op_streaming_ctrl)),
                        getString(R.string.error_code), StreamingCtrlViewModel.printStreamingOp(opResult.getCode()),
                        getString(R.string.desc), opResult.getMessage()));
                if (!PushStreamingViewModel.IS_TEST_LOCAL_VIDEO_CONVERT &&
                        opResult.getOp() == StreamingCtrlViewModel.OP_READ_PERIPHERAL_INFO) {
                    finish(300, null);
                }
            }
        });
        viewModel.getInitMLD().observe(getViewLifecycleOwner(), init -> {
            if (!init) {
                finish(300, () -> showTips(getString(R.string.tips_unsupported_function)));
                return;
            }
            loadVideos();
            viewModel.readPeripheralInfos();
        });
        viewModel.getPeripheralInfoMLD().observe(getViewLifecycleOwner(), peripheralInfos ->
                updateTransferParamUI(viewModel.getLocalDeviceInfo()));
        viewModel.getStreamingStateMLD().observe(getViewLifecycleOwner(), stateResult -> {
            if (null == stateResult) return;
            int state = stateResult.getState();
            switch (state) {
                case StreamingCtrlViewModel.STATE_TRANSMISSION_STOP: {
                    updateKeepScreenOn(false);
                    dismissLoading();
                    updateTransferButton(true, false);
                    updateTransferParamEditable(false);
                    if (isCameraMode && isAnalysisBound) {
                        // 停止推流后只保留预览，避免摄像头画面继续逐帧转换/编码
                        bindCameraUseCases(false);
                    }
                    if (!stateResult.isSuccess()) {
                        showTipsDialog(getString(R.string.push_streaming_failed), RcspUtil.formatString("%s : %s,\n%s : %s",
                                getString(R.string.error_code), RcspUtil.formatInt(stateResult.getCode()),
                                getString(R.string.desc), stateResult.getMessage()));
                    }
                    break;
                }
                case StreamingCtrlViewModel.STATE_TRANSMISSION_START: {
                    updateKeepScreenOn(true);
                    dismissLoading();
                    updateTransferButton(true, true);
                    updateTransferParamEditable(true);
                    if (isCameraMode && !isAnalysisBound) {
                        bindCameraUseCases(true);
                    }
                    break;
                }
                case StreamingCtrlViewModel.STATE_FRAME_LOST: {
                    if (stateResult.getResult() instanceof FrameError) {
                        FrameError error = (FrameError) stateResult.getResult();
                        FrameData frameData = error.getFrameData();
                        if (null == frameData) return;
                        PeripheralInfo info = viewModel.findPeripheralInfo(frameData.getIndex());
                        if (null == info) return;
                        showTips(RcspUtil.formatString("%s\t%s: %s", getString(R.string.tips_lost_frame,
                                        PeripheralInfo.printPeripheralName(info), frameData.getSeq()),
                                getString(R.string.reason), StreamingCtrlCmd.printReason(error.getReason())));
                    }
                    break;
                }
                case StreamingCtrlViewModel.STATE_PROCESSING_VIDEO: {
                    showLoading(getString(R.string.transcoding), false);
                    updateTransferButton(false, false);
                    break;
                }
            }
        });
    }

    private void updateTransferParamUI(LocalDeviceInfo localDeviceInfo) {
        if (!isFragmentValid()) return;
        // 设备能力变化时先更新摄像头入口可用性，推流中也要同步
        updateCameraSourceAvailability(localDeviceInfo);
        // 推流期间不重建参数控件：updateCodecFormat 会把质量重置成默认值，与「参数锁定」冲突
        if (viewModel.isTransferring()) return;
        LocalDeviceInfo.VideoConfiguration videoCfg = null == localDeviceInfo ? null : localDeviceInfo.getVideoCfg();
        int[] codecs = null == videoCfg ? new int[]{RcspConstant.VIDEO_TYPE_JPEG} : videoCfg.getCodecs();
        List<String> codecList = new ArrayList<>();
        for (int codec : codecs) {
            String string = videoCodecToString(codec);
            codecList.add(string);
        }
        ArrayAdapter<String> codecAdapter = new ArrayAdapter<>(requireContext(), android.R.layout.simple_spinner_item, codecList);
        codecAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        binding.spCodec.setAdapter(codecAdapter);
        binding.spCodec.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                String item = (String) parent.getItemAtPosition(position);
                updateCodecFormat(item);
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {

            }
        });
        binding.spCodec.setSelection(0);

        List<String> displayEffectList = new ArrayList<>();
        displayEffectList.add(FFmpegUtil.EFFECT_FILL);  //填充
        displayEffectList.add(FFmpegUtil.EFFECT_CENTER); //居中
        displayEffectList.add(FFmpegUtil.EFFECT_CENTER_CROP); //居中裁剪
        ArrayAdapter<String> displayEffectAdapter = new ArrayAdapter<>(requireContext(), android.R.layout.simple_spinner_item, displayEffectList);
        displayEffectAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        binding.spDisplayEffect.setAdapter(displayEffectAdapter);
        binding.spDisplayEffect.setSelection(2); //推荐是居中裁剪效果

        List<String> yuvFormatList = new ArrayList<>();
        yuvFormatList.add(FFmpegUtil.YUV_FORMAT_J_420);
        yuvFormatList.add(FFmpegUtil.YUV_FORMAT_J_422);
        yuvFormatList.add(FFmpegUtil.YUV_FORMAT_J_444);
        ArrayAdapter<String> yuvFormatAdapter = new ArrayAdapter<>(requireContext(), android.R.layout.simple_spinner_item, yuvFormatList);
        yuvFormatAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        binding.spYuvFormat.setAdapter(yuvFormatAdapter);
        binding.spYuvFormat.setSelection(0);

        updateCodecFormat((String) binding.spCodec.getSelectedItem());
    }

    private void updateCodecFormat(String codec) {
        // 摄像头模式固定 H264：文件转码参数（编码格式/YUV/显示效果）不参与，别把界面切回去
        if (!isFragmentValid() || isCameraMode) return;
        int codecValue = string2VideoCodec(codec);
        if (codecValue == -1) return;
        binding.groupQuality.setVisibility(View.VISIBLE);
        if (codecValue == RcspConstant.VIDEO_TYPE_H264) {
            binding.groupYuvFormat.setVisibility(View.GONE);
            binding.tvQuality.setText(getString(R.string.video_quality));
            binding.etQuality.setHint(getString(R.string.hint_input_video_quality));
            binding.etQuality.setText(String.valueOf(FFmpegUtil.DEFAULT_VIDEO_QUALITY));
        } else { //JPEG
            binding.groupYuvFormat.setVisibility(View.VISIBLE);
            binding.tvQuality.setText(getString(R.string.image_quality));
            binding.etQuality.setHint(getString(R.string.hint_input_quality));
            binding.etQuality.setText(String.valueOf(FFmpegUtil.DEFAULT_IMAGER_QUALITY));
        }
    }

    private void updateTransferButton(boolean isEnabled, boolean isPushing) {
        binding.btnTransfer.setAlpha(isEnabled ? 1.0f : 0.5f);
        binding.btnTransfer.setEnabled(isEnabled);
        binding.btnTransfer.setClickable(isEnabled);
        if (!isEnabled) {
            binding.btnTransfer.setText(getString(R.string.transcoding));
            binding.btnTransfer.setBackgroundResource(R.drawable.bg_c8_blue_shape);
            return;
        }
        binding.btnTransfer.setText(getString(isPushing ? R.string.stop_transmission : R.string.start_transmission));
        binding.btnTransfer.setBackgroundResource(isPushing ? R.drawable.bg_btn_c8_red_gray_selector : R.drawable.bg_btn_c8_blue_gray_selector);
    }

    /**
     * 推流期间锁定转码参数
     * <p>
     * 码率、编码格式、显示效果、YUV 在转码/编码启动时就确定了，推流中修改不会生效，
     * 反而会让人误以为参数已经变化。文件推流与摄像头推流统一锁定。
     * </p>
     *
     * @param isStreaming 是否正在推流（含转码阶段）
     */
    private void updateTransferParamEditable(boolean isStreaming) {
        boolean enabled = !isStreaming;
        binding.etQuality.setEnabled(enabled);
        binding.etQuality.setAlpha(enabled ? 1.0f : 0.5f);
        // 摄像头链路固定 H264，即使没有推流也不允许改编码格式
        boolean codecEnabled = enabled && !isCameraMode;
        binding.spCodec.setEnabled(codecEnabled);
        binding.spCodec.setAlpha(codecEnabled ? 1.0f : 0.5f);
        binding.spDisplayEffect.setEnabled(enabled);
        binding.spDisplayEffect.setAlpha(enabled ? 1.0f : 0.5f);
        binding.spYuvFormat.setEnabled(enabled);
        binding.spYuvFormat.setAlpha(enabled ? 1.0f : 0.5f);
    }

    /**
     * 推流期间保持亮屏
     * <p>
     * 窗口 flag 是传统做法；根 View 的 keepScreenOn 跟随 View 生命周期，页面销毁时自动清理。
     * 两者同时设置，避免异常路径退出后残留亮屏。
     * </p>
     */
    private void updateKeepScreenOn(boolean keepOn) {
        if (null != binding) {
            binding.getRoot().setKeepScreenOn(keepOn);
        }
        Activity activity = getActivity();
        if (null == activity) return;
        if (keepOn) {
            activity.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else {
            activity.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
    }

    private void loadVideos() {
        File[] videos = viewModel.readVideoFiles();
        adapter.setList(new ArrayList<>(Arrays.asList(videos)));
        adapter.updateSelectedItem(null);

        if (videos.length > 0) {
            adapter.updateSelectedItem(videos[0]);
        }
    }

    private void tryToExit() {
        if (viewModel.isStreamPushing()) {
            showTips(getString(R.string.tips_exit_push_streaming));
            return;
        }
        finish();
    }

    private void tryToAddVideo() {
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.S_V2
                && !PermissionUtils.hasSelfPermissions(requireContext(), Manifest.permission.READ_EXTERNAL_STORAGE)) {
            showPermissionTipsDialog(getString(R.string.read_storage_permission_tips));
            PushStreamingFragmentPermissionsDispatcher.requestReadStoragePermissionGrantWithPermissionCheck(this);
            return;
        }
        openFileChooser();
    }

    private void openFileChooser() {
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT)
                .setType("video/*")
                .addCategory(Intent.CATEGORY_OPENABLE);
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"video/mp4", "video/avi"});
        albumLauncher.launch(intent);
    }

    private void tryToPushStreaming() {
        if (isCameraMode) {
            tryToPushCameraStreaming();
            return;
        }
        File selectedVideo = adapter.getSelectedItem();
        if (null == selectedVideo) {
            showTips(getString(R.string.select_video_tips));
            return;
        }
        String codecStr = (String) binding.spCodec.getSelectedItem();
        int codec = string2VideoCodec(codecStr);
        if (codec == -1) {
            showTips(RcspUtil.formatString("%s : %s", getString(R.string.tips_unsupported_codec), codecStr));
            return;
        }
        boolean isH264Format = codec == RcspConstant.VIDEO_TYPE_H264;
        String displayEffect = (String) binding.spDisplayEffect.getSelectedItem();
        String yuvFormat = (String) binding.spYuvFormat.getSelectedItem();
        String qualityValue = binding.etQuality.getText().toString();
        if (displayEffect.isEmpty()) {
            showTips(getString(R.string.tips_display_effect_empty));
            return;
        }
        if (codec == RcspConstant.VIDEO_TYPE_JPEG && yuvFormat.isEmpty()) {
            showTips(getString(R.string.tips_yuv_format_empty));
            return;
        }
        if (qualityValue.isEmpty()) {
            showTips(getString(isH264Format ? R.string.hint_input_video_quality : R.string.hint_input_quality));
            return;
        }
        try {
            int quality = Integer.parseInt(qualityValue);
            // ⚠️ H264 与 JPEG 的取值范围不同：H264 是 18~35，JPEG 是 1~31。
            // 之前两个判断是并列的，导致 H264 输入 32~35 会被第二条 [1, 31] 误拦。
            if (isH264Format) {
                if (quality < 18 || quality > 35) {
                    showTips(getString(R.string.hint_input_video_quality));
                    return;
                }
            } else if (quality < 1 || quality > 31) {
                showTips(getString(R.string.hint_input_quality));
                return;
            }
            // 转码一旦开始，参数就固定了，先锁住输入，失败/停止时由状态回调解锁
            updateTransferParamEditable(true);
            viewModel.startPushStreaming(selectedVideo, codec, displayEffect, yuvFormat, quality);
        } catch (Exception ignore) {
            showTips(RcspUtil.formatString("%s %s", getString(R.string.input_value_err),
                    isH264Format ? "[18, 35]" : "[1, 31]"));
        }
    }

    /**
     * 摄像头模式下的推流校验与启动
     */
    private void tryToPushCameraStreaming() {
        if (!isH264Supported) {
            showTips(getString(R.string.tips_camera_require_h264));
            return;
        }
        if (!PermissionUtils.hasSelfPermissions(requireContext(), Manifest.permission.CAMERA)) {
            showPermissionTipsDialog(getString(R.string.camera_permission_tips));
            PushStreamingFragmentPermissionsDispatcher.requestCameraPermissionGrantWithPermissionCheck(this);
            return;
        }
        String qualityValue = binding.etQuality.getText().toString();
        if (qualityValue.isEmpty()) {
            showTips(getString(R.string.hint_input_video_quality));
            return;
        }
        String displayEffect = (String) binding.spDisplayEffect.getSelectedItem();
        if (null == displayEffect || displayEffect.isEmpty()) {
            showTips(getString(R.string.tips_display_effect_empty));
            return;
        }
        try {
            int quality = Integer.parseInt(qualityValue);
            if (quality < 18 || quality > 35) {
                showTips(getString(R.string.hint_input_video_quality));
                return;
            }
            // 编码器一旦启动码率就固定了，启动瞬间就锁住参数
            updateTransferParamEditable(true);
            viewModel.startCameraStreaming(quality, displayEffect);
        } catch (Exception ignore) {
            showTips(RcspUtil.formatString("%s %s", getString(R.string.input_value_err), "[18, 35]"));
        }
    }

    private void showDeleteFileTipsDialog(File file) {
        if (!isFragmentValid() || null == file) return;
        TipsDialog.Builder builder = new TipsDialog.Builder();
        builder.setCancelable(false);
        builder.title(getString(R.string.tips))
                .content(getString(R.string.tips_delete_video, file.getName()))
                .cancelBtn(getString(R.string.cancel), (dialog, view, data) -> dialog.dismiss())
                .confirmBtn(getString(R.string.sure), (dialog, view, data) -> {
                    dialog.dismiss();
                    if (FileUtil.deleteFile(file)) {
                        adapter.remove(file);
                    }
                })
                .build().show(getChildFragmentManager(), "Delete_File_Tips_Dialog");
    }
}