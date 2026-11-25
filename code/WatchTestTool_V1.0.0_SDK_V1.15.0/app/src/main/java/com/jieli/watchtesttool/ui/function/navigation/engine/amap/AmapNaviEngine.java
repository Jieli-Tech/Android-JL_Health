package com.jieli.watchtesttool.ui.function.navigation.engine.amap;

import java.util.HashMap;
import java.util.Map;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.amap.api.maps.AMap;
import com.amap.api.maps.AMapException;
import com.amap.api.maps.CameraUpdateFactory;
import com.amap.api.maps.model.CameraPosition;
import com.amap.api.maps.model.LatLng;
import com.amap.api.maps.model.LatLngBounds;
import com.amap.api.navi.AMapNavi;
import com.amap.api.navi.AMapNaviListener;
import com.amap.api.navi.AMapNaviView;
import com.amap.api.navi.AMapNaviViewOptions;
import com.amap.api.navi.enums.NaviType;
import com.amap.api.navi.model.AMapCalcRouteResult;
import com.amap.api.navi.model.AMapLaneInfo;
import com.amap.api.navi.model.AMapModelCross;
import com.amap.api.navi.model.AMapNaviCameraInfo;
import com.amap.api.navi.model.AMapNaviCross;
import com.amap.api.navi.model.AMapNaviLocation;
import com.amap.api.navi.model.AMapNaviPath;
import com.amap.api.navi.model.AMapNaviPathSituationInfo;
import com.amap.api.navi.model.AMapNaviRoadShadeResult;
import com.amap.api.navi.model.AMapNaviRouteNotifyData;
import com.amap.api.navi.model.AMapNaviTrafficFacilityInfo;
import com.amap.api.navi.model.AMapServiceAreaInfo;
import com.amap.api.navi.model.AMapTravelInfo;
import com.amap.api.navi.model.AimLessModeCongestionInfo;
import com.amap.api.navi.model.AimLessModeStat;
import com.amap.api.navi.model.NaviInfo;
import com.amap.api.navi.model.NaviLatLng;
import com.jieli.jl_rcsp.constant.WatchError;
import com.jieli.jl_rcsp.util.JL_Log;
import com.jieli.watchtesttool.R;
import com.jieli.watchtesttool.WatchApplication;
import com.jieli.watchtesttool.ui.function.navigation.engine.AbsNaviEngine;
import com.jieli.watchtesttool.ui.function.navigation.model.NaviInfoData;
import com.jieli.watchtesttool.ui.function.navigation.model.NaviLocationData;
import com.jieli.watchtesttool.ui.function.navigation.model.NaviPoint;

/**
 * AmapNaviEngine
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/10/08
 * note: 高德两轮车导航引擎实现
 * <p>
 * 与百度实现的差异：
 * <ol>
 *     <li>算路用 {@link AMapNavi#calculateEleBikeRoute}，模拟导航用 {@code NaviType.EMULATOR}；</li>
 *     <li>「仅预览路线」只需算路（SDK 会把规划路径绘制到 AMapNaviView 上），不需要 startNavi；</li>
 *     <li>截图是同步的 {@link AMapNaviView#getMapScreenShot()}。</li>
 * </ol>
 * </p>
 */
public class AmapNaviEngine extends AbsNaviEngine {

    /**
     * 模拟导航速度（km/h）
     * <p>
     * 与百度侧对齐：{@code BaiduNaviEngine.SIMULATE_NAVI_SPEED_MPS} = 5 m/s（即 18 km/h）。
     * 原值 45 观感偏快，2026-10-12 降到 18 km/h。
     * </p>
     */
    private static final int EMULATOR_NAVI_SPEED = 18;

    /**
     * 电瓶车出行方式
     */
    private static final int TRAVEL_MODE_ELE_BIKE = 2;

    /**
     * 取帧时是否把整屏截图裁成投屏宽高比（见 {@link #cropToTransportRatio}）
     * <p>
     * <b>开启（默认）</b>：画面不变形、街道文字相对大 ~40%；
     * <b>代价</b>：横向范围砍掉约 29%（只保留居中 3:4 区域）。
     * </p>
     * <p>
     * ⚠️ 这与客户「投屏范围要比高德大」的诉求<b>相反</b> —— 若范围优先于「文字清晰/不变形」，
     * 把这里改成 false 即可（那样画面会回到横向压扁 1.4 倍的老样子）。
     * </p>
     */
    private static final boolean CROP_CAPTURE_TO_TARGET_RATIO = true;

    /**
     * 投屏目标尺寸的兜底值（设备没协商出分辨率时用；与 ViewModel 的默认推流尺寸一致）
     * <p>
     * 只用于取帧裁剪时的宽高比，不参与实际推流参数。
     * </p>
     */
    private static final int DEFAULT_TARGET_WIDTH = 240;
    private static final int DEFAULT_TARGET_HEIGHT = 320;

    /**
     * 当前取帧方案（{@link INaviEngine#CAPTURE_MODE_VISIBLE_MAP} = 截屏 /
     * {@link INaviEngine#CAPTURE_MODE_VECTOR} = 路网简图）
     * <p>
     * <b>默认截屏</b>（正常地图，信息最全）。⚠️ <b>static</b>：切换后不立即生效，
     * 要退出导航页重新进入才应用（与百度侧行为一致，UI 上有对应的确认框）。
     * </p>
     */
    private static int captureMode = CAPTURE_MODE_VISIBLE_MAP;

