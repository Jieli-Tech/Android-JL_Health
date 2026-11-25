package com.jieli.healthaide.ui.base;

import android.content.DialogInterface;
import android.util.DisplayMetrics;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;

import com.jieli.component.utils.ToastUtil;
import com.jieli.healthaide.R;
import com.jieli.jl_rcsp.util.JL_Log;

/**
 * DialogFragment基类
 *
 * @author zqjasonZhong
 * @date 2019/4/20
 */
public abstract class BaseDialogFragment extends DialogFragment {
    protected static String TAG = BaseDialogFragment.class.getSimpleName();
    private boolean isShow = false;

    public boolean isShow() {
        return isShow;
    }

    @Override
    public void show(FragmentManager manager, String tag) {
//        super.show(manager, tag);
        setShow(true);
        FragmentTransaction ft = manager.beginTransaction();
        ft.add(this, tag);
        ft.commitAllowingStateLoss();
    }

    @Override
    public void onResume() {
        setShow(true);
        super.onResume();
    }

    @Override
    public void dismiss() {
        setShow(false);
        super.dismissAllowingStateLoss();
    }

    @Override
    public void onDismiss(@NonNull DialogInterface dialog) {
        setShow(false);
        super.onDismiss(dialog);
    }

    @Override
    public void onDestroyView() {
        setShow(false);
        super.onDestroyView();
    }

    public int getScreenWidth() {
        DisplayMetrics displayMetrics = getDisplayMetrics();
        return displayMetrics == null ? 0 : displayMetrics.widthPixels;
    }

    public int getScreenHeight() {
        DisplayMetrics displayMetrics = getDisplayMetrics();
        return displayMetrics == null ? 0 : displayMetrics.heightPixels;
    }

    /**
     * 对话框最大宽度(单位:像素)。
     * <p>宽屏设备(平板、折叠屏展开)上对话框会被拉伸，用此值限制上限；
     * 为 0 表示不限制。</p>
     *
     * @return 最大宽度(像素)
     */
    protected int getDialogMaxWidth() {
        return getResources().getDimensionPixelSize(R.dimen.dialog_max_width);
    }

    /**
     * 把已算好的对话框宽度限制在最大宽度以内。
     *
     * @param width 期望宽度(像素)
     * @return 限制后的宽度(像素)
     */
    protected int clampDialogWidth(int width) {
        int maxWidth = getDialogMaxWidth();
        return maxWidth > 0 ? Math.min(width, maxWidth) : width;
    }

    /**
     * 按屏宽比例计算对话框宽度，并在宽屏设备上限制最大值，避免对话框被拉伸。
     *
     * @param rate 屏宽比例，通常为 0.0~1.0
     * @return 对话框宽度(像素)
     */
    protected int getDialogWidth(float rate) {
        int screenWidth = getScreenWidth();
        if (screenWidth <= 0) return WindowManager.LayoutParams.WRAP_CONTENT;
        return clampDialogWidth(Math.round(rate * screenWidth));
    }

    private DisplayMetrics getDisplayMetrics() {
        if (getContext() == null) return null;
        if (getContext().getResources() == null) return null;
        return getContext().getResources().getDisplayMetrics();
    }

    private void setShow(boolean isShow) {
        this.isShow = isShow;
    }

    protected void showTips(String content) {
        JL_Log.d(TAG, "showTips", content);
        ToastUtil.showToastLong(content);
    }

    protected void showTips(int stringRes) {
        showTips(getString(stringRes));
    }

}
