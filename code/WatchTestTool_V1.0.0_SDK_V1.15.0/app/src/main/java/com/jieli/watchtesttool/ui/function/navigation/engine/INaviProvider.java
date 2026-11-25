package com.jieli.watchtesttool.ui.function.navigation.engine;

import android.content.Context;

import androidx.annotation.NonNull;

import com.jieli.watchtesttool.ui.function.navigation.model.MapProvider;

/**
 * INaviProvider
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/10/08
 * note: 地图厂商统一接口，负责 SDK 引导（隐私告知/鉴权）与创建导航引擎、搜索能力
 * <p>
 * 各厂商的差异（高德需 NaviSetting + LicenseManager，百度需 SDKInitializer）都收敛在本接口的实现里，
 * 调用方（StressTestActivity / NavigationFragment）不再感知具体厂商。
 * </p>
 */
public interface INaviProvider {

    /**
     * 鉴权成功码
     * <p>
     * 各厂商 SDK 的成功码不同（高德为 1），统一由实现转换成本值。
     * </p>
     */
    int AUTH_SUCCESS = 0;

    /**
     * 获取厂商类型
     */
    @NonNull
    MapProvider getType();

    /**
     * 告知隐私政策
     * <p>
     * 必须在创建任何 SDK 实例前调用，否则请求会被拒绝且难以定位。
     * </p>
     *
     * @param context 上下文
     * @param agreed  用户是否同意
     */
    void applyPrivacy(@NonNull Context context, boolean agreed);

    /**
     * 是否需要 License 鉴权
     * <p>
     * 高德两轮车导航需要；百度骑行导航的投屏取帧依赖离屏多实例地图，
     * 需要「骑行导航多实例」权限，因此同样需要鉴权。
     * </p>
     */
    boolean isLicenseRequired();

    /**
     * 执行 License 鉴权
     *
     * @param context 上下文
     * @param phoneId 设备唯一标识（高德鉴权用）
     * @param callback 鉴权结果回调，成功时 code 为 {@link #AUTH_SUCCESS}
     */
    void setupLicense(@NonNull Context context, String phoneId, @NonNull OnAuthCallback callback);

    /**
     * 创建导航引擎
     */
    @NonNull
    INaviEngine createEngine();

    /**
     * 创建搜索/定位能力
     */
    @NonNull
    INaviSearch createSearch();

    interface OnAuthCallback {
        /**
         * @param code    结果码，{@link #AUTH_SUCCESS} 表示成功
         * @param message 结果描述
         */
        void onAuthResult(int code, String message);
    }
}
