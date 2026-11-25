package com.jieli.watchtesttool.ui.function.navigation.engine.baidu;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.baidu.mapapi.bikenavi.BikeNavigateHelper;
import com.baidu.mapapi.bikenavi.adapter.IBEngineInitListener;
import com.baidu.mapapi.bikenavi.adapter.IBRouteGuidanceListener;
import com.baidu.mapapi.bikenavi.adapter.IBRoutePlanListener;
import com.baidu.mapapi.bikenavi.adapter.IBNaviStatusListener;
import com.baidu.mapapi.bikenavi.adapter.IBikeNaviLocationListener;
import com.baidu.mapapi.bikenavi.model.BikeNaviDisplayOption;
import com.baidu.mapapi.bikenavi.model.BikeNaviRotateMode;
import com.baidu.mapapi.bikenavi.model.BikeRouteDetailInfo;
import com.baidu.mapapi.bikenavi.model.BikeRoutePlanError;
import com.baidu.mapapi.bikenavi.model.IBRouteIconInfo;
import com.baidu.mapapi.bikenavi.params.BikeNaviLaunchParam;
import com.baidu.mapapi.bikenavi.params.BikeRouteNodeInfo;
import com.baidu.mapapi.common.model.traffic.TrafficLightOutData;
import com.baidu.mapapi.map.BaiduMap;
import com.baidu.mapapi.map.MapStatusUpdateFactory;
import com.baidu.mapapi.map.MapView;
import com.baidu.mapapi.model.LatLng;
import com.baidu.mapapi.offscreen.IBackgroundDrawLayer;
import com.baidu.mapapi.offscreen.IBackgroundMapView;
import com.baidu.mapapi.offscreen.OffScreenMapNaviHelper;
import com.baidu.mapapi.walknavi.model.RouteGuideKind;
import com.jieli.jl_rcsp.constant.WatchError;
import com.jieli.jl_rcsp.util.JL_Log;
import com.jieli.watchtesttool.R;
import com.jieli.watchtesttool.WatchApplication;
import com.jieli.watchtesttool.ui.function.navigation.engine.AbsNaviEngine;
import com.jieli.watchtesttool.ui.function.navigation.model.NaviInfoData;
import com.jieli.watchtesttool.ui.function.navigation.model.NaviLocationData;
import com.jieli.watchtesttool.ui.function.navigation.model.NaviPoint;

/**
 * BaiduNaviEngine
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/10/08
 * note: 百度骑行导航引擎实现
 * <p>
 * 手机端渲染主实例（{@link BikeNavigateHelper#onCreate} 出的可见视图），投屏取帧另有一路，
 * 由 {@link #captureMode} 在两种实现间切换（UI 上分别叫「截屏」「路网简图」）：
 * <ol>
 *     <li><b>真实地图多实例</b>（{@link #CAPTURE_MODE_MULTI_VIEW}，默认）：与手机主图同源的真实地图，
 *     内容与手机端<b>完全一致</b>（POI / 建筑 / 水域 / 路况都在）；</li>
 *     <li><b>离屏矢量底图</b>（{@link #CAPTURE_MODE_VECTOR}）：按道路几何重绘的简化底图，
 *     只有道路 + 道路名 + 路线，<b>内容明显偏少</b>，但设备侧最稳、可超采样。</li>
 * </ol>
 * 两者都需要「骑行导航多实例」权限（由 {@code BaiduNaviProvider.setupLicense} 取得），
 * 未取得时 {@code startBkgNavi} 返回 0。
 * </p>
 * <p>
 * 另有<b>兜底路径</b>（不是可选项）：多实例未就绪 / 离屏矢量地图创建失败时，退化为对主地图做
 * {@code BaiduMap.snapshot()}，保证投屏仍有画面，见 {@link #snapshotVisibleMap}。
 * </p>
 * <p>
 * 与高德实现的其余差异（部分行为需真机验证，已在对应位置补日志）：
 * <ol>
 *     <li>百度没有「只算路不导航」的展示能力，路线只由 {@code startBikeNavi} 渲染。
 *     因此<b>待机态（投屏前）走「算路 + onCreate 建视图，但推迟 startBikeNavi」</b>——
 *     视图是一张无路线、无车标的普通地图，相机需手动摆到起点（见 {@link #applyStandbyCamera}），
 *     否则没有包围盒可框选会退化到全国视角。
 *     注意 <b>不能</b>用 {@code pause()} 去冻结已经起过的模拟导航：真机实测它既停不住
 *     （{@code onNaviLocationUpdate} 仍以 1Hz 回调、车标继续前进），又会让地图变空白；
 *     而 {@code setSimulateNaviSpeed} 的字节码里 {@code speed <= 0} 直接 return，也用不了 0 速。</li>
 *     <li>{@code onRemainDistanceUpdate}/{@code onRemainTimeUpdate} 的语义是「剩余全程」，
 *     而高德 {@code NaviInfo.getCurStepRetainDistance()} 是「当前分段」，UI 语义存在差异；</li>
 *     <li>{@code getGpsSpeed()} 按 m/s 处理并换算为 km/h，原始值一并打日志便于核对。</li>
 * </ol>
 * </p>
 */
public class BaiduNaviEngine extends AbsNaviEngine {

    /**
     * 模拟导航速度（m/s）
     * <p>
     * ⚠️ 单位是 <b>m/s</b>，不是 km/h：官方 demo 的 {@code BikeNaviMultiActivity} 里写作
     * {@code setSimulateNaviSpeed(15); // m/s}，其余 demo 场景取 2~13。
     * 本常量原为 45 且注释成 km/h，按 m/s 解释即 162 km/h，车标会以肉眼可见的速度冲过整条路线。
     * 取 5 m/s（18 km/h）贴近骑行观感，与 demo 的 {@code BNaviGuideActivity} 一致。
     * </p>
     */
    private static final int SIMULATE_NAVI_SPEED_MPS = 5;

    /**
     * 离屏投屏地图默认<b>投屏尺寸</b>（px）
     * <p>
     * 与 ViewModel 的默认推流目标（240x320）保持一致，避免比例不符导致画面拉伸。
     * 离屏地图的<b>实际渲染尺寸</b>是它乘以 {@link #PROJECTION_CAPTURE_SCALE}（超采样）。
     * 设备协商出真实分辨率后会由 {@link #onTargetFrameSizeChanged} 调整，
     * 因此这里的值只在协商完成前短暂生效。
     * </p>
     */
    private static final int DEFAULT_PROJECTION_WIDTH = 240;
    private static final int DEFAULT_PROJECTION_HEIGHT = 320;

    /**
     * 可选中的取帧方案（顺序即 UI 显示顺序，与字符串 {@code capture_mode_*} 对应）
     * <p>
     * ⚠️ 不含 {@link #CAPTURE_MODE_VISIBLE_MAP}：主地图截图已降级为多实例 / 离屏地图不可用时的
     * 兜底出帧路径（见 {@link #snapshotVisibleMap}），不再是用户可选项。
     * </p>
     */
    private static final int[] SUPPORTED_CAPTURE_MODES = {CAPTURE_MODE_MULTI_VIEW, CAPTURE_MODE_VECTOR};

    /**
     * 当前取帧方式（运行时可切，见 {@link #setCaptureMode}）
     * <p>
     * <b>默认 {@link #CAPTURE_MODE_MULTI_VIEW}（骑行多实例，2026-10-12 起的新结构）</b>：
     * {@code wrapCaptureContainer} 里主地图<b>保持可见</b>当 APP 主显示（待机相机、起终点标记、
     * 层级都由它负责），多实例取帧视图则<b>露在左上角</b>（必须可见才会渲染）。
     * 于是同时拿到「正确的 APP 显示」+「多实例取帧」，代价是界面上多一块小地图
     * （尺寸 = 投屏尺寸 × {@code BaiduMultiNaviCapture.CAPTURE_SCALE}）。
     * </p>
     * <p>
     * ⚠️ {@link #CAPTURE_MODE_VISIBLE_MAP}（截主地图）<b>已不再是可选项</b>：它只作为
     * 多实例 / 离屏地图不可用时的兜底出帧路径存在（见 {@link #snapshotVisibleMap}），
     * 不再出现在 {@link #getSupportedCaptureModes()} 里。
     * </p>
     * <p>
     * ⚠️ <b>历史坑（别再踩）</b>：多实例模式曾经是「主地图设成 INVISIBLE、APP 显示多实例地图」——
     * 而<b>多实例的相机归导航引擎所有</b>，待机态没有路线可跟时会掉到默认层级
     * （实测 level 4 = 大陆级）且不画起终点标记，用户反馈「有起终点后地图不定点、看不到位置，
     * 上周五正常」（周五没有取帧模式机制、主地图是显示的，所以正常）。
     * 另外「把取帧视图压在主地图下层藏起来」也试过：即使 TextureView + {@code setSupBackgroundDraw(true)}
     * 也一帧都拿不到 —— 取帧依赖视图真的被绘制，遮挡/隐藏都不行。
     * </p>
     * <p>
     * 另一条 {@link #CAPTURE_MODE_VECTOR} 离屏矢量底图：<b>结构已与多实例统一</b>
     * （2026-10-12，见 {@link #wrapCaptureContainer} / {@link #applyMirroringLayout}）——
     * 待机态同样显示主地图（此前它是永久隐藏主地图、待机态那块容器还是空的，等于一块白板，
     * 连选点都看不见），投屏中才切到离屏矢量地图。内容偏少、且<b>朝向与手机不一致</b>
     * （2026-10-12 用户反馈过）。
     * </p>
     * <p>
     * ⚠️ <b>static</b>：切换后<b>不立即生效</b>，要退出导航页重新进入才应用 ——
     * 模式决定的是<b>视图结构</b>，而那是在 {@link #wrapCaptureContainer} 里一次性定好的。
     * UI 上切换只改这个静态值，下次进页面读到新值即生效。
     * </p>
     */
    private static int captureMode = CAPTURE_MODE_MULTI_VIEW;

