package com.jieli.watchtesttool.ui.function.navigation.engine.baidu;

import android.content.Context;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.baidu.location.BDAbstractLocationListener;
import com.baidu.location.BDLocation;
import com.baidu.location.LocationClient;
import com.baidu.location.LocationClientOption;
import com.baidu.mapapi.model.LatLng;
import com.baidu.mapapi.search.core.PoiInfo;
import com.baidu.mapapi.search.core.SearchResult;
import com.baidu.mapapi.search.geocode.GeoCodeOption;
import com.baidu.mapapi.search.geocode.GeoCodeResult;
import com.baidu.mapapi.search.geocode.GeoCoder;
import com.baidu.mapapi.search.geocode.OnGetGeoCoderResultListener;
import com.baidu.mapapi.search.geocode.ReverseGeoCodeOption;
import com.baidu.mapapi.search.geocode.ReverseGeoCodeResult;
import com.baidu.mapapi.search.sug.OnGetSuggestionResultListener;
import com.baidu.mapapi.search.sug.SuggestionResult;
import com.baidu.mapapi.search.sug.SuggestionSearch;
import com.baidu.mapapi.search.sug.SuggestionSearchOption;
import com.jieli.jl_rcsp.util.JL_Log;
import com.jieli.watchtesttool.WatchApplication;
import com.jieli.watchtesttool.util.CoordTransform;
import com.jieli.watchtesttool.ui.function.navigation.engine.INaviSearch;
import com.jieli.watchtesttool.ui.function.navigation.model.MapProvider;
import com.jieli.watchtesttool.ui.function.navigation.model.NaviError;
import com.jieli.watchtesttool.ui.function.navigation.model.NaviPoint;
import com.jieli.watchtesttool.ui.function.navigation.model.NaviSuggestion;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * BaiduNaviSearch
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/10/08
 * note: 百度搜索/定位实现
 * <p>
 * 与高德实现的差异：
 * <ol>
 *     <li>百度正向地理编码要求提供城市，城市未知时退回用输入联想解析（联想不强制城市）；</li>
 *     <li>百度 aar 不含定位 SDK，这里用系统 {@link LocationManager} 定位，
 *     拿到坐标后再反向地理编码补上可读地名与城市，保证与高德体验一致；</li>
 *     <li>百度的地理编码也是「一个实例一个监听器」，因此每次请求新建 {@link GeoCoder}
 *     并在回调后延迟释放，用实例区分请求归属；</li>
 *     <li>地理编码/逆地理编码在 SDK <b>异步鉴权完成前</b>会返回
 *     {@code PERMISSION_UNFINISHED}（官方定义：还未完成鉴权，请在鉴权通过后重试），
 *     表现为「有时可以、有时不可以」，因此两种编码都做了延迟重试。</li>
 * </ol>
 * </p>
 */
public class BaiduNaviSearch implements INaviSearch {

    /**
     * 定位超时（毫秒），超时按失败回调，避免界面一直等待
     */
    private static final long LOCATE_TIMEOUT_MS = 10000L;

    /**
     * 最后一次已知位置的最大可用年龄（毫秒），过旧则重新请求定位
     */
    private static final long LAST_KNOWN_MAX_AGE_MS = 5 * 60 * 1000L;

    /**
     * 百度定位 SDK 请求的坐标系
     * <p>
     * 直接要 {@code gcj02}：本工程全程 GCJ-02（{@code SDKInitializer.setCoordType(GCJ02)}），
     * 这样拿到的坐标不用再自己换算（系统定位给的是 WGS-84，必须转）。
     * </p>
     */
    private static final String LOCATE_COOR_TYPE = "gcj02";

    /**
     * 百度定位视为成功的 locType（见 {@link BDLocation} 的常量）
     * <p>
     * 失败码（{@code TypeCriteriaException} 定位失败、{@code TypeNetWorkException} 网络异常、
     * {@code TYPE_NO_PERMISSION_LOCATION_FAIL} 无定位权限、{@code TypeServerCheckKeyError} AK 校验失败…）
     * 一律按失败回调；日志里会打 locType 与官方描述，便于定位。
     * </p>
     */
    private static final int[] LOCATE_SUCCESS_TYPES = {
            BDLocation.TypeGpsLocation,
            BDLocation.TypeGnssLocation,
            BDLocation.TypeNetWorkLocation,
            BDLocation.TypeCoarseLocation,
            BDLocation.TypeCacheLocation,
            BDLocation.TypeOffLineLocation,
            BDLocation.TYPE_HD_LOCATION,
    };

    /**
     * 输入联想「不限城市」时使用的城市名
     * <p>
     * 百度约定：城市传「全国」表示不限城市（配合 {@code citylimit(false)}）。
     * ⚠️ <b>不能传空串</b>：客户端放行，但服务端返回 {@code SEARCH_OPTION_ERROR}(20)，
     * 联想框什么都不出来（2026-10-12 真机实测：{@code keyword : 华发, city : null} → SEARCH_OPTION_ERROR）。
     * </p>
     */
    private static final String SUGGEST_CITY_ALL = "全国";

    /**
     * 本地失败（非 SDK 错误码，如实例不可用/调用抛异常/定位超时）时使用的错误码
     */
    private static final int CODE_LOCAL_FAILURE = -1;

    /**
     * 单个地理编码请求的最大重试次数
     * <p>
     * 两类<b>瞬时</b>失败共用这个预算：
     * <ol>
     *     <li><b>鉴权尚未完成</b>：{@link SearchResult.ERRORNO#PERMISSION_UNFINISHED}
     *     （官方定义「还未完成鉴权，请在鉴权通过后重试」）——SDK 的 AK 鉴权是异步的，首次请求最容易踩到；</li>
     *     <li><b>查无结果</b>：{@link SearchResult.ERRORNO#RESULT_NOT_FOUND}。
     *     实测同一个坐标、同一个联想关键词都会时好时坏——同一坐标 17:48 成功、18:36 失败；
     *     关键词「华发」连续三次的结果是 成功 / 失败 / 成功。
     *     所以它并不总是「真的没数据」，更像服务端配额或抖动，值得重试。</li>
     * </ol>
     * </p>
     */
    private static final int RETRY_MAX = 3;

