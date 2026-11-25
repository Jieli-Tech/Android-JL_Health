package com.jieli.healthaide.ui.dialog;

import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.fragment.app.FragmentManager;

import com.jieli.healthaide.R;
import com.jieli.healthaide.databinding.DialogPermissionBinding;
import com.jieli.jl_rcsp.util.JL_Log;

/**
 * RequireBluetoothDialog
 *
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 提示用户打开蓝牙弹窗
 * @since 2026/9/23
 * <p>
 * Android 13(API 33) 起，targetSdk >= 33 的应用调用 BluetoothAdapter#enable() 恒返回 false（空操作），
 * 无法再由 App 直接开启蓝牙，因此这里只做提示，用户确认后关闭弹窗并跳转系统蓝牙设置页手动打开。
 */
public class RequireBluetoothDialog extends CommonDialog {

    private static final String TAG = RequireBluetoothDialog.class.getSimpleName();

    private DialogPermissionBinding mBinding;

    private RequireBluetoothDialog(@NonNull Builder builder) {
        super(builder);
    }

    @Override
    public View createView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        mBinding = DialogPermissionBinding.inflate(inflater, container, false);
        return mBinding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        initUI();
    }

    private void initUI() {
        if (!(mBuilder instanceof Builder)) return;
        final Builder builder = (Builder) mBuilder;
        mBinding.tvDialogPermissionTitle.setText(R.string.open_bluetooth);
        mBinding.tvDialogPermissionContent.setText(getString(R.string.open_bluetooth_tip,
                getString(builder.getFeatureRes())));
        mBinding.btnChoseNoRequire.setText(R.string.cancel);
        mBinding.btnChoseRequire.setText(R.string.allow);
        mBinding.btnChoseNoRequire.setOnClickListener(v -> {
            final OnResultListener listener = builder.getOnResultListener();
            if (null != listener) {
                listener.onResult(false);
            }
            dismiss();
        });
        mBinding.btnChoseRequire.setOnClickListener(v -> {
            final OnResultListener listener = builder.getOnResultListener();
            if (null != listener) {
                listener.onResult(true);
            }
            dismiss();
            startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
        });
    }

    /**
     * 显示弹窗。同一个 FragmentManager 中已经弹出时不再重复弹出
     *
     * @param manager FragmentManager
     * @param tag     String 标记
     */
    @Override
    public void show(@NonNull FragmentManager manager, @Nullable String tag) {
        final String realTag = TextUtils.isEmpty(tag) ? getClass().getCanonicalName() : tag;
        if (null != manager.findFragmentByTag(realTag)) { //已经弹出，避免重复
            JL_Log.d(TAG, "show", "The dialog is already showing. " + realTag);
            return;
        }
        super.show(manager, realTag);
    }

    /**
     * 从系统蓝牙设置返回的结果回调
     */
    public interface OnResultListener {

        /**
         * 回调操作结果
         *
         * @param isAllow boolean 是否允许打开蓝牙
         */
        void onResult(boolean isAllow);
    }

    public static class Builder extends CommonDialog.Builder {

        private final int featureRes;
        private OnResultListener onResultListener;

        public Builder(@StringRes int featureRes) {
            this.featureRes = featureRes;
            setGravity(Gravity.CENTER);
        }

        public int getFeatureRes() {
            return featureRes;
        }

        public Builder setOnResultListener(OnResultListener listener) {
            this.onResultListener = listener;
            return this;
        }

        public OnResultListener getOnResultListener() {
            return onResultListener;
        }

        @Override
        public RequireBluetoothDialog build() {
            return new RequireBluetoothDialog(this);
        }
    }
}