    /**
     * 投屏/导航态的锁车缩放级别（<b>大等级 = 视野窄</b>，主要看导航路径）
     * <p>
     * 2026-10-12 用户建议：「投屏时设置等级比较大，主要看导航路径」。
     * ⚠️ 跟车态下缩放由 {@link AMapNaviView#setLockZoom(int)} 决定，
     * 用 {@code map.moveCamera(zoomTo)} 会被相机控制器在每个定位点顶掉。
     * </p>
     */
    private static final int MIRRORING_LOCK_ZOOM = 18;

    /**
     * 待机态「全览」的最大尝试次数（含首次）
     * <p>
     * 全览由 native 导航核异步框路线，实测会被定位回调打断（相机停在半路），所以调用后要校验并按需重试。
     * </p>
     */
    private static final int STANDBY_OVERVIEW_MAX_ATTEMPT = 3;

    /**
     * 两次全览尝试之间的间隔（毫秒）
     * <p>
     * 要留够 native 核跑完框选动画的时间 —— 实测成功时约 0.4~1 s 完成。
     * </p>
     */
    private static final long STANDBY_OVERVIEW_RETRY_DELAY_MS = 800L;

    /**
     * 判定「相机已全览到路线」时，允许相机中心落在路线包围盒外的容差倍数
     * <p>
     * 1.6 表示各方向允许外扩包围盒跨度的 30%。取这个值是因为相机中心是「框选后路线的视觉中心」，
     * 与几何包围盒中心不一定重合。
     * </p>
     */
    private static final double STANDBY_OVERVIEW_TOLERANCE = 1.6;

    /**
     * 日志标签
     */
    private final String tag = getClass().getSimpleName();

    /**
     * 高德导航实例
     */
    private AMapNavi mAMapNavi;
    /**
     * 高德导航视图
     */
    private AMapNaviView mNaviView;
    /**
     * 本次算路成功后是否需要开始模拟导航并推流
     */
    private volatile boolean streamingRequested = false;
    /**
     * 待机全览已尝试的次数（见 {@link #applyStandbyOverview()}）
     */
    private int standbyOverviewAttempt = 0;
    /**
     * 待机全览的延时校验任务（退出时需要取消，避免在已销毁的视图上重试）
     */
    private final Runnable standbyOverviewCheck = this::verifyStandbyOverview;
    /**
     * 投屏目标尺寸（设备协商得到）
     * <p>
     * 只用于把截图裁成同宽高比 —— 导航视图（约 1176x1115，接近正方形）与投屏尺寸（240x320，3:4）
     * 比例不同，直接缩下去会被横向压扁约 1.4 倍，而且缩放倍率越大街道文字被缩得越小。
     * </p>
     */
    private int targetFrameWidth = DEFAULT_TARGET_WIDTH;
    private int targetFrameHeight = DEFAULT_TARGET_HEIGHT;
    /**
     * 导航引擎是否已初始化成功（{@code onInitNaviSuccess} 已回调）
     * <p>
     * ⚠️ 视图创建必须等它变 true，见 {@link #createNaviView()} 的说明。
     * </p>
     */
    private boolean engineInitialized = false;
    /**
     * 退出时是否需要销毁 {@link AMapNavi} 单例（等下次 {@link #init()} 才真正执行）
     * <p>
     * ⚠️ 不在 {@link #destroy()} 里直接销毁：{@code AMapNaviView.onDestroy()} 把
     * {@code destroySurface} 投到 GL 线程异步执行，而 {@code AMapNavi.destroy()} 会同步拆掉
     * 底层地图引擎，两者竞争会在 GL 线程触发 native SIGSEGV
     * （实测栈：{@code l0.destroySurface} → {@code GLMapEngine.destroyAMapEngine} →
     * {@code libAMapOpenNaviJNI.so nativeDestroy}）。官方 Fragment 示例在 onDestroy 里
     * 也只调 {@code AMapNaviView.onDestroy()}、不调 {@code AMapNavi.destroy()}。
     * </p>
     * <p>
     * static：销毁动作发生在下一个引擎实例的 {@code init()} 里，要跨实例传递。
     * </p>
     */
    private static boolean needDestroySingleton = false;
    /**
     * 宿主 Activity（视图创建被推迟到 {@code onInitNaviSuccess} 之后，需要暂存）
     */
    private Activity activity;
    /**
     * 视图创建参数（同上）
     */
    private Bundle savedInstanceState;
    /**
     * 挂起中的视图创建回调（等 {@code onInitNaviSuccess} 后消费）
     */
    private OnViewCreatedCallback viewCallback;
    /**
     * 宿主是否处于 resumed 状态（视图异步创建时用于补齐 resume）
     */
    private boolean resumed = false;

    @Override
    public void onCreateView(@NonNull Activity activity, @Nullable Bundle savedInstanceState,
                             @NonNull OnViewCreatedCallback callback) {
        this.activity = activity;
        this.savedInstanceState = savedInstanceState;
        this.viewCallback = callback;
        if (engineInitialized) {
            // 初始化已成功（onInitNaviSuccess 先于视图请求到达），直接建视图
            createNaviView();
        } else {
            // ⚠️ 必须等 onInitNaviSuccess，理由见 createNaviView()
            JL_Log.d(tag, "onCreateView", "defer view creation until onInitNaviSuccess.");
        }
    }