    /**
     * 重试间隔（毫秒）
     * <p>
     * ⚠️ 2026-10-12 从 500 调到 1000：真机日志里逆地理编码**成功率只有 8%~10%**
     * （两个会话 36 次请求只成功 4 次，且同一坐标时好时坏），失败响应都很快（100~400 ms），
     * 像是服务端在限流/拒绝。500 ms 一次的连发重试只会把配额压力放大、日志刷满，
     * 故拉开间隔；真正的修复在百度控制台（查该 AK 的逆地理编码配额/QPS）。
     * </p>
     */
    private static final long RETRY_DELAY_MS = 1000L;

    /**
     * 相邻两次地理编码请求的最小间隔（毫秒）
     * <p>
     * 「起点 + 终点」两个逆地理编码是背靠背发出的，实测第二个明显更容易失败；
     * 这里在出队时强制拉开间隔，降低撞上服务端限流的概率。
     * 2026-10-12 从 300 调到 800：配合上面那条，把请求速率压到 ~1 QPS 以下。
     * </p>
     */
    private static final long MIN_REQUEST_INTERVAL_MS = 800L;

    /**
     * 日志标签
     */
    private final String tag = getClass().getSimpleName();
    /**
     * 主线程 Handler（定位超时与延迟释放用）
     */
    private final Handler handler = new Handler(Looper.getMainLooper());

    /**
     * 地理编码实例（正向 / 反向共用）
     * <p>
     * <b>全类共用一个实例、且请求串行执行</b>，不要改成「一次请求一个实例、用完 destroy」：
     * 字节码显示 {@code GeoCoder.newInstance()} 内部会调<b>全局</b> {@code BMapManager.init()}，
     * {@code GeoCoder.destroy()} 内部会调<b>全局</b> {@code BMapManager.destroy()}
     * （二者都是引用计数：init 为 +1，destroy 为 -1，减到 0 会拆掉整个地图 SDK）。
     * 逐请求 new/destroy 会让全局计数反复 ±1 并与并发请求交错。
     * </p>
     */
    private GeoCoder mGeoCoder;
    /**
     * 在途的地理编码请求（null 表示空闲）
     */
    private GeoRequest currentGeoRequest;
    /**
     * 等待下发的地理编码请求（串行排队，见 {@link #enqueueGeoRequest}）
     */
    private final Deque<GeoRequest> pendingGeoRequests = new ArrayDeque<>();
    /**
     * 上一次下发地理编码请求的时间（用于 {@link #MIN_REQUEST_INTERVAL_MS} 限速）
     */
    private long lastGeoDispatchTime = 0L;
    /**
     * 输入联想
     */
    private SuggestionSearch mSuggestionSearch;
    /**
     * 系统定位服务（百度定位 SDK 不可用时的退路）
     */
    private LocationManager mLocationManager;
    /**
     * 百度定位 SDK 客户端（懒创建，跨多次定位复用）
     * <p>
     * 用它而不是系统定位的唯一理由：{@code BDLocation.getAddrStr()} <b>地址随定位结果一起返回</b>，
     * 而百度的「逆地理编码」检索接口实测 90% 失败（见类注释）。构造可能抛异常
     * （类/so 缺失、未同意隐私等），此时退回系统定位。
     * </p>
     */
    private LocationClient mLocationClient;
    /**
     * 百度定位的超时兜底任务
     * <p>
     * SDK 的 {@code setTimeOut} 不保证回调，所以自己再挂一个：超时就当失败并停掉客户端。
     * </p>
     */
    private final Runnable mBaiduLocateTimeoutTask = this::onBaiduLocateTimeout;
    /**
     * 待回调的输入联想请求
     */
    private OnSuggestionCallback pendingSuggestionCallback;
    /**
     * 待回调的定位请求
     */
    private OnLocateCallback pendingLocateCallback;
    /**
     * 定位超时任务
     */
    private Runnable mLocateTimeoutTask;
    /**
     * 是否已销毁（销毁后不再安排重试，避免回调打到已释放的实例上）
     */
    private boolean destroyed = false;

    @Override
    public void init() {
        destroyed = false;
        // 地理编码：全类共用一个实例（见 mGeoCoder 注释）
        mGeoCoder = GeoCoder.newInstance();
        mGeoCoder.setOnGetGeoCodeResultListener(mGeoResultListener);
        mSuggestionSearch = SuggestionSearch.newInstance();
        mSuggestionSearch.setOnGetSuggestionResultListener(mSuggestionListener);
        mLocationManager = (LocationManager) getContext().getSystemService(Context.LOCATION_SERVICE);
        JL_Log.d(tag, "init", "geoCoder : " + (null != mGeoCoder)
                + ", suggestionSearch : " + (null != mSuggestionSearch)
                + ", locationManager : " + (null != mLocationManager));
    }

    @Override
    public void destroy() {
        destroyed = true;
        pendingGeoRequests.clear();
        currentGeoRequest = null;
        if (null != mGeoCoder) {
            mGeoCoder.destroy();
            mGeoCoder = null;
        }
        if (null != mSuggestionSearch) {
            mSuggestionSearch.destroy();
            mSuggestionSearch = null;
        }
        stopLocationUpdates();
        releaseLocationClient();
        pendingSuggestionCallback = null;
        pendingLocateCallback = null;
        mLocationManager = null;
    }

    @Override
    public void geocode(@NonNull String name, @Nullable String city, @NonNull OnGeocodeCallback callback) {
        if (TextUtils.isEmpty(city)) {
            // 百度正向地理编码要求提供城市；城市未知时退回用输入联想解析（联想不强制城市）
            JL_Log.d(tag, "geocode", "city is empty, fallback to suggestion. name : " + name);
            requestSuggestion(name, "", new OnSuggestionCallback() {
                @Override
                public void onSuggestionResult(@NonNull List<NaviSuggestion> suggestions) {
                    NaviPoint point = null;
                    for (NaviSuggestion suggestion : suggestions) {
                        if (null != suggestion.getPoint()) {
                            point = suggestion.getPoint();
                            break;
                        }
                    }
                    callback.onGeocodeResult(point);
                }

                @Override
                public void onError(@NonNull NaviError error) {
                    // 联想失败即地名解析失败，把平台错误原样透出
                    callback.onError(error);
                }
            });
            return;
        }
        requestGeocode(name, city, true, callback);
    }

