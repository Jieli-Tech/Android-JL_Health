package com.jieli.healthaide.tool.watch;

import androidx.annotation.NonNull;

import com.jieli.healthaide.util.HttpErrorUtil;
import com.jieli.jl_health_http.HttpClient;
import com.jieli.jl_health_http.HttpConstant;
import com.jieli.jl_health_http.api.WatchApi;
import com.jieli.jl_health_http.model.OtaFileMsg;
import com.jieli.jl_health_http.model.WatchConfigure;
import com.jieli.jl_health_http.model.WatchFileList;
import com.jieli.jl_health_http.model.WatchFileMsg;
import com.jieli.jl_health_http.model.WatchProduct;
import com.jieli.jl_health_http.model.param.DialParam;
import com.jieli.jl_health_http.model.param.WatchFileListParam;
import com.jieli.jl_health_http.model.response.BaseResponse;
import com.jieli.jl_health_http.model.response.OtaFileMsgResponse;
import com.jieli.jl_health_http.model.response.WatchFileListResponse;
import com.jieli.jl_health_http.model.response.WatchFileResponse;
import com.jieli.jl_health_http.model.watch.ALiPayMsg;
import com.jieli.jl_health_http.model.watch.DialPayRecordList;
import com.jieli.jl_health_http.tool.WriteDataToFileTask;
import com.jieli.jl_rcsp.constant.WatchError;
import com.jieli.jl_rcsp.model.device.DeviceInfo;
import com.jieli.jl_rcsp.util.JL_Log;

import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 表盘服务器缓存器
 * @since 2021/4/30
 */
public class WatchServerCacheHelper {
    private static final String TAG = WatchServerCacheHelper.class.getSimpleName();

    /**
     * 缓存有效期。超过有效期后重新向服务器请求，
     * 避免服务端更新了产品信息或表盘缩略图后APP一直显示旧数据
     */
    private static final long CACHE_VALID_TIME = 5 * 60 * 1000L;

    private static volatile WatchServerCacheHelper instance;
    private final WatchApi mWatchApi = HttpClient.createWatchApi();
    private final Map<String, WatchProduct> watchProductMap = new HashMap<>(); //缓存手表产品信息
    private final Map<String, WatchFileMsg> watchFileMap = new HashMap<>();    //缓存设备表盘列表信息
    private final Map<String, Long> cacheTimeMap = new HashMap<>();            //缓存写入时间
    private final Map<String, List<IWatchHttpCallback<WatchProduct>>> requestingProducts = new HashMap<>(); //进行中的产品信息请求

    private final ExecutorService mExecutorService = Executors.newSingleThreadExecutor();

    public static final int ERR_INVALID_PARAMETER = WatchError.ERR_INVALID_PARAMETER;     //无效参数

    public static final int ERR_REMOTE_NOT_CONNECT = WatchError.ERR_REMOTE_NOT_CONNECT;   //远端未连接

    public static final int ERR_HTTP_BAD_CODE = 0x8001;         //网络错误码
    public static final int ERR_HTTP_FORMAT = 0x8002;           //网络数据异常
    public static final int ERR_HTTP_EXCEPTION = 0x8003;        //网络异常
    public static final int ERR_BAD_RESPONSE = 0x8004;          //错误回复
    public static final int ERR_NOT_PATH = 0x8005;              //没有对应路径
    public static final int ERR_THREAD_POOL_SHUTDOWN = 0x8006;  //线程池已关闭
    public static final int ERR_NOT_SUPPORT_WAY = 0x8007;       //不支持的支付方式
    public static final int ERR_DIAL_PAYMENT = 0x8008;          //表盘已支付
    public static final int ERR_LOAD_FINISH = 0x8009;          //加载内容完成
    public static final int ERR_NOT_SUPPORT_VERSION = 0x800A;  //不支持的版本


