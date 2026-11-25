package com.jieli.watchtesttool.ui.function.navigation.model;

import androidx.annotation.StringRes;

import com.jieli.watchtesttool.R;
import com.jieli.watchtesttool.ui.function.navigation.engine.NaviProviders;

/**
 * MapProvider
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/10/08
 * note: 地图厂商类型及其厂商相关的文案资源
 * <p>
 * 只描述「厂商是谁、对应哪套文案」，创建引擎/搜索能力的工厂见
 * {@link NaviProviders}，
 * 以避免 model 包反向依赖 engine 包。
 * </p>
 */
public enum MapProvider {

    /**
     * 高德地图（两轮车导航）
     */
    AMAP(R.string.navigation_mirror, R.string.navigation_privacy_content_amap,
            R.string.navigation_error_api_key_amap, R.string.navigation_error_license_auth_amap),

    /**
     * 百度地图（骑行导航）
     */
    BAIDU(R.string.navigation_mirror_baidu, R.string.navigation_privacy_content_baidu,
            R.string.navigation_error_api_key_baidu, R.string.navigation_error_license_auth_baidu);

    /**
     * 解析厂商名称，无法识别时返回默认值
     *
     * @param name            厂商名称（{@link Enum#name()}）
     * @param defaultProvider 默认厂商
     */
    public static MapProvider fromName(String name, MapProvider defaultProvider) {
        if (null == name) return defaultProvider;
        for (MapProvider provider : values()) {
            if (provider.name().equalsIgnoreCase(name)) return provider;
        }
        return defaultProvider;
    }

    /**
     * 界面标题资源
     */
    @StringRes
    private final int titleRes;
    /**
     * 隐私政策文案资源
     */
    @StringRes
    private final int privacyContentRes;
    /**
     * API Key 错误文案资源
     */
    @StringRes
    private final int apiKeyErrorRes;
    /**
     * 鉴权失败文案资源
     */
    @StringRes
    private final int licenseErrorRes;

    MapProvider(@StringRes int titleRes, @StringRes int privacyContentRes,
                @StringRes int apiKeyErrorRes, @StringRes int licenseErrorRes) {
        this.titleRes = titleRes;
        this.privacyContentRes = privacyContentRes;
        this.apiKeyErrorRes = apiKeyErrorRes;
        this.licenseErrorRes = licenseErrorRes;
    }

    @StringRes
    public int getTitleRes() {
        return titleRes;
    }

    @StringRes
    public int getPrivacyContentRes() {
        return privacyContentRes;
    }

    @StringRes
    public int getApiKeyErrorRes() {
        return apiKeyErrorRes;
    }

    @StringRes
    public int getLicenseErrorRes() {
        return licenseErrorRes;
    }
}