    @Override
    public void reverseGeocode(@NonNull NaviPoint point, @NonNull OnRegeoCallback callback) {
        reverseGeocodeInternal(point, new OnRegeoInternalCallback() {
            @Override
            public void onResult(@Nullable String name, @Nullable String city) {
                callback.onRegeoResult(name);
            }

            @Override
            public void onError(@NonNull NaviError error) {
                callback.onError(error);
            }
        });
    }

    @Override
    public void requestSuggestion(@NonNull String keyword, @Nullable String city,
                                  @NonNull OnSuggestionCallback callback) {
        if (null == mSuggestionSearch) {
            callback.onError(new NaviError(MapProvider.BAIDU, CODE_LOCAL_FAILURE, "SuggestionSearch is not available"));
            return;
        }
        pendingSuggestionCallback = callback;
        // ⚠️ city 既不能是 null 也不能是空串：
        //  - null：客户端直接拒（IllegalArgumentException: option or keyword or city can not be null，
        //    字节码只做 ifnull 校验）；
        //  - 空串：客户端放行，但服务端返回 SEARCH_OPTION_ERROR(20)，联想框空着 —— 2026-10-12 真机实测。
        // 城市未知时用「全国」表示不限城市（百度约定），配合 citylimit(false)。
        SuggestionSearchOption option = new SuggestionSearchOption()
                .keyword(keyword)
                .city(TextUtils.isEmpty(city) ? SUGGEST_CITY_ALL : city)
                .citylimit(false);
        try {
            JL_Log.d(tag, "requestSuggestion", "keyword : " + keyword + ", city : " + city);
            mSuggestionSearch.requestSuggestion(option);
        } catch (Exception e) {
            JL_Log.e(tag, "requestSuggestion", "request suggestion failed. keyword : " + keyword + ", " + e);
            pendingSuggestionCallback = null;
            callback.onError(new NaviError(MapProvider.BAIDU, CODE_LOCAL_FAILURE, String.valueOf(e)));
        }
    }

    @Override
    public void locate(@NonNull OnLocateCallback callback) {
        pendingLocateCallback = callback;
        // 优先用百度定位 SDK：地址随定位结果一起返回（见 mLocationClient 的说明）
        if (startBaiduLocate()) {
            return;
        }
        // 定位 SDK 起不来（类/so 缺失、未同意隐私、AK 无定位服务…）→ 退回系统定位，保证「定位」仍可用
        JL_Log.w(tag, "locate", "baidu location unavailable, fallback to system location.");
        locateBySystem(callback);
    }

    /**
     * 用百度定位 SDK 发起一次单点定位（带地址）
     * <p>
     * 与系统定位的差别：{@code BDLocation.getAddrStr()} <b>地址随定位结果一起返回</b>
     * （服务端在同一次定位请求里给出），不依赖那个实测 90% 失败的「逆地理编码」检索接口；
     * 且它是融合定位（WiFi/基站/GPS），室内也能出结果。
     * </p>
     * <p>
     * 前提（缺一会走 catch 退回系统定位）：① AK 开通「定位」服务；② 隐私已告知
     * （{@code SDKInitializer.setAgreePrivacy}）；③ 清单里有 {@code com.baidu.location.f} 服务；
     * ④ {@code liblocSDK8b.so} 已随包（16KB 对齐）。
     * </p>
     *
     * @return true 表示已发起（结果走 {@link #mBaiduLocateListener}）；
     *         false 表示不可用，调用方应退回系统定位
     */
    private boolean startBaiduLocate() {
        try {
            if (null == mLocationClient) {
                LocationClientOption option = new LocationClientOption();
                option.setLocationMode(LocationClientOption.LocationMode.Hight_Accuracy);
                option.setCoorType(LOCATE_COOR_TYPE);
                // 要地址 —— 这是改用定位 SDK 的全部理由
                option.setIsNeedAddress(true);
                option.setNeedNewVersionRgc(true);
                option.setOnceLocation(true);
                option.setTimeOut((int) LOCATE_TIMEOUT_MS);
                mLocationClient = new LocationClient(getContext());
                mLocationClient.setLocOption(option);
                mLocationClient.registerLocationListener(mBaiduLocateListener);
                JL_Log.d(tag, "startBaiduLocate", "location client created. coorType : " + LOCATE_COOR_TYPE
                        + ", needAddress : true, onceLocation : true, timeOut : " + LOCATE_TIMEOUT_MS);
            }
            JL_Log.d(tag, "startBaiduLocate", "start location.");
            mLocationClient.start();
            handler.removeCallbacks(mBaiduLocateTimeoutTask);
            handler.postDelayed(mBaiduLocateTimeoutTask, LOCATE_TIMEOUT_MS);
            return true;
        } catch (Throwable e) {
            // 构造函数声明了 throws Exception；类缺失/so 加载失败也会在这里暴露
            JL_Log.e(tag, "startBaiduLocate", "baidu location sdk unavailable. " + e);
            releaseLocationClient();
            return false;
        }
    }

    /**
     * 停止百度定位（幂等，客户端保留以便下次复用）
     */
    private void stopBaiduLocate() {
        handler.removeCallbacks(mBaiduLocateTimeoutTask);
        if (null == mLocationClient) return;
        try {
            mLocationClient.stop();
        } catch (Throwable e) {
            JL_Log.e(tag, "stopBaiduLocate", "stop failed. " + e);
        }
    }

    /**
     * 释放百度定位客户端（销毁时用）
     */
    private void releaseLocationClient() {
        handler.removeCallbacks(mBaiduLocateTimeoutTask);
        final LocationClient client = mLocationClient;
        mLocationClient = null;
        if (null == client) return;
        try {
            client.stop();
            client.unRegisterLocationListener(mBaiduLocateListener);
        } catch (Throwable e) {
            JL_Log.e(tag, "releaseLocationClient", "release failed. " + e);
        }
    }