    //    public static final boolean USE_SHOP_API = false;  //是否使用支付宝功能  用isSupportDialPayment()代替
    public static final boolean IS_SAND_BOX = false;   //是否沙盒支付模式


    /**
     * 判断错误码是否来自服务器交互层
     * <p>这类错误由HTTP请求或者数据解析产生，与设备状态无关，设备本身没有问题</p>
     *
     * @param code int 错误码
     * @return boolean true表示服务器交互异常
     */
    public static boolean isServerError(int code) {
        return code >= ERR_HTTP_BAD_CODE && code <= ERR_NOT_SUPPORT_VERSION;
    }

    public static WatchServerCacheHelper getInstance() {
        if (null == instance) {
            synchronized (WatchServerCacheHelper.class) {
                if (null == instance) {
                    instance = new WatchServerCacheHelper();
                }
            }
        }
        return instance;
    }

    public void destroy() {
        clearCache();
        if (mExecutorService != null && !mExecutorService.isShutdown()) {
            mExecutorService.shutdownNow();
        }
        instance = null;
    }

    public void cleanWatchFileCache() {
        //同时清掉对应的时间戳，避免残留时间戳让新缓存被误判为有效
        for (String key : watchFileMap.keySet()) {
            cacheTimeMap.remove(key);
        }
        watchFileMap.clear();
    }

    public void clearCache() {
        cleanWatchFileCache();
        watchProductMap.clear();
        cacheTimeMap.clear();
    }

    public WatchProduct getCacheWatchProduct(int uid, int pid) {
        return watchProductMap.get(getWatchProductKey(uid, pid));
    }

    /**
     * 判断产品信息缓存是否已过期
     *
     * @param uid int 客户ID
     * @param pid int 产品ID
     * @return boolean true表示已过期
     */
    public boolean isWatchProductCacheExpired(int uid, int pid) {
        return !isCacheValid(getWatchProductKey(uid, pid));
    }

    public WatchConfigure getCacheWatchConfigure(int uid, int pid) {
        WatchProduct product = getCacheWatchProduct(uid, pid);
        if (null == product) return null;
        return product.getWatchConfigure();
    }

    public boolean isSupportOnlineOTA(WatchManager manager) {
        if (null == manager) return false;
        DeviceInfo deviceInfo = manager.getDeviceInfo();
        if (null == deviceInfo) return false;
        return isSupportOnlineOTA(deviceInfo.getUid(), deviceInfo.getPid());
    }

    public boolean isSupportOnlineOTA(int uid, int pid) {
        WatchConfigure configure = getCacheWatchConfigure(uid, pid);
        if (null == configure || null == configure.getSupport_ota()) return false;
        return configure.getSupport_ota();
    }

    public boolean isSupportDialPayment(WatchManager manager) {
        if (null == manager) return false;
        DeviceInfo deviceInfo = manager.getDeviceInfo();
        if (null == deviceInfo) return false;
        WatchConfigure configure = getCacheWatchConfigure(deviceInfo.getUid(), deviceInfo.getPid());
        if (null == configure || null == configure.getSupport_dial_payment()) return false;
        return configure.getSupport_dial_payment();
    }

    /**
     * 获取缓存的表盘信息。返回值可能已过期，
     * 是否重新请求由 {@link #isWatchFileCacheExpired(WatchManager, String)} 判断
     *
     * @param manager WatchManager 手表管理器
     * @param uuid    String 表盘UUID
     * @return WatchFileMsg 表盘信息
     */
    public WatchFileMsg getCacheWatchServerMsg(WatchManager manager, String uuid) {
        if (null == uuid) return null;
        return watchFileMap.get(getWatchFileKey(manager, uuid));
    }

    /**
     * 判断表盘信息缓存是否已过期
     *
     * @param manager WatchManager 手表管理器
     * @param uuid    String 表盘UUID
     * @return boolean true表示已过期
     */
    public boolean isWatchFileCacheExpired(WatchManager manager, String uuid) {
        if (null == uuid) return true;
        return !isCacheValid(getWatchFileKey(manager, uuid));
    }