    /**
     * 创建高德导航视图
     * <p>
     * ⚠️ <b>必须在 {@code onInitNaviSuccess} 之后调用</b>：高德要求「认证成功 → 引擎初始化成功」
     * 之后建出来的 {@link AMapNaviView} 才会绘制规划路径。2026-10-12 真机现象是视图比
     * {@code onInitNaviSuccess} 早建了 122 ms，结果算路回调 {@code onCalculateRouteSuccess} 成功、
     * 模拟导航也在跑（{@code onLocationChange} 持续回调），但手机主图和投屏画面<b>都没有规划路线</b>
     * （截屏分析：地图区只有车标那几个蓝点）。
     * </p>
     * <p>
     * 视图建好时若宿主已 resumed，补一次 {@code onResume()}，否则地图不会开始渲染。
     * </p>
     */
    private void createNaviView() {
        final Activity host = activity;
        if (null == host || null != mNaviView) return;
        mNaviView = new AMapNaviView(host);
        mNaviView.onCreate(savedInstanceState);
        AMapNaviViewOptions viewOptions = mNaviView.getViewOptions();
        viewOptions.setTrafficBarEnabled(false);
        // 去掉高德自带的导航 UI（含顶部转向提示条）。APP 自己已有距离/时间/速度栏，
        // 这些控件只会占掉地图区域、并抬高投屏单帧字节数（2026-10-12 用户要求）。
        viewOptions.setLayoutVisible(false);
        // 相机的两种状态由本类<b>显式</b>驱动，不交给 SDK 的自动开关
        // （待机态见 applyStandbyOverview，导航态见 applyMirroringCamera）。
        // setAutoDisplayOverview(true) 会让 SDK 在导航状态下自动进全览，与投屏态要的跟车冲突。
        viewOptions.setAutoDisplayOverview(false);
        mNaviView.setViewOptions(viewOptions);
        // 诊断用：相机每次停稳都记一笔。待机态/导航态的相机都可能被 SDK 控制器接管，
        // 只看我们自己的回读无法区分「我们设成功了」和「设完又被顶掉」——这个回调是权威视角。
        mNaviView.setOnCameraChangeListener(new AMap.OnCameraChangeListener() {
            @Override
            public void onCameraChange(CameraPosition cameraPosition) {
            }

            @Override
            public void onCameraChangeFinish(CameraPosition cameraPosition) {
                if (null == cameraPosition) return;
                JL_Log.d(tag, "onCameraChangeFinish", "zoom : " + cameraPosition.zoom
                        + ", target : " + cameraPosition.target
                        + ", overview : " + (null != mNaviView && mNaviView.isRouteOverviewNow()));
            }
        });
        mNaviView.setMapBackgroundColor(Color.BLACK);
        mNaviView.setMapPausedDraw(true);
        if (resumed) {
            // onResume 早于视图创建到达（视图被推迟了），这里补一次，保证地图开始渲染
            mNaviView.onResume();
        }
        // ⚠️ 取帧方案（AMap.setRoadMode）必须放在 onResume <b>之后</b>：地图渲染器在 onResume 里才起来，
        // 在 onCreate 之后立刻设会被丢掉 —— 表现为「路网简图与截屏效果无区别」（2026-10-12 用户反馈）。
        // 另外算路成功后会再补一次（见 onCalculateRouteSuccess），确保在渲染器就绪后生效。
        applyCaptureMode();
        JL_Log.d(tag, "createNaviView", "create AMapNaviView after engine init.");
        final OnViewCreatedCallback callback = viewCallback;
        viewCallback = null;
        if (null != callback) callback.onViewCreated(mNaviView);
    }

    @Override
    public void onResume() {
        resumed = true;
        if (null != mNaviView) mNaviView.onResume();
    }

    @Override
    public void onPause() {
        resumed = false;
        if (null != mNaviView) mNaviView.onPause();
    }

    @Override
    public void onDestroyView() {
        cancelStandbyOverview();
        activity = null;
        savedInstanceState = null;
        viewCallback = null;
        if (null != mNaviView) {
            mNaviView.onDestroy();
            mNaviView = null;
        }
    }

    @Override
    public void init() {
        // 补做上一次退出时推迟的销毁：不销毁单例的话，下次会复用已初始化的实例而不再回调
        // onInitNaviSuccess。放在这里而不是 destroy() 里，是为了避开与 GL 线程视图销毁的竞争
        // （见 needDestroySingleton 的说明）—— 此时旧的 GL 线程早已结束。
        if (needDestroySingleton) {
            needDestroySingleton = false;
            AMapNavi.destroy();
            JL_Log.d(tag, "init", "previous AMapNavi singleton destroyed.");
        }
        try {
            mAMapNavi = AMapNavi.getInstance(WatchApplication.getWatchApplication().getApplicationContext());
        } catch (AMapException e) {
            JL_Log.e(tag, "init", "AMapNavi init failed. " + e);
            notifyInitFailed(WatchError.ERR_FAT_INIT,
                    WatchApplication.getWatchApplication().getString(R.string.navigation_error_api_key_amap));
            return;
        }
        mAMapNavi.addAMapNaviListener(mAMapNaviListener);
        // 设置骑步行(电瓶车)模式
        mAMapNavi.setIsNaviTravelView(true);
        mAMapNavi.setUseInnerVoice(true, true);
        JL_Log.d(tag, "init", "AMapNavi init success, waiting for onInitNaviSuccess.");
    }

