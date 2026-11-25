package com.jieli.watchtesttool.ui.function.navigation.engine.baidu;

import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;

import com.baidu.mapapi.CommonInfo;
import com.baidu.location.LocationClient;
import com.baidu.mapapi.CoordType;
import com.baidu.mapapi.SDKInitializer;
import com.baidu.mapapi.bikenavi.BikeNavigateHelper;
import com.baidu.mapapi.common.auth.BWAuthFuncResult;
import com.baidu.mapapi.common.auth.BWAuthLicenseType;
import com.baidu.mapapi.common.auth.BWAuthResult;
import com.baidu.mapapi.common.auth.IBWAuthListener;
import com.baidu.mapapi.common.auth.IBWAuthManager;
import com.baidu.mapapi.tts.WNTTSManager;
import com.baidu.mapapi.tts.WNTTsInitConfig;
import com.baidu.navisdk.tts.BNTTS;
import com.baidu.platform.comapi.license.AuthorizeServiceType;
import com.baidu.platform.comapi.license.LicenseCode;
import com.jieli.jl_rcsp.util.JL_Log;
import com.jieli.watchtesttool.WatchApplication;
import com.jieli.watchtesttool.ui.function.navigation.engine.INaviEngine;
import com.jieli.watchtesttool.ui.function.navigation.engine.INaviProvider;
import com.jieli.watchtesttool.ui.function.navigation.engine.INaviSearch;
import com.jieli.watchtesttool.ui.function.navigation.model.MapProvider;

import java.io.File;
import java.io.InputStream;
import java.util.Arrays;
import java.util.List;

/**
 * BaiduNaviProvider
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/10/08
 * note: 百度地图厂商实现
 * <p>
 * 与高德的差异：
 * <ol>
 *     <li>SDK 初始化用 {@link SDKInitializer}（需在隐私同意后调用），AK 由清单里的
 *     {@code com.baidu.lbsapi.API_KEY} 提供；</li>
 *     <li>鉴权走 {@code BikeNavigateHelper.getAuthManager()}，需要「骑行导航多实例」
 *     （{@link AuthorizeServiceType#TYPE_AUTHORIZE_SERVICE_RIDING_NAVI_MULTI}）权限——
 *     投屏取帧依赖离屏多实例地图，没有该权限 {@code startBkgNavi} 会返回 0，
 *     因此 {@link #isLicenseRequired()} 返回 true；</li>
 *     <li>语音播报需显式初始化 {@link WNTTSManager}（高德侧是 {@code setUseInnerVoice} 内置语音，
 *     不需要额外步骤）；TTS 引擎与语音模型由 {@code thirdparty-tts-sdk-release.aar} 提供，
 *     接口类 {@code com.baidu.mapapi.tts.*} 则在主 aar 里。语音合成的 appKey/authSn
 *     见 {@link #TTS_APP_KEY}/{@link #TTS_AUTH_SN}，<b>与地图 AK 是两套凭据</b>。</li>
 * </ol>
 * </p>
 */
public class BaiduNaviProvider implements INaviProvider {

    /**
     * 共享设备ID（用于百度鉴权与请求签名）
     */
    private static final String SHARE_DEVICE_ID = "123456789";

    /**
     * 百度语音合成（TTS）的 appKey
     * <p>
     * 直接取<b>本工程在清单里注册的地图 AK</b>（同一个值）。以官方 demo
     * {@code BaiduMapSDK_BikeNavi_Demo} 的 {@code BNaviDemoApplication.initTTS()} 为准：
     * 它的 {@code .appKey(...)} 与自身 manifest 的 {@code com.baidu.lbsapi.API_KEY} 完全一致，
     * 且 {@code .secretKey(...)} 是<b>注释掉</b>的。也就是说 TTS 只需要
     * 「地图 AK + 授权序列号」两件，并不需要单独的语音合成 appKey / secretKey。
     * </p>
     */
    private static final String TTS_APP_KEY = "百度语音合成的公钥";

    /**
     * 百度语音合成的授权序列号（authSn）
     * <p>
     * 来自<b>百度地图开放平台</b>「离线 TTS 申请 → 申请新语音 key」结果里的 {@code audio_key} 列，
     * 按「包名 + 签名 SHA1」绑定，与地图 AK 是两个不同的值。
     * </p>
     */
    private static final String TTS_AUTH_SN = "百度语音合成的序列号";