    public void getWatchProductMsg(int uid, int pid, final IWatchHttpCallback<WatchProduct> callback) {
        WatchProduct product = getCacheWatchProduct(uid, pid);
        if (null != product && !isWatchProductCacheExpired(uid, pid)) {
            callbackSuccess(callback, product);
            return;
        }
        requestWatchProduct(getWatchProductKey(uid, pid), uid, pid, callback);
    }

    /**
     * 请求手表产品信息。
     * 同一产品只允许一个进行中的请求，其余调用者挂起等待该请求的结果
     *
     * @param key      String 缓存键
     * @param uid      int 客户ID
     * @param pid      int 产品ID
     * @param callback IWatchHttpCallback 回调
     */
    private void requestWatchProduct(String key, int uid, int pid, final IWatchHttpCallback<WatchProduct> callback) {
        synchronized (requestingProducts) {
            if (requestingProducts.containsKey(key)) {
                //已有相同请求在进行中，挂起等待结果
                if (null != callback) {
                    requestingProducts.get(key).add(callback);
                }
                return;
            }
            requestingProducts.put(key, new ArrayList<>());
            if (null != callback) {
                requestingProducts.get(key).add(callback);
            }
        }
        mWatchApi.queryWatchProductInfo(pid, uid).enqueue(new WatchHttpCallback<>(new IWatchHttpCallback<WatchProduct>() {
            @Override
            public void onSuccess(WatchProduct result) {
                if (null != result) {
                    String cacheKey = getWatchProductKey(result.getVid(), result.getPid());
                    watchProductMap.put(cacheKey, result);
                    markCacheTime(cacheKey);
                }
                List<IWatchHttpCallback<WatchProduct>> callbacks = removeRequestingProduct(key);
                for (IWatchHttpCallback<WatchProduct> item : callbacks) {
                    if (null == result) {
                        callbackFailed(item, ERR_HTTP_FORMAT, HttpErrorUtil.getUnknownErrorTips());
                    } else {
                        callbackSuccess(item, result);
                    }
                }
            }

            @Override
            public void onFailed(int code, String message) {
                List<IWatchHttpCallback<WatchProduct>> callbacks = removeRequestingProduct(key);
                for (IWatchHttpCallback<WatchProduct> item : callbacks) {
                    callbackFailed(item, code, message);
                }
            }
        }));
    }

    /**
     * 移除进行中的请求并返回等待中的回调
     *
     * @param key String 缓存键
     * @return List<IWatchHttpCallback<WatchProduct>> 等待中的回调
     */
    private List<IWatchHttpCallback<WatchProduct>> removeRequestingProduct(String key) {
        synchronized (requestingProducts) {
            List<IWatchHttpCallback<WatchProduct>> callbacks = requestingProducts.remove(key);
            return null == callbacks ? new ArrayList<>() : callbacks;
        }
    }

    public void queryWatchInfoByUUID(WatchManager manager, String uuid, IWatchHttpCallback<WatchFileMsg> callback) {
        if (null == uuid) {
            callbackFailed(callback, ERR_INVALID_PARAMETER, "Invalid parameter: uuid");
            return;
        }
        DeviceInfo deviceInfo = manager.getDeviceInfo();
        if (null == deviceInfo) {
            callbackFailed(callback, ERR_REMOTE_NOT_CONNECT, "Device is not connect.");
            return;
        }
        WatchFileMsg watchFile = getCacheWatchServerMsg(manager, uuid);
        if (null != watchFile && !isWatchFileCacheExpired(manager, uuid)) {
            callbackSuccess(callback, watchFile);
            return;
        }
        int uid = deviceInfo.getUid();
        int pid = deviceInfo.getPid();
        String key = getWatchFileKey(uuid, uid, pid);
        if (isSupportDialPayment(manager)) {
//            mWatchApi.getWatchFileByUUID(uuid).enqueue(new WatchFileCallback(uuid, callback));
            mWatchApi.getWatchFileByUUID(uuid, uid, pid).enqueue(new WatchFileCallback(key, callback));
        } else {
            mWatchApi.queryWatchFileByUUID(uuid, uid, pid).enqueue(new WatchFileCallback(key, callback));
//            mWatchApi.queryWatchFileByUUID(uuid).enqueue(new WatchFileCallback(uuid, callback));
        }
    }