    /**
     * 捕获容器布局状态诊断的延迟（毫秒）
     * <p>
     * 容器要等挂上窗口并布局完才有宽高，{@code prepare} 时读到的都是 0，所以延后一点再打日志。
     * </p>
     */
    private static final long CAPTURE_CONTAINER_CHECK_DELAY_MS = 1000L;

    /**
     * 离屏投屏地图渲染帧率
     * <p>
     * 与基类取帧节拍（{@code INaviEngine.CAPTURE_INTERVAL_DEFAULT_MS} = 200ms，即 5Hz）对齐。
     * 注意本常量只作用于<b>离屏矢量底图</b>；多实例走的是按需取帧，不按这个节拍来。
     * {@code setFps} 的语义（渲染上限还是实际渲染帧率）SDK 未说明，取 5 在两种语义下都不浪费。
     * </p>
     */
    private static final int PROJECTION_FPS = 5;

    /**
     * 离屏矢量底图的超采样倍数
     * <p>
     * 离屏地图按「投屏尺寸 × 该倍数」渲染（见 {@link #projectionCaptureWidth()}），
     * 截图后由 {@code NavigationViewModel} 缩回投屏尺寸再编码：
     * 同带宽下画面更清晰（2x 超采样，等价于抗锯齿），<b>传输尺寸与带宽都不变</b>。
     * 取 1 即关闭超采样。与真实地图多实例的 {@code BaiduMultiNaviCapture.CAPTURE_SCALE} 是同一套思路。
     * </p>
     */
    private static final int PROJECTION_CAPTURE_SCALE = 2;

    /**
     * 投屏地图的缩放层级（百度 zoom：3=全国，11=城市，16=街道，19=最大）
     * <p>
     * <b>调大 = 视野更窄</b>：画面里的内容变少 → JPEG 单帧变小 → 帧率上升。
     * 演变：14f（放宽范围）→ 16f（压帧率）→ <b>20f</b>（2026-10-12 用户要求，
     * 对齐 demo {@code BikeNaviMultiActivity} 里多实例菜单项的 {@code proxy.setDefaultLevel(20)}）。
     * </p>
     * <p>
     * ⚠️ <b>20 比 16 是 16 倍放大</b>（每级翻倍），投屏能看到的<b>地理范围大幅收窄</b>——
     * 这与「客户要求范围比高德大」是直接相反的诉求。当前是用户明确指定优先帧率/街景细节，
     * 若客户再提「范围小」，先把这里调回 16f 或更小。
     * </p>
     * <p>
     * 作用对象随取帧方案不同：多实例走 {@code IMultiNaviView.setDefaultLevel}（返回值有效，确实生效），
     * 离屏矢量走 {@code IBackgroundMapView.setDefaultLevel}（返回值恒为 false，
     * 是否生效见 {@link #PROJECTION_USE_DEFAULT_LEVEL} 的说明）。
     * ⚠️ 主地图的默认层级是另一套设置（{@link #DEFAULT_NAVI_MAP_SCALE}），两者互不传导。
     * </p>
     */
    private static final float PROJECTION_MAP_LEVEL = 20f;

    /**
     * 是否用 {@link #PROJECTION_MAP_LEVEL} 设置投屏地图的默认层级
     * <p>
     * ⚠️ <b>默认关闭。2026-10-10 真机实测：打开它会让投屏画面失去跟车</b>，
     * 用户看到的现象是「范围/位置不对」。证据是同一天的两次会话，取帧路径、超采样尺寸、
     * 视角同步完全一致，唯一差异就是这一处调用：
     * 未调用时首帧中心像素是路线色（{@code ff0000ff}），调用后变成底图底色（{@code ffefeee9}）。
     * 跟车视角下车标必在画面中心、路线必穿过中心，中心只剩底色即说明相机没跟车。
     * </p>
     * <p>
     * 根因：{@code BackgroundDrawMapView.setDefaultLevel} 下层是
     * {@code WNaviGuidance.setExtDefaultLevel(level, tag)}（JNI 调用），设的是「扩展<b>默认</b>层级」，
     * 不是「当前层级」；导航已经在跑的时候改它会把相机的跟随状态顶掉。
     * </p>
     * <p>
     * 另注：该方法的返回值<b>恒为 false</b>（字节码正常路径末尾也是 {@code iconst_0; ireturn}），
     * 所以日志里的 {@code setDefaultLevel : false} 不代表设置失败，不能拿它当判据。
     * 要扩大范围请换杠杆（{@code setMapDpiScale} / {@code setNaviMapMargin} / 全览）。
     * </p>
     */
    private static final boolean PROJECTION_USE_DEFAULT_LEVEL = false;

    /**
     * 投屏离屏地图是否「正北朝上」
     * <p>
     * <b>false = 车头朝上</b>，与主实例的 {@code EN_Rotate_Mode_Car} 对齐（默认值）。
     * 朝向是【实例级】设置，主实例调 {@code setRotateMode} 不会传导到离屏实例，
     * 必须在这里显式设一次，否则会出现「手机车头朝上、投屏正北朝上」——
     * 真机上表现为「投屏画面方向与手机不一致」。
     * </p>
     * <p>
     * 语义依据（字节码）：主实例 {@code EN_Rotate_Mode_Car} → mode 0、
     * {@code EN_Rotate_Mode_Map} → mode 1；离屏 {@code setNorthMode(b)} 下层是
     * {@code WNaviGuidance.setExtRotateMode(b ? 1 : 0, tag)}，与主实例的 mode 同义。
     * 若真机上发现方向反了，把这里改成 {@code true} 即可。
     * </p>
     */
    private static final boolean PROJECTION_NORTH_UP = false;

    /**
     * 投屏取帧前的预热时长（毫秒）
     * <p>
     * 真机实测：离屏实例创建后直接开播，开头连续几帧字节完全相同（黑屏），约 1.9 s 才恢复；
     * 而创建后间隔 4.7 s 再开播，首帧即有画面。取 2500 ms 在「首帧有画面」与
     * 「点击到出图的等待感」之间折中。
     * </p>
     */
    private static final long STREAMING_WARM_UP_MS = 2500L;

    /**
     * 待机态地图缩放级别（百度 zoom：3=全国，11=城市，16=街道，19=最大）
     * <p>
     * 待机时没有路线，导航视图没有可框选的包围盒，默认会退化到全国视角，必须手动定位。
     * </p>
     */
    private static final float STANDBY_ZOOM = 16f;

    /**
     * 主地图的默认层级（百度 zoom：3=全国，11=城市，16=街道，19=最大）
     * <p>
     * 对应 demo 的 {@code mNaviHelper.setDefaultNaviMapScale(20)}（「主地图默认地图等级」菜单项）。
     * 导航视图没有可框选的包围盒时（例如待机态）SDK 会退化到<b>全国视角</b>，设成 20 让默认视角落在街道级。
     * </p>
     * <p>
     * ⚠️ 只作用于<b>主实例</b>：多实例模式下主地图是 INVISIBLE、APP 显示的是多实例地图，
     * 那边的层级由 {@link #PROJECTION_MAP_LEVEL} 控制（两者是相互独立的实例级设置）。
     * </p>
     */
    private static final int DEFAULT_NAVI_MAP_SCALE = 20;

    /**
     * 是否开启主地图的实时路况
     * <p>
     * 对应 demo 的 {@code mNaviHelper.getNaviMap().getMap().setTrafficEnabled(...)}（「路况开关」菜单项）。
     * </p>
     * <p>
     * ⚠️ 同样只作用于主实例；多实例地图那边由 {@code BaiduMultiNaviCapture.SHOW_TRAFFIC} 控制。
     * 彩色路段是高熵内容，开启后投屏单帧会变大、帧率下降——要压帧率时优先关它。
     * </p>
     */
    private static final boolean ENABLE_TRAFFIC = true;

    /**
     * 米/秒 → 千米/小时
     */
    private static final float MPS_TO_KMH = 3.6f;

    /**
     * 判断「同一条路线」时经纬度的容差（度）
     */
    private static final double ROUTE_EPSILON = 1e-6;

    /**
     * 日志标签
     */
    private final String tag = getClass().getSimpleName();

    /**
     * 百度骑行导航单例
     * <p>
     * 非 final：百度的 {@code quit()} / {@code onDestroy()} 会把 SDK 静态单例置空（字节码确认），
     * 这些调用之后必须用 {@link #refreshNaviHelper()} 重新获取，否则后续调用都打在已废弃的实例上。
     * </p>
     */
    private BikeNavigateHelper naviHelper = BikeNavigateHelper.getInstance();
    /**
     * 导航信息累积对象（百度的距离与时间来自两个独立回调，这里合并后统一上报）
     */
    private final NaviInfoData naviInfoData = new NaviInfoData();

    /**
     * 宿主 Activity（onCreateView 传入，onDestroyView 清空，避免持有泄漏）
     */
    private Activity activity;
    /**
     * 引擎是否已初始化
     * <p>
     * 只能用这个自己的标记判断，<b>不能用 {@code naviHelper.isInitEngine()}</b>：
     * 后者读的是 SDK 内部字段，{@code initNaviEngine} 一调用就同步置 true（字节码确认），
     * 此时异步初始化尚未完成，据此建视图会崩在 {@code WalkUIController} 的 marker 上。
     * </p>
     */
    private boolean engineInitialized = false;
    /**
     * 是否已发起引擎初始化且仍在等待回调（用于避免重复发起）
     */
    private boolean initRequested = false;
    /**
     * 视图是否已创建（用于保证视图销毁只执行一次）
     */
    private boolean viewCreated = false;
    /**
     * 宿主是否处于 resumed 状态（视图异步创建时用于补齐 resume）
     */
    private boolean resumed = false;
    /**
     * 是否正在主动退出导航
     * <p>
     * {@code BikeNavigateHelper.quit()} 会在内部<b>同步</b>回调 {@link IBNaviStatusListener#onNaviExit()}。
     * 若不屏蔽，该回调会经 ViewModel 的 onNaviExited 再次进入 {@link #stopNavi()} → {@code quit()}，
     * 形成无限递归（实测 StackOverflowError，且停止指令被反复下发）。
     * 此标记用于区分「我们主动退出」与「用户点 SDK 自带按钮退出」。
     * </p>
     */
    private boolean stopping = false;
    /**
     * 是否已回调过初始化结果（stopNavi 会复位引擎并再次初始化，这里避免界面重复走初始化流程）
     */
    private boolean initNotified = false;
    /**
     * 待算路的起点/终点（引擎未就绪时暂存）
     */
    private NaviPoint pendingStart;
    private NaviPoint pendingEnd;
    private boolean pendingAutoStartNavi = false;
    private boolean hasPendingRoute = false;
    /**
     * 上一次算路成功的起终点（用于判断能否复用已有导航）
     */
    private NaviPoint plannedStart;
    private NaviPoint plannedEnd;

