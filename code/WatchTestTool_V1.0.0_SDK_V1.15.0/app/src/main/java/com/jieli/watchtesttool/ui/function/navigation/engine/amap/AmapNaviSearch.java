package com.jieli.watchtesttool.ui.function.navigation.engine.amap;

import android.content.Context;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.amap.api.location.AMapLocation;
import com.amap.api.location.AMapLocationClient;
import com.amap.api.location.AMapLocationClientOption;
import com.amap.api.location.AMapLocationListener;
import com.amap.api.services.core.AMapException;
import com.amap.api.services.core.LatLonPoint;
import com.amap.api.services.core.PoiItem;
import com.amap.api.services.geocoder.AoiItem;
import com.amap.api.services.geocoder.GeocodeAddress;
import com.amap.api.services.geocoder.GeocodeQuery;
import com.amap.api.services.geocoder.GeocodeResult;
import com.amap.api.services.geocoder.GeocodeSearch;
import com.amap.api.services.geocoder.RegeocodeAddress;
import com.amap.api.services.geocoder.RegeocodeQuery;
import com.amap.api.services.geocoder.RegeocodeResult;
import com.amap.api.services.geocoder.RegeocodeRoad;
import com.amap.api.services.help.Inputtips;
import com.amap.api.services.help.InputtipsQuery;
import com.amap.api.services.help.Tip;
import com.jieli.jl_rcsp.util.JL_Log;
import com.jieli.watchtesttool.WatchApplication;
import com.jieli.watchtesttool.ui.function.navigation.engine.INaviSearch;
import com.jieli.watchtesttool.ui.function.navigation.model.MapProvider;
import com.jieli.watchtesttool.ui.function.navigation.model.NaviError;
import com.jieli.watchtesttool.ui.function.navigation.model.NaviPoint;
import com.jieli.watchtesttool.ui.function.navigation.model.NaviSuggestion;

import java.util.ArrayList;
import java.util.List;

/**
 * AmapNaviSearch
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/10/08
 * note: 高德搜索/定位实现
 * <p>
 * 高德的地理编码是「一个实例一个监听器」的模型，而调用方会并发发起起点与终点两次解析，
 * 因此这里每次请求都新建一个 {@link GeocodeSearch}（SDK 未提供 destroy，实例本身很轻量），
 * 用实例来区分请求归属，避免依赖请求词匹配；同时用一次性标记防止 SDK 重复回调。
 * </p>
 */
public class AmapNaviSearch implements INaviSearch {

    /**
     * 反向地理编码搜索半径（m）
     */
    private static final int REVERSE_GEOCODE_RADIUS = 200;

    /**
     * 本地失败（非 SDK 错误码，如实例创建失败/调用抛异常）时使用的错误码
     */
    private static final int CODE_LOCAL_FAILURE = -1;

    /**
     * 日志标签
     */
    private final String tag = getClass().getSimpleName();

    /**
     * 输入联想
     */
    private Inputtips mInputTips;
    /**
     * 单次定位客户端
     */
    private AMapLocationClient mLocationClient;
    /**
     * 待回调的输入联想请求
     */
    private OnSuggestionCallback pendingSuggestionCallback;
    /**
     * 待回调的定位请求
     */
    private OnLocateCallback pendingLocateCallback;

    @Override
    public void init() {
        Context context = getContext();
        try {
            mInputTips = new Inputtips(context, mInputtipsListener);
        } catch (AMapException e) {
            mInputTips = null;
            JL_Log.e(tag, "init", "Inputtips init failed. " + e);
        }
        JL_Log.d(tag, "init", "inputTips : " + (null != mInputTips));
    }

    @Override
    public void destroy() {
        mInputTips = null;
        pendingSuggestionCallback = null;
        pendingLocateCallback = null;
        if (null != mLocationClient) {
            mLocationClient.onDestroy();
            mLocationClient = null;
        }
    }

    @Override
    public void geocode(@NonNull String name, @Nullable String city, @NonNull OnGeocodeCallback callback) {
        requestGeocode(name, null == city ? "" : city, true, callback);
    }