    public void queryWatchFileListByPage(WatchManager manager, WatchFileListParam param, final IWatchHttpCallback<WatchFileList> callback) {
        if (null == param) {
            callbackFailed(callback, ERR_INVALID_PARAMETER, "Invalid parameter : WatchFileListParam");
            return;
        }
        if (isSupportDialPayment(manager)) {
            if (!(param instanceof DialParam)) {
                callbackFailed(callback, ERR_INVALID_PARAMETER, "Invalid parameter : DialParam");
                return;
            }
            DialParam dialParam = (DialParam) param;
            if (null == dialParam.getDialID()) {
                callbackFailed(callback, ERR_INVALID_PARAMETER, "Invalid parameter : DialID");
                return;
            }
            mWatchApi.getWatchFileListByPage(dialParam.getDialID(), dialParam.getPage(), dialParam.getSize(), dialParam.isFree())
                    .enqueue(new WatchFileListCallback(manager, callback));
        } else {
            mWatchApi.queryWatchFileList(param).enqueue(new WatchFileListCallback(manager, callback));
        }
    }

    public void queryOtaMsg(int pid, int vid, final IWatchHttpCallback<OtaFileMsg> callback) {
        if (!isSupportOnlineOTA(vid, pid)) {
            callbackFailed(callback, ERR_NOT_SUPPORT_WAY, "Server does not support");
            return;
        }
        mWatchApi.queryOtaMsg(pid, vid).enqueue(new OtaFileCallback(callback));
    }

    public void query4gOtaMessage(int pid, int vid, int networkVid, IWatchHttpCallback<OtaFileMsg> callback) {
        if (!isSupportOnlineOTA(vid, pid)) {
            callbackFailed(callback, ERR_NOT_SUPPORT_WAY, "Server does not support");
            return;
        }
        mWatchApi.query4gOtaMessage(pid, vid, networkVid).enqueue(new WatchHttpCallback<>(callback));
    }