    /**
     * SDK 是否已初始化（{@link SDKInitializer#initialize} 只需且只能成功执行一次）
     */
    private static volatile boolean sdkInitialized = false;

    /**
     * TTS 是否已初始化（{@link WNTTSManager#initTTS} 只需执行一次）
     */
    private static volatile boolean ttsInitialized = false;

    /**
     * 鉴权超时（毫秒）
     * <p>
     * {@code loadAuth} 在无网络等情况下可能一直不回调，这里兜底结束流程，避免界面静默卡住。
     * </p>
     */
    private static final long AUTH_TIMEOUT_MS = 10000L;

    /**
     * 鉴权超时结果码（{@link #AUTH_SUCCESS} 为 0，取 -1 以区分）
     */
    private static final int AUTH_TIMEOUT_CODE = -1;

    /**
     * 日志标签
     */
    private final String tag = getClass().getSimpleName();

    /**
     * 主线程 Handler：鉴权回调线程未定义，统一派发到主线程再交给调用方
     */
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    /**
     * 鉴权监听器（保留引用以便移除，避免重复回调累积）
     */
    private IBWAuthListener authListener;
    /**
     * 当前鉴权请求的结果回调
     */
    private OnAuthCallback pendingAuthCallback;
    /**
     * 当前鉴权请求是否已结束（已回调或已超时），用于去重
     */
    private boolean authFinished;
    /**
     * 鉴权超时任务
     */
    private final Runnable authTimeoutRunnable = this::onAuthTimeout;

    @NonNull
    @Override
    public MapProvider getType() {
        return MapProvider.BAIDU;
    }

    @Override
    public void applyPrivacy(@NonNull Context context, boolean agreed) {
        // 百度 SDK 多处要求 ApplicationContext，传 Activity 会抛
        // "BDMapSDKException: context must be an ApplicationContext"
        final Context appContext = toAppContext(context);
        SDKInitializer.setAgreePrivacy(appContext, agreed);
        // ⚠️ 定位 SDK 有【自己】的隐私开关，与地图 SDK 那个不通用（`LocationClient.setAgreePrivacy`）。
        // 不告知它的话 `new LocationClient()` 直接抛
        // "The location function has been stopped because you do not agree with the privacy"，
        // 定位就只能退回系统 LocationManager —— 拿不到地名，输入框只能显示「当前位置」。
        // （2026-10-12 真机日志实测；AK 已开通定位服务，卡的就是这一步。）
        try {
            LocationClient.setAgreePrivacy(agreed);
        } catch (Throwable e) {
            // 定位 SDK 不可用（例如缺 liblocSDK8b.so）时不能因此中断隐私流程
            JL_Log.e(tag, "applyPrivacy", "set location privacy failed. " + e);
        }
        JL_Log.d(tag, "applyPrivacy", "agreed : " + agreed);
        if (!agreed) return;
        initSdk(appContext);
        initTts(appContext);
        // 每次进入导航页都打一次：initTts 是幂等的，只在首次初始化后打日志会漏掉后续会话
        diagnoseTts(appContext);
        logTtsState();
    }

    /**
     * 打印 TTS 引擎的真实状态
     * <p>
     * {@link WNTTSManager#isTTSEnable()} 只是构造时置 true 的开关位，反映不了初始化结果；
     * {@code BNTTS.getInitState()} 才是真实状态：0=失败, 1=初始化中, 2=成功。
     * 初始化失败时 {@code BNTTSPlayer.playTTSText} 会在第一行静默返回 0，
     * 表现为「没有声音、也没有 onPlayStart/onPlayError 回调」，所以这里每次导航页都打一次便于抓日志。
     * </p>
     */
    static void logTtsState() {
        JL_Log.d("BaiduNaviProvider", "ttsState", "initState : " + BNTTS.getInitState()
                + " (0=NO, 1=INITING, 2=OK), ttsState : " + BNTTS.getTTSState()
                + " (0=not init, 1=idle, 2=playing, 3=pause)");
    }

