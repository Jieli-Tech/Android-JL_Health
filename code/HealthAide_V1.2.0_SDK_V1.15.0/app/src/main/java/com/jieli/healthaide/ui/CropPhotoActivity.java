package com.jieli.healthaide.ui;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.annotation.NonNull;

import com.jieli.component.utils.FileUtil;
import com.jieli.component.utils.ValueUtil;
import com.jieli.healthaide.R;
import com.jieli.healthaide.data.constant.Shape;
import com.jieli.healthaide.databinding.ActivityCropPhotoBinding;
import com.jieli.healthaide.ui.base.BaseActivity;
import com.jieli.healthaide.util.AppUtil;
import com.jieli.healthaide.util.HealthConstant;
import com.jieli.healthaide.util.UIHelper;
import com.jieli.healthaide.util.image.ImageCropper;
import com.jieli.healthaide.util.UriTool;
import com.jieli.jl_dialog.Jl_Dialog;
import com.jieli.jl_rcsp.util.JL_Log;
import com.yalantis.ucrop.UCrop;
import com.yalantis.ucrop.UCropFragment;
import com.yalantis.ucrop.UCropFragmentCallback;
import com.yalantis.ucrop.view.GestureCropImageView;
import com.yalantis.ucrop.view.UCropView;

import java.io.File;

/**
 * 裁剪图片界面
 */
public class CropPhotoActivity extends BaseActivity implements UCropFragmentCallback {

    /**
     * 头像裁剪
     */
    public final static int CROP_TYPE_AVATAR = 1;
    /**
     * 表盘背景裁剪
     */
    public final static int CROP_TYPE_WATCH_BG = 2;

    public final static String KEY_CROP_TYPE = "crop_type";


    public static void start(@NonNull Context context, int cropType, @NonNull Uri file,
                             @NonNull String outputPath, int width, int height,
                             @NonNull ActivityResultLauncher<Intent> launcher) {
        start(context, cropType, file, outputPath, width, height, false, 0, launcher);
    }


    public static void start(@NonNull Context context, int cropType, @NonNull Uri file,
                             @NonNull String outputPath, int width, int height, boolean isCircular, int radius,
                             @NonNull ActivityResultLauncher<Intent> launcher) {
        Intent intent = new Intent(context, CropPhotoActivity.class);
        intent.putExtra(KEY_CROP_TYPE, cropType);
        intent.putExtra(HealthConstant.KEY_RESOURCE_URI, file);
        intent.putExtra(HealthConstant.KEY_OUTPUT_PATH, outputPath);
        intent.putExtra(HealthConstant.KEY_TARGET_WIDTH, width);
        intent.putExtra(HealthConstant.KEY_TARGET_HEIGHT, height);
        intent.putExtra(HealthConstant.KEY_IS_CIRCULAR, isCircular);
        intent.putExtra(HealthConstant.KEY_RADIUS, radius);
        launcher.launch(intent);
    }

    private ActivityCropPhotoBinding binding;
    private UCropFragment mCropFragment;
    private UCropView mUCropView;
    private GestureCropImageView mGestureCropImageView;

    private int cropType;
    private boolean isCircular;
    private int radius;

    private boolean isSaveCropFile;
    private String outputPath;
    private int targetWidth;
    private int targetHeight;

