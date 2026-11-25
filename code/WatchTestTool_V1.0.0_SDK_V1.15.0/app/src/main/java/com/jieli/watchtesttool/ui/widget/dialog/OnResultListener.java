package com.jieli.watchtesttool.ui.widget.dialog;

import androidx.fragment.app.DialogFragment;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 弹窗结果回调
 * @since 2026/10/20
 */
public interface OnResultListener<T> {

    /**
     * 结果回调
     *
     * @param dialog 当前弹窗
     * @param result 结果数据
     */
    void onResult(DialogFragment dialog, T result);
}
