package com.jieli.healthaide.ui;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.text.TextUtils;
import android.view.ViewGroup;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.ViewModelProvider;

import com.jieli.healthaide.R;
import com.jieli.healthaide.databinding.ActivityTrimVideoBinding;
import com.jieli.healthaide.tool.aiui.model.StateResult;
import com.jieli.healthaide.ui.base.BaseActivity;
import com.jieli.healthaide.ui.dialog.LoadingAnimDialog;
import com.jieli.healthaide.ui.widget.time_line.FrameThumbAdapter;
import com.jieli.healthaide.util.HealthConstant;
import com.jieli.healthaide.util.UIHelper;
import com.jieli.healthaide.util.UriTool;
import com.jieli.healthaide.util.video.model.FrameInfo;
import com.jieli.jl_dialog.Jl_Dialog;
import com.jieli.jl_rcsp.util.JL_Log;

import java.io.File;
import java.util.Locale;

/**
 * CropVideoActivity
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/2/26
 * note: 裁剪视频界面
 */
public class TrimVideoActivity extends BaseActivity {

    public static final String KEY_OUTPUT_GIF = "output_gif";

    private static final long UPDATE_INTERVAL = 300L;
    private static final int MSG_UPDATE_PROGRESS = 0x1212;

    /**
     * 保存用户已调整的裁剪区间，用于配置变更(如旋转)后恢复
     */
    private static final String KEY_STATE_START_TIME = "state_start_time";
    private static final String KEY_STATE_END_TIME = "state_end_time";

    public static String formatTime(long millisecond) {
        float seconds = millisecond / 1000f;
        int min = (int) (seconds / 60);
        int sec = (int) (seconds % 60);
        int ms = (int) (millisecond % 1000);
        return String.format(Locale.ENGLISH, "%02d:%02d.%03d", min, sec, ms);
    }

    public static void start(@NonNull Context context, @NonNull Uri file,
                             @NonNull String outputPath, boolean outputGif, int width, int height,
                             int frameRate, long duration, long startTime, long endTime, long freeSize,
                             @NonNull ActivityResultLauncher<Intent> launcher) {
        Intent intent = new Intent(context, TrimVideoActivity.class);
        intent.putExtra(HealthConstant.KEY_RESOURCE_URI, file);
        intent.putExtra(HealthConstant.KEY_OUTPUT_PATH, outputPath);
        intent.putExtra(KEY_OUTPUT_GIF, outputGif);
        intent.putExtra(HealthConstant.KEY_TARGET_WIDTH, width);
        intent.putExtra(HealthConstant.KEY_TARGET_HEIGHT, height);
        intent.putExtra(HealthConstant.KEY_FRAME_RATE, frameRate);
        intent.putExtra(HealthConstant.KEY_DURATION, duration);
        intent.putExtra(HealthConstant.KEY_START_TIME, startTime);
        intent.putExtra(HealthConstant.KEY_END_TIME, endTime);
        intent.putExtra(HealthConstant.KEY_DEVICE_FREE_SIZE, freeSize);

        launcher.launch(intent);
    }

    private ActivityTrimVideoBinding binding;
    private TrimVideoViewModel viewModel;

    private String videoPath;
    private String outputPath;

    private boolean isOutputGif;
    private int targetWidth;
    private int targetHeight;
    private int frameRate;
    private long duration;
    private long freeSize;

    private boolean isPlayMode;
    private boolean isPause;

    private long startTime;
    private long endTime;

    private LoadingAnimDialog loadingDialog;

