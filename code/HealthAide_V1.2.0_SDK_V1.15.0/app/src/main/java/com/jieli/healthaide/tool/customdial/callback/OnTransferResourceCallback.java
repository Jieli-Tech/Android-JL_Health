package com.jieli.healthaide.tool.customdial.callback;

import com.jieli.healthaide.tool.customdial.model.CustomDialInfo;

/**
 * OnTransferResourceCallback
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/1/28
 * note: 传输资源回调
 */
public interface OnTransferResourceCallback {

    /**
     * 回调开始传输资源
     *
     * @param dialInfo CustomDialInfo 自定义资源信息
     */
    void onStart(CustomDialInfo dialInfo);

    /**
     * 回调传输资源进度
     *
     * @param progress float 进度
     */
    void onProgress(float progress);

    /**
     * 回调传输资源完成
     */
    void onFinish();

    /**
     * 回调传输资源失败
     *
     * @param code int 错误码
     * @param message String 错误信息
     */
    void onError(int code, String message);
}