    @Override
    public void reverseGeocode(@NonNull NaviPoint point, @NonNull OnRegeoCallback callback) {
        GeocodeSearch search = createGeocodeSearch();
        if (null == search) {
            callback.onError(new NaviError(MapProvider.AMAP, CODE_LOCAL_FAILURE, "GeocodeSearch init failed"));
            return;
        }
        // 防止 SDK 重复回调导致同一次请求被处理两次
        final boolean[] finished = {false};
        search.setOnGeocodeSearchListener(new GeocodeSearch.OnGeocodeSearchListener() {
            @Override
            public void onGeocodeSearched(GeocodeResult result, int rCode) {
            }

            @Override
            public void onRegeocodeSearched(RegeocodeResult result, int rCode) {
                if (finished[0]) return;
                finished[0] = true;
                JL_Log.d(tag, "onRegeocodeSearched", "point : " + point
                        + ", rCode : " + rCode + "(" + describeAmapCode(rCode) + ")"
                        + ", hasResult : " + (null != result));
                if (rCode != AMapException.CODE_AMAP_SUCCESS) {
                    callback.onError(new NaviError(MapProvider.AMAP, rCode, describeAmapCode(rCode)));
                    return;
                }
                // 成功但取不到地名属「查无结果」，走成功回调由调用方回退为坐标文本
                String name = null == result ? null : pickRegeocodeName(result.getRegeocodeAddress());
                callback.onRegeoResult(name);
            }
        });
        try {
            LatLonPoint latLonPoint = new LatLonPoint(point.getLatitude(), point.getLongitude());
            search.getFromLocationAsyn(new RegeocodeQuery(latLonPoint, REVERSE_GEOCODE_RADIUS,
                    GeocodeSearch.AMAP));
        } catch (Exception e) {
            JL_Log.e(tag, "reverseGeocode", "Reverse geocode failed. point : " + point + ", " + e);
            if (!finished[0]) {
                finished[0] = true;
                callback.onError(new NaviError(MapProvider.AMAP, CODE_LOCAL_FAILURE, String.valueOf(e)));
            }
        }
    }

    @Override
    public void requestSuggestion(@NonNull String keyword, @Nullable String city,
                                  @NonNull OnSuggestionCallback callback) {
        if (null == mInputTips) {
            callback.onError(new NaviError(MapProvider.AMAP, CODE_LOCAL_FAILURE, "Inputtips is not available"));
            return;
        }
        pendingSuggestionCallback = callback;
        try {
            InputtipsQuery query = new InputtipsQuery(keyword, null == city ? "" : city);
            query.setCityLimit(false);
            mInputTips.setQuery(query);
            mInputTips.requestInputtipsAsyn();
        } catch (Exception e) {
            JL_Log.e(tag, "requestSuggestion", "request inputtips failed. keyword : " + keyword + ", " + e);
            pendingSuggestionCallback = null;
            callback.onError(new NaviError(MapProvider.AMAP, CODE_LOCAL_FAILURE, String.valueOf(e)));
        }
    }

    @Override
    public void locate(@NonNull OnLocateCallback callback) {
        pendingLocateCallback = callback;
        try {
            if (null == mLocationClient) {
                AMapLocationClientOption option = new AMapLocationClientOption();
                option.setLocationMode(AMapLocationClientOption.AMapLocationMode.Hight_Accuracy);
                option.setOnceLocation(true);
                option.setNeedAddress(true);
                mLocationClient = new AMapLocationClient(getContext());
                mLocationClient.setLocationOption(option);
                mLocationClient.setLocationListener(mLocationListener);
            }
            JL_Log.d(tag, "locate", "start location.");
            mLocationClient.startLocation();
        } catch (Exception e) {
            JL_Log.e(tag, "locate", "start location failed. " + e);
            pendingLocateCallback = null;
            callback.onError(new NaviError(MapProvider.AMAP, CODE_LOCAL_FAILURE, String.valueOf(e)));
        }
    }