    @Override
    public void destroy() {
        cancelStandbyOverview();
        if (null != mAMapNavi) {
            mAMapNavi.removeAMapNaviListener(mAMapNaviListener);
            mAMapNavi.stopNavi();
            mAMapNavi = null;
        }
        streamingRequested = false;
        engineInitialized = false;
        // ⚠️ 这里【不】调 AMapNavi.destroy()：AMapNaviView.onDestroy() 是异步的
        // （destroySurface 被投到 GL 线程执行），而 AMapNavi.destroy() 会同步拆掉底层地图引擎，
        // 两者竞争会在 GL 线程触发 native SIGSEGV（见 needDestroySingleton 的说明）。
        // 改成记账，等下次 init() 再销毁 —— 那时旧的 GL 线程早已结束。
        needDestroySingleton = true;
        JL_Log.d(tag, "destroy", "AMapNavi kept alive; destroy deferred to next init().");
    }

    @Override
    public void setCaptureMode(int mode) {
        if (mode == captureMode) return;
        JL_Log.d(tag, "setCaptureMode", "capture mode : " + captureMode + " -> " + mode
                + " (takes effect on next entry to the navigation page)");
        captureMode = mode;
    }

    @Override
    public int getCaptureMode() {
        return captureMode;
    }

    @Override
    public boolean isCaptureModeSupported() {
        return true;
    }

    @Override
    public int[] getSupportedCaptureModes() {
        // 高德没有「多实例地图」，所以只有这两种：
        // 截屏（正常地图）/ 路网简图（即用户说的「网络图」）
        return new int[]{CAPTURE_MODE_VISIBLE_MAP, CAPTURE_MODE_VECTOR};
    }

    /**
     * 待机态把相机摆成「全览」—— 把整条规划路径框进画面
     * <p>
     * 用官方 {@link AMapNaviView#displayOverview()}（SDK 自带的全览按钮调的就是它）；
     * 退出全览见 {@link #applyMirroringCamera()} 的 {@code recoverLockMode()}，两者是配对的逆操作。
     * </p>
     * <p>
     * ⚠️ <b>不要改成手动 {@code moveCamera}</b>：待机态导航视图的相机由 SDK 控制器持有，
     * 手动移动会被顶掉 —— {@code moveCamera(start, 12f)} 是同步调用，但紧接着回读
     * {@code getCameraPosition().zoom} 仍是 {@code 18.0}（SDK 自己的跟车层级），即这次移动<b>完全没生效</b>。
     * </p>
     * <p>
     * ⚠️ {@link AMapNaviView#isRouteOverviewNow()} 返回 true 只代表 SDK 的模式字段已切到全览，
     * <b>不代表相机真的动了</b> —— 所以本方法调用后还要校验，见 {@link #verifyStandbyOverview()}。
     * </p>
     */
    private void applyStandbyOverview() {
        if (null == mNaviView) return;
        standbyOverviewAttempt = 0;
        attemptStandbyOverview();
    }

    /**
     * 发起一次全览尝试，并排队做一次「是否真的框到路线」的校验
     */
    private void attemptStandbyOverview() {
        if (null == mNaviView) return;
        standbyOverviewAttempt++;
        try {
            mNaviView.displayOverview();
        } catch (Exception e) {
            JL_Log.e(tag, "applyStandbyOverview", "display overview failed. " + e);
            return;
        }
        JL_Log.d(tag, "applyStandbyOverview", "attempt " + standbyOverviewAttempt
                + "/" + STANDBY_OVERVIEW_MAX_ATTEMPT
                + ", isRouteOverviewNow : " + mNaviView.isRouteOverviewNow()
                + ", " + describeCamera());
        if (standbyOverviewAttempt >= STANDBY_OVERVIEW_MAX_ATTEMPT) return;
        runOnMainDelayed(standbyOverviewCheck, STANDBY_OVERVIEW_RETRY_DELAY_MS);
    }

    /**
     * 校验上一次全览是否真的把相机框到了路线上，没到就重试
     * <p>
     * ⚠️ <b>不能只看 {@link AMapNaviView#isRouteOverviewNow()}</b>：它只反映 SDK 内部的模式字段，
     * 2026-10-12 真机实测出现过「模式已切到全览（{@code true}）、相机却停在初始位置
     * （{@code zoom 18 / 39.924,116.398}，离路线约 14 km）二十多秒不动」的情况 ——
     * 因为真正的框选是 native 导航核异步做的，会被定位回调打断。所以要拿相机位置跟路线包围盒对账。
     * </p>
     */
    private void verifyStandbyOverview() {
        if (null == mNaviView) return;
        if (isCameraOnRoute()) {
            JL_Log.d(tag, "applyStandbyOverview", "camera reached the route on attempt "
                    + standbyOverviewAttempt + ", " + describeCamera());
            return;
        }
        JL_Log.w(tag, "applyStandbyOverview", "camera NOT on route after attempt "
                + standbyOverviewAttempt + ", retry. " + describeCamera());
        attemptStandbyOverview();
    }

