package com.jieli.healthaide.util;

import android.content.Context;
import android.text.TextUtils;

import com.jieli.component.utils.ToastUtil;
import com.jieli.healthaide.HealthApplication;
import com.jieli.healthaide.R;
import com.jieli.jl_health_http.util.NetworkUtil;

import java.io.IOException;

/**
 * @author : chensenhua
 * @e-mail : chensenhua@zh-jieli.com
 * @date : 2021/11/23
 * @desc : 服务器访问错误提示工具
 */
public class HttpErrorUtil {

    /**
     * 根据HTTP状态码获取错误提示
     *
     * @param code int HTTP状态码
     * @return String 提示语
     */
    public static String getHttpErrorTips(int code) {
        switch (code) {
            case 400:
                return getString(R.string.http_tip_400);
            case 401:
                return getString(R.string.http_tip_401);
            case 403:
                return getString(R.string.http_tip_403);
            case 404:
                return getString(R.string.http_tip_404);
            case 405:
                return getString(R.string.http_tip_405);
            case 408:
            case 502:
            case 504:
                // 超时或网关异常，按当前网络状态提示
                return getNetworkErrorTips();
            case 500:
                return getString(R.string.http_tip_500);
            default:
                return getUnknownErrorTips();
        }
    }

    /**
     * 获取网络异常提示
     * <p>无网络时提示检查网络环境，有网络但请求失败（弱网）时提示稍后再试</p>
     *
     * @return String 提示语
     */
    public static String getNetworkErrorTips() {
        return getString(NetworkUtil.checkNetWorkConnected()
                ? R.string.http_tip_bad_network : R.string.http_tip_no_network);
    }

    /**
     * 获取请求异常提示
     * <p>仅IO异常视为网络问题，避免把JSON解析等内部异常暴露给用户</p>
     *
     * @param t Throwable 异常
     * @return String 提示语
     */
    public static String getRequestErrorTips(Throwable t) {
        if (t instanceof IOException) {
            return getNetworkErrorTips();
        }
        return getUnknownErrorTips();
    }

    /**
     * 获取异常提示
     * <p>旧式回调会把服务器业务错误转成RuntimeException走onFailure，这里优先展示其message</p>
     *
     * @param t Throwable 异常
     * @return String 提示语
     */
    public static String getThrowableErrorTips(Throwable t) {
        if (t instanceof IOException) {
            return getNetworkErrorTips();
        }
        if (t != null && !TextUtils.isEmpty(t.getMessage())) {
            return t.getMessage();
        }
        return getUnknownErrorTips();
    }

    /**
     * 获取未知错误提示
     *
     * @return String 提示语
     */
    public static String getUnknownErrorTips() {
        return getString(R.string.http_tip_unknow);
    }

    public static void showErrorToast(int code) {
        ToastUtil.showToastShort(getHttpErrorTips(code));
    }

    public static void showErrorToast(String message) {
        ToastUtil.showToastShort(TextUtils.isEmpty(message) ? getUnknownErrorTips() : message);
    }

    public static void showErrorToast(Throwable t) {
        ToastUtil.showToastShort(getThrowableErrorTips(t));
    }

    public static void showNetworkErrorToast() {
        ToastUtil.showToastShort(getNetworkErrorTips());
    }

    private static String getString(int resId) {
        Context context = getContext();
        return context == null ? "" : context.getString(resId);
    }

    private static Context getContext() {
        if (HealthApplication.getAppViewModel() == null) return null;
        return HealthApplication.getAppViewModel().getApplication();
    }
}