    /**
     * 视图创建回调
     * <p>
     * 由 {@link #onCreateView} 保存后<b>长期持有</b>，不是一次性消费：
     * 百度的 {@code quit()} 会把视图一起销毁，而 {@link #stopNavi()} 必须走 {@code quit()}
     * （它没有「只停导航不销毁视图」的接口），所以停止之后再次算路必须<b>重新建一次视图</b>
     * 并重新交给调用方，否则导航会跑在一个已被拆掉的视图上——表现为手机地图空白/不响应。
     * </p>
     */
    private OnViewCreatedCallback viewCallback;

    /**
     * 当前离屏渲染尺寸（设备协商出推流分辨率后会更新）
     */
    private int projectionWidth = DEFAULT_PROJECTION_WIDTH;
    private int projectionHeight = DEFAULT_PROJECTION_HEIGHT;

    /**
     * 多实例取帧的承载容器
     * <p>
     * ⚠️ 它<b>必须可见</b>（摆到主地图上层，见 {@link #wrapCaptureContainer}）：百度这套截图
     * 要求地图处于可见/已渲染状态，被遮住时会出全黑图。尺寸由
     * {@link BaiduMultiNaviCapture#prepare} 按「投屏尺寸 × 超采样倍数」设置。
     * </p>
     */
    private FrameLayout captureContainer;
    /**
     * 主地图视图（SDK 的导航视图，APP 在待机态显示它；投屏中被隐藏）
     * <p>
     * 由 {@link #wrapCaptureContainer} 记下，供 {@link #setMirroring} 按投屏状态切换显示。
     * </p>
     */
    private View mainMapView;
    /**
     * 真实地图多实例（null 表示未启用或创建失败，此时退回其它取帧方式）
     */
    private BaiduMultiNaviCapture multiNaviCapture;
    /**
     * 待机态的相机是否还欠多实例地图一次摆放
     * <p>
     * {@link #applyStandbyCamera} 执行时多实例地图往往还没创建（它在 {@code wrapCaptureContainer}
     * 里 post 出来，晚于算路回调），那时先记下这笔账，等 {@link #prepareMultiNaviCapture} 就绪后补上；
     * 开始导航（{@link #startBikeNavi}）会把它清掉——导航中相机会被引擎接管，不该再手动摆。
     * </p>
     */
    private boolean mirroring = false;

    /**
     * 离屏投屏地图实例（null 表示未启用或创建失败）
     * <p>
     * volatile 为防御性声明：引擎回调已统一切到主线程，与截图同线程，理论上无需同步。
     * </p>
     */
    private volatile IBackgroundMapView projectionMapView;
    /**
     * 离屏后台导航实例 tag（{@code <= 0} 表示未启动）
     */
    private int bkgNaviTag = 0;
    /**
     * 离屏后台导航是否已启动
     */
    private boolean bkgNaviStarted = false;

    /**
     * 离屏地图最近渲染出的一帧（由 {@code setScreenShotCallback} 异步回调写入）
     * <p>
     * volatile：回调线程未定义（SDK 内部经 Handler 派发，通常就是主线程），而截图在主线程读取。
     * 只持有引用、不做任何回收——这张位图同时是 SDK 自己视图的背景，归属不在我们这边。
     * </p>
     */
    private volatile Bitmap latestProjectionFrame;
    /**
     * 离屏地图已渲染帧的序号（每回调一次 +1）
     */
    private volatile int projectionFrameSeq = 0;
    /**
     * 已交付给编码侧的帧序号（用于跳过重复帧，避免把同一张图重复推给设备、白占蓝牙带宽）
     */
    private int deliveredProjectionSeq = 0;

    @Override
    public void onCreateView(@NonNull Activity activity, @Nullable Bundle savedInstanceState,
                             @NonNull OnViewCreatedCallback callback) {
        this.activity = activity;
        // 百度要求 onCreate(activity) 在「算路成功之后」调用：
        // WalkUIController 构造时要用规划路线建起终点/车标 marker，没有路线时位置为空，
        // 会抛 "marker's position can not be null"。因此这里一律挂起，
        // 等首次算路成功后由 onRoutePlanSuccess 创建视图。
        JL_Log.d(tag, "onCreateView", "defer view creation until first route planned.");
        viewCallback = callback;
    }

    @Override
    public void onResume() {
        resumed = true;
        // 视图尚未创建（等引擎就绪）时先记下，创建后会补一次 resume
        if (!viewCreated) return;
        naviHelper.resume();
        final BaiduMultiNaviCapture capture = multiNaviCapture;
        if (null != capture) capture.onResume();
    }

    @Override
    public void onPause() {
        resumed = false;
        if (!viewCreated) return;
        naviHelper.pause();
        final BaiduMultiNaviCapture capture = multiNaviCapture;
        if (null != capture) capture.onPause();
    }

    @Override
    public void onDestroyView() {
        viewCallback = null;
        releaseMultiNaviCapture();
        releaseProjection();
        releaseNaviView();
        activity = null;
    }

    @Override
    public void init() {
        initEngine();
    }

    @Override
    public void destroy() {
        JL_Log.d(tag, "destroy", "isInitEngine : " + naviHelper.isInitEngine()
                + ", isNaviStanding : " + naviHelper.isNaviStanding());
        // 兜底：正常流程下视图销毁已先于引擎销毁完成
        releaseMultiNaviCapture();
        releaseProjection();
        if (viewCreated) {
            // 视图已创建：由 releaseNaviView 负责 quit/onDestroy，并在内部刷新单例
            releaseNaviView();
        } else if (initRequested || engineInitialized) {
            // 视图未创建但引擎已初始化（例如视图请求被丢弃），这里补一次引擎释放
            naviHelper.unInitNaviEngine();
            refreshNaviHelper();
        }
        activity = null;
        engineInitialized = false;
        initRequested = false;
        initNotified = false;
        viewCallback = null;
        hasPendingRoute = false;
        pendingStart = null;
        pendingEnd = null;
        plannedStart = null;
        plannedEnd = null;
    }

    @Override
    public void calculateRoute(@NonNull NaviPoint start, @NonNull NaviPoint end, boolean autoStartNavi) {
        pendingStart = start;
        pendingEnd = end;
        pendingAutoStartNavi = autoStartNavi;
        hasPendingRoute = true;
        // 待机态下路线尚未 startBikeNavi 渲染过，isNavigating() 为 false
        JL_Log.d(tag, "calculateRoute", "start : " + start + ", end : " + end
                + ", autoStartNavi : " + autoStartNavi + ", engineInitialized : " + engineInitialized
                + ", isNavigating : " + naviHelper.isNavigating() + ", viewCreated : " + viewCreated);
        // 待机态：视图已建好但尚未开始导航（百度路线只由 startBikeNavi 渲染，此刻画面无路线）
        if (viewCreated && !naviHelper.isNavigating()) {
            if (isSameRoute(start, end)) {
                hasPendingRoute = false;
                if (autoStartNavi) {
                    // 待机 → 投屏：视图已就绪，直接启动导航，省掉一次网络算路
                    JL_Log.d(tag, "calculateRoute", "standby reuse: start navi without replan.");
                    startBikeNavi();
                } else {
                    // 已在待机态，只把相机重新摆到起点（相机可能被 SDK 复位过）
                    JL_Log.d(tag, "calculateRoute", "standby already prepared, refresh camera.");
                    applyStandbyCamera(start);
                }
                return;
            }
            // 起终点变了：待机视图里的起终点 marker 是按旧路线建的，必须整体重建。
            // hasPendingRoute 仍为 true，重建完成后由 engineInitSuccess 补算路。
            JL_Log.w(tag, "calculateRoute", "standby route changed, rebuild navi session.");
            resetForReplan();
            return;
        }
        // 百度不支持导航中重新算路（会返回 NAVI_STATUS_ERROR），因此已在导航时不再算路
        if (naviHelper.isNavigating()) {
            if (isSameRoute(start, end)) {
                JL_Log.d(tag, "calculateRoute", "route unchanged, reuse current navigation.");
                hasPendingRoute = false;
                if (autoStartNavi) {
                    // 已在导航中（理论上不会走到：投屏路径已由上面的待机分支接管），保底同步一次状态
                    naviHelper.resume();
                    naviHelper.setSimulateNaviSpeed(SIMULATE_NAVI_SPEED_MPS);
                    switchToFollowView();
                    notifyRouteCalculated(true);
                }
                return;
            }
            // 起终点变了：百度不支持导航中重新算路（会回调 NAVI_STATUS_ERROR），只能整体重建。
            // hasPendingRoute 仍为 true，重建完成后由 engineInitSuccess 补算路。
            JL_Log.w(tag, "calculateRoute", "route changed while navigating, rebuild navi session.");
            resetForReplan();
            return;
        }
        if (!engineInitialized) {
            // 引擎尚未就绪，等 engineInitSuccess 后补算路
            JL_Log.w(tag, "calculateRoute", "engine not initialized, route plan deferred.");
            return;
        }
        planRoute();
    }