    /**
     * TTS 初始化失败时的体检日志
     * <p>
     * SDK 把失败原因全部吞掉了（{@code BaseTTSPlayer$1} 的 onSuccess/onFail 是空实现，
     * {@code BNTTSPlayer.loge} 又受 isLogEnable 控制），所以这里复刻
     * {@code BNTTSPlayer.initPlayer} 的前置条件逐项打印，用来定位是哪一步断的：
     * <ol>
     *     <li>ABI —— 设备支持的架构，决定能否加载 TTS 的 .so；</li>
     *     <li>{@code getExternalFilesDir(null)} —— 为 null 会在 initPlayer 里直接 NPE；</li>
     *     <li>{@code getDir("tts", 0)} —— 语音模型 {@code bd_etts_ch_*.dat} 的落盘目录；</li>
     *     <li>两个模型文件：assets 里能否读到、以及是否已拷到落盘目录（copyRes 的结果）；</li>
     *     <li>三个 native 库能否加载（加载失败会被 initPlayer 的 catch(Throwable) 吞掉）。</li>
     * </ol>
     * </p>
     *
     * @param context ApplicationContext
     */
    private static void diagnoseTts(@NonNull Context context) {
        final String diagTag = "ttsDiag";
        JL_Log.d("BaiduNaviProvider", diagTag, "supportedAbis : " + Arrays.toString(Build.SUPPORTED_ABIS));
        JL_Log.d("BaiduNaviProvider", diagTag, "getExternalFilesDir : " + context.getExternalFilesDir(null));
        final File voiceDir = context.getDir("tts", 0);
        JL_Log.d("BaiduNaviProvider", diagTag, "getDir(tts) : " + voiceDir
                + ", exists : " + voiceDir.exists());
        final String[] models = {"bd_etts_ch_speech.dat", "bd_etts_ch_text_default.dat"};
        for (String name : models) {
            long assetLen = -1L;
            String assetErr = "none";
            try (InputStream in = context.getAssets().open(name)) {
                assetLen = in.available();
            } catch (Exception e) {
                assetErr = e.toString();
            }
            final File copied = new File(voiceDir, name);
            JL_Log.d("BaiduNaviProvider", diagTag, name
                    + " | assetLen : " + assetLen + ", assetErr : " + assetErr
                    + " | copiedLen : " + (copied.exists() ? copied.length() : -1L));
        }
        final String[] libs = {"bd_tts_log", "BDSpeechDecoder_V1", "bd_etts"};
        for (String lib : libs) {
            String result;
            try {
                System.loadLibrary(lib);
                result = "ok";
            } catch (Throwable e) {
                result = e.toString();
            }
            JL_Log.d("BaiduNaviProvider", diagTag, "loadLibrary(" + lib + ") : " + result);
        }
    }

    @Override
    public boolean isLicenseRequired() {
        return true;
    }

    @Override
    public void setupLicense(@NonNull Context context, String phoneId, @NonNull OnAuthCallback callback) {
        final IBWAuthManager authManager = BikeNavigateHelper.getInstance().getAuthManager();
        // 上一次鉴权的监听/超时任务可能仍在，先清理，避免重复回调
        removeAuthListener(authManager);
        mainHandler.removeCallbacks(authTimeoutRunnable);
        pendingAuthCallback = callback;
        authFinished = false;
        authListener = result -> {
            // 鉴权回调线程未定义，统一切到主线程再交给调用方（调用方会 startActivity / 弹 Toast）
            mainHandler.post(() -> {
                if (authFinished) {
                    JL_Log.d(tag, "setupLicense", "auth result ignored, request already finished.");
                    return;
                }
                authFinished = true;
                removeAuthListener(BikeNavigateHelper.getInstance().getAuthManager());
                mainHandler.removeCallbacks(authTimeoutRunnable);
                onAuthResult(result);
            });
        };
        authManager.addAuthListener(authListener);
        mainHandler.postDelayed(authTimeoutRunnable, AUTH_TIMEOUT_MS);
        JL_Log.d(tag, "setupLicense", "loadAuth start. type : " + BWAuthLicenseType.AUTH_TYPE_ALL
                + ", timeout : " + AUTH_TIMEOUT_MS + " ms");
        authManager.loadAuth(toAppContext(context), BWAuthLicenseType.AUTH_TYPE_ALL, true);
    }

