package com.jieli.watchtesttool.ui.function.navigation.engine;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.jieli.watchtesttool.ui.function.navigation.model.NaviError;
import com.jieli.watchtesttool.ui.function.navigation.model.NaviPoint;
import com.jieli.watchtesttool.ui.function.navigation.model.NaviSuggestion;

import java.util.List;

/**
 * INaviSearch
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/10/08
 * note: 搜索/定位统一接口，屏蔽高德 GeocodeSearch/Inputtips/AMapLocationClient 与
 * 百度 GeoCoder/SuggestionSearch/系统 LocationManager 的差异
 * <p>
 * 回调约定：
 * <ol>
 *     <li>「成功回调」只在厂商 SDK 返回成功时触发，其中空值/空列表表示<b>查无结果</b>，
 *     不算错误；</li>
 *     <li>「失败回调」{@link NaviError} 只在厂商 SDK 报错时触发，携带平台、错误码与描述，
 *     用于区分「查无结果」与「网络失败 / 鉴权失败 / 配额耗尽」等；</li>
 *     <li>一次请求只会回调其中之一。</li>
 * </ol>
 * </p>
 */
public interface INaviSearch {

    /**
     * 初始化（创建厂商 SDK 实例）
     */
    void init();

    /**
     * 释放
     */
    void destroy();

    /**
     * 地名解析为坐标（正向地理编码）
     *
     * @param name     地名
     * @param city     城市限制，为空表示不限城市
     * @param callback 结果回调
     */
    void geocode(@NonNull String name, @Nullable String city, @NonNull OnGeocodeCallback callback);

    /**
     * 坐标解析为地名（反向地理编码）
     *
     * @param point    坐标
     * @param callback 结果回调
     */
    void reverseGeocode(@NonNull NaviPoint point, @NonNull OnRegeoCallback callback);

    /**
     * 输入联想
     *
     * @param keyword  关键字
     * @param city     城市限制，为空表示不限城市
     * @param callback 结果回调
     */
    void requestSuggestion(@NonNull String keyword, @Nullable String city,
                           @NonNull OnSuggestionCallback callback);

    /**
     * 单次定位当前位置
     *
     * @param callback 结果回调
     */
    void locate(@NonNull OnLocateCallback callback);

    /**
     * 搜索/定位失败回调
     */
    interface OnErrorCallback {
        /**
         * @param error 平台 + 错误码 + 描述
         */
        void onError(@NonNull NaviError error);
    }

    interface OnGeocodeCallback extends OnErrorCallback {
        /**
         * @param point 解析出的坐标，null 表示查无结果
         */
        void onGeocodeResult(@Nullable NaviPoint point);
    }

    interface OnRegeoCallback extends OnErrorCallback {
        /**
         * @param name 解析出的地名，null 表示查无结果
         */
        void onRegeoResult(@Nullable String name);
    }

    interface OnSuggestionCallback extends OnErrorCallback {
        /**
         * @param suggestions 联想结果，空列表表示查无结果
         */
        void onSuggestionResult(@NonNull List<NaviSuggestion> suggestions);
    }

    interface OnLocateCallback extends OnErrorCallback {
        /**
         * @param point 定位坐标
         * @param name  可读地名（POI/AOI/地址），可能为空
         * @param city  所在城市，可能为空
         */
        void onLocateResult(@NonNull NaviPoint point, @Nullable String name, @Nullable String city);
    }
}