    /**
     * 百度定位超时兜底（SDK 的 timeOut 不保证回调）
     */
    private void onBaiduLocateTimeout() {
        if (null == pendingLocateCallback) return;
        JL_Log.e(tag, "onBaiduLocateTimeout", "baidu locate timeout after " + LOCATE_TIMEOUT_MS + " ms.");
        stopBaiduLocate();
        OnLocateCallback cb = pendingLocateCallback;
        pendingLocateCallback = null;
        if (null != cb) {
            cb.onError(new NaviError(MapProvider.BAIDU, CODE_LOCAL_FAILURE,
                    "baidu locate timeout after " + LOCATE_TIMEOUT_MS + " ms"));
        }
    }

    /**
     * 退回系统定位（Android {@code LocationManager}）
     * <p>
     * ⚠️ 系统定位给的是 <b>WGS-84</b>，本工程全程 GCJ-02，所以 {@link #onLocated} 里要换算；
     * 走百度定位 SDK 那条路不需要（直接要了 {@code gcj02}）。
     * </p>
     */
    private void locateBySystem(@NonNull OnLocateCallback callback) {
        if (null == mLocationManager) {
            JL_Log.e(tag, "locateBySystem", "LocationManager is not available.");
            callback.onError(new NaviError(MapProvider.BAIDU, CODE_LOCAL_FAILURE, "LocationManager is not available"));
            return;
        }
        pendingLocateCallback = callback;
        // 先用足够新的缓存位置，通常可立即返回
        Location lastKnown = getLastKnownLocation(false);
        if (null != lastKnown) {
            JL_Log.d(tag, "locate", "use last known location. " + lastKnown);
            onLocated(lastKnown);
            return;
        }
        List<String> providers = pickProviders();
        if (providers.isEmpty()) {
            JL_Log.e(tag, "locate", "no location provider is enabled.");
            pendingLocateCallback = null;
            callback.onError(new NaviError(MapProvider.BAIDU, CODE_LOCAL_FAILURE, "no location provider is enabled"));
            return;
        }
        try {
            // ⚠️ 同时注册所有可用 provider（网络定位在前）：室内拿不到卫星定位，
            // 只注册 GPS 会一直等到 10s 超时——这正是「进页面后定位不出来」的根因。
            // 任一个 provider 出结果都会走 onLocated → stopLocationUpdates 把监听全部摘掉。
            JL_Log.d(tag, "locate", "request location updates. providers : " + providers);
            for (String provider : providers) {
                mLocationManager.requestLocationUpdates(provider, 0L, 0f, mLocateListener,
                        Looper.getMainLooper());
            }
            mLocateTimeoutTask = () -> {
                // 超时兜底：宁可给一个「过期但基本正确」的缓存位置，也不要整个失败——
                // 缓存位置至少能反查出正确的城市/地址，比让界面空着有用（实测这是常见路径）
                Location stale = getLastKnownLocation(true);
                if (null != stale) {
                    JL_Log.w(tag, "locate", "locate timeout, fall back to stale location. " + stale);
                    onLocated(stale);
                    return;
                }
                JL_Log.e(tag, "locate", "locate timeout. providers : " + providers);
                stopLocationUpdates();
                OnLocateCallback cb = pendingLocateCallback;
                pendingLocateCallback = null;
                if (null != cb) {
                    cb.onError(new NaviError(MapProvider.BAIDU, CODE_LOCAL_FAILURE,
                            "locate timeout after " + LOCATE_TIMEOUT_MS + " ms"));
                }
            };
            handler.postDelayed(mLocateTimeoutTask, LOCATE_TIMEOUT_MS);
        } catch (SecurityException e) {
            JL_Log.e(tag, "locate", "location permission denied. " + e);
            pendingLocateCallback = null;
            callback.onError(new NaviError(MapProvider.BAIDU, CODE_LOCAL_FAILURE,
                    "location permission denied. " + e));
        } catch (Exception e) {
            JL_Log.e(tag, "locate", "request location updates failed. " + e);
            pendingLocateCallback = null;
            callback.onError(new NaviError(MapProvider.BAIDU, CODE_LOCAL_FAILURE,
                    "request location updates failed. " + e));
        }
    }

    /**
     * 发起正向地理编码请求，必要时去掉城市限制重试一次
     *
     * @param name       地名
     * @param city       城市限制
     * @param allowRetry 是否允许去掉城市限制重试
     * @param callback   结果回调
     */
    private void requestGeocode(@NonNull String name, @NonNull String city, boolean allowRetry,
                               @NonNull OnGeocodeCallback callback) {
        enqueueGeoRequest(GeoRequest.forGeocode(name, city, allowRetry, callback));
    }

    /**
     * 反向地理编码（同时给出地名与城市，供定位后补全可读信息）
     *
     * @param point    坐标
     * @param callback 结果回调（name, city）
     */
    private void reverseGeocodeInternal(@NonNull NaviPoint point,
                                        @NonNull OnRegeoInternalCallback callback) {
        enqueueGeoRequest(GeoRequest.forReverseGeocode(point, callback));
    }

    /**
     * 地理编码请求入队
     * <p>
     * <b>必须串行</b>：百度同一时刻只允许一个同类型检索在途。真机实测——同时发出「起点 + 终点」
     * 两个逆地理编码时，<b>第二个必定失败</b>（RESULT_NOT_FOUND），换一组完全不同的坐标也一样；
     * 而把两者串行化后都能成功。故这里统一排队、逐个下发。
     * </p>
     */
    private void enqueueGeoRequest(@NonNull GeoRequest request) {
        if (destroyed || null == mGeoCoder) {
            request.fail(new NaviError(MapProvider.BAIDU, CODE_LOCAL_FAILURE, "GeoCoder is not available"));
            return;
        }
        JL_Log.d(tag, "enqueueGeoRequest", request.describe()
                + ", queued : " + pendingGeoRequests.size()
                + ", running : " + (null != currentGeoRequest));
        pendingGeoRequests.add(request);
        runNextGeoRequest();
    }

    /**
     * 取出下一个请求执行（串行 + 限速：同一时刻只有一个在途，且相邻两次间隔不小于
     * {@link #MIN_REQUEST_INTERVAL_MS}）
     */
    private void runNextGeoRequest() {
        if (destroyed) {
            pendingGeoRequests.clear();
            return;
        }
        if (null != currentGeoRequest) return;
        final GeoRequest next = pendingGeoRequests.poll();
        if (null == next) return;
        currentGeoRequest = next;
        long sinceLast = System.currentTimeMillis() - lastGeoDispatchTime;
        if (sinceLast < MIN_REQUEST_INTERVAL_MS) {
            final long delay = MIN_REQUEST_INTERVAL_MS - sinceLast;
            JL_Log.d(tag, "runNextGeoRequest", "throttle " + delay + " ms before dispatch."
                    + " " + next.describe());
            handler.postDelayed(() -> {
                if (destroyed || currentGeoRequest != next) return;
                dispatchGeoRequest(next);
            }, delay);
            return;
        }
        dispatchGeoRequest(next);
    }