    @Override
    public void stopNavi() {
        if (stopping) {
            // 由 quit() 的同步 onNaviExit 回调重入，直接忽略，避免无限递归
            JL_Log.d(tag, "stopNavi", "already stopping, ignore re-entrant call.");
            return;
        }
        if (!engineInitialized) {
            JL_Log.d(tag, "stopNavi", "engine not initialized, ignore.");
            return;
        }
        stopping = true;
        try {
            JL_Log.d(tag, "stopNavi", "isNavigating : " + naviHelper.isNavigating());
            // 先释放投屏取帧资源，再退出导航引擎（顺序与 demo 的 BackgroundNaviService.onDestroy 一致）
            releaseMultiNaviCapture();
            releaseProjection();
            // 百度没有「只停导航、保留视图」的接口，quit 会连视图一起销毁；
            // 因此这里必须走 releaseNaviView（它会把 viewCreated 置回 false，
            // 让下次算路重新建视图），而不是直接 quit 却留着 viewCreated=true。
            releaseNaviView();
            engineInitialized = false;
            initRequested = false;
        } finally {
            stopping = false;
        }
        // 立即复位引擎，保证下次算路可用；initNotified 已置位，复位不会再回调界面初始化流程
        initEngine();
    }

    /**
     * 重置导航会话以便重新算路（起终点变更时用）
     * <p>
     * 百度不支持导航中重新算路，只能整体重建：先释放离屏实例、再退出并销毁视图
     * （{@link #releaseNaviView()} 会把 {@code viewCreated} 置回 false，使下次算路成功后
     * 重新建视图并交回调用方），最后重新初始化引擎。
     * 调用前须保证 {@code hasPendingRoute} 为 true，重建完成后由 engineInitSuccess 补算路。
     * </p>
     */
    private void resetForReplan() {
        JL_Log.d(tag, "resetForReplan", "rebuild navigation session for new route.");
        releaseMultiNaviCapture();
        releaseProjection();
        releaseNaviView();
        engineInitialized = false;
        initRequested = false;
        initEngine();
    }

    @Override
    protected void onCaptureFrame(@NonNull OnFrameCapturedCallback callback) {
        // ① 路网简图：取离屏矢量地图渲染出的「最近一帧」（出图走 SDK 的异步回调，见 startProjection）。
        // 没有新帧就返回 null（跳过本帧），不要退到主地图截图 —— 那会把手机比例的帧混进投屏流。
        if (captureMode == CAPTURE_MODE_VECTOR) {
            if (null != projectionMapView) {
                Bitmap frame = takeLatestProjectionFrame();
                if (null == frame) {
                    JL_Log.d(tag, "onCaptureFrame", "no new projection frame, skip this frame.");
                }
                callback.onFrameCaptured(frame);
                return;
            }
            // 离屏矢量地图未创建（无多实例权限 / 创建失败）：退化为主地图截图
            JL_Log.w(tag, "onCaptureFrame", "projection not ready, fallback to visible map snapshot.");
            snapshotVisibleMap(callback);
            return;
        }
        // ② 默认：真实地图多实例（捕获容器已改成可见，见 wrapCaptureContainer）
        BaiduMultiNaviCapture capture = multiNaviCapture;
        if (null != capture && capture.isPrepared() && capture.isReady()) {
            capture.screenshot(callback::onFrameCaptured);
            return;
        }
        // 未就绪（未创建 / 未绑定导航）也退到主地图截图，保证投屏仍有画面
        JL_Log.w(tag, "onCaptureFrame", "multi navi capture not ready, fallback to visible map snapshot.");
        snapshotVisibleMap(callback);
    }

    /**
     * 兜底出帧：对主地图做异步 {@code snapshot()}
     * <p>
     * 只在多实例 / 离屏矢量地图不可用时走这条路，<b>不是</b>可选的取帧方案
     * （它已从 {@link #getSupportedCaptureModes()} 中移除）。
     * 截出来是手机地图容器的比例，由 {@code NavigationViewModel} 缩放到投屏尺寸。
     * </p>
     * <p>
     * ⚠️ 百度这套 snapshot 要求地图处于<b>可见/已渲染</b>状态：被遮挡的地图会出全黑图。
     * 异步回调，防重叠与超时重发由基类节拍负责。
     * </p>
     */
    private void snapshotVisibleMap(@NonNull OnFrameCapturedCallback callback) {
        MapView visibleMap = naviHelper.getNaviMap();
        if (null == visibleMap) {
            JL_Log.w(tag, "snapshotVisibleMap", "navi map view is not ready.");
            callback.onFrameCaptured(null);
            return;
        }
        visibleMap.getMap().snapshot(callback::onFrameCaptured);
    }

    @Override
    public void setMirroring(boolean mirroring) {
        // 视图操作需在主线程（调用方是流媒体状态回调）
        runOnMain(() -> {
            this.mirroring = mirroring;
            applyMirroringLayout();
        });
    }

    /**
     * 按投屏状态切换视图结构（多实例与路网简图共用同一套结构）
     * <p>
     * <b>待机态</b>：主地图可见 —— 选点、定位、待机相机都靠它（取帧视图此时没有路线可跟，
     * 相机会掉到默认层级且不画起终点标记，这正是「有起终点后地图不定点、看不到位置」的根因）；
     * 取帧视图<b>隐藏</b>（用户要求：未投屏时不要看到那块小地图）。
     * </p>
     * <p>
     * <b>投屏中</b>：隐藏主地图、显示取帧视图（多实例跟车 / 矢量离屏地图），APP 显示的就是投屏内容。
     * </p>
     * <p>
     * ⚠️ <b>取帧视图必须已渲染才有帧</b>（遮挡/隐藏都不渲染，实测过两次），所以
     * {@code setMirroring(true)} 要<b>在预热期间</b>就调（见
     * {@code NavigationViewModel.scheduleStreamingStart}），让它先渲染约 2.5 s，
     * 等推流真正开始时首帧就是有画面的；否则开头几帧会是空白。
     * </p>
     */
    private void applyMirroringLayout() {
        final View mainMap = mainMapView;
        final FrameLayout container = captureContainer;
        if (null == mainMap || null == container) return;
        if (mirroring) {
            mainMap.setVisibility(View.INVISIBLE);
            // ⚠️ 不能铺满：容器尺寸 = 出图尺寸，而地图容器接近正方形、投屏是 3:4，
            // 铺满后缩到投屏尺寸会被横向压扁约 1.4 倍（用户反馈「画面拉伸严重」）。
            // 按投屏宽高比取最大可放置尺寸并居中 —— 等比缩放、不变形，同时尽量占满屏幕。
            final View parent = (View) container.getParent();
            container.setLayoutParams(BaiduMultiNaviCapture.buildMirroringParams(
                    projectionWidth, projectionHeight,
                    null == parent ? 0 : parent.getWidth(),
                    null == parent ? 0 : parent.getHeight()));
            container.setVisibility(View.VISIBLE);
        } else {
            mainMap.setVisibility(View.VISIBLE);
            container.setLayoutParams(
                    BaiduMultiNaviCapture.buildCaptureParams(projectionWidth, projectionHeight));
            // 未投屏时不显示取帧视图（此刻不取帧，不需要它渲染；投屏前会先显示出来预热）
            container.setVisibility(View.INVISIBLE);
        }
        JL_Log.d(tag, "applyMirroringLayout", "mirroring : " + mirroring
                + ", container : " + container.getLayoutParams().width + "x"
                + container.getLayoutParams().height + ", visible : " + (mirroring ? "VISIBLE" : "INVISIBLE")
                + ", mainMap : " + (mirroring ? "INVISIBLE" : "VISIBLE"));
    }

    @Override
    public long getCaptureIntervalMs() {
        // 全部取帧方案统一按需：上一帧整帧发送完成后，由 NavigationViewModel 驱动下一帧。
        // ① 多实例与兜底截图是「主动请求式」：调一次 screenshot()/snapshot() 就要真渲染并读回整屏，
        // 实测单次 41 ms、位图 1176x1115（ARGB 约 5.2 MB），固定 5Hz 请求会让大部分取帧白做
        //（2026-10-12 实测：577 次取帧只发出 177 帧，全程白付 23 s 主线程时间与约 3 GB 位图分配）。
        // ② 矢量底图虽是 SDK 推模型（setScreenShotCallback 渲染一帧回调一次），但 takeLatestProjectionFrame()
        // 只是比较 seq、有新帧才拷贝，没新帧返回 null 的成本可忽略；返回 null 时 AbsNaviEngine 会在
        // ON_DEMAND_RETRY_DELAY_MS（100 ms）后自动重试，取帧不会永久停住。
        // 因此固定节拍不再需要：它反而把矢量出帧率压到 5Hz 以下，且每帧发送完还要空等剩余节拍。
        return CAPTURE_INTERVAL_ON_DEMAND;
    }

    @Override
    public void moveToLocation(@NonNull NaviPoint point) {
        // 只摆主地图 —— 待机态 APP 显示的就是它。多实例取帧视图此刻是隐藏的（不渲染），
        // 投屏中它的相机又归导航引擎所有（我们设了也会被顶掉），所以不摆它。
        MapView mapView = naviHelper.getNaviMap();
        if (null == mapView) {
            JL_Log.w(tag, "moveToLocation", "navi map view is not ready, ignore.");
            return;
        }
        // 地图操作需在主线程（调用方是定位回调）
        runOnMain(() -> {
            try {
                BaiduMap map = mapView.getMap();
                if (null == map) return;
                JL_Log.d(tag, "moveToLocation", "point : " + point);
                map.animateMapStatus(MapStatusUpdateFactory.newLatLng(toLatLng(point)));
            } catch (Exception e) {
                JL_Log.e(tag, "moveToLocation", "move camera failed. " + e);
            }
        });
    }