    @NonNull
    @Override
    public INaviEngine createEngine() {
        return new BaiduNaviEngine();
    }

    @NonNull
    @Override
    public INaviSearch createSearch() {
        return new BaiduNaviSearch();
    }

    /**
     * 处理鉴权结果
     * <p>
     * 只有拿到「骑行导航多实例」权限才算成功；其余情况（网络失败、无配额、无权限等）都按失败处理，
     * 并把厂商返回的状态码透出给调用方。
     * </p>
     *
     * @param result 鉴权结果
     */
    private void onAuthResult(@NonNull BWAuthResult result) {
        List<BWAuthFuncResult> funcResults = result.getBWAuthFuncResults();
        JL_Log.d(tag, "onAuthResult", "errorCode : " + result.getErrorCode()
                + ", message : " + result.getMessage()
                + ", funcResultSize : " + (null == funcResults ? -1 : funcResults.size()));
        int multiStatus = Integer.MIN_VALUE;
        if (null != funcResults) {
            for (BWAuthFuncResult funcResult : funcResults) {
                if (null == funcResult) continue;
                JL_Log.d(tag, "onAuthResult", "funcType : " + funcResult.getFuncType()
                        + ", activeStatus : " + funcResult.getActiveStatus()
                        + ", message : " + funcResult.getMessage());
                if (funcResult.getFuncType() == AuthorizeServiceType.TYPE_AUTHORIZE_SERVICE_RIDING_NAVI_MULTI) {
                    multiStatus = funcResult.getActiveStatus();
                }
            }
        }
        if (multiStatus == LicenseCode.CODE_LICENSE_SERVICE_NO_ERROR) {
            JL_Log.d(tag, "onAuthResult", "riding navi multi authorized.");
            notifyAuthResult(AUTH_SUCCESS, null);
            return;
        }
        final int code = multiStatus == Integer.MIN_VALUE ? result.getErrorCode() : multiStatus;
        final String message = "auth failed. errorCode : " + result.getErrorCode()
                + ", multiStatus : " + multiStatus + ", message : " + result.getMessage();
        JL_Log.e(tag, "onAuthResult", message);
        notifyAuthResult(code, message);
    }

    /**
     * 回调鉴权结果并清空待处理状态
     */
    private void notifyAuthResult(int code, String message) {
        final OnAuthCallback callback = pendingAuthCallback;
        pendingAuthCallback = null;
        if (null == callback) {
            JL_Log.w(tag, "notifyAuthResult", "no pending auth callback, ignore. code : " + code);
            return;
        }
        callback.onAuthResult(code, message);
    }

    /**
     * 鉴权超时兜底：移除监听并按失败回调，避免界面静默卡住
     */
    private void onAuthTimeout() {
        if (authFinished) return;
        authFinished = true;
        JL_Log.e(tag, "onAuthTimeout", "auth timeout, no result in " + AUTH_TIMEOUT_MS + " ms.");
        removeAuthListener(BikeNavigateHelper.getInstance().getAuthManager());
        notifyAuthResult(AUTH_TIMEOUT_CODE, "auth timeout after " + AUTH_TIMEOUT_MS + " ms");
    }

    /**
     * 移除鉴权监听（无监听或已移除时忽略）
     */
    private void removeAuthListener(@NonNull IBWAuthManager authManager) {
        if (null == authListener) return;
        try {
            authManager.removeAuthListener(authListener);
        } catch (Exception e) {
            JL_Log.e(tag, "removeAuthListener", "remove auth listener failed. " + e);
        }
        authListener = null;
    }

    /**
     * 取 ApplicationContext
     * <p>
     * 百度 SDK 多处接口要求 ApplicationContext（传 Activity 会抛
     * {@code BDMapSDKException: context must be an ApplicationContext}），
     * 而调用方传入的是 Activity，因此统一在这里归一化。
     * </p>
     *
     * @param context 任意 Context
     * @return ApplicationContext，取不到时退回本工程的 Application
     */
    @NonNull
    private static Context toAppContext(@NonNull Context context) {
        final Context appContext = context.getApplicationContext();
        return null != appContext ? appContext : WatchApplication.getWatchApplication();
    }