    public void downloadFile(String uri, final String outPath, final OnDownloadListener callback) {
        if (uri == null || (!uri.startsWith("http://") && !uri.startsWith("https://")) || outPath == null) {
            callbackFailed(callback, ERR_INVALID_PARAMETER, "Invalid parameter: uri = " + uri);
            return;
        }
        JL_Log.d(TAG, "downloadFile", "uri = " + uri + ", outPath = " + outPath);
        mWatchApi.downloadFileByUrl(uri).enqueue(new Callback<ResponseBody>() {
            @Override
            public void onResponse(@NotNull Call<ResponseBody> call, @NotNull Response<ResponseBody> response) {
                if (!response.isSuccessful()) {
                    callbackFailed(callback, ERR_HTTP_BAD_CODE, HttpErrorUtil.getHttpErrorTips(response.code()));
                    return;
                }
                final ResponseBody responseBody = response.body();
                if (responseBody == null) {
                    callbackFailed(callback, ERR_HTTP_FORMAT, HttpErrorUtil.getUnknownErrorTips());
                    return;
                }
                JL_Log.d(TAG, "downloadFile", "body = " + responseBody);
                if (!mExecutorService.isShutdown()) {
                    mExecutorService.submit(new WriteDataToFileTask(responseBody, outPath,
                            new WriteDataToFileTask.OnWriteDataListener() {

                                @Override
                                public void onStart(long threadID) {
                                    JL_Log.d(TAG, "downloadFile", "WriteDataToFileTask => onStart");
                                    if (callback != null) {
                                        callback.onStart();
                                    }
                                }

                                @Override
                                public void onProgress(long threadID, float progress) {
                                    if (callback != null) {
                                        callback.onProgress((int) progress);
                                    }
                                }

                                @Override
                                public void onStop(long threadID, String outputPath) {
                                    JL_Log.w(TAG, "downloadFile", "onStop = " + outputPath);
                                    callbackSuccess(callback, outputPath);
                                }

                                @Override
                                public void onError(long threadID, int code, String message) {
                                    JL_Log.e(TAG, "downloadFile", "WriteDataToFileTask error. code = " + code + ", message = " + message);
                                    int errCode = ERR_HTTP_EXCEPTION;
                                    if (code == 1) {
                                        errCode = ERR_INVALID_PARAMETER;
                                    } else if (code == 2) {
                                        errCode = ERR_NOT_PATH;
                                    }
                                    callbackFailed(callback, errCode, message);
                                }
                            }));
                } else {
                    JL_Log.e(TAG, "downloadFile", "Thread pool is shut down.");
                    callbackFailed(callback, ERR_THREAD_POOL_SHUTDOWN, "Thread pool is shut down");
                }
            }

            @Override
            public void onFailure(@NotNull Call<ResponseBody> call, @NotNull Throwable t) {
                callbackFailed(callback, ERR_HTTP_EXCEPTION, HttpErrorUtil.getRequestErrorTips(t));
            }
        });
    }

    public void getDialPayRecordListByPage(WatchManager manager, int page, int size, IWatchHttpCallback<DialPayRecordList> callback) {
        if (!isSupportDialPayment(manager)) {
            callbackFailed(callback, ERR_NOT_SUPPORT_WAY, "Server does not support");
            return;
        }
        mWatchApi.getDialPayRecordListByPage(page, size).enqueue(new WatchHttpCallback<>(callback));
    }

    public void getDialPaymentListByPage(WatchManager manager, String dialId, int page, int size, IWatchHttpCallback<WatchFileList> callback) {
        if (!isSupportDialPayment(manager)) {
            callbackFailed(callback, ERR_NOT_SUPPORT_WAY, "Server does not support");
            return;
        }
        if (null == dialId) {
            callbackFailed(callback, ERR_INVALID_PARAMETER, "Invalid parameter: dialId");
            return;
        }
        mWatchApi.queryDialPaymentListByPage(dialId, page, size).enqueue(new WatchHttpCallback<>(callback));
    }

    public void downloadDial(WatchManager manager, String uuid, final String outPath, final OnDownloadListener callback) {
        if (!isSupportDialPayment(manager)) {
            callbackFailed(callback, ERR_NOT_SUPPORT_WAY, "Server does not support");
            return;
        }
        if (null == uuid) {
            callbackFailed(callback, ERR_INVALID_PARAMETER, "Invalid parameter : uuid");
            return;
        }
        mWatchApi.queryWatchFileUrl(uuid).enqueue(new WatchHttpCallback<>(new IWatchHttpCallback<WatchFileMsg>() {
            @Override
            public void onSuccess(WatchFileMsg result) {
                downloadFile(result.getUrl(), outPath, callback);
            }

            @Override
            public void onFailed(int code, String message) {
                callbackFailed(callback, code, message);
            }
        }));
    }

    public void dialPaymentByAliPay(String id, boolean isSandBox, IWatchHttpCallback<ALiPayMsg> callback) {
        /*if (!isSupportDialPayment(manager)) { //考虑到付款功能，必然支持表盘支付，无需判断
            callbackFailed(callback, ERR_NOT_SUPPORT_WAY, "Server does not support");
            return;
        }*/
        if (null == id) {
            callbackFailed(callback, ERR_INVALID_PARAMETER, "Invalid parameter : id");
            return;
        }
        mWatchApi.dialPaymentByAliPay(id, isSandBox).enqueue(new WatchHttpCallback<>(callback));
    }