    private final Handler uiHandler = new Handler(Looper.getMainLooper(), new Handler.Callback() {
        @Override
        public boolean handleMessage(@NonNull Message msg) {
            if (msg.what == MSG_UPDATE_PROGRESS) {
                if (isPlayMode && binding.vvVideo.isPlaying()) {
                    int currentPosition = binding.vvVideo.getCurrentPosition();
                    int duration = binding.vvVideo.getDuration();
                    if (currentPosition > 0 && duration > 0) {
                        //更新时间轴的UI
                        binding.viewTrimLine.updatePlayPosition(startTime, currentPosition);
                        if (endTime > 0 && currentPosition >= endTime) { //暂停播放
                            binding.vvVideo.stopPlayback();
                            updatePlayStateUI(false);
                            return true;
                        }
                    }
                    uiHandler.sendEmptyMessageDelayed(MSG_UPDATE_PROGRESS, UPDATE_INTERVAL);
                }
            }
            return true;
        }
    });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        binding = ActivityTrimVideoBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        setWindowStatus();
        final Intent intent = getIntent();
        if (null == intent) {
            finish();
            return;
        }
        Uri uri = intent.getParcelableExtra(HealthConstant.KEY_RESOURCE_URI);
        videoPath = UriTool.getPath(this, uri);
        outputPath = intent.getStringExtra(HealthConstant.KEY_OUTPUT_PATH);
        isOutputGif = intent.getBooleanExtra(KEY_OUTPUT_GIF, false);
        targetWidth = intent.getIntExtra(HealthConstant.KEY_TARGET_WIDTH, 0);
        targetHeight = intent.getIntExtra(HealthConstant.KEY_TARGET_HEIGHT, 0);
        frameRate = intent.getIntExtra(HealthConstant.KEY_FRAME_RATE, 0);
        duration = intent.getLongExtra(HealthConstant.KEY_DURATION, 0);
        startTime = intent.getLongExtra(HealthConstant.KEY_START_TIME, 0);
        endTime = intent.getLongExtra(HealthConstant.KEY_END_TIME, 0);
        freeSize = intent.getLongExtra(HealthConstant.KEY_DEVICE_FREE_SIZE, 0);
        //配置变更(如旋转)后恢复用户已调整的裁剪区间。
        //不恢复的话，稍后 setVideoInfo 回调里的 updateTrimBlock 会用 Intent 里的初始值把它覆盖掉
        if (null != savedInstanceState) {
            startTime = savedInstanceState.getLong(KEY_STATE_START_TIME, startTime);
            endTime = savedInstanceState.getLong(KEY_STATE_END_TIME, endTime);
        }
        if (null == videoPath || TextUtils.isEmpty(outputPath)
                || targetWidth == 0 || targetHeight == 0
                || frameRate == 0 || duration == 0) {
            exit(Activity.RESULT_FIRST_USER);
            return;
        }
        viewModel = new ViewModelProvider(this).get(TrimVideoViewModel.class);
        initUI();
        addObserver();
        viewModel.extractFrames(videoPath);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (isPlayMode && isPause && !binding.vvVideo.isPlaying()) {
            binding.vvVideo.start();
            isPause = false;
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (isPlayMode && binding.vvVideo.isPlaying()) {
            binding.vvVideo.pause();
            isPause = true;
        }
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (null != binding) {
            outState.putLong(KEY_STATE_START_TIME, binding.viewTrimLine.getStartTime());
            outState.putLong(KEY_STATE_END_TIME, binding.viewTrimLine.getEndTime());
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        dismissLoadingDialog();
        isPause = false;
        isPlayMode = false;
        binding.vvVideo.stopPlayback();
    }

    private void initUI() {
        setOnBackPressIntercept(() -> {
            exit(Activity.RESULT_CANCELED);
            return true;
        });
        initVideoView();
        binding.btnCancel.setOnClickListener(v -> exit(Activity.RESULT_CANCELED));
        binding.btnConfirm.setOnClickListener(v -> tryToTrimVideo());
        binding.btnVideoPp.setOnClickListener(v -> tryToPlayVideo());

        binding.viewTrimLine.setOnTimeRangeChangedListener((startTime, endTime) -> {
            String context = String.format("%s/%s", formatTime(startTime), formatTime(endTime));
            String cacheText = binding.tvTime.getText().toString().trim();
            if (!TextUtils.equals(cacheText, context)) {
                binding.tvTime.setText(context);
            }
            if (!isPlayMode) {
                final FrameInfo frameInfo = binding.viewTrimLine.getFrameInfoByTime(startTime);
                JL_Log.d(tag, "onTimeRangeChanged", "" + frameInfo);
                if (null == frameInfo) return;
                FrameThumbAdapter.updateThumb(this, binding.ivThumb, frameInfo);
                runOnUiThread(() -> {
                    int ivHeight = binding.ivThumb.getMeasuredHeight();
                    if (ivHeight == 0) return;
                    Bitmap bitmap = frameInfo.getBitmap();
                    if (null == bitmap) {
                        bitmap = BitmapFactory.decodeFile(frameInfo.getFilePath());
                    }
                    if (null == bitmap) return;
                    int videoWidth = bitmap.getWidth();
                    int videoHeight = bitmap.getHeight();
                    float videoRatio = (float) videoWidth / videoHeight;
                    int lpWidth = (int) (ivHeight * videoRatio);
                    ViewGroup.LayoutParams lp = binding.flContainer.getLayoutParams();
                    lp.width = lpWidth;
                    lp.height = ivHeight;
                    binding.flContainer.setLayoutParams(lp);
                });
            }
        });
        binding.viewTrimLine.setMaxDuration(duration);
        updatePlayStateUI(isPlayMode);
    }

    private void addObserver() {
        viewModel.mConnectionDataMLD.observe(this, deviceConnection -> {
            if (!deviceConnection.isConnected()) {
                exit(Activity.RESULT_CANCELED);
            }
        });
        viewModel.getReadFramesMLD().observe(this, stateResult -> {
            if (stateResult.getState() == StateResult.STATE_START) {
                showLoadingDialog();
                return;
            }
            if (stateResult.getState() == StateResult.STATE_IDLE) {
                dismissLoadingDialog();
                if (!stateResult.isSuccess()) {
                    showTips(getString(R.string.tips_read_video_info_err) + " " + stateResult.getMessage());
                    exit(Activity.RESULT_CANCELED);
                    return;
                }
                binding.viewTrimLine.setVideoInfo(stateResult.getResult());
                if (startTime >= 0 && endTime > 0) {
                    binding.viewTrimLine.updateTrimBlock(startTime, endTime);
                }
            }
        });
        viewModel.getTrimVideoMLD().observe(this, stateResult -> {
            if (stateResult.getState() == StateResult.STATE_START) {
                showLoadingDialog();
                return;
            }
            if (stateResult.getState() == StateResult.STATE_IDLE) {
                dismissLoadingDialog();
                if (!stateResult.isSuccess()) {
                    showTips(getString(R.string.tips_trim_video_err) + " " + stateResult.getMessage());
                    return;
                }
                String videoPath = stateResult.getResult();
                File video = new File(videoPath);
                long videoSize = video.length();
                if (freeSize > 0 && videoSize > freeSize) {
                    showTipsDialog();
                    return;
                }
                JL_Log.d(tag, "TrimVideoMLD", getString(R.string.tips_trim_video_success) + ", \nvideoPath : " + videoPath);
                getIntent().putExtra(HealthConstant.KEY_OUTPUT_PATH, videoPath);
                exit(Activity.RESULT_OK);
            }
        });
    }

    private void initVideoView() {
        binding.vvVideo.setOnPreparedListener(mp -> {
            if (startTime > 0) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    mp.seekTo(startTime, MediaPlayer.SEEK_CLOSEST);
                } else {
                    mp.seekTo((int) startTime);
                }
            }
            mp.start();
            uiHandler.removeMessages(MSG_UPDATE_PROGRESS);
            uiHandler.sendEmptyMessage(MSG_UPDATE_PROGRESS);
        });
        binding.vvVideo.setOnCompletionListener(mp -> {
            updatePlayStateUI(false);
        });
        binding.vvVideo.setOnErrorListener((mp, what, extra) -> {
            showTips(getString(R.string.tips_play_video_err));
            updatePlayStateUI(false);
            exit(Activity.RESULT_CANCELED);
            return true;
        });
    }

    private void updatePlayStateUI(boolean isPlayMode) {
        this.isPlayMode = isPlayMode;
        binding.viewTrimLine.setPlayMode(isPlayMode);
        if (isPlayMode) {
            UIHelper.gone(binding.ivThumb);
            UIHelper.show(binding.vvVideo);
            binding.btnVideoPp.setImageResource(R.drawable.ic_pause_white);
        } else {
            uiHandler.removeMessages(MSG_UPDATE_PROGRESS);
            UIHelper.show(binding.ivThumb);
            UIHelper.gone(binding.vvVideo);
            binding.btnVideoPp.setImageResource(R.drawable.ic_play_white);
        }
    }

    private void exit(int result) {
        setResult(result, getIntent());
        finish();
    }

    private void tryToTrimVideo() {
        long startTime = binding.viewTrimLine.getStartTime();
        long endTime = binding.viewTrimLine.getEndTime();
        long videoDuration = endTime - startTime;
        if (videoDuration <= 0) {
            showTips(getString(R.string.tips_video_duration_err));
            return;
        }
        getIntent().putExtra(HealthConstant.KEY_START_TIME, startTime);
        getIntent().putExtra(HealthConstant.KEY_END_TIME, endTime);
        getIntent().putExtra(HealthConstant.KEY_DURATION, videoDuration);
        viewModel.trimVideo(videoPath, outputPath, isOutputGif, targetWidth, targetHeight,
                startTime / 1000f, endTime / 1000f, frameRate);
    }

    private void tryToPlayVideo() {
        if (binding.vvVideo.isPlaying()) { //先停止播放
            binding.vvVideo.stopPlayback();
        }
        if (isPlayMode) { //如果处于播放模式
            updatePlayStateUI(false);
            return;
        }
        startTime = binding.viewTrimLine.getStartTime();
        endTime = binding.viewTrimLine.getEndTime();
        binding.vvVideo.setVideoPath(videoPath);
        binding.vvVideo.start();
        updatePlayStateUI(true);
    }

    private void showTipsDialog() {
        if (isDestroyed() || isFinishing()) return;
        Jl_Dialog.builder()
                .title(getString(R.string.tips))
                .content(getString(R.string.tips_video_too_big))
                .left(getString(R.string.sure))
                .leftColor(ContextCompat.getColor(this, R.color.blue_558CFF))
                .leftClickListener((view, dialogFragment) -> dialogFragment.dismiss())
                .cancel(false)
                .build().show(getSupportFragmentManager(), "Tips_Dialog");
    }

    private void showLoadingDialog() {
        if (isFinishing() || isDestroyed()) return;
        if (null == loadingDialog) {
            loadingDialog = new LoadingAnimDialog.Builder()
                    .build();
        }
        if (!loadingDialog.isShow()) {
            loadingDialog.show(getSupportFragmentManager(), LoadingAnimDialog.class.getSimpleName());
        }
    }

    private void dismissLoadingDialog() {
        if (isFinishing() || isDestroyed()) return;
        if (null != loadingDialog) {
            if (loadingDialog.isShow()) {
                loadingDialog.dismiss();
            }
            loadingDialog = null;
        }
    }
}