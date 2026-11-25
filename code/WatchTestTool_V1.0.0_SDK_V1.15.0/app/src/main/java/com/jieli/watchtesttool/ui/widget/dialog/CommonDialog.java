package com.jieli.watchtesttool.ui.widget.dialog;

import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;

import androidx.annotation.FloatRange;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.jieli.watchtesttool.ui.base.BaseDialogFragment;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 通用对话框
 * @since 2023/10/12
 */
public abstract class CommonDialog extends BaseDialogFragment {
    /**
     * 对话框最大宽度(dp)。
     * widthRate 是按屏幕宽度等比计算的，在平板、折叠屏、横屏等大屏设备上会随屏宽线性放大，
     * 导致对话框过宽、内容与按钮被拉散，这里统一限制一个最大宽度兜底。
     */
    private static final int MAX_WIDTH_DP = 560;

    protected final Builder mBuilder;

    public CommonDialog(Builder builder) {
        mBuilder = builder;
    }

    @Override
    public void onStart() {
        super.onStart();
        Window window = requireDialog().getWindow();
        if (null == window) return;
        final WindowManager.LayoutParams layoutParams = window.getAttributes();
        layoutParams.dimAmount = mBuilder.dimAmount;
        layoutParams.gravity = mBuilder.gravity;
        layoutParams.flags = layoutParams.flags | WindowManager.LayoutParams.FLAG_DIM_BEHIND;

        layoutParams.width = mBuilder.widthRate == 0f ? WindowManager.LayoutParams.WRAP_CONTENT :
                getDialogWidth(mBuilder.widthRate);
        layoutParams.height = mBuilder.heightRate == 0f ? WindowManager.LayoutParams.WRAP_CONTENT :
                (int) (mBuilder.heightRate * getScreenHeight());
        if (mBuilder.x != 0) layoutParams.x = mBuilder.x;
        if (mBuilder.y != 0) layoutParams.y = mBuilder.y;

        window.setAttributes(layoutParams);
        int color = mBuilder.backgroundColor == 0 ? Color.TRANSPARENT : ContextCompat.getColor(requireContext(), mBuilder.backgroundColor);
        window.setBackgroundDrawable(new ColorDrawable(color));
        final View root = window.getDecorView().getRootView();
        if (null != root) root.setBackgroundColor(color);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        requireDialog().requestWindowFeature(Window.FEATURE_NO_TITLE);
        return createView(inflater, container, savedInstanceState);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        requireDialog().setCancelable(mBuilder.cancelable);
        requireDialog().setCanceledOnTouchOutside(mBuilder.cancelable);
    }

    public Builder getBuilder() {
        return mBuilder;
    }

    public abstract View createView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState);

    /**
     * 按屏幕宽度比例计算对话框宽度，并限制不超过 {@link #MAX_WIDTH_DP}
     *
     * @param widthRate 宽度比例，取值(0.0, 1.0]
     * @return 对话框宽度(px)
     */
    private int getDialogWidth(float widthRate) {
        int width = (int) (widthRate * getScreenWidth());
        int maxWidth = dpToPx(MAX_WIDTH_DP);
        // 小屏设备保持比例计算结果，仅大屏设备收敛到最大宽度
        return maxWidth > 0 ? Math.min(width, maxWidth) : width;
    }

    private int dpToPx(int dp) {
        if (null == getContext() || null == getResources()) return 0;
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp,
                getResources().getDisplayMetrics());
    }

    public interface OnViewClick {

        void onClick(CommonDialog dialog, View view, Object data);
    }

    public static class TextStyle {
        public String text;
        public int color = 0;
        public int size = 0;
        public boolean isBold = false;
        public int gravity = Gravity.CENTER;
        public OnViewClick onClick;
        public int topDrawableRes = 0;
    }

    public static class ButtonStyle extends TextStyle {

    }

    public static abstract class Builder {
        private int gravity = Gravity.CENTER;
        @FloatRange(from = 0.0, to = 1.0)
        private float widthRate = 0.9f;
        @FloatRange(from = 0.0, to = 1.0)
        private float heightRate = 0f;
        private boolean cancelable = true;
        private int x = 0;
        private int y = 0;
        private int backgroundColor = 0;
        @FloatRange(from = 0.0, to = 1.0)
        private float dimAmount = 0.5f;


        public int getGravity() {
            return gravity;
        }

        public Builder setGravity(int gravity) {
            this.gravity = gravity;
            return this;
        }

        public float getWidthRate() {
            return widthRate;
        }

        public Builder setWidthRate(float widthRate) {
            this.widthRate = widthRate;
            return this;
        }

        public float getHeightRate() {
            return heightRate;
        }

        public Builder setHeightRate(float heightRate) {
            this.heightRate = heightRate;
            return this;
        }

        public boolean isCancelable() {
            return cancelable;
        }

        public Builder setCancelable(boolean cancelable) {
            this.cancelable = cancelable;
            return this;
        }

        public int getX() {
            return x;
        }

        public Builder setX(int x) {
            this.x = x;
            return this;
        }

        public int getY() {
            return y;
        }

        public Builder setY(int y) {
            this.y = y;
            return this;
        }

        public int getBackgroundColor() {
            return backgroundColor;
        }

        public Builder setBackgroundColor(int backgroundColor) {
            this.backgroundColor = backgroundColor;
            return this;
        }

        public float getDimAmount() {
            return dimAmount;
        }

        public Builder setDimAmount(float dimAmount) {
            this.dimAmount = dimAmount;
            return this;
        }

        public abstract CommonDialog build();
    }
}