    /**
     * 发起地名解析请求，必要时去掉城市限制重试一次
     *
     * @param name       地名
     * @param city       城市限制
     * @param allowRetry 是否允许去掉城市限制重试
     * @param callback   结果回调
     */
    private void requestGeocode(@NonNull String name, @NonNull String city, boolean allowRetry,
                                @NonNull OnGeocodeCallback callback) {
        JL_Log.d(tag, "requestGeocode", "name : " + name + ", city : " + city
                + ", allowRetry : " + allowRetry);
        GeocodeSearch search = createGeocodeSearch();
        if (null == search) {
            callback.onError(new NaviError(MapProvider.AMAP, CODE_LOCAL_FAILURE, "GeocodeSearch init failed"));
            return;
        }
        // 防止 SDK 重复回调导致同一次请求被处理两次
        final boolean[] finished = {false};
        search.setOnGeocodeSearchListener(new GeocodeSearch.OnGeocodeSearchListener() {
            @Override
            public void onRegeocodeSearched(RegeocodeResult result, int rCode) {
            }

            @Override
            public void onGeocodeSearched(GeocodeResult result, int rCode) {
                if (finished[0]) return;
                finished[0] = true;
                int addressCount = null == result || null == result.getGeocodeAddressList()
                        ? 0 : result.getGeocodeAddressList().size();
                JL_Log.d(tag, "onGeocodeSearched", "name : " + name
                        + ", rCode : " + rCode + "(" + describeAmapCode(rCode) + ")"
                        + ", addressCount : " + addressCount);
                if (rCode == AMapException.CODE_AMAP_SUCCESS && addressCount == 0
                        && allowRetry && !TextUtils.isEmpty(city)) {
                    // 带城市限制查不到结果时，去掉城市限制重试一次
                    JL_Log.w(tag, "onGeocodeSearched", "Retry geocode without city. name : " + name);
                    requestGeocode(name, "", false, callback);
                    return;
                }
                if (rCode != AMapException.CODE_AMAP_SUCCESS) {
                    callback.onError(new NaviError(MapProvider.AMAP, rCode, describeAmapCode(rCode)));
                    return;
                }
                // 成功但无结果属「查无结果」，走成功回调（point 为 null）
                callback.onGeocodeResult(extractPoint(result));
            }
        });
        search.getFromLocationNameAsyn(new GeocodeQuery(name, city));
    }

    /**
     * 新建一个地理编码实例
     *
     * @return 实例，创建失败返回 null
     */
    @Nullable
    private GeocodeSearch createGeocodeSearch() {
        try {
            return new GeocodeSearch(getContext());
        } catch (AMapException e) {
            JL_Log.e(tag, "createGeocodeSearch", "GeocodeSearch init failed. " + e);
            return null;
        }
    }

    /**
     * 从解析结果中取第一个坐标
     */
    @Nullable
    private static NaviPoint extractPoint(@Nullable GeocodeResult result) {
        if (null == result) return null;
        List<GeocodeAddress> list = result.getGeocodeAddressList();
        if (null == list || list.isEmpty()) return null;
        GeocodeAddress address = list.get(0);
        if (null == address || null == address.getLatLonPoint()) return null;
        return new NaviPoint(address.getLatLonPoint().getLatitude(),
                address.getLatLonPoint().getLongitude());
    }

    /**
     * 从反向地理编码结果中挑选更短的地名（优先POI，其次AOI，再次道路，最后完整地址）
     */
    @Nullable
    private static String pickRegeocodeName(@Nullable RegeocodeAddress address) {
        if (null == address) return null;
        List<PoiItem> pois = address.getPois();
        if (null != pois && !pois.isEmpty() && !TextUtils.isEmpty(pois.get(0).getTitle())) {
            return pois.get(0).getTitle();
        }
        List<AoiItem> aois = address.getAois();
        if (null != aois && !aois.isEmpty() && !TextUtils.isEmpty(aois.get(0).getAoiName())) {
            return aois.get(0).getAoiName();
        }
        List<RegeocodeRoad> roads = address.getRoads();
        if (null != roads && !roads.isEmpty() && !TextUtils.isEmpty(roads.get(0).getName())) {
            return roads.get(0).getName();
        }
        return address.getFormatAddress();
    }

    /**
     * 从定位结果中挑选可读的地名（优先POI/AOI，其次地址，最后坐标）
     */
    @NonNull
    private static String pickLocationName(@NonNull AMapLocation location) {
        if (!TextUtils.isEmpty(location.getPoiName())) return location.getPoiName();
        if (!TextUtils.isEmpty(location.getAoiName())) return location.getAoiName();
        if (!TextUtils.isEmpty(location.getAddress())) return location.getAddress();
        return new NaviPoint(location.getLatitude(), location.getLongitude()).toString();
    }