    /**
     * 相机中心是否已经落在规划路线的包围盒内（判定「全览是否真的生效」）
     * <p>
     * 拿不到路线或相机时返回 {@code true}：无法判断时不该当成失败，否则会白白重试。
     * </p>
     */
    private boolean isCameraOnRoute() {
        final LatLngBounds bounds = currentRouteBounds();
        final AMap map = null == mNaviView ? null : mNaviView.getMap();
        final CameraPosition camera = null == map ? null : map.getCameraPosition();
        if (null == bounds || null == camera || null == camera.target) return true;
        final double latSpan = bounds.northeast.latitude - bounds.southwest.latitude;
        final double lngSpan = bounds.northeast.longitude - bounds.southwest.longitude;
        final double latMargin = latSpan * (STANDBY_OVERVIEW_TOLERANCE - 1.0) / 2.0;
        final double lngMargin = lngSpan * (STANDBY_OVERVIEW_TOLERANCE - 1.0) / 2.0;
        return camera.target.latitude >= bounds.southwest.latitude - latMargin
                && camera.target.latitude <= bounds.northeast.latitude + latMargin
                && camera.target.longitude >= bounds.southwest.longitude - lngMargin
                && camera.target.longitude <= bounds.northeast.longitude + lngMargin;
    }

    /**
     * 当前规划路线的包围盒（取第一条路线；拿不到返回 null）
     */
    @Nullable
    private LatLngBounds currentRouteBounds() {
        if (null == mAMapNavi) return null;
        try {
            final HashMap<Integer, AMapNaviPath> paths = mAMapNavi.getNaviPaths();
            if (null == paths) return null;
            for (AMapNaviPath path : paths.values()) {
                if (null != path) return path.getBoundsForPath();
            }
        } catch (Exception e) {
            JL_Log.e(tag, "currentRouteBounds", "read route bounds failed. " + e);
        }
        return null;
    }

    /**
     * 相机状态的可读描述（日志用）
     */
    @NonNull
    private String describeCamera() {
        final AMap map = null == mNaviView ? null : mNaviView.getMap();
        final CameraPosition camera = null == map ? null : map.getCameraPosition();
        if (null == camera) return "camera : null";
        return "camera zoom : " + camera.zoom + ", target : " + camera.target;
    }

    /**
     * 投屏/导航态把相机切回「锁车跟车」并按 {@link #MIRRORING_LOCK_ZOOM} 缩放
     * <p>
     * ⚠️ <b>不能用 {@code setShowMode(3)}（普通态）</b>：那是「相机自由」态，不会跟着车标走。
     * 锁车态要用官方 {@link AMapNaviView#recoverLockMode()}。
     * </p>
     * <p>
     * 缩放必须走 {@link AMapNaviView#setLockZoom(int)}：跟车态下相机由控制器按定位点驱动，
     * {@code map.moveCamera(zoomTo)} 设的层级会被下一次定位回调顶掉。
     * </p>
     */
    private void applyMirroringCamera() {
        if (null == mNaviView) return;
        // 投屏态要的是跟车：作废待机态可能还在排队的全览重试，否则它会把相机又拉回全览
        cancelStandbyOverview();
        try {
            mNaviView.recoverLockMode();
            mNaviView.setLockZoom(MIRRORING_LOCK_ZOOM);
            JL_Log.d(tag, "applyMirroringCamera", "recoverLockMode, lockZoom : "
                    + mNaviView.getLockZoom() + ", overview : " + mNaviView.isRouteOverviewNow());
        } catch (Exception e) {
            JL_Log.e(tag, "applyMirroringCamera", "apply mirroring camera failed. " + e);
        }
    }

    /**
     * 作废待机全览的重试流程（切投屏态 / 退出时调用）
     */
    private void cancelStandbyOverview() {
        cancelOnMain(standbyOverviewCheck);
        standbyOverviewAttempt = 0;
    }

    /**
     * 把取帧方案应用到地图渲染
     * <p>
     * {@link #CAPTURE_MODE_VISIBLE_MAP}（截屏）：正常地图 —— 街道名、POI、建筑都在，信息最全；
     * {@link #CAPTURE_MODE_VECTOR}（路网简图）：<b>只画路网</b>（用户说的「网络图」）——
     * 字节小、帧率高，但信息少。
     * </p>
     * <p>
     * ⚠️ <b>只调地图层的 {@code AMap.setRoadMode}</b>（javadoc：设置是否为路网模式）。
     * <b>不要</b>用 {@code AMapNaviView.setRoadMode} —— 那是官方两轮车投屏 demo
     * （高德两轮车行业包 → NaviDemo_Screen → RoadNetActivity）里被<b>注释掉</b>的预设：
     * 它会把车标换成 1×1 位图、隐藏导航箭头/UI，正是用户反馈
     * 「没有街道信息、也没有方向信息」的元凶。
     * </p>
     * <p>
     * ⚠️ 「两轮车导航」本身由 {@code init()} 里的 {@code setIsNaviTravelView(true)} 决定，与本方法无关。
     * </p>
     */
    private void applyCaptureMode() {
        try {
            final AMap map = null == mNaviView ? null : mNaviView.getMap();
            if (null == map) return;
            // 映射（2026-10-12 用户给定，别自己改）：
            //   路网简图（网络图） → AMap.setRoadMode(true)
            //   截屏（完整地图）   → AMap.setRoadMode(false)
            // ⚠️ 两者都要显式设，不能省成「只设其中一个」：SDK 的**默认值**既不是网络图也不是完整地图
            // （实测默认渲染缺街道线条和红绿灯，用户反馈「基本的街道和红绿灯都不见了」）。
            final boolean roadMode = captureMode == CAPTURE_MODE_VECTOR;
            map.setRoadMode(roadMode);
            // 街道文字默认就是开的，这里显式钉住
            map.showMapText(true);
            JL_Log.d(tag, "applyCaptureMode", "captureMode : " + captureMode
                    + ", setRoadMode : " + roadMode
                    + (roadMode ? " (路网简图=网络图)" : " (截屏=完整地图)"));
        } catch (Exception e) {
            JL_Log.e(tag, "applyCaptureMode", "apply capture mode failed. " + e);
        }
    }