    private final Handler mHandler = new Handler(Looper.getMainLooper());


    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        binding = ActivityCropPhotoBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        setWindowStatus();
        final Intent intent = getIntent();
        if (null == intent) {
            finish();
            return;
        }
        cropType = intent.getIntExtra(KEY_CROP_TYPE, 0);
        Uri photoUri = intent.getParcelableExtra(HealthConstant.KEY_RESOURCE_URI);
        outputPath = intent.getStringExtra(HealthConstant.KEY_OUTPUT_PATH);
        targetWidth = intent.getIntExtra(HealthConstant.KEY_TARGET_WIDTH, 0);
        targetHeight = intent.getIntExtra(HealthConstant.KEY_TARGET_HEIGHT, 0);
        if (cropType <= 0 || null == photoUri || null == outputPath || targetWidth <= 0 || targetHeight <= 0) {
            JL_Log.w(tag, "onCreate", "Invalid Parameter.");
            finish();
            return;
        }
        isCircular = intent.getBooleanExtra(HealthConstant.KEY_IS_CIRCULAR, false);
        radius = intent.getIntExtra(HealthConstant.KEY_RADIUS, 0);
        initUI();
        configureUCrop(cropType, photoUri, outputPath, targetWidth, targetHeight, isCircular, radius);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (!isSaveCropFile && null != outputPath) {
            FileUtil.deleteFile(new File(outputPath));
        }
    }

    @Override
    public void loadingProgress(boolean showLoader) {

    }

    @Override
    public void onCropFinish(UCropFragment.UCropResult result) {
        JL_Log.i(tag, "onCropFinish", "result : " + result.mResultCode + ", intent = " + result.mResultData);
        Throwable error = UCrop.getError(result.mResultData);
        isSaveCropFile = result.mResultCode == Activity.RESULT_OK && error == null; //是否裁剪成功
        if (error != null) {
            JL_Log.e(tag, "onCropFinish", "UCrop error = " + error.getMessage());
            Jl_Dialog tipDialog = Jl_Dialog.builder()
                    .width(0.8f)
                    .cancel(false)
                    .content(getString(R.string.fail_recognize_format))
                    .contentColor(getResources().getColor(R.color.black_242424))
                    .right(getString(R.string.sure))
                    .rightColor(getResources().getColor(R.color.blue_558CFF))
                    .rightClickListener(((view, dialogFragment) -> {
                        dialogFragment.dismiss();
                        finish();
                    }))
                    .build();
            tipDialog.show(getSupportFragmentManager(), "tips_dialog");
            return;
        }
        if (isSaveCropFile && cropType == CROP_TYPE_WATCH_BG && (isCircular || radius > 0)) { //判断是否需要二次处理图像
            Uri uri = result.mResultData == null ? null : UCrop.getOutput(result.mResultData);
            String cropFilePath = UriTool.getPath(this, uri);
            if (null != cropFilePath) {
                Shape shape = Shape.SQUARE;
                if (isCircular) {
                    shape = Shape.CIRCLE;
                } else if (radius > 0) {
                    shape = Shape.ROUNDED_RECT;
                }
                ImageCropper.cropAndSaveImage(cropFilePath, cropFilePath, targetWidth, targetHeight, shape, radius);
            }
        }
        setResult(result.mResultCode, result.mResultData);
        finish();
    }

    private void initUI() {
        binding.tvCropPhotoCancel.setOnClickListener(v -> {
            setResult(Activity.RESULT_CANCELED);
            finish();
        });
        binding.tvCropPhotoSelect.setOnClickListener(v -> {
            if (mCropFragment != null && mCropFragment.isAdded()) {
                mCropFragment.cropAndSaveImage();
            }
        });
        binding.ivCropPhotoRotate.setOnClickListener(v -> {
            if (mCropFragment != null && mCropFragment.isAdded() && mGestureCropImageView != null) {
                mGestureCropImageView.postRotate(90);
                mGestureCropImageView.setImageToWrapCropBounds();
            }
        });
    }

    private void configureUCrop(int cropType, Uri photoUri, String outputPath, int width, int height,
                                boolean isCircular, int radius) {
        JL_Log.i(tag, "configureUCrop", "cropType : " + cropType + ", photoUri : " + photoUri
                + ",\n outputPath : " + outputPath
                + ",\n width : " + width + ", height : " + height + ", isCircular = " + isCircular
                + ", radius : " + radius);
        UCrop.Options options = new UCrop.Options();
        UCrop uCrop = UCrop.of(photoUri, Uri.fromFile(new File(outputPath)));
        options.setCompressionFormat(Bitmap.CompressFormat.PNG);
        options.setCompressionQuality(100);
        //是否隐藏底部控制栏
        options.setHideBottomControls(true);
        //是否可以自由裁剪
        options.setFreeStyleCropEnabled(false);
        //是否显示指示线
        options.setShowCropGrid(false);
        //裁剪区域绘制
        options.setShowCropFrame(true);
        options.setCropFrameStrokeWidth(ValueUtil.dp2px(this, 2));
        if (cropType == CROP_TYPE_WATCH_BG) {
            options.setCircleDimmedLayer(isCircular);
            if (radius > 0) {
                int screenWidth = AppUtil.getScreenWidth(this);
                JL_Log.d(tag, "configureUCrop", "radius : " + radius + ", screenWidth : " + screenWidth + ", width : " + width);
                if (screenWidth > 0 && width > 0) {
                    radius = (int) (radius * ((float) screenWidth / width));
                } else {
                    radius = Math.max(radius, ValueUtil.dp2px(this, 16));
                }
                JL_Log.d(tag, "configureUCrop", "radius : " + radius);
                options.setCropFrameRadius(radius);
            }
            uCrop.withAspectRatio(width, height)
                    .withMaxResultSize(width, height);
        } else {
            int size = Math.min(width, height);
            options.setCircleDimmedLayer(true);
            uCrop.withAspectRatio(1.0f, 1.0f)
                    .withMaxResultSize(size, size);
        }

        //设置图像最大体积
        options.setMaxBitmapSize(300 * 1024);
        uCrop.withOptions(options);
        setupFragment(uCrop);
    }

    private void setupFragment(UCrop uCrop) {
        mCropFragment = uCrop.getFragment(uCrop.getIntent(CropPhotoActivity.this).getExtras());
        getSupportFragmentManager().beginTransaction()
                .add(R.id.fl_crop_photo_container, mCropFragment, UCropFragment.TAG)
                .commitAllowingStateLoss();

        mHandler.postDelayed(() -> {
            if (mCropFragment != null && mCropFragment.isAdded()) {
                mUCropView = mCropFragment.requireView().findViewById(com.yalantis.ucrop.R.id.ucrop);
                mGestureCropImageView = mUCropView.getCropImageView();
            }
        }, 200);

    }
}