    public void dialPaymentByFree(WatchManager manager, String id, IWatchHttpCallback<Boolean> callback) {
        if (!isSupportDialPayment(manager)) {
            callbackFailed(callback, ERR_NOT_SUPPORT_WAY, "Server does not support");
            return;
        }
        if (null == id) {
            callbackFailed(callback, ERR_INVALID_PARAMETER, "Invalid parameter : id");
            return;
        }
        mWatchApi.dialPaymentByFree(id).enqueue(new WatchHttpCallback<>(callback));
    }

    public void checkPaymentStateByAliPay(String outTradeNo, IWatchHttpCallback<Boolean> callback) {
        /*if (!isSupportDialPayment(manager)) { //考虑到付款功能，必然支持表盘支付，无需判断
            callbackFailed(callback, ERR_NOT_SUPPORT_WAY, "Server does not support");
            return;
        }*/
        if (null == outTradeNo) {
            callbackFailed(callback, ERR_INVALID_PARAMETER, "Invalid parameter : outTradeNo");
            return;
        }
        mWatchApi.checkPaymentStateByAliPay(outTradeNo).enqueue(new WatchHttpCallback<>(callback));
    }

    public void deleteDialPaymentRecord(WatchManager manager, String dialId, IWatchHttpCallback<Boolean> callback) {
        if (!isSupportDialPayment(manager)) {
            callbackFailed(callback, ERR_NOT_SUPPORT_WAY, "Server does not support");
            return;
        }
        if (null == dialId) {
            callbackFailed(callback, ERR_INVALID_PARAMETER, "Invalid parameter : dialId");
            return;
        }
        mWatchApi.deletePaymentRecord(dialId).enqueue(new WatchHttpCallback<>(callback));
    }

    private String getWatchProductKey(int vid, int pid) {
        return "vid_" + vid + "_pid_" + pid;
    }

    private String getWatchFileKey(WatchManager manager, String uuid) {
        DeviceInfo deviceInfo = manager.getDeviceInfo();
        int uid = deviceInfo == null ? 0 : deviceInfo.getUid();
        int pid = deviceInfo == null ? 0 : deviceInfo.getPid();
        return getWatchFileKey(uuid, uid, pid);
    }

    private String getWatchFileKey(String uuid, int uid, int pid) {
        return uuid + "_vid_" + uid + "_pid_" + pid;
    }

    /**
     * 判断缓存是否有效
     *
     * @param key String 缓存键
     * @return boolean true表示缓存有效
     */
    private boolean isCacheValid(String key) {
        Long time = cacheTimeMap.get(key);
        return time != null && System.currentTimeMillis() - time < CACHE_VALID_TIME;
    }

    /**
     * 记录缓存写入时间
     *
     * @param key String 缓存键
     */
    private void markCacheTime(String key) {
        cacheTimeMap.put(key, System.currentTimeMillis());
    }

    private <T> void callbackSuccess(IWatchHttpCallback<T> callback, T result) {
        if (callback != null) callback.onSuccess(result);
    }

    private <T> void callbackFailed(IWatchHttpCallback<T> callback, int code, String message) {
        if (callback != null) callback.onFailed(code, message);
    }

    protected static class WatchHttpCallback<T, R extends BaseResponse<T>> implements Callback<R> {
        protected final IWatchHttpCallback<T> callback;

        public WatchHttpCallback(IWatchHttpCallback<T> callback) {
            this.callback = callback;
        }