    @Override
    public void onTargetFrameSizeChanged(int width, int height) {
        if (width <= 0 || height <= 0) return;
        // 调用方是设备协商回调（非主线程），涉及 Surface/LayoutParams，需切回主线程
        runOnMain(() -> {
            if (width == projectionWidth && height == projectionHeight) return;
            projectionWidth = width;
            projectionHeight = height;
            if (captureMode == CAPTURE_MODE_MULTI_VIEW) {
                BaiduMultiNaviCapture capture = multiNaviCapture;
                if (null != capture) {
                    JL_Log.d(tag, "onTargetFrameSizeChanged", "size : " + width + "x" + height);
                    capture.resize(width, height);
                    // resize 会把容器缩回左上角小块，投屏中要按铺满重新应用一次（幂等）
                    applyMirroringLayout();
                }
                return;
            }
            final IBackgroundMapView view = projectionMapView;
            JL_Log.d(tag, "onTargetFrameSizeChanged", "size : " + width + "x" + height
                    + ", projection ready : " + (null != view));
            if (null == view) {
                // 离屏地图尚未创建（或创建失败），下次 startProjection 会直接按新尺寸创建
                return;
            }
            try {
                OffScreenMapNaviHelper.getInstance().changeViewSize(view,
                        projectionCaptureWidth(), projectionCaptureHeight());
                JL_Log.d(tag, "onTargetFrameSizeChanged", "changeViewSize : "
                        + projectionCaptureWidth() + "x" + projectionCaptureHeight());
            } catch (Exception e) {
                // 调整失败不致命：保持原尺寸，后续由 ViewModel 缩放兜底
                JL_Log.e(tag, "onTargetFrameSizeChanged", "changeViewSize failed. " + e);
            }
        });
    }

    @Override
    public void setCaptureMode(int mode) {
        if (mode == captureMode) return;
        if (!isModeSupported(mode)) {
            JL_Log.w(tag, "setCaptureMode", "unsupported capture mode : " + mode + ", ignore.");
            return;
        }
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
        return SUPPORTED_CAPTURE_MODES.clone();
    }

    /**
     * 该取帧方案是否为可选方案（见 {@link #SUPPORTED_CAPTURE_MODES}）
     */
    private static boolean isModeSupported(int mode) {
        for (int supported : SUPPORTED_CAPTURE_MODES) {
            if (supported == mode) return true;
        }
        return false;
    }

    /**
     * 离屏矢量底图的渲染宽（投屏尺寸 × 超采样倍数）
     * <p>
     * 截图交给 ViewModel 时会按投屏尺寸缩放，所以这里放大渲染不会增加蓝牙带宽。
     * </p>
     */
    private int projectionCaptureWidth() {
        return projectionWidth * PROJECTION_CAPTURE_SCALE;
    }

    /**
     * 离屏矢量底图的渲染高（投屏尺寸 × 超采样倍数）
     */
    private int projectionCaptureHeight() {
        return projectionHeight * PROJECTION_CAPTURE_SCALE;
    }

    @Override
    public long getStreamingWarmUpMs() {
        return STREAMING_WARM_UP_MS;
    }

    /**
     * 应用主地图的选项（默认层级、路况）
     * <p>
     * 对齐 demo {@code BikeNaviMultiActivity} 的两个菜单项：{@code setDefaultNaviMapScale(20)} 与
     * {@code getNaviMap().getMap().setTrafficEnabled(true)}。
     * </p>
     * <p>
     * ⚠️ <b>只作用于主实例</b>。投屏中主地图被设为 INVISIBLE、APP 显示的是取帧视图，
     * 所以屏幕上看到的效果来自 {@code BaiduMultiNaviCapture} 那边（{@code setMapLevel} / {@code SHOW_TRAFFIC}）；
     * 这里设的是<b>待机态</b>（APP 显示主地图时）以及兜底截图路径的选项。
     * </p>
     */
    private void applyMainMapOptions() {
        MapView mapView = naviHelper.getNaviMap();
        BaiduMap map = null == mapView ? null : mapView.getMap();
        boolean scaleOk = naviHelper.setDefaultNaviMapScale(DEFAULT_NAVI_MAP_SCALE);
        boolean trafficOn = false;
        if (null != map && ENABLE_TRAFFIC) {
            map.setTrafficEnabled(true);
            trafficOn = map.isTrafficEnabled();
        }
        JL_Log.d(tag, "applyMainMapOptions", "setDefaultNaviMapScale : " + scaleOk
                + " (scale " + DEFAULT_NAVI_MAP_SCALE + ")"
                + ", enableTraffic : " + ENABLE_TRAFFIC + " -> trafficOn : " + trafficOn);
    }

    /**
     * 待机态把地图的相机移到起点并放大
     * <p>
     * 待机时没有路线，导航视图没有可框选的包围盒，SDK 会退化到全国视角（范围大到没有参考价值），
     * 因此这里手动定位到起点。
     * </p>
     * <p>
     * 只摆<b>主地图</b> —— 待机态 APP 显示的就是它（多实例取帧视图此时是隐藏的，摆它没有意义）。
     * </p>
     *
     * @param point 起点坐标
     */
    private void applyStandbyCamera(@NonNull NaviPoint point) {
        MapView mapView = naviHelper.getNaviMap();
        if (null == mapView) {
            JL_Log.w(tag, "applyStandbyCamera", "navi map view is not ready.");
            return;
        }
        runOnMain(() -> {
            try {
                BaiduMap map = mapView.getMap();
                if (null == map) return;
                JL_Log.d(tag, "applyStandbyCamera", "point : " + point + ", zoom : " + STANDBY_ZOOM);
                map.animateMapStatus(MapStatusUpdateFactory.newLatLngZoom(toLatLng(point), STANDBY_ZOOM));
            } catch (Exception e) {
                JL_Log.e(tag, "applyStandbyCamera", "move camera failed. " + e);
            }
        });
    }

    /**
     * 初始化导航引擎（幂等：已初始化时不再重复调用）
     */
    private void initEngine() {
        if (engineInitialized || initRequested) {
            JL_Log.d(tag, "initEngine", "engine init already done or in progress.");
            return;
        }
        initRequested = true;
        try {
            naviHelper.initNaviEngine(getAppContext(), mEngineInitListener);
        } catch (Exception e) {
            JL_Log.e(tag, "initEngine", "initNaviEngine failed. " + e);
            initRequested = false;
            engineInitialized = false;
            notifyInitFailedOnce(WatchError.ERR_FAT_INIT, e.getMessage());
        }
    }

    /**
     * 创建百度导航视图并回调调用方
     * <p>
     * 必须在 {@code initNaviEngine} 成功之后调用，否则 SDK 内部会因 MapView 为空而抛异常。
     * </p>
     *
     * @param callback 视图创建结果回调
     */
    private void createNaviView(@NonNull OnViewCreatedCallback callback) {
        if (null == activity) {
            JL_Log.e(tag, "createNaviView", "Activity is not attached.");
            callback.onViewCreated(null);
            return;
        }
        // 隐藏 SDK 自带控件：本页已有自己的顶栏与信息栏（须在 onCreate 之前设置）
        BikeNaviDisplayOption displayOption = new BikeNaviDisplayOption()
                .runInFragment(true)
                .showSpeedLayout(false)
                .showTopGuideLayout(false)
                .showLocationImage(false)
                .showBottomGuideLayout(false)
                .showDialogEnable(false)
                .showExitDialogEnable(false);
        naviHelper.setBikeNaviDisplayOption(displayOption);
        View view = naviHelper.onCreate(activity);
        JL_Log.d(tag, "createNaviView", "create baidu navi view. view : " + view);
        if (null == view) {
            JL_Log.e(tag, "createNaviView", "BikeNavigateHelper.onCreate returned null.");
            callback.onViewCreated(null);
            return;
        }
        viewCreated = true;
        // 待机态验证用：确认视图建好后地图可用、且尚未进入导航
        JL_Log.d(tag, "createNaviView", "naviMap : " + naviHelper.getNaviMap()
                + ", isNavigating : " + naviHelper.isNavigating());
        naviHelper.setBikeNaviStatusListener(mStatusListener);
        naviHelper.setRouteGuidanceListener(activity, mRouteGuidanceListener);
        naviHelper.setNaviLocationListener(mNaviLocationListener);
        applyMainMapOptions();
        if (resumed) {
            // onResume 早于视图创建到达（视图是异步创建的），这里补一次，保证地图开始渲染
            naviHelper.resume();
        }
        callback.onViewCreated(wrapCaptureContainer(view));
    }