    /**
     * 初始化百度内置 TTS（幂等）
     * <p>
     * 高德侧用 {@code AMapNavi.setUseInnerVoice(true, true)} 走内置语音，不需要额外步骤；
     * 百度侧必须显式初始化 {@link WNTTSManager} 才会有导航语音播报。
     * 需在隐私同意后调用（与 SDK 初始化同一时机）。
     * </p>
     * <p>
     * 注意：这里<b>不</b>调用 {@code BikeNavigateHelper.setTTsPlayer}。demo 的
     * {@code BNaviGuideFragment} 里对该调用的注释是「设置语音诱导监听，获取语音诱导文本信息」，
     * 且传入的 player 只打日志、返回 0——可见它是<b>读取诱导文本的观察钩子</b>，
     * 不是发声通道（发声由这里的 {@link WNTTSManager} 负责，否则 demo 自己的 TTS 初始化就没有意义了）。
     * 诱导文本本工程已在 {@code IBRouteGuidanceListener.onRoadGuideTextUpdate} 里打日志。
     * </p>
     *
     * @param context ApplicationContext
     */
    private static synchronized void initTts(@NonNull Context context) {
        if (ttsInitialized) return;
        try {
            // 打开 SDK 自身的 TTS 日志：BNTTSPlayer 的 initResult / copyRes / doSpeak 异常
            // 默认被 isLogEnable=false 吞掉，排障期间需要打开（定位后可移除）
            BNTTS.setTTSLogEnable(true);
            WNTTsInitConfig config = new WNTTsInitConfig.Builder()
                    .context(context)
                    .appKey(TTS_APP_KEY)
                    .authSn(TTS_AUTH_SN)
                    .build();
            WNTTSManager.getInstance().initTTS(config);
            WNTTSManager.getInstance().setOnTTSStateChangedListener(new WNTTSManager.IOnTTSPlayStateChangedListener() {
                @Override
                public void onPlayStart() {
                    JL_Log.d("BaiduNaviProvider", "tts", "play start.");
                }

                @Override
                public void onPlayEnd(String text) {
                    JL_Log.d("BaiduNaviProvider", "tts", "play end. text : " + text);
                }

                @Override
                public void onPlayError(int errCode, String error) {
                    JL_Log.e("BaiduNaviProvider", "tts", "play error. code : " + errCode
                            + ", error : " + error);
                }
            });
            ttsInitialized = true;
            // isTTSEnable() 只是构造时置 true 的开关位，反映不了初始化结果；
            // getInitState() 才是真实状态：0=失败(播报会被静默丢弃), 1=初始化中, 2=成功
            JL_Log.d("BaiduNaviProvider", "initTts", "baidu tts initState : " + BNTTS.getInitState()
                    + " (0=NO, 1=INITING, 2=OK), ttsState : " + BNTTS.getTTSState()
                    + " (0=not init, 1=idle, 2=playing, 3=pause)");
        } catch (Exception e) {
            JL_Log.e("BaiduNaviProvider", "initTts", "init baidu tts failed. " + e);
        }
    }

    /**
     * 初始化百度地图 SDK（幂等）
     *
     * @param context ApplicationContext
     */
    private static synchronized void initSdk(@NonNull Context context) {
        if (sdkInitialized) return;
        try {
            SDKInitializer.setCommonInfo(new CommonInfo.Builder()
                    .shareDeviceId(SHARE_DEVICE_ID)
                    .build());
            SDKInitializer.initialize(toAppContext(context));
            // 坐标系与高德对齐：高德默认 GCJ-02，若百度用 BD09LL，
            // 则同一串经纬度在两个厂商下会指向相差数百米的不同位置
            // （默认起终点、用户手输坐标都是两家共用的字面量）。
            // 百度骑行导航控制器内部对 CoordType.GCJ02 有专门分支做转换，属 SDK 支持路径。
            SDKInitializer.setCoordType(CoordType.GCJ02);
            sdkInitialized = true;
            JL_Log.d("BaiduNaviProvider", "initSdk", "baidu map sdk initialized. coordType : "
                    + SDKInitializer.getCoordType());
        } catch (Exception e) {
            JL_Log.e("BaiduNaviProvider", "initSdk", "initialize baidu map sdk failed. " + e);
        }
    }
}