    /**
     * 高德搜索错误码描述（直接取SDK常量，便于日志定位问题）
     *
     * @param code 错误码
     * @return 错误码描述，未知错误码返回 "未知错误码"
     */
    private static String describeAmapCode(int code) {
        switch (code) {
            case AMapException.CODE_AMAP_SUCCESS:
                return "成功";
            case AMapException.CODE_AMAP_SIGNATURE_ERROR:
                return AMapException.AMAP_SIGNATURE_ERROR;
            case AMapException.CODE_AMAP_INVALID_USER_KEY:
                return AMapException.AMAP_INVALID_USER_KEY;
            case AMapException.CODE_AMAP_SERVICE_NOT_AVAILBALE:
                return AMapException.AMAP_SERVICE_NOT_AVAILBALE;
            case AMapException.CODE_AMAP_DAILY_QUERY_OVER_LIMIT:
                return AMapException.AMAP_DAILY_QUERY_OVER_LIMIT;
            case AMapException.CODE_AMAP_ACCESS_TOO_FREQUENT:
                return AMapException.AMAP_ACCESS_TOO_FREQUENT;
            case AMapException.CODE_AMAP_INVALID_USER_IP:
                return AMapException.AMAP_INVALID_USER_IP;
            case AMapException.CODE_AMAP_INVALID_USER_DOMAIN:
                return AMapException.AMAP_INVALID_USER_DOMAIN;
            case AMapException.CODE_AMAP_INVALID_USER_SCODE:
                return AMapException.AMAP_INVALID_USER_SCODE;
            case AMapException.CODE_AMAP_USERKEY_PLAT_NOMATCH:
                return AMapException.AMAP_USERKEY_PLAT_NOMATCH;
            case AMapException.CODE_AMAP_IP_QUERY_OVER_LIMIT:
                return AMapException.AMAP_IP_QUERY_OVER_LIMIT;
            case AMapException.CODE_AMAP_NOT_SUPPORT_HTTPS:
                return AMapException.AMAP_NOT_SUPPORT_HTTPS;
            case AMapException.CODE_AMAP_INSUFFICIENT_PRIVILEGES:
                return AMapException.AMAP_INSUFFICIENT_PRIVILEGES;
            case AMapException.CODE_AMAP_USER_KEY_RECYCLED:
                return AMapException.AMAP_USER_KEY_RECYCLED;
            case AMapException.CODE_AMAP_ENGINE_RESPONSE_ERROR:
                return AMapException.AMAP_ENGINE_RESPONSE_ERROR;
            case AMapException.CODE_AMAP_ENGINE_RESPONSE_DATA_ERROR:
                return AMapException.AMAP_ENGINE_RESPONSE_DATA_ERROR;
            case AMapException.CODE_AMAP_ENGINE_CONNECT_TIMEOUT:
                return AMapException.AMAP_ENGINE_CONNECT_TIMEOUT;
            case AMapException.CODE_AMAP_ENGINE_RETURN_TIMEOUT:
                return AMapException.AMAP_ENGINE_RETURN_TIMEOUT;
            case AMapException.CODE_AMAP_SERVICE_INVALID_PARAMS:
                return AMapException.AMAP_SERVICE_INVALID_PARAMS;
            case AMapException.CODE_AMAP_SERVICE_MISSING_REQUIRED_PARAMS:
                return AMapException.AMAP_SERVICE_MISSING_REQUIRED_PARAMS;
            case AMapException.CODE_AMAP_SERVICE_ILLEGAL_REQUEST:
                return AMapException.AMAP_SERVICE_ILLEGAL_REQUEST;
            case AMapException.CODE_AMAP_SERVICE_UNKNOWN_ERROR:
                return AMapException.AMAP_SERVICE_UNKNOWN_ERROR;
            case AMapException.CODE_AMAP_CLIENT_ERRORCODE_MISSSING:
                return AMapException.AMAP_CLIENT_ERRORCODE_MISSSING;
            case AMapException.CODE_AMAP_CLIENT_ERROR_PROTOCOL:
                return AMapException.AMAP_CLIENT_ERROR_PROTOCOL;
            case AMapException.CODE_AMAP_CLIENT_SOCKET_TIMEOUT_EXCEPTION:
                return AMapException.AMAP_CLIENT_SOCKET_TIMEOUT_EXCEPTION;
            case AMapException.CODE_AMAP_CLIENT_URL_EXCEPTION:
                return AMapException.AMAP_CLIENT_URL_EXCEPTION;
            case AMapException.CODE_AMAP_CLIENT_UNKNOWHOST_EXCEPTION:
                return AMapException.AMAP_CLIENT_UNKNOWHOST_EXCEPTION;
            case AMapException.CODE_AMAP_CLIENT_NETWORK_EXCEPTION:
                return AMapException.AMAP_CLIENT_NETWORK_EXCEPTION;
            case AMapException.CODE_AMAP_CLIENT_UNKNOWN_ERROR:
                return AMapException.AMAP_CLIENT_UNKNOWN_ERROR;
            case AMapException.CODE_AMAP_CLIENT_INVALID_PARAMETER:
                return AMapException.AMAP_CLIENT_INVALID_PARAMETER;
            case AMapException.CODE_AMAP_CLIENT_IO_EXCEPTION:
                return AMapException.AMAP_CLIENT_IO_EXCEPTION;
            case AMapException.CODE_AMAP_CLIENT_NULLPOINT_EXCEPTION:
                return AMapException.AMAP_CLIENT_NULLPOINT_EXCEPTION;
            case AMapException.CODE_AMAP_SERVICE_TABLEID_NOT_EXIST:
                return AMapException.AMAP_SERVICE_TABLEID_NOT_EXIST;
            case AMapException.CODE_AMAP_ID_NOT_EXIST:
                return AMapException.AMAP_ID_NOT_EXIST;
            case AMapException.CODE_AMAP_SERVICE_MAINTENANCE:
                return AMapException.AMAP_SERVICE_MAINTENANCE;
            case AMapException.CODE_AMAP_ENGINE_TABLEID_NOT_EXIST:
                return AMapException.AMAP_ENGINE_TABLEID_NOT_EXIST;
            default:
                return "未知错误码";
        }
    }