    /**
     * 结束当前请求并继续队列
     */
    private void finishGeoRequest() {
        currentGeoRequest = null;
        runNextGeoRequest();
    }

    /**
     * 把请求下发给 SDK
     */
    private void dispatchGeoRequest(@NonNull GeoRequest request) {
        lastGeoDispatchTime = System.currentTimeMillis();
        try {
            JL_Log.d(tag, "dispatchGeoRequest", request.describe());
            if (request.isReverse()) {
                mGeoCoder.reverseGeoCode(new ReverseGeoCodeOption().location(
                        new LatLng(request.point.getLatitude(), request.point.getLongitude())));
            } else {
                mGeoCoder.geocode(new GeoCodeOption().city(request.city).address(request.name));
            }
        } catch (Exception e) {
            JL_Log.e(tag, "dispatchGeoRequest", "dispatch failed. " + e);
            // 先释放槽位再回调：否则回调里新入队的请求会因「仍有在途请求」而永远排不上
            finishGeoRequest();
            request.fail(new NaviError(MapProvider.BAIDU, CODE_LOCAL_FAILURE, String.valueOf(e)));
        }
    }

    /**
     * 延迟重试当前请求（不释放槽位，队列继续等待）
     *
     * @param reason 重试原因（仅用于日志）
     * @return true 表示已安排重试，调用方不应再走失败回调
     */
    private boolean retryGeoRequest(@NonNull GeoRequest request, @NonNull String reason) {
        if (destroyed) {
            JL_Log.w(tag, "retryGeoRequest", "destroyed, give up. " + request.describe());
            return false;
        }
        if (request.attempt >= RETRY_MAX) {
            JL_Log.w(tag, "retryGeoRequest", reason + ": still failing after " + request.attempt
                    + " retries, give up. " + request.describe());
            return false;
        }
        JL_Log.w(tag, "retryGeoRequest", reason + ", retry in " + RETRY_DELAY_MS
                + " ms. next attempt : " + (request.attempt + 1) + ", " + request.describe());
        handler.postDelayed(() -> {
            if (destroyed || currentGeoRequest != request) return;
            GeoRequest retry = request.nextAttempt();
            currentGeoRequest = retry;
            dispatchGeoRequest(retry);
        }, RETRY_DELAY_MS);
        return true;
    }

    /**
     * 是否为「鉴权尚未完成」错误
     * <p>
     * 百度 SDK 的 AK 鉴权是异步的，早于鉴权完成的请求会返回
     * {@link SearchResult.ERRORNO#PERMISSION_UNFINISHED}，官方定义是「还未完成鉴权，请在鉴权通过后重试」。
     * 这解释了该错误「时好时坏」的现象：它是时序问题，不是 AK 缺权限。
     * </p>
     */
    private static boolean isAuthPending(@Nullable SearchResult result) {
        return null != result && result.error == SearchResult.ERRORNO.PERMISSION_UNFINISHED;
    }

    /**
     * 是否为「查无结果」错误
     * <p>
     * 百度会把服务端抖动/限流也归到这个码上：实测同一坐标、同一联想关键词都会时好时坏，
     * 因此调用方应把它当作<b>可重试</b>的瞬时失败，而不是「真的没数据」。
     * </p>
     */
    private static boolean isResultNotFound(@Nullable SearchResult result) {
        return null != result && result.error == SearchResult.ERRORNO.RESULT_NOT_FOUND;
    }

    /**
     * 从反向地理编码结果中挑选更短的地名（优先POI，其次道路，再次完整地址）
     */
    @Nullable
    private static String pickRegeoName(@NonNull ReverseGeoCodeResult result) {
        List<PoiInfo> poiList = result.getPoiList();
        if (null != poiList && !poiList.isEmpty() && !TextUtils.isEmpty(poiList.get(0).name)) {
            return poiList.get(0).name;
        }
        ReverseGeoCodeResult.AddressComponent detail = result.getAddressDetail();
        if (null != detail && !TextUtils.isEmpty(detail.street)) {
            return detail.street;
        }
        // 语义化描述比完整地址短且更像「地点名」，优先于 getAddress()
        if (!TextUtils.isEmpty(result.getSematicDescription())) {
            return result.getSematicDescription();
        }
        return result.getAddress();
    }

    /**
     * 处理定位结果：先补反向地理编码得到可读地名与城市，再回调
     */
    private void onLocated(@NonNull Location location) {
        stopLocationUpdates();
        // ⚠️ 系统定位（LocationManager）给的是 WGS-84，而本工程全程按 GCJ-02 使用
        // （百度侧 SDKInitializer.setCoordType(GCJ02)，见 BaiduNaviProvider），
        // 不换算会偏 500~700 m：反查地名查的是错位置（实测时好时坏、最后退化成坐标文本）、
        // 地图与路线起点也跟着偏。高德那条路不需要（AMapLocationClient 直接返回 GCJ-02）。
        double[] gcj02 = CoordTransform.wgs84ToGcj02(location.getLatitude(), location.getLongitude());
        NaviPoint point = new NaviPoint(gcj02[0], gcj02[1]);
        JL_Log.d(tag, "onLocated", "wgs84 : " + location.getLatitude() + "," + location.getLongitude()
                + " -> gcj02 : " + point + ", provider : " + location.getProvider());
        reverseGeocodeInternal(point, new OnRegeoInternalCallback() {
            @Override
            public void onResult(@Nullable String name, @Nullable String city) {
                OnLocateCallback callback = pendingLocateCallback;
                pendingLocateCallback = null;
                if (null != callback) callback.onLocateResult(point, name, city);
            }

            @Override
            public void onError(@NonNull NaviError error) {
                OnLocateCallback callback = pendingLocateCallback;
                pendingLocateCallback = null;
                if (null == callback) return;
                // ⚠️ 定位本身已经成功了（坐标在手），只是「反查地名」这一步失败——
                // 不能因此把整个定位当失败上报，否则调用方拿不到坐标：按钮会弹「定位失败」、
                // 初始化时的自动定位会静默什么都不填（用户看到的就是「起点没有显示定位」）。
                // 而百度的反查会间歇性抖动（同一坐标时好时坏，见 RESULT_NOT_FOUND 的说明），
                // 这条路径实际会被踩到。地名传 null，调用方用坐标文本兜底。
                JL_Log.w(tag, "onLocated", "reverse geocode failed, report point without name. " + error);
                callback.onLocateResult(point, null, null);
            }
        });
    }