        @Override
        public void onResponse(@NonNull Call<R> call, @NonNull Response<R> response) {
            if (!response.isSuccessful()) {
                callbackFailed(callback, ERR_HTTP_BAD_CODE, HttpErrorUtil.getHttpErrorTips(response.code()));
                return;
            }
            R responseBody = response.body();
            if (null == responseBody) {
                callbackFailed(callback, ERR_HTTP_FORMAT, "Response body is error.");
                return;
            }
            if (responseBody.getCode() != HttpConstant.HTTP_OK) {
                callbackFailed(callback, ERR_BAD_RESPONSE, responseBody.getCode() + "," + responseBody.getMsg());
                return;
            }
            T result = responseBody.getT();
            if (null == result) {
                if (isAllowNullResult()) { //部分接口没有数据是正常情况，如查询OTA版本时代表没有可升级的版本
                    callbackSuccess(callback, null);
                } else {
                    callbackFailed(callback, ERR_HTTP_FORMAT, HttpErrorUtil.getUnknownErrorTips());
                }
                return;
            }
            callbackSuccess(callback, result);
        }

        @Override
        public void onFailure(@NonNull Call<R> call, @NonNull Throwable t) {
            callbackFailed(callback, ERR_HTTP_EXCEPTION, HttpErrorUtil.getRequestErrorTips(t));
        }

        /**
         * 服务端回复 code 正常但 data 为空时，是否允许按成功回调
         * <p>默认不允许，由需要该语义的子类重写</p>
         *
         * @return boolean true表示允许按成功回调，此时 result 为 null
         */
        protected boolean isAllowNullResult() {
            return false;
        }

        private void callbackSuccess(IWatchHttpCallback<T> callback, T result) {
            if (callback != null) callback.onSuccess(result);
        }

        private void callbackFailed(IWatchHttpCallback<T> callback, int code, String message) {
            if (callback != null) callback.onFailed(code, message);
        }
    }

    private final class WatchFileCallback extends WatchHttpCallback<WatchFileMsg, WatchFileResponse> {
        public WatchFileCallback(String key, IWatchHttpCallback<WatchFileMsg> callback) {
            super(new IWatchHttpCallback<WatchFileMsg>() {
                @Override
                public void onSuccess(WatchFileMsg result) {
                    if (null != callback) callback.onSuccess(result);
                    if (null == result) return;
                    watchFileMap.put(key, result);
                    markCacheTime(key);
                }

                @Override
                public void onFailed(int code, String message) {
                    if (null != callback) callback.onFailed(code, message);
                }
            });
        }
    }

    private final class WatchFileListCallback extends WatchHttpCallback<WatchFileList, WatchFileListResponse> {
        public WatchFileListCallback(WatchManager manager, IWatchHttpCallback<WatchFileList> callback) {
            super(new IWatchHttpCallback<WatchFileList>() {
                @Override
                public void onSuccess(WatchFileList result) {
                    if (null != callback) callback.onSuccess(result);
                    if (null == result) return;
                    List<WatchFileMsg> list = result.getRecords();
                    if (null == list) {
                        onFailed(ERR_HTTP_FORMAT, HttpErrorUtil.getUnknownErrorTips());
                        return;
                    }
                    for (WatchFileMsg msg : list) {
                        if (null == msg || null == msg.getUuid()) continue;
                        String key = getWatchFileKey(manager, msg.getUuid());
                        watchFileMap.put(key, msg);
                        markCacheTime(key);
                    }
                }

                @Override
                public void onFailed(int code, String message) {
                    if (null != callback) callback.onFailed(code, message);
                }
            });
        }
    }

    private final class OtaFileCallback extends WatchHttpCallback<OtaFileMsg, OtaFileMsgResponse> {
        public OtaFileCallback(IWatchHttpCallback<OtaFileMsg> callback) {
            super(callback);
        }

        @Override
        protected boolean isAllowNullResult() {
            return true; //服务器没有该产品的升级包，代表已是最新版本
        }
    }


    public interface IWatchHttpCallback<T> {

        void onSuccess(T result);

        void onFailed(int code, String message);
    }

    public interface OnDownloadListener extends IWatchHttpCallback<String> {

        void onStart();

        void onProgress(int progress);
    }
}