    @Override
    public void calculateRoute(@NonNull NaviPoint start, @NonNull NaviPoint end, boolean autoStartNavi) {
        if (null == mAMapNavi) {
            JL_Log.w(tag, "calculateRoute", "AMapNavi is not initialized.");
            return;
        }
        streamingRequested = autoStartNavi;
        JL_Log.d(tag, "calculateRoute", "start : " + start + ", end : " + end
                + ", autoStartNavi : " + autoStartNavi);
        if (autoStartNavi) {
            // 投屏：重新算路前先停止上一次导航，避免状态叠加
            mAMapNavi.stopNavi();
        }
        // ⚠️ 待机态（autoStartNavi=false）也要算路：高德靠算路把规划路径绘制到 AMapNaviView 上，
        // 不算路就是一张没有路线的空地图。待机只是不「启动导航」，
        // 是否 startNavi 由 onCalculateRouteSuccess 里的 streamingRequested 决定。
        mAMapNavi.setTravelInfo(new AMapTravelInfo(TRAVEL_MODE_ELE_BIKE));
        mAMapNavi.setEmulatorNaviSpeed(EMULATOR_NAVI_SPEED);
        mAMapNavi.calculateEleBikeRoute(toNaviLatLng(start), toNaviLatLng(end));
    }

    @Override
    public void stopNavi() {
        streamingRequested = false;
        if (null != mAMapNavi) {
            mAMapNavi.stopNavi();
        }
    }

    @Override
    protected void onCaptureFrame(@NonNull OnFrameCapturedCallback callback) {
        // 高德为同步截图，立即回调
        Bitmap bitmap = null == mNaviView ? null : mNaviView.getMapScreenShot();
        callback.onFrameCaptured(cropToTransportRatio(bitmap));
    }

    /**
     * 把整屏截图裁成「与投屏宽高比一致」的居中区域
     * <p>
     * 导航视图（约 1176x1115，接近正方形）与投屏尺寸（240x320，3:4）宽高比不同：
     * 直接缩下去会被<b>横向压扁约 1.4 倍</b>，而且缩放倍率越大、街道文字被缩得越小
     * （4.9x vs 裁剪后的 3.5x）—— 用户反馈「投屏上看不到街道文字」。
     * 裁成同比例后等比缩放，变形消失、文字相对大 ~40%。
     * </p>
     * <p>
     * ⚠️ 这只是<b>缓解</b>：要让街道文字真正可读，得让出图尺寸接近投屏尺寸
     * （即像百度多实例那样用一块小尺寸视图当取帧源），那是更大的改动。
     * </p>
     */
    @Nullable
    private Bitmap cropToTransportRatio(@Nullable Bitmap bitmap) {
        if (!CROP_CAPTURE_TO_TARGET_RATIO) return bitmap;
        if (null == bitmap || bitmap.isRecycled()) return null;
        final int width = bitmap.getWidth();
        final int height = bitmap.getHeight();
        if (width <= 0 || height <= 0) return bitmap;
        final float ratio = (float) targetFrameWidth / targetFrameHeight;
        int cropWidth = width;
        int cropHeight = height;
        if ((float) width / height > ratio) {
            // 视图比目标更宽 → 裁掉左右
            cropWidth = Math.round(height * ratio);
        } else {
            // 视图比目标更高 → 裁掉上下
            cropHeight = Math.round(width / ratio);
        }
        if (cropWidth == width && cropHeight == height) return bitmap;
        final int left = (width - cropWidth) / 2;
        final int top = (height - cropHeight) / 2;
        try {
            Bitmap cropped = Bitmap.createBitmap(bitmap, left, top, cropWidth, cropHeight);
            if (cropped != bitmap && !bitmap.isRecycled()) {
                // 源图是本方法从 SDK 拿到的截图，裁完即可回收
                bitmap.recycle();
            }
            JL_Log.d(tag, "cropToTransportRatio", "src : " + width + "x" + height
                    + " -> " + cropWidth + "x" + cropHeight + ", ratio : " + ratio);
            return cropped;
        } catch (Exception e) {
            JL_Log.e(tag, "cropToTransportRatio", "crop failed, use source. " + e);
            return bitmap;
        }
    }

    @Override
    public void moveToLocation(@NonNull NaviPoint point) {
        if (null == mNaviView) {
            JL_Log.w(tag, "moveToLocation", "navi view is not ready, ignore.");
            return;
        }
        // 地图操作需在主线程（调用方是定位回调）
        runOnMain(() -> {
            try {
                AMap map = mNaviView.getMap();
                if (null == map) return;
                // 保持当前缩放级别，只平移中心点
                float zoom = map.getCameraPosition().zoom;
                JL_Log.d(tag, "moveToLocation", "point : " + point + ", zoom : " + zoom);
                map.moveCamera(CameraUpdateFactory.newLatLngZoom(
                        new LatLng(point.getLatitude(), point.getLongitude()), zoom));
            } catch (Exception e) {
                JL_Log.e(tag, "moveToLocation", "move camera failed. " + e);
            }
        });
    }