    /**
     * 停止定位监听与超时任务
     */
    private void stopLocationUpdates() {
        if (null != mLocateTimeoutTask) {
            handler.removeCallbacks(mLocateTimeoutTask);
            mLocateTimeoutTask = null;
        }
        if (null != mLocationManager) {
            try {
                mLocationManager.removeUpdates(mLocateListener);
            } catch (Exception e) {
                JL_Log.e(tag, "stopLocationUpdates", "remove updates failed. " + e);
            }
        }
    }

    /**
     * 取最后一次已知位置
     *
     * @param allowStale true：过期也接受（用作超时兜底——过期位置至少能反查出正确的城市/地址）；
     *                   false：只接受 {@link #LAST_KNOWN_MAX_AGE_MS} 以内的
     * @return 位置，null 表示没有可用缓存
     */
    @Nullable
    private Location getLastKnownLocation(boolean allowStale) {
        if (null == mLocationManager) return null;
        Location best = null;
        for (String provider : new String[]{LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER}) {
            try {
                if (!mLocationManager.isProviderEnabled(provider)) continue;
                Location location = mLocationManager.getLastKnownLocation(provider);
                if (null == location) continue;
                if (null == best || location.getTime() > best.getTime()) {
                    best = location;
                }
            } catch (SecurityException e) {
                JL_Log.e(tag, "getLastKnownLocation", "permission denied. provider : " + provider + ", " + e);
                return null;
            } catch (Exception e) {
                JL_Log.e(tag, "getLastKnownLocation", "get last known location failed. provider : " + provider + ", " + e);
            }
        }
        if (null == best) return null;
        long age = System.currentTimeMillis() - best.getTime();
        if (age > LAST_KNOWN_MAX_AGE_MS) {
            JL_Log.w(tag, "getLastKnownLocation", "last known location is stale. age : " + age
                    + " ms, allowStale : " + allowStale + ", provider : " + best.getProvider());
            return allowStale ? best : null;
        }
        return best;
    }

    /**
     * 列出可用的定位提供者（<b>网络定位在前</b>）
     * <p>
     * ⚠️ 顺序很关键：室内拿不到卫星定位，只注册 GPS 会一直等到超时；
     * 网络定位（WiFi/基站）在室内也能很快出结果，先用它拿到一个「大致正确」的位置更有用。
     * 调用方会把这里所有 provider 都注册上，谁先出结果算谁的。
     * </p>
     *
     * @return 可用的 provider 列表，空表示系统定位开关未开
     */
    @NonNull
    private List<String> pickProviders() {
        List<String> providers = new ArrayList<>();
        if (null == mLocationManager) return providers;
        try {
            if (mLocationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                providers.add(LocationManager.NETWORK_PROVIDER);
            }
            if (mLocationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                providers.add(LocationManager.GPS_PROVIDER);
            }
        } catch (Exception e) {
            JL_Log.e(tag, "pickProviders", "check provider failed. " + e);
        }
        return providers;
    }

    private static Context getContext() {
        return WatchApplication.getWatchApplication().getApplicationContext();
    }

    /**
     * 地理编码结果回调
     * <p>
     * 全类只有一个 {@link GeoCoder} 实例、一个监听器，因此按 {@link #currentGeoRequest}
     * 的类型分发；串行执行保证同一时刻至多一个在途请求。
     * </p>
     */
    private final OnGetGeoCoderResultListener mGeoResultListener = new OnGetGeoCoderResultListener() {
        @Override
        public void onGetGeoCodeResult(GeoCodeResult result) {
            GeoRequest request = currentGeoRequest;
            if (null == request || request.isReverse()) return;
            JL_Log.d(tag, "onGetGeoCodeResult", request.describe()
                    + ", error : " + (null == result ? "null" : result.error)
                    + ", location : " + (null == result ? null : result.getLocation()));
            if (isAuthPending(result)) {
                if (retryGeoRequest(request, "auth pending (PERMISSION_UNFINISHED)")) return;
                // 重试用尽，把原始错误透出
                finishGeoRequest();
                request.fail(new NaviError(MapProvider.BAIDU, result.error.ordinal(), result.error.name()));
                return;
            }
            if (isResultNotFound(result)) {
                if (retryGeoRequest(request, "result not found")) return;
                finishGeoRequest();
                request.fail(new NaviError(MapProvider.BAIDU, result.error.ordinal(), result.error.name()));
                return;
            }
            if (null == result) {
                finishGeoRequest();
                request.fail(new NaviError(MapProvider.BAIDU, CODE_LOCAL_FAILURE, "result is null"));
                return;
            }
            // 仅在「请求成功但查无结果」时去掉城市限制重试，避免对鉴权/网络等错误做无谓重试
            boolean noResult = result.error == SearchResult.ERRORNO.NO_ERROR && null == result.getLocation();
            if (noResult && request.allowRetryWithoutCity && !TextUtils.isEmpty(request.city)) {
                JL_Log.w(tag, "onGetGeoCodeResult", "retry geocode without city. name : " + request.name);
                GeoRequest retry = GeoRequest.forGeocode(request.name, "", false, request.geocodeCallback);
                currentGeoRequest = retry;
                dispatchGeoRequest(retry);
                return;
            }
            finishGeoRequest();
            if (result.error != SearchResult.ERRORNO.NO_ERROR) {
                request.fail(new NaviError(MapProvider.BAIDU, result.error.ordinal(), result.error.name()));
                return;
            }
            // 成功但无结果属「查无结果」，走成功回调（point 为 null）
            NaviPoint point = null == result.getLocation() ? null
                    : new NaviPoint(result.getLocation().latitude, result.getLocation().longitude);
            request.succeedGeocode(point);
        }

        @Override
        public void onGetReverseGeoCodeResult(ReverseGeoCodeResult result) {
            GeoRequest request = currentGeoRequest;
            if (null == request || !request.isReverse()) return;
            JL_Log.d(tag, "onGetReverseGeoCodeResult", request.describe()
                    + ", error : " + (null == result ? "null" : result.error));
            if (isAuthPending(result)) {
                if (retryGeoRequest(request, "auth pending (PERMISSION_UNFINISHED)")) return;
                finishGeoRequest();
                request.fail(new NaviError(MapProvider.BAIDU, result.error.ordinal(), result.error.name()));
                return;
            }
            if (isResultNotFound(result)) {
                if (retryGeoRequest(request, "result not found")) return;
                finishGeoRequest();
                request.fail(new NaviError(MapProvider.BAIDU, result.error.ordinal(), result.error.name()));
                return;
            }
            if (null == result) {
                finishGeoRequest();
                request.fail(new NaviError(MapProvider.BAIDU, CODE_LOCAL_FAILURE, "result is null"));
                return;
            }
            if (result.error != SearchResult.ERRORNO.NO_ERROR) {
                finishGeoRequest();
                request.fail(new NaviError(MapProvider.BAIDU, result.error.ordinal(), result.error.name()));
                return;
            }
            // 成功但取不到地名属「查无结果」，走成功回调由调用方回退为坐标文本
            String name = pickRegeoName(result);
            String city = null;
            ReverseGeoCodeResult.AddressComponent detail = result.getAddressDetail();
            if (null != detail) city = detail.city;
            finishGeoRequest();
            request.succeedRegeo(name, city);
        }
    };

