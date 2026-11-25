package com.jieli.watchtesttool.ui.function.navigation.engine;

import androidx.annotation.NonNull;

import com.jieli.watchtesttool.BuildConfig;
import com.jieli.watchtesttool.ui.function.navigation.engine.amap.AmapNaviProvider;
import com.jieli.watchtesttool.ui.function.navigation.engine.baidu.BaiduNaviProvider;
import com.jieli.watchtesttool.ui.function.navigation.model.MapProvider;

/**
 * NaviProviders
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/10/08
 * note: 地图厂商工厂
 * <p>
 * 把「厂商类型 → 实现」的映射集中在这里，使 model 包不反向依赖 engine 包。
 * </p>
 */
public final class NaviProviders {

    /**
     * 指定厂商的 SDK 是否已打入本次构建
     * <p>
     * 由 build.gradle 的 {@code mapAmapEnabled / mapBaiduEnabled} 决定，关闭的 SDK
     * 既不会打包，也不允许在运行时创建实例（类不存在）。
     * </p>
     *
     * @param type 厂商类型
     */
    public static boolean isEnabled(@NonNull MapProvider type) {
        return type == MapProvider.BAIDU ? BuildConfig.MAP_BAIDU_ENABLED : BuildConfig.MAP_AMAP_ENABLED;
    }

    /**
     * 本次构建可用的默认厂商（优先高德）
     * <p>
     * 两者都关闭时返回高德；调用方仍需通过 {@link #isEnabled(MapProvider)} 判断可用性。
     * </p>
     */
    @NonNull
    public static MapProvider getDefaultProvider() {
        return BuildConfig.MAP_AMAP_ENABLED ? MapProvider.AMAP : MapProvider.BAIDU;
    }

    /**
     * 创建指定厂商的实现
     *
     * @param type 厂商类型
     * @throws IllegalStateException 该厂商 SDK 未打入本次构建
     */
    @NonNull
    public static INaviProvider of(@NonNull MapProvider type) {
        if (!isEnabled(type)) {
            throw new IllegalStateException("Map provider is disabled in this build : " + type);
        }
        if (type == MapProvider.BAIDU) {
            return new BaiduNaviProvider();
        }
        return new AmapNaviProvider();
    }

    private NaviProviders() {
    }
}