    @Override
    public void onTargetFrameSizeChanged(int width, int height) {
        // 截图取自 AMapNaviView 的实际画面，尺寸由视图本身决定，缩放交由 ViewModel 处理；
        // 这里只记下目标宽高比，供取帧时把截图裁成同比例（见 cropToTransportRatio）
        if (width <= 0 || height <= 0) return;
        targetFrameWidth = width;
        targetFrameHeight = height;
        JL_Log.d(tag, "onTargetFrameSizeChanged", "width : " + width + ", height : " + height
                + " (keep ratio for capture crop)");
    }

    @Override
    public long getStreamingWarmUpMs() {
        // 截图取自可见的 AMapNaviView，同步返回，不存在离屏实例的首帧延迟
        return 0L;
    }

    @Override
    public long getCaptureIntervalMs() {
        // 高德是「请求式」取帧：调一次 getMapScreenShot() 就真读回一整屏（实测约 25 ms，主线程）。
        // 固定节拍下 AbsNaviEngine 是「先取帧、再 postDelayed(200)」，实际周期 = 200 + 取帧耗时
        // ≈ 225 ms，帧率被钉死在 4.4 fps —— 与 BLE 发送快慢完全无关。
        // 2026-11-09 日志实测：帧 4.6 KB / 发送 85 ms 与帧 1.9 KB / 发送 40 ms 都是 4.4 fps，
        // 降低 JPEG 质量省下的发送时间全部变成定时器空转。
        // 改成按需：整帧发送完成后由 NavigationViewModel 驱动下一帧，帧率 = 1/(取帧+编码+发送)，
        // 降低质量才能直接换来帧率（按该日志估算 q50 ≈ 8.8 fps、q10 ≈ 14 fps）。
        return CAPTURE_INTERVAL_ON_DEMAND;
    }

    /**
     * 诊断：打印本次算路得到的路径数据
     * <p>
     * 用于区分「算路其实没给出路线」和「算出来了但地图没画」：{@code getNaviPaths()} 为空属前者，
     * 路径正常但地图上没有线属后者（{@link AMapNaviView} 的绘制问题）。
     * </p>
     */
    private void logCalculatedPaths() {
        if (null == mAMapNavi) return;
        try {
            HashMap<Integer, AMapNaviPath> paths = mAMapNavi.getNaviPaths();
            if (null == paths) {
                JL_Log.w(tag, "logCalculatedPaths", "getNaviPaths returned null.");
                return;
            }
            JL_Log.d(tag, "logCalculatedPaths", "paths size : " + paths.size());
            for (Map.Entry<Integer, AMapNaviPath> entry : paths.entrySet()) {
                final AMapNaviPath path = entry.getValue();
                if (null == path) continue;
                JL_Log.d(tag, "logCalculatedPaths", "path " + entry.getKey()
                        + " : length=" + path.getAllLength()
                        + ", steps=" + path.getStepsCount()
                        + ", start=" + path.getStartPoint()
                        + ", end=" + path.getEndPoint());
            }
        } catch (Exception e) {
            JL_Log.e(tag, "logCalculatedPaths", "read paths failed. " + e);
        }
    }

    private static NaviLatLng toNaviLatLng(@NonNull NaviPoint point) {
        return new NaviLatLng(point.getLatitude(), point.getLongitude());
    }