    /**
     * locType 是否为定位成功（见 {@link #LOCATE_SUCCESS_TYPES}）
     */
    private static boolean isLocateSuccess(int locType) {
        for (int type : LOCATE_SUCCESS_TYPES) {
            if (type == locType) return true;
        }
        return false;
    }

    /**
     * 组装输入框用的<b>简短地名</b>
     * <p>
     * {@code getAddrStr()} 是完整地址（「中国广东省珠海市香洲区…」），填进起点框又长又没用；
     * 按「POI 语义名 → 位置描述 → 街道+门牌 → 完整地址去掉行政区前缀」依次取第一个可用的：
     * <ol>
     *     <li>{@code getSemaAptag()}：POI 语义名，最像「地点名称」（如「洪湾河畔·丽园」）；</li>
     *     <li>{@code getLocationDescribe()}：位置描述（如「在洪湾河畔·丽园附近」）；</li>
     *     <li>{@code getStreet()}+{@code getStreetNumber()}：街道门牌；</li>
     *     <li>完整地址把国家/省/市/区<b>去掉</b>后的剩余部分。</li>
     * </ol>
     * </p>
     *
     * @param location 定位结果
     * @return 简短地名，null 表示拿不到任何可用信息（调用方用「当前位置」兜底）
     */
    @Nullable
    private static String buildDisplayName(@NonNull BDLocation location) {
        if (!TextUtils.isEmpty(location.getSemaAptag())) {
            return location.getSemaAptag();
        }
        if (!TextUtils.isEmpty(location.getLocationDescribe())) {
            return location.getLocationDescribe();
        }
        final String street = location.getStreet();
        if (!TextUtils.isEmpty(street)) {
            final String number = location.getStreetNumber();
            return TextUtils.isEmpty(number) ? street : street + number;
        }
        return stripAdminPrefix(location.getAddrStr(), location);
    }

    /**
     * 去掉完整地址里的国家/省/市/区前缀（拿不到 POI 名时的兜底）
     */
    @Nullable
    private static String stripAdminPrefix(@Nullable String addr, @NonNull BDLocation location) {
        if (TextUtils.isEmpty(addr)) return null;
        String result = addr;
        for (String part : new String[]{location.getCountry(), location.getProvince(),
                location.getCity(), location.getDistrict()}) {
            if (!TextUtils.isEmpty(part)) {
                result = result.replace(part, "");
            }
        }
        result = result.trim();
        return TextUtils.isEmpty(result) ? addr : result;
    }

    /**
     * 百度定位 SDK 的结果回调
     * <p>
     * 成功时坐标已经是 GCJ-02（请求时指定的 {@code coorType}），地名取自 {@code getAddrStr()}。
     * 失败时把 locType 与官方描述一起打出来——常见失败：AK 没开通定位服务
     * （{@code TypeServerCheckKeyError}）、无定位权限（{@code TYPE_NO_PERMISSION_LOCATION_FAIL}）、
     * 系统定位开关没开（{@code TYPE_CLOSE_LOCATION_SERVICE_SWITCH_FAIL}）。
     * </p>
     * <p>
     * ⚠️ 回调统一再 post 到主线程：调用方（Fragment）会直接改 View。
     * </p>
     */
    private final BDAbstractLocationListener mBaiduLocateListener = new BDAbstractLocationListener() {
        @Override
        public void onReceiveLocation(BDLocation location) {
            if (null == location) return;
            final int locType = location.getLocType();
            final String addr = location.getAddrStr();
            final String displayName = buildDisplayName(location);
            JL_Log.d(tag, "onReceiveLocation", "locType : " + locType
                    + ", desc : " + location.getLocTypeDescription()
                    + ", coorType : " + location.getCoorType()
                    + ", point : " + location.getLatitude() + "," + location.getLongitude()
                    + ", city : " + location.getCity()
                    + ", displayName : " + displayName
                    + ", semaAptag : " + location.getSemaAptag()
                    + ", describe : " + location.getLocationDescribe()
                    + ", addr : " + addr);
            stopBaiduLocate();
            final OnLocateCallback cb = pendingLocateCallback;
            pendingLocateCallback = null;
            if (null == cb) return;
            if (!isLocateSuccess(locType)) {
                final String message = "baidu locate failed. locType : " + locType
                        + ", desc : " + location.getLocTypeDescription();
                handler.post(() -> cb.onError(new NaviError(MapProvider.BAIDU, CODE_LOCAL_FAILURE, message)));
                return;
            }
            // 坐标已是 GCJ-02，不能再走系统定位那套 WGS84→GCJ02 换算
            final NaviPoint point = new NaviPoint(location.getLatitude(), location.getLongitude());
            final String city = location.getCity();
            handler.post(() -> cb.onLocateResult(point, displayName, city));
        }

        @Override
        public void onLocDiagnosticMessage(int locType, int diagnosticType, String message) {
            // 定位失败时 SDK 会给诊断建议（如「请打开系统定位开关」），打出来省得猜
            JL_Log.w(tag, "onLocDiagnosticMessage", "locType : " + locType
                    + ", diagnosticType : " + diagnosticType + ", message : " + message);
        }
    };