    /**
     * 按取帧方案决定「交给 Fragment 显示的视图」
     * <p>
     * 两种取帧方案都让 APP 上显示<b>投屏取帧的那块地图本身</b>，只是来源不同：
     * </p>
     * <ul>
     *     <li><b>多实例</b>（{@link #CAPTURE_MODE_MULTI_VIEW}）：承载容器里放多实例地图；</li>
     *     <li><b>路网简图</b>（{@link #CAPTURE_MODE_VECTOR}）：承载容器里放离屏矢量地图 ——
     *     {@code IBackgroundMapView} 的实现继承自 {@code ViewGroup}，本身就是一个可显示的 View，
     *     见 {@link #attachProjectionToContainer}。</li>
     * </ul>
     * <p>
     * 投屏中要把 SDK 主视图设为 {@code INVISIBLE} —— 它仍留在视图树里（SDK 的算路/导航要操作它），
     * 只是不绘制，否则 APP 上会同时出现两块地图。
     * </p>
     * <p>
     * ⚠️ 承载容器<b>必须可见</b>（百度这套截图要求地图处于已渲染状态），所以它加在主视图<b>之后</b>（压在上面）。
     * </p>
     *
     * @param sdkView SDK 导航视图
     * @return 交给调用方的视图
     */
    private View wrapCaptureContainer(@NonNull View sdkView) {
        if (null == activity) return sdkView;
        FrameLayout wrapper = new FrameLayout(activity);
        FrameLayout.LayoutParams fullParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT);
        FrameLayout container = new FrameLayout(activity);
        captureContainer = container;
        // 两种取帧方案（多实例 / 路网简图）用同一套视图结构，只有取帧源不同：
        // ① 主地图<b>保持可见</b>当 APP 的主显示 —— 待机相机、起终点标记、层级都由它负责
        //   （取帧视图的相机归导航引擎所有，待机态没有路线可跟时会掉到默认层级且不画标记，
        //   所以不能让取帧视图当 APP 的主显示）；
        // ② 取帧视图由 applyMirroringLayout() 按投屏状态切换显隐：待机态隐藏、投屏中铺在界面上
        //   —— 它必须<b>可见</b>才会渲染，遮挡/隐藏都拿不到帧（实测过两次）。
        wrapper.addView(sdkView, fullParams);
        mainMapView = sdkView;
        wrapper.addView(container,
                BaiduMultiNaviCapture.buildCaptureParams(projectionWidth, projectionHeight));
        JL_Log.d(tag, "wrapCaptureContainer", "captureMode : " + captureMode
                + ", main map visible, capture view at top-left. container : "
                + container.getLayoutParams().width + "x" + container.getLayoutParams().height);
        if (captureMode == CAPTURE_MODE_MULTI_VIEW) {
            // ⚠️ 等容器 attach 并布局完再注入多实例视图：demo 里 injectMultiNaviView 的容器
            // （frameLayout）是 setContentView 之后拿到的、已处于 attached 状态，而本工程的容器
            // 此刻还没被 addView 到界面 —— 多实例视图可能因此初始化不完整（表现为渲染全黑）。
            // View.post 在未 attach 时会挂起，attach 之后才执行。
            container.post(this::prepareMultiNaviCapture);
        }
        // 路网简图的地图由 startProjection() 创建，随后经 attachProjectionToContainer() 挂进来
        // 归一化到「待机态」外观：主地图可见、取帧视图隐藏
        applyMirroringLayout();
        return wrapper;
    }

    /**
     * 创建真实地图多实例（多实例取帧用）
     * <p>
     * 失败（无多实例权限 / 实例数超限 / SDK 异常）时不启用，{@link #onCaptureFrame} 会退回可见地图截图。
     * </p>
     */
    private void prepareMultiNaviCapture() {
        if (null == captureContainer || null == activity) return;
        if (null != multiNaviCapture && multiNaviCapture.isPrepared()) return;
        BaiduMultiNaviCapture capture = new BaiduMultiNaviCapture();
        if (!capture.prepare(activity, captureContainer, projectionWidth, projectionHeight)) {
            JL_Log.e(tag, "prepareMultiNaviCapture", "prepare failed, fallback to visible map capture.");
            capture.release();
            return;
        }
        multiNaviCapture = capture;
        // 放宽投屏视野：层级调小 → 画面能看到的范围更大（客户诉求「范围比高德小」）
        capture.setMapLevel(PROJECTION_MAP_LEVEL);
        // 诊断：多实例不出图时先看这两项 —— 宿主没 resume / 容器没 attach 都可能让它不渲染
        JL_Log.d(tag, "prepareMultiNaviCapture", "host resumed : " + resumed
                + ", container attached : " + captureContainer.isAttachedToWindow());
        if (resumed) {
            // onResume 早于视图创建到达（视图是异步创建的），这里补一次，保证多实例开始渲染
            capture.onResume();
        }
        logCaptureContainerState();
        JL_Log.d(tag, "prepareMultiNaviCapture", "multi navi capture ready. transport size : "
                + projectionWidth + "x" + projectionHeight
                + ", capture scale : " + BaiduMultiNaviCapture.CAPTURE_SCALE);
    }

    /**
     * 诊断日志：捕获容器及其子视图的布局与可见状态
     * <p>
     * 这条路的关键前提是「视图真的可见并渲染」，所以把宽高 / {@code isShown} / visibility 打出来，
     * 出图异常时一眼就能看出是布局没到位还是可见性不对。
     * 用 {@code postDelayed} 是为了等容器真正挂上窗口并布局完（{@code prepare} 时还没 attach，宽高都是 0）。
     * </p>
     */
    private void logCaptureContainerState() {
        final FrameLayout container = captureContainer;
        if (null == container) return;
        container.postDelayed(() -> {
            final View child = container.getChildCount() > 0 ? container.getChildAt(0) : null;
            JL_Log.d(tag, "logCaptureContainerState", "container : " + container.getWidth() + "x"
                    + container.getHeight() + ", shown : " + container.isShown()
                    + ", visibility : " + container.getVisibility()
                    + " | capture view : " + (null == child ? "null"
                            : child.getClass().getSimpleName() + " " + child.getWidth() + "x"
                                    + child.getHeight() + ", shown : " + child.isShown()));
        }, CAPTURE_CONTAINER_CHECK_DELAY_MS);
    }

    /**
     * 释放真实地图多实例
     * <p>
     * 多实例配额靠 SDK 的 {@code onDestroy()} 解除绑定，必须可靠调用，否则反复进出导航页会耗尽配额。
     * </p>
     */
    private void releaseMultiNaviCapture() {
        final BaiduMultiNaviCapture capture = multiNaviCapture;
        multiNaviCapture = null;
        captureContainer = null;
        if (null == capture) return;
        JL_Log.d(tag, "releaseMultiNaviCapture", "");
        capture.release();
    }

    /**
     * 释放导航视图与导航会话
     */
    private void releaseNaviView() {
        if (!viewCreated) return;
        viewCreated = false;
        // 视图即将销毁：清掉引用，避免 setMirroring 打到已废弃的视图上
        mainMapView = null;
        mirroring = false;
        JL_Log.d(tag, "releaseNaviView", "isNaviStanding : " + naviHelper.isNaviStanding());
        // quit()/onDestroy() 内部会同步回调 onNaviExit，用 stopping 屏蔽其重入；
        // 本方法也可能从 stopNavi() 里被调用（那时 stopping 已为 true），故要保留原值
        final boolean previousStopping = stopping;
        stopping = true;
        try {
            if (!naviHelper.isNaviStanding()) {
                naviHelper.quit();
            } else {
                naviHelper.onDestroy(false);
            }
        } finally {
            stopping = previousStopping;
        }
        // quit()/onDestroy() 会把 SDK 静态单例置空，必须重新获取，否则后续调用都打在已废弃的实例上
        refreshNaviHelper();
    }

    /**
     * 重新获取 SDK 单例
     * <p>
     * 百度的 {@code quit()} / {@code onDestroy()} 会把静态单例置空（字节码确认），
     * 因此这些调用之后必须重新 {@code getInstance()}。
     * </p>
     */
    private void refreshNaviHelper() {
        naviHelper = BikeNavigateHelper.getInstance();
        JL_Log.d(tag, "refreshNaviHelper", "helper : " + naviHelper);
    }

    /**
     * 发起算路
     */
    private void planRoute() {
        if (!hasPendingRoute || null == pendingStart || null == pendingEnd) return;
        hasPendingRoute = false;
        plannedStart = pendingStart;
        plannedEnd = pendingEnd;
        // 启动意图随本次算路一起捕获：待机算路(false)与投屏算路(true)可能先后到达，
        // 回调里再读 pendingAutoStartNavi 会读到后一次请求的值，导致待机算路误启动导航
        final boolean autoStartNavi = pendingAutoStartNavi;
        BikeRouteNodeInfo startNode = new BikeRouteNodeInfo();
        startNode.setLocation(toLatLng(pendingStart));
        BikeRouteNodeInfo endNode = new BikeRouteNodeInfo();
        endNode.setLocation(toLatLng(pendingEnd));
        BikeNaviLaunchParam param = new BikeNaviLaunchParam()
                .startNodeInfo(startNode)
                .endNodeInfo(endNode);
        // 动态红绿灯需在算路前开启（官方文档：setShowLight 必须在算路前调用，否则红绿灯不渲染）
        boolean showLight = naviHelper.setShowLight(true);
        JL_Log.d(tag, "planRoute", "setShowLight : " + showLight
                + ", isNavigating : " + naviHelper.isNavigating()
                + ", start : " + startNode.getLocation() + ", end : " + endNode.getLocation());
        naviHelper.routePlanWithRouteNode(param, new IBRoutePlanListener() {
            @Override
            public void onRoutePlanStart() {
                JL_Log.d(tag, "onRoutePlanStart", "");
            }

            @Override
            public void onRoutePlanSuccess() {
                // 回调线程未定义，startBikeNavi 会创建 View/Surface，必须切回主线程
                runOnMain(() -> {
                    JL_Log.d(tag, "onRoutePlanSuccess", "autoStartNavi : " + autoStartNavi);
                    // 算路成功后才能建视图（见 onCreateView 的说明）；
                    // 停止导航后视图已被 quit() 销毁，这里会再建一次并重新交给调用方
                    if (!viewCreated && null != viewCallback) {
                        createNaviView(viewCallback);
                    }
                    if (!viewCreated) {
                        JL_Log.e(tag, "onRoutePlanSuccess", "navi view is not created, skip startBikeNavi.");
                        notifyRouteCalculateFailed(WatchError.ERR_OP_FAILED, "navi view is not created.");
                        return;
                    }
                    if (autoStartNavi) {
                        startBikeNavi();
                    } else {
                        // 待机态：只建视图，不 startBikeNavi——路线只由 startBikeNavi 渲染，
                        // 不调用时视图是一张无路线、无车标的普通地图；
                        // 但相机得手动摆，否则会退化到全国视角
                        JL_Log.d(tag, "onRoutePlanSuccess", "standby: view created, defer startBikeNavi.");
                        applyStandbyCamera(plannedStart);
                    }
                });
            }

            @Override
            public void onRoutePlanFail(BikeRoutePlanError error) {
                runOnMain(() -> {
                    JL_Log.e(tag, "onRoutePlanFail", "error : " + error);
                    notifyRouteCalculateFailed(WatchError.ERR_OP_FAILED, String.valueOf(error));
                });
            }
        });
    }

    /**
     * 启动骑行导航并开始投屏
     * <p>
     * 百度要求的调用顺序是「initNaviEngine → routePlanWithRouteNode → onCreate(Activity) → startBikeNavi」，
     * 因此这里依赖 {@link #onCreateView} 保存的 Activity；视图未就绪时丢弃本次请求并打日志。
     * </p>
     * <p>
     * 只有「开始投屏」会走到这里。待机态（投屏前）刻意<b>不</b>调用本方法——路线只由它渲染，
     * 不调用时视图就是一张无路线、无车标的普通地图。
     * </p>
     */
    private void startBikeNavi() {
        if (null == activity) {
            JL_Log.e(tag, "startBikeNavi", "Activity is not attached, drop this request.");
            notifyRouteCalculateFailed(WatchError.ERR_OP_FAILED, "Activity is not attached.");
            return;
        }
        boolean started = naviHelper.startBikeNavi(activity, BikeNavigateHelper.NaviMode.FakeNavi);
        JL_Log.d(tag, "startBikeNavi", "startBikeNavi : " + started);
        if (!started) {
            notifyRouteCalculateFailed(WatchError.ERR_OP_FAILED, "startBikeNavi failed.");
            return;
        }
        // 只有矢量底图这条路需要离屏实例；多实例与兜底截图都以已有视图为取帧源
        if (captureMode == CAPTURE_MODE_VECTOR) {
            startProjection();
        } else {
            JL_Log.d(tag, "startBikeNavi", "capture mode : " + captureMode
                    + ", skip offscreen projection.");
        }
        // 朝向：两个实例的朝向设置相互独立，必须显式统一（车头朝上），
        // 否则会出现「手机与投屏画面朝向不一致」
        naviHelper.setRotateMode(BikeNaviRotateMode.EN_Rotate_Mode_Car);
        naviHelper.setSimulateNaviSpeed(SIMULATE_NAVI_SPEED_MPS);
        naviHelper.resume();
        switchToFollowView();
        notifyRouteCalculated(true);
    }

    /**
     * 切到「跟车」视角（同步投屏取帧实例）
     * <p>
     * 主实例与投屏取帧实例是<b>相互独立</b>的渲染实例，主实例调用 {@code setViewAllStatus} 不会自动
     * 传导过去，不同步就会出现「手机跟车、手表全览」。
     * </p>
     */
    private void switchToFollowView() {
        naviHelper.setViewAllStatus(false);
        syncProjectionViewAll(false);
        JL_Log.d(tag, "switchToFollowView", "");
    }

    /**
     * 把「全览 / 跟随」视角状态同步到离屏矢量底图
     * <p>
     * 离屏实例与主实例是<b>相互独立</b>的渲染实例，主实例调用
     * {@code setViewAllStatus}/{@code naviToOverView} 不会自动传导过去，
     * 不同步就会导致手机与投屏画面视角不一致。
     * </p>
     * <p>
     * 只对离屏矢量底图有意义：多实例那条路没有独立于主实例的视角状态。
     * </p>
     *
     * @param viewAll true：全览；false：跟随
     */
    private void syncProjectionViewAll(boolean viewAll) {
        final IBackgroundMapView view = projectionMapView;
        if (null == view) return;
        try {
            view.setNaviMapViewAllStatus(viewAll);
            JL_Log.d(tag, "syncProjectionViewAll", "viewAll : " + viewAll);
        } catch (Exception e) {
            JL_Log.e(tag, "syncProjectionViewAll", "sync failed. " + e);
        }
    }

    /**
     * 回调初始化成功（仅首次回调界面，避免 stopNavi 复位后重复触发初始化流程）
     */
    private void notifyInitSuccessOnce() {
        if (initNotified) return;
        initNotified = true;
        notifyInitSuccess();
    }

    /**
     * 回调初始化失败（仅首次回调界面）
     */
    private void notifyInitFailedOnce(int code, String message) {
        if (initNotified) {
            JL_Log.e(tag, "notifyInitFailedOnce", "engine re-init failed. code : " + code + ", message : " + message);
            return;
        }
        initNotified = true;
        notifyInitFailed(code, message);
    }

    private static LatLng toLatLng(@NonNull NaviPoint point) {
        return new LatLng(point.getLatitude(), point.getLongitude());
    }

    /**
     * 是否为同一条路线（起终点一致）
     * <p>
     * 百度不支持导航中重新算路，起终点一致时直接复用已有导航。
     * </p>
     */
    private boolean isSameRoute(@NonNull NaviPoint start, @NonNull NaviPoint end) {
        return null != plannedStart && null != plannedEnd
                && Math.abs(plannedStart.getLatitude() - start.getLatitude()) < ROUTE_EPSILON
                && Math.abs(plannedStart.getLongitude() - start.getLongitude()) < ROUTE_EPSILON
                && Math.abs(plannedEnd.getLatitude() - end.getLatitude()) < ROUTE_EPSILON
                && Math.abs(plannedEnd.getLongitude() - end.getLongitude()) < ROUTE_EPSILON;
    }

    private static Context getAppContext() {
        return WatchApplication.getWatchApplication().getApplicationContext();
    }

    /**
     * 启动离屏多实例地图（投屏取帧用）
     * <p>
     * 需在算路成功且 {@code startBikeNavi} 之后调用。{@code startBkgNavi} 返回 0 表示启动失败
     * （未取得「骑行导航多实例」权限 / 后台实例已达 3 个上限 / Context 未就绪），
     * 此时不启用离屏地图，{@link #onCaptureFrame} 会自动退化为对可见地图做异步 snapshot。
     * </p>
     */
    private void startProjection() {
        if (bkgNaviStarted) return;
        int bkgTag;
        try {
            bkgTag = naviHelper.startBkgNavi(getAppContext(), BikeNavigateHelper.NaviMode.FakeNavi,
                    projectionCaptureWidth(), projectionCaptureHeight());
        } catch (Exception e) {
            JL_Log.e(tag, "startProjection", "startBkgNavi threw. " + e);
            return;
        }
        JL_Log.d(tag, "startProjection", "startBkgNavi tag : " + bkgTag
                + ", capture size : " + projectionCaptureWidth() + "x" + projectionCaptureHeight()
                + ", transport size : " + projectionWidth + "x" + projectionHeight);
        if (bkgTag <= 0) {
            JL_Log.e(tag, "startProjection", "startBkgNavi failed (no multi-instance auth"
                    + " or background instance limit reached), fallback to visible map snapshot.");
            return;
        }
        // 先记账，后续任一步失败都统一走 releaseProjection 回收，避免泄漏后台实例配额
        bkgNaviTag = bkgTag;
        bkgNaviStarted = true;
        try {
            OffScreenMapNaviHelper offScreenHelper = OffScreenMapNaviHelper.getInstance();
            IBackgroundMapView view = offScreenHelper.createBackgroundDrawMapView(bkgTag,
                    projectionCaptureWidth(), projectionCaptureHeight());
            if (null == view) {
                JL_Log.e(tag, "startProjection", "createBackgroundDrawMapView returned null.");
                releaseProjection();
                return;
            }
            // 创建成功即记账：后面任一步失败都由 releaseProjection 统一回收，
            // 其中 releaseSurface() 必须执行（GLThread 已退出，漏掉会泄漏 Surface）
            projectionMapView = view;
            // 把离屏矢量地图本身挂到界面上（它就是 ViewGroup）—— APP 显示与投屏取帧是同一个实例，
            // 方向/内容必然一致；若改用百度主地图代替，会出现「方向与投屏不一致」。
            attachProjectionToContainer(view);
            IBackgroundDrawLayer layer = offScreenHelper.getNaviLayer(bkgTag);
            if (null == layer) {
                JL_Log.e(tag, "startProjection", "getNaviLayer returned null.");
            } else {
                view.addLayer(layer);
            }
            view.setFps(PROJECTION_FPS);
            // 投屏取跟车视角（非全览），与手表上应看到的导航态一致
            view.setNaviMapViewAllStatus(false);
            // 朝向必须显式同步：主实例在 startBikeNavi 里设的是 EN_Rotate_Mode_Car（车头朝上），
            // 而朝向是【实例级】设置，跟 viewAllStatus 一样不会传导到离屏实例，
            // 不设就会出现「手机车头朝上、投屏正北朝上」。
            // 语义对齐（字节码）：主实例 EN_Rotate_Mode_Car → mode 0、EN_Rotate_Mode_Map → mode 1；
            // 本方法 setNorthMode(b) 下层是 setExtRotateMode(b ? 1 : 0, tag)，故传 false 即车头朝上。
            view.setNorthMode(PROJECTION_NORTH_UP);
            JL_Log.d(tag, "startProjection", "setNorthMode : " + PROJECTION_NORTH_UP
                    + " (false = car up, align with main instance's EN_Rotate_Mode_Car)");
            // 放宽投屏视野：层级调小 → 画面能看到的范围更大（客户诉求「范围比高德小」）
            // ⚠️ 默认关闭：实测它会顶掉跟车（见 PROJECTION_USE_DEFAULT_LEVEL 的说明）
            if (PROJECTION_USE_DEFAULT_LEVEL) {
                boolean levelOk = view.setDefaultLevel(PROJECTION_MAP_LEVEL);
                JL_Log.d(tag, "startProjection", "setDefaultLevel : " + levelOk
                        + ", level : " + PROJECTION_MAP_LEVEL);
            }
            // 出图走 SDK 的异步回调，且必须在 openBackgroundMap 之前注册
            // （顺序与 demo 的 BackgroundNaviService 一致）。
            // ⚠️ 不要改用 screenShot() 轮询：它返回的是 SDK 内部字段，而该字段在每次渲染开头会被
            // 重建为空白位图，轮询必然取到空白/半成品帧（实测 142 帧里 6 帧接近纯色 → 手表闪屏/黑屏）
            view.setScreenShotCallback(bitmapDrawable -> {
                if (null == bitmapDrawable) return;
                final Bitmap frame = bitmapDrawable.getBitmap();
                if (null == frame || frame.isRecycled()) return;
                runOnMain(() -> {
                    latestProjectionFrame = frame;
                    projectionFrameSeq++;
                    JL_Log.d(tag, "onScreenShot", "frame seq : " + projectionFrameSeq
                            + ", size : " + frame.getWidth() + "x" + frame.getHeight());
                });
            });
            boolean opened = view.openBackgroundMap();
            JL_Log.d(tag, "startProjection", "openBackgroundMap : " + opened);
            if (!opened) {
                // 交由 releaseProjection 统一销毁（含 releaseSurface），不要在这里手写 onDestroy
                releaseProjection();
                return;
            }
            JL_Log.d(tag, "startProjection", "projection map ready.");
        } catch (Exception e) {
            JL_Log.e(tag, "startProjection", "create projection map failed. " + e);
            releaseProjection();
        }
    }

    /**
     * 把离屏矢量地图挂到界面上显示（路网简图方案的「专属主地图控件」）
     * <p>
     * {@code IBackgroundMapView} 的实现类 {@code com.baidu.platform.comapi.e.c}
     * （{@code BackgroundDrawMapView}）继承自 {@code ViewGroup}，所以它本身就是个可显示的 View。
     * 挂上去之后 APP 上看到的就是投屏取帧的那块地图 —— <b>同一个实例，方向与内容天然一致</b>；
     * 若改用百度主地图代替，会出现「方向与投屏不一致」（主实例与离屏实例是两套独立渲染）。
     * </p>
     */
    private void attachProjectionToContainer(@NonNull IBackgroundMapView view) {
        final FrameLayout container = captureContainer;
        if (null == container || !(view instanceof View)) return;
        final View projectionView = (View) view;
        runOnMain(() -> {
            if (projectionView.getParent() == container) return;
            final ViewGroup parent = (ViewGroup) projectionView.getParent();
            if (null != parent) parent.removeView(projectionView);
            container.removeAllViews();
            container.addView(projectionView, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            JL_Log.d(tag, "attachProjectionToContainer", "projection map attached to container.");
        });
    }

    /**
     * 释放离屏多实例地图与后台导航实例
     * <p>
     * 顺序对齐 demo 的 {@code BackgroundNaviService.onDestroy}：先摘掉截图回调并销毁地图视图，
     * 再销毁后台导航实例，最后释放 Surface。
     * 后台实例上限为 3 个，必须回收，否则反复进出会耗尽配额导致下次 {@code startBkgNavi} 失败。
     * </p>
     */
    private void releaseProjection() {
        if (!bkgNaviStarted) return;
        bkgNaviStarted = false;
        final int bkgTag = bkgNaviTag;
        final IBackgroundMapView view = projectionMapView;
        JL_Log.d(tag, "releaseProjection", "bkgNaviTag : " + bkgTag);
        try {
            if (null != view) {
                view.setScreenShotCallback(null);
                // 先从界面上摘下来再销毁，避免销毁后视图仍挂在容器里
                if (view instanceof View) {
                    final ViewGroup parent = (ViewGroup) ((View) view).getParent();
                    if (null != parent) parent.removeView((View) view);
                }
                view.onDestroy();
            }
            // 只销毁自己那一个后台实例：destoryAllBkgNavi() 会波及同进程的其它多实例用途
            OffScreenMapNaviHelper.getInstance().destroyBkgNavi(bkgTag);
            if (null != view) {
                view.releaseSurface();
            }
        } catch (Exception e) {
            JL_Log.e(tag, "releaseProjection", "release failed. " + e);
        } finally {
            projectionMapView = null;
            bkgNaviTag = 0;
            // 丢掉缓存的帧引用：那张位图属于 SDK（同时是它自己视图的背景），我们只持引用、不回收
            latestProjectionFrame = null;
        }
    }

    /**
     * 取「尚未交付过」的最新离屏截图（没有新帧时返回 null）
     * <p>
     * 交出去的是<b>拷贝</b>：SDK 回调里那张位图同时是它自己视图的背景，归属不在我们这边，不能回收。
     * 没有新帧就返回 null，避免把同一张图重复推给设备、白占蓝牙带宽。
     * </p>
     *
     * @return 可交给编码侧的位图，null 表示本帧没有新内容
     */
    @Nullable
    private Bitmap takeLatestProjectionFrame() {
        final Bitmap frame = latestProjectionFrame;
        final int seq = projectionFrameSeq;
        if (null == frame || frame.isRecycled() || seq == deliveredProjectionSeq) return null;
        deliveredProjectionSeq = seq;
        Bitmap copy = frame.copy(Bitmap.Config.ARGB_8888, false);
        if (null == copy) {
            JL_Log.w(tag, "takeLatestProjectionFrame", "copy projection frame failed, drop this frame.");
            return null;
        }
        JL_Log.d(tag, "onCaptureFrame", "projection frame seq : " + seq
                + ", size : " + copy.getWidth() + "x" + copy.getHeight());
        return copy;
    }

    /**
     * 引擎初始化回调
     */
    private final IBEngineInitListener mEngineInitListener = new IBEngineInitListener() {
        @Override
        public void engineInitSuccess() {
            // 回调线程未定义，内部会调 planRoute（SDK 算路），切回主线程
            runOnMain(() -> {
                JL_Log.d(tag, "engineInitSuccess", "bike navi engine init success.");
                initRequested = false;
                engineInitialized = true;
                notifyInitSuccessOnce();
                // 引擎就绪前收到过算路请求，这里补算路（视图会在算路成功后创建）
                if (hasPendingRoute) {
                    planRoute();
                }
            });
        }

        @Override
        public void engineInitFail() {
            runOnMain(() -> {
                JL_Log.e(tag, "engineInitFail", "bike navi engine init fail.");
                initRequested = false;
                engineInitialized = false;
                naviHelper.unInitNaviEngine();
                notifyInitFailedOnce(WatchError.ERR_FAT_INIT,
                        WatchApplication.getWatchApplication().getString(R.string.navigation_error_api_key_baidu));
            });
        }
    };

    /**
     * 导航状态回调（SDK 自带退出按钮）
     */
    private final IBNaviStatusListener mStatusListener = () -> runOnMain(() -> {
        if (stopping) {
            // 由我们自己的 quit()/onDestroy() 同步触发的回调，不是用户退出，忽略
            JL_Log.d(tag, "onNaviExit", "ignore exit callback caused by our own quit.");
            return;
        }
        JL_Log.d(tag, "onNaviExit", "navi exited by sdk ui.");
        notifyNaviExited();
    });

    /**
     * 导航定位回调
     */
    private final IBikeNaviLocationListener mNaviLocationListener = location -> {
        if (null == location) return;
        runOnMain(() -> {
            float gpsSpeed = location.getGpsSpeed();
            // 百度 getGpsSpeed 文档为 m/s，界面统一按 km/h 展示；原始值一并打日志便于核对
            float speedKmh = gpsSpeed * MPS_TO_KMH;
            NaviPoint point = new NaviPoint(location.getGpsLatitude(), location.getGpsLongitude());
            JL_Log.d(tag, "onNaviLocationUpdate", "gpsSpeed : " + gpsSpeed
                    + ", speedKmh : " + speedKmh + ", point : " + point);
            naviInfoData.setSpeed(speedKmh);
            notifyLocationUpdate(new NaviLocationData(speedKmh, point, location.getGpsDirection()));
        });
    };

    /**
     * 骑行诱导回调
     * <p>
     * 注意：{@code onRemainDistanceUpdate} 是「剩余全程距离」，与高德的「当前分段剩余距离」语义不同。
     * </p>
     */
    private final IBRouteGuidanceListener mRouteGuidanceListener = new IBRouteGuidanceListener() {
        @Override
        public void onRouteGuideIconInfoUpdate(IBRouteIconInfo routeIconInfo) {
        }

        @Override
        public void onRouteGuideIconUpdate(Drawable icon) {
        }

        @Override
        public void onRouteGuideKind(RouteGuideKind routeGuideKind) {
        }

        @Override
        public void onRoadGuideTextUpdate(CharSequence guideOne, CharSequence guideTwo) {
            JL_Log.d(tag, "onRoadGuideTextUpdate", "guideOne : " + guideOne + ", guideTwo : " + guideTwo);
            // 诱导文本产出时顺带打一次 TTS 状态：这里正是应该发声的时刻，
            // initState != 2 说明播报会被 BNTTSPlayer 静默丢弃
            BaiduNaviProvider.logTtsState();
        }

        @Override
        public void onRemainDistanceUpdate(CharSequence remainDistance) {
        }

        @Override
        public void onRemainDistanceUpdate(int remainDistance) {
            // naviInfoData 是共享可变对象，统一在主线程读写，避免与截图/生命周期竞态
            runOnMain(() -> {
                JL_Log.d(tag, "onRemainDistanceUpdate", "remainDistance : " + remainDistance);
                naviInfoData.setCurStepRetainDistance(remainDistance);
                notifyNaviInfoUpdate(naviInfoData);
            });
        }

        @Override
        public void onRemainTimeUpdate(CharSequence remainTime) {
        }

        @Override
        public void onRemainTimeUpdate(int remainTime) {
            runOnMain(() -> {
                JL_Log.d(tag, "onRemainTimeUpdate", "remainTime : " + remainTime);
                naviInfoData.setPathRetainTime(remainTime);
                notifyNaviInfoUpdate(naviInfoData);
            });
        }

        @Override
        public void onGpsStatusChange(CharSequence gpsText, Drawable icon) {
            JL_Log.d(tag, "onGpsStatusChange", "gpsText : " + gpsText);
        }

        @Override
        public void onRouteFarAway(CharSequence guideText, Drawable icon) {
            JL_Log.w(tag, "onRouteFarAway", "guideText : " + guideText);
        }

        @Override
        public void onRoutePlanYawing(CharSequence guideText, Drawable icon) {
            JL_Log.d(tag, "onRoutePlanYawing", "guideText : " + guideText);
        }

        @Override
        public void onReRouteComplete() {
            JL_Log.d(tag, "onReRouteComplete", "re-route complete.");
        }

        @Override
        public void onArriveDest() {
            runOnMain(() -> {
                JL_Log.d(tag, "onArriveDest", "arrive destination.");
                notifyArriveDestination();
            });
        }

        @Override
        public void onVibrate() {
        }

        @Override
        public void onGetRouteDetailInfo(BikeRouteDetailInfo bikeRouteDetailInfo) {
            JL_Log.d(tag, "onGetRouteDetailInfo", "detail : " + bikeRouteDetailInfo);
        }

        @Override
        public void onNaviLocationUpdate() {
        }

        @Override
        public void onTrafficLightOutDataUpdate(TrafficLightOutData trafficLightOutData) {
            JL_Log.d(tag, "onTrafficLightOutDataUpdate", "data : " + trafficLightOutData);
        }
    };
}