    private final AMapNaviListener mAMapNaviListener = new AMapNaviListener() {
        @Override
        public void onInitNaviFailure() {
            JL_Log.e(tag, "onInitNaviFailure", "init navi failed.");
            notifyInitFailed(WatchError.ERR_FAT_INIT,
                    WatchApplication.getWatchApplication().getString(R.string.navigation_error_api_key_amap));
        }

        @Override
        public void onInitNaviSuccess() {
            JL_Log.d(tag, "onInitNaviSuccess", "init navi success.");
            engineInitialized = true;
            // 视图请求可能早于初始化到达（Fragment 的 onCreateView 与引擎 init 是并行的），
            // 此时在这里补建 —— 高德要求视图建在初始化成功之后，否则规划路径不绘制
            createNaviView();
            notifyInitSuccess();
        }

        @Override
        public void onStartNavi(int type) {
            JL_Log.d(tag, "onStartNavi", "type : " + type);
        }

        @Override
        public void onTrafficStatusUpdate() {
        }

        @Override
        public void onLocationChange(AMapNaviLocation location) {
            if (null == location || null == location.getCoord()) return;
            JL_Log.d(tag, "onLocationChange", "location : " + location);
            NaviPoint point = new NaviPoint(location.getCoord().getLatitude(),
                    location.getCoord().getLongitude());
            notifyLocationUpdate(new NaviLocationData(location.getSpeed(), point, location.getBearing()));
        }

        @Override
        public void onGetNavigationText(int type, String text) {
            // 诱导文本是「该不该播报」最直接的信号（播报由高德内置语音负责，见 init() 的
            // setUseInnerVoice）。⚠️ 待机态（只算路、不 startNavi）本来就一条都没有 ——
            // 没有文本不等于 TTS 坏了，先确认导航是否在跑（点「开始投屏」才 startNavi）。
            JL_Log.d(tag, "onGetNavigationText", "type : " + type + ", text : " + text);
        }

        @Override
        public void onGetNavigationText(String text) {
            JL_Log.d(tag, "onGetNavigationText", "text : " + text);
        }

        @Override
        public void onEndEmulatorNavi() {
            // 重新算路前的主动 stopNavi 也会触发该回调，因此这里不重复停止；
            // 到达终点由 onArriveDestination 处理，用户主动停止由按钮处理。
            JL_Log.d(tag, "onEndEmulatorNavi", "emulator navi end.");
        }

        @Override
        public void onArriveDestination() {
            JL_Log.d(tag, "onArriveDestination", "arrive destination.");
            notifyArriveDestination();
        }

        @Override
        public void onCalculateRouteFailure(int errorInfo) {
            JL_Log.e(tag, "onCalculateRouteFailure", "errorInfo : " + errorInfo);
            notifyRouteCalculateFailed(errorInfo, WatchError.getErrorDesc(errorInfo));
        }

        @Override
        public void onReCalculateRouteForYaw() {
        }

        @Override
        public void onReCalculateRouteForTrafficJam() {
        }

        @Override
        public void onArrivedWayPoint(int wayID) {
        }

        @Override
        public void onGpsOpenStatus(boolean enabled) {
        }

        @Override
        public void onNaviInfoUpdate(NaviInfo naviinfo) {
            if (null == naviinfo) return;
            JL_Log.d(tag, "onNaviInfoUpdate", "naviinfo : " + naviinfo);
            NaviInfoData data = new NaviInfoData()
                    .setSpeed(naviinfo.getCurrentSpeed())
                    .setCurStepRetainDistance(naviinfo.getCurStepRetainDistance())
                    .setPathRetainTime(naviinfo.getPathRetainTime());
            notifyNaviInfoUpdate(data);
        }

        @Override
        public void updateCameraInfo(AMapNaviCameraInfo[] aMapCameraInfos) {
        }

        @Override
        public void updateIntervalCameraInfo(AMapNaviCameraInfo aMapNaviCameraInfo, AMapNaviCameraInfo aMapNaviCameraInfo1, int i) {
        }

        @Override
        public void onServiceAreaUpdate(AMapServiceAreaInfo[] amapServiceAreaInfos) {
        }

        @Override
        public void showCross(AMapNaviCross aMapNaviCross) {
        }

        @Override
        public void hideCross() {
        }

        @Override
        public void showModeCross(AMapModelCross aMapModelCross) {
        }

        @Override
        public void hideModeCross() {
        }

        @Override
        public void showLaneInfo(AMapLaneInfo[] laneInfos, byte[] laneBackgroundInfo, byte[] laneRecommendedInfo) {
        }

        @Override
        public void showLaneInfo(AMapLaneInfo aMapLaneInfo) {
        }

        @Override
        public void hideLaneInfo() {
        }

        @Override
        public void onCalculateRouteSuccess(int[] ints) {
        }

        @Override
        public void notifyParallelRoad(int i) {
        }

        @Override
        public void OnUpdateTrafficFacility(AMapNaviTrafficFacilityInfo[] aMapNaviTrafficFacilityInfos) {
        }

        @Override
        public void OnUpdateTrafficFacility(AMapNaviTrafficFacilityInfo aMapNaviTrafficFacilityInfo) {
        }

        @Override
        public void onUpdatePathSituation(AMapNaviPathSituationInfo[] aMapNaviPathSituationInfos) {
        }

        @Override
        public void updateAimlessModeStatistics(AimLessModeStat aimLessModeStat) {
        }

        @Override
        public void updateAimlessModeCongestionInfo(AimLessModeCongestionInfo aimLessModeCongestionInfo) {
        }

        @Override
        public void onPlayRing(int i) {
        }

        @Override
        public void onCalculateRouteSuccess(AMapCalcRouteResult aMapCalcRouteResult) {
            // 先打路径数据：用于区分「算路没给出路线」和「算出来了但地图没画」
            logCalculatedPaths();
            JL_Log.d(tag, "onCalculateRouteSuccess", "streamingRequested : " + streamingRequested);
            // 渲染器此刻肯定已就绪：再应用一次取帧方案，兜住 createNaviView 里那次过早的设置
            applyCaptureMode();
            if (!streamingRequested) {
                // 待机态（只算路、不 startNavi）：全览整条规划路径，让用户看到路线走向。
                applyStandbyOverview();
                return;
            }
            streamingRequested = false;
            boolean started = null != mAMapNavi && mAMapNavi.startNavi(NaviType.EMULATOR);
            JL_Log.d(tag, "onCalculateRouteSuccess", "start navi : " + started);
            if (started) {
                // 投屏态：锁车跟车 + 拉近看导航路径。
                // 必须放在 startNavi 之后 —— 之前设会被导航引擎的初始化覆盖。
                applyMirroringCamera();
            }
            notifyRouteCalculated(started);
        }

        @Override
        public void onCalculateRouteFailure(AMapCalcRouteResult result) {
            JL_Log.e(tag, "onCalculateRouteFailure", "errorCode : " + result.getErrorCode()
                    + ", errorDesc : " + result.getErrorDescription());
            notifyRouteCalculateFailed(result.getErrorCode(), result.getErrorDescription());
        }

        @Override
        public void onNaviRouteNotify(AMapNaviRouteNotifyData aMapNaviRouteNotifyData) {
        }

        @Override
        public void onGpsSignalWeak(boolean b) {
        }

        @Override
        public void onRoadShadeResult(AMapNaviRoadShadeResult aMapNaviRoadShadeResult) {
        }
    };
}