    /**
     * 定位回调
     */
    private final LocationListener mLocateListener = new LocationListener() {
        @Override
        public void onLocationChanged(Location location) {
            if (null == location) return;
            onLocated(location);
        }

        @Override
        public void onStatusChanged(String provider, int status, Bundle extras) {
        }

        @Override
        public void onProviderEnabled(String provider) {
        }

        @Override
        public void onProviderDisabled(String provider) {
        }
    };

    /**
     * 输入联想回调：分发到当前待处理的请求
     */
    private final OnGetSuggestionResultListener mSuggestionListener = result -> {
        OnSuggestionCallback callback = pendingSuggestionCallback;
        pendingSuggestionCallback = null;
        int size = null == result || null == result.getAllSuggestions()
                ? -1 : result.getAllSuggestions().size();
        JL_Log.d(tag, "onGetSuggestionResult", "error : " + (null == result ? "null" : result.error)
                + ", size : " + size);
        if (null == callback) return;
        if (null == result) {
            callback.onError(new NaviError(MapProvider.BAIDU, CODE_LOCAL_FAILURE, "result is null"));
            return;
        }
        if (result.error != SearchResult.ERRORNO.NO_ERROR) {
            callback.onError(new NaviError(MapProvider.BAIDU, result.error.ordinal(), result.error.name()));
            return;
        }
        List<NaviSuggestion> suggestions = new ArrayList<>();
        List<SuggestionResult.SuggestionInfo> infos = result.getAllSuggestions();
        if (null != infos) {
            for (SuggestionResult.SuggestionInfo info : infos) {
                if (null == info || TextUtils.isEmpty(info.key)) continue;
                suggestions.add(new NaviSuggestion(info.key, info.district,
                        null == info.pt ? null : new NaviPoint(info.pt.latitude, info.pt.longitude)));
            }
        }
        callback.onSuggestionResult(suggestions);
    };

    /**
     * 反向地理编码内部回调
     * <p>
     * 需要同时承载成功与失败，因此不用 {@code BiConsumer}。
     * </p>
     */
    private interface OnRegeoInternalCallback {
        /**
         * @param name 地名，null 表示查无结果
         * @param city 城市，可能为空
         */
        void onResult(@Nullable String name, @Nullable String city);

        /**
         * @param error 平台 + 错误码 + 描述
         */
        void onError(@NonNull NaviError error);
    }

    /**
     * 一次地理编码请求（正向或反向）
     * <p>
     * 承载参数与回调，并记录已重试次数。除「鉴权未完成」重试外的字段都不可变，
     * 重试时用 {@link #nextAttempt()} 生成新对象，避免复用同一实例导致状态混乱。
     * </p>
     */
    private static class GeoRequest {

        /**
         * 正向地理编码：地名（反向时为 null）
         */
        private final String name;
        /**
         * 正向地理编码：城市限制，空串表示不限（反向时为 null）
         */
        private final String city;
        /**
         * 正向地理编码：查无结果时是否允许去掉城市限制再试一次
         */
        private final boolean allowRetryWithoutCity;
        /**
         * 反向地理编码：坐标（正向时为 null）
         */
        private final NaviPoint point;
        /**
         * 已重试次数（只统计「鉴权未完成」重试）
         */
        private final int attempt;
        /**
         * 正向回调（反向时为 null）
         */
        private final OnGeocodeCallback geocodeCallback;
        /**
         * 反向回调（正向时为 null）
         */
        private final OnRegeoInternalCallback regeoCallback;

        private GeoRequest(@Nullable String name, @Nullable String city, boolean allowRetryWithoutCity,
                           @Nullable NaviPoint point, int attempt,
                           @Nullable OnGeocodeCallback geocodeCallback,
                           @Nullable OnRegeoInternalCallback regeoCallback) {
            this.name = name;
            this.city = city;
            this.allowRetryWithoutCity = allowRetryWithoutCity;
            this.point = point;
            this.attempt = attempt;
            this.geocodeCallback = geocodeCallback;
            this.regeoCallback = regeoCallback;
        }

        @NonNull
        static GeoRequest forGeocode(@NonNull String name, @NonNull String city, boolean allowRetryWithoutCity,
                                     @NonNull OnGeocodeCallback callback) {
            return new GeoRequest(name, city, allowRetryWithoutCity, null, 0, callback, null);
        }

        @NonNull
        static GeoRequest forReverseGeocode(@NonNull NaviPoint point,
                                            @NonNull OnRegeoInternalCallback callback) {
            return new GeoRequest(null, null, false, point, 0, null, callback);
        }

        boolean isReverse() {
            return null != point;
        }

        /**
         * 生成「重试一次」的新请求（已重试次数 +1）
         */
        @NonNull
        GeoRequest nextAttempt() {
            return new GeoRequest(name, city, allowRetryWithoutCity, point, attempt + 1,
                    geocodeCallback, regeoCallback);
        }

        void succeedGeocode(@Nullable NaviPoint result) {
            if (null != geocodeCallback) geocodeCallback.onGeocodeResult(result);
        }

        void succeedRegeo(@Nullable String name, @Nullable String city) {
            if (null != regeoCallback) regeoCallback.onResult(name, city);
        }

        void fail(@NonNull NaviError error) {
            if (null != geocodeCallback) {
                geocodeCallback.onError(error);
            } else if (null != regeoCallback) {
                regeoCallback.onError(error);
            }
        }

        @NonNull
        String describe() {
            return isReverse()
                    ? ("reverseGeocode point : " + point + ", attempt : " + attempt)
                    : ("geocode name : " + name + ", city : " + city + ", attempt : " + attempt);
        }
    }
}