    private static Context getContext() {
        return WatchApplication.getWatchApplication().getApplicationContext();
    }

    /**
     * 输入联想回调：分发到当前待处理的请求
     */
    private final Inputtips.InputtipsListener mInputtipsListener = (tipList, rCode) -> {
        JL_Log.d(tag, "onInputtips", "rCode : " + rCode + "(" + describeAmapCode(rCode) + ")"
                + ", size : " + (null == tipList ? -1 : tipList.size()));
        OnSuggestionCallback callback = pendingSuggestionCallback;
        pendingSuggestionCallback = null;
        if (null == callback) return;
        if (rCode != AMapException.CODE_AMAP_SUCCESS) {
            callback.onError(new NaviError(MapProvider.AMAP, rCode, describeAmapCode(rCode)));
            return;
        }
        List<NaviSuggestion> suggestions = new ArrayList<>();
        if (null != tipList) {
            for (Tip tip : tipList) {
                if (null == tip || TextUtils.isEmpty(tip.getName())) continue;
                LatLonPoint point = tip.getPoint();
                suggestions.add(new NaviSuggestion(tip.getName(), tip.getDistrict(),
                        null == point ? null : new NaviPoint(point.getLatitude(), point.getLongitude())));
            }
        }
        callback.onSuggestionResult(suggestions);
    };

    /**
     * 定位回调：分发到当前待处理的请求
     */
    private final AMapLocationListener mLocationListener = location -> {
        OnLocateCallback callback = pendingLocateCallback;
        pendingLocateCallback = null;
        if (null == callback) return;
        if (null == location) {
            JL_Log.e(tag, "onLocationChanged", "Location failed. location is null");
            callback.onError(new NaviError(MapProvider.AMAP, CODE_LOCAL_FAILURE, "location is null"));
            return;
        }
        if (location.getErrorCode() != AMapLocation.LOCATION_SUCCESS) {
            JL_Log.e(tag, "onLocationChanged", "Location failed. errorCode : " + location.getErrorCode()
                    + ", errorInfo : " + location.getErrorInfo());
            callback.onError(new NaviError(MapProvider.AMAP, location.getErrorCode(),
                    String.valueOf(location.getErrorInfo())));
            return;
        }
        NaviPoint point = new NaviPoint(location.getLatitude(), location.getLongitude());
        String name = pickLocationName(location);
        JL_Log.d(tag, "onLocationChanged", "city : " + location.getCity() + ", name : " + name
                + ", point : " + point + ", poiName : " + location.getPoiName()
                + ", aoiName : " + location.getAoiName() + ", address : " + location.getAddress());
        callback.onLocateResult(point, name, location.getCity());
    };
}
