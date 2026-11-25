package com.jieli.watchtesttool.ui.function.navigation.model;

import androidx.annotation.NonNull;

/**
 * NaviError
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/10/08
 * note: 厂商无关的导航/搜索错误，统一携带「平台 + 错误码 + 描述」
 * <p>
 * 两个厂商的错误码体系不同，无法直接比较数值：
 * <ul>
 *     <li>高德：{@code AMapException.CODE_AMAP_*}，数值有官方文档可查；</li>
 *     <li>百度：{@code SearchResult.ERRORNO} 是枚举，没有对外数值码，
 *     因此 {@link #getCode()} 取其序号（仅在同一 SDK 版本内有意义），
 *     真正的语义标识放在 {@link #getMessage()}（枚举名）。</li>
 * </ul>
 * 需要人读的场景一律用 {@link #getDisplayText()}，不要只看 code。
 * </p>
 */
public class NaviError {

    /**
     * 平台（地图厂商）
     */
    private final MapProvider platform;
    /**
     * 厂商错误码
     */
    private final int code;
    /**
     * 错误描述（含厂商错误码名称，便于对照厂商文档）
     */
    private final String message;

    public NaviError(@NonNull MapProvider platform, int code, String message) {
        this.platform = platform;
        this.code = code;
        this.message = message;
    }

    @NonNull
    public MapProvider getPlatform() {
        return platform;
    }

    public int getCode() {
        return code;
    }

    public String getMessage() {
        return message;
    }

    /**
     * 用于日志/提示的单行文本：平台(错误码): 描述
     */
    public String getDisplayText() {
        return platform.name() + "(" + code + "): " + message;
    }

    @Override
    public String toString() {
        return getDisplayText();
    }
}
