package com.jieli.watchtesttool.ui.function.navigation.engine.baidu;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.baidu.mapapi.common.model.NaviDrawElementType;
import com.baidu.mapapi.map.MapRenderType;
import com.baidu.platform.comapi.map.MapSurfaceView;
import com.baidu.platform.comapi.map.MapTextureView;
import com.baidu.platform.comapi.wnplatform.mulitmap.IMultiNaviView;
import com.baidu.platform.comapi.wnplatform.mulitmap.MultiNaviViewProvider;
import com.jieli.jl_rcsp.util.JL_Log;

import java.util.Arrays;
import java.util.List;

/**
 * BaiduMultiNaviCapture
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/10/10
 * note: 百度「真实地图多实例」取帧封装（投屏用）
 * <p>
 * ⚠️ <b>视图不渲染 = 回调根本不触发</b>（2026-10-12 从字节码确认了机理）：{@code screenshot()}
 * 只是置一个「待捕获」标记再 {@code requestRender()}，真正出图在<b>正常渲染回调</b>
 * {@code onDrawFrame} 里从当前 framebuffer 读回。所以视图被遮挡/未 attach 时 GL 线程不画、
 * {@code onDrawFrame} 不跑，回调永远不来——现象是画面完全静止（2026-10-10 实测两次会话各
 * 270/284 帧，每帧 JPEG 字节一模一样，就是那张全 0 位图）。
 * 出图的三条前提（{@code BaiduNaviEngine.wrapCaptureContainer} 里已按此接线）：
 * TextureView 渲染、容器 attach 到窗口后再 inject、不要调 {@code setSupBackgroundDraw(true)}。
 * </p>
 * <p>
 * 与 {@code OffScreenMapNaviHelper} 那套（{@code IBackgroundMapView}）的区别：
 * <ol>
 *     <li>出图是<b>真实渲染的地图</b>（与手机主图同源），而不是离屏矢量重绘
 *     （只有道路几何 + 道路名 + 路线）；</li>
 *     <li>出图走官方异步快照 {@link IMultiNaviView#screenshot}，内部就是
 *     {@code getMapTextureView().doCaptureMapView(listener, 视图宽, 视图高, ARGB_8888)}
 *     ——<b>尺寸固定取视图尺寸</b>（那是 {@code glReadPixels} 的区域，不是缩放目标），
 *     想改出图尺寸只能改容器大小；</li>
 *     <li>不需要 {@code startBkgNavi} / {@code destroyBkgNavi}，多实例 View 直接绑定主导航会话。</li>
 * </ol>
 * 官方 demo 的做法见 {@code BaiduMapSDK_BikeNavi_Demo} 的 {@code BikeNaviMultiActivity}：
 * {@code createMultiNaviView → setNaviType → injectMultiNaviView}。
 * ⚠️ 但 demo 的这两个 Activity <b>只把多实例视图用于显示、从不取帧</b>（全文没有一处
 * {@code screenshot()} 调用）；demo 里唯一产帧的是离屏那套的推式回调。本类这条路是本工程自建的。
 * </p>
 * <p>
 * <b>减内容</b>：投屏瓶颈是帧字节数，而 POI 图标/文字、3D 建筑、装饰性覆盖物是地图截图里最大的
 * 高熵来源，故默认都关掉（见 {@link #HIDE_POI_MARK} / {@link #DISABLE_BUILDINGS} /
 * {@link #HIDE_NAVI_DRAW_ELEMENTS}）。因此本类出图的内容与手机主地图<b>不完全一致</b>。
 * </p>
 * <p>
 * 尺寸约定：出图尺寸 = <b>承载容器的布局尺寸</b>（{@code screenshot()} 读的就是它），
 * 出图后由本类缩放到投屏尺寸（240x320）再交给调用方——这样交出去的位图一定是本类新建的，
 * 调用方 recycle 绝对安全（SDK 内部位图不回收、交给 GC）。容器尺寸由两个静态方法定死：
 * <ul>
 *     <li>待机态（本视图隐藏、只为投屏预热）：{@link #buildCaptureParams} = 投屏尺寸 × {@link #CAPTURE_SCALE}，
 *     固定放在左上角；</li>
 *     <li>投屏中（铺在 APP 界面上显示）：{@link #buildMirroringParams} = 按<b>投屏宽高比</b>能放下的最大尺寸、居中
 *     —— 铺满会让出图尺寸与投屏宽高比不一致，缩到投屏尺寸时画面被拉伸。</li>
 * </ul>
 * 真实尺寸见 {@code BaiduNaviEngine.logCaptureContainerState()} 打的那条日志。
 * </p>
 */
public class BaiduMultiNaviCapture {

    /**
     * 捕获尺寸相对投屏尺寸的倍数
     * <p>
     * 超采样后缩回投屏尺寸，同带宽下画面更清晰；调成 1 则不做超采样。
     * 它决定捕获容器的固定尺寸（见 {@link #buildCaptureParams}），所以调大 = 那块可见小地图也更大。
     * </p>
     */
    public static final int CAPTURE_SCALE = 2;

    /**
     * 捕获边长上限（px）
     * <p>
     * 投屏尺寸本身很大时（例如按手表屏 454x454 推送），再乘 {@link #CAPTURE_SCALE} 会得到 908x908，
     * 每帧 ARGB 约 3.3 MB——超采样的收益远小于这笔开销。
     * 超过上限时按上限等比缩小、倍数自动降级（如 454x454 下实际约 1.59 倍）；调大即可恢复严格倍数。
     * </p>
     * <p>
     * ⚠️ 它同时限制界面上那块小地图的尺寸（见 {@link #buildCaptureParams}）。
     * </p>
     */
    public static final int MAX_CAPTURE_SIZE = 720;

    /**
     * 日志标签（静态方法用；实例方法用同值的 {@link #tag}）
     */
    private static final String TAG = "BaiduMultiNaviCapture";

    /**
     * 捕获容器距屏幕左上角的边距（px）
     * <p>
     * 这块地图是露在界面左上角的小控件（必须可见才会渲染），留点边距避免贴边。
     * </p>
     */
    private static final int CONTAINER_MARGIN_PX = 8;

    /**
     * 是否关闭投屏地图上的 POI 图标与文字
     * <p>
     * <b>默认关闭（即保留 POI）</b>：POI 是导航时最有用的信息（加油站、便利店、路口地标），
     * 关掉后画面明显偏空——2026-10-12 用户反馈「去掉的信息过多，需要保留 POI」。
     * 它的减字节收益最大，若哪天需要压帧率再把它打开。
     * </p>
     * <p>
     * ⚠️ 这块地图现在只作为左上角的小控件显示（APP 主显示是主地图），所以它主要影响<b>投屏内容</b>。
     * </p>
     */
    private static final boolean HIDE_POI_MARK = false;

    /**
     * 是否关闭投屏地图的 3D 建筑
     * <p>
     * <b>默认关闭（即不画建筑）</b>：建筑没有 POI/文字那种信息语义，但它是成片的色块、边缘碎，
     * 降采样后会产生大量噪点——既占字节又让 240x320 的画面更糊。
     * 保留 POI 之后这是剩下最有效的减字节杠杆；要恢复就把这里改成 false。
     * </p>
     */
    private static final boolean DISABLE_BUILDINGS = true;

    /**
     * 是否关闭投屏地图上的装饰性导航覆盖物
     * <p>
     * <b>默认开启（即隐藏）</b>：2026-10-12 用户要求「多实例隐藏地图元素」。
     * 隐藏 {@link #HIDDEN_NAVI_DRAW_ELEMENTS} 里那几项（红绿灯、路名弹泡、里程碑、设施弹泡），
     * <b>保留</b> {@code CAR_TO_END_RED_LINE}——它是路线渲染的一部分，关掉会让路线显示不完整
     * （demo 的「底图元素隐藏」菜单项是连它一起隐藏的，本工程刻意不跟）。
     * </p>
     * <p>
     * ⚠️ 与「保留 POI」不冲突：POI 是 {@link #HIDE_POI_MARK} 那条独立的开关。
     * 这几项是导航覆盖物，隐藏后单帧更小、帧率更高。
     * </p>
     */
    private static final boolean HIDE_NAVI_DRAW_ELEMENTS = true;

    /**
     * 需要隐藏的导航覆盖物（见 {@link #HIDE_NAVI_DRAW_ELEMENTS}）
     */
    private static final List<NaviDrawElementType> HIDDEN_NAVI_DRAW_ELEMENTS = Arrays.asList(
            NaviDrawElementType.TRAFFIC_LIGHT,
            NaviDrawElementType.TRAFFIC_LIGHT_POP,
            NaviDrawElementType.ROAD_NAME_POP,
            NaviDrawElementType.MILESTONE,
            NaviDrawElementType.FACILITY,
            NaviDrawElementType.FACILITY_POP);

    /**
     * 是否在投屏地图上显示实时路况（红/黄/绿路段）
     * <p>
     * <b>默认开启</b>：路况属于「信息」，与保留 POI 的取舍一致（2026-10-12 用户要求开启）。
     * 注意它同时作用在<b>主地图</b>（{@code BaiduNaviEngine.ENABLE_TRAFFIC}）与本多实例地图上——
     * 多实例模式下 APP 显示的是后者，只开主地图在屏幕上看不到。
     * </p>
     * <p>
     * ⚠️ 彩色路段是高熵内容，开启后单帧字节会变大、帧率相应下降；要压帧率时优先关它。
     * 它是<b>实例级</b>设置，通过底层 {@code MapTextureView.setTraffic} 下发
     * （{@code IMultiNaviView} 本身没有这个接口，{@code MapViewInterface} 也只声明了 {@code isTraffic}）。
     * </p>
     */
    private static final boolean SHOW_TRAFFIC = true;

    /**
     * 日志标签
     */
    private final String tag = getClass().getSimpleName();

    /**
     * 主线程 Handler
     * <p>
     * {@code screenshot} 的回调线程未定义，而取帧节拍与推流都在主线程，统一派发回主线程再回调。
     * </p>
     */
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    /**
     * 多实例导航视图代理（null 表示未创建或已释放）
     */
    private MultiNaviViewProvider.IMultiNaviViewProxy multiNaviView;
    /**
     * 承载多实例视图的容器（由调用方创建并加入视图树）
     */
    private FrameLayout container;
    /**
     * 投屏尺寸（px）
     */
    private int transportWidth;
    private int transportHeight;
    /**
     * 是否已绑定到导航会话（{@code OnMultiViewCreateCallback#onBind} 之后为 true）
     */
    private volatile boolean bound = false;
    /**
     * 是否已释放
     */
    private volatile boolean released = false;

    /**
     * 创建多实例视图并注入容器
     * <p>
     * 需在「多实例 license 鉴权通过 + 导航引擎初始化成功」之后、主线程调用。
     * 任一步失败都会返回 false 并释放已创建的资源，调用方据此退回离屏矢量方案。
     * </p>
     *
     * @param context         Context（用于创建视图）
     * @param container       承载容器（出图尺寸 = 它的布局尺寸，由 {@link #buildCaptureParams} 定死）
     * @param transportWidth  投屏宽（px）
     * @param transportHeight 投屏高（px）
     * @return true 表示准备完成，可以出图
     */
    public boolean prepare(@NonNull Context context, @NonNull FrameLayout container,
                           int transportWidth, int transportHeight) {
        if (null != multiNaviView) {
            JL_Log.w(tag, "prepare", "already prepared, ignore.");
            return true;
        }
        this.container = container;
        this.transportWidth = transportWidth;
        this.transportHeight = transportHeight;
        this.released = false;
        applyCaptureSize();
        try {
            // ⚠️ 必须显式指定 TextureView 渲染：默认（GLSurfaceView）是独立 Surface 层，
            // 被主地图遮挡时<b>从不渲染</b>，截出来是全黑（2026-10-10 实测两次会话各 270/284 帧，
            // 每帧 JPEG 字节完全相同）。TextureView 渲染在 View 层级里，不依赖独立 Surface。
            MultiNaviViewProvider.IMultiNaviViewProxy view =
                    MultiNaviViewProvider.getInstance()
                            .createMultiNaviView(context, MapRenderType.TextureView);
            if (null == view) {
                JL_Log.e(tag, "prepare", "createMultiNaviView returned null.");
                return false;
            }
            multiNaviView = view;
            // 先按 tag 绑定导航类型，再注入容器（与 demo 的 BikeNaviMultiActivity 顺序一致）
            boolean typeOk = view.setNaviType(IMultiNaviView.TYPE_NAVI_RIDE, view.getViewTag());
            view.setMultiViewCreateCallback(multiViewCreateCallback);
            view.injectMultiNaviView(container, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            // ⚠️ 不调 setSupBackgroundDraw(true)：那是「被遮挡时仍继续绘制」的开关，
            // 而 2026-10-12 实测把它压在主地图下层时，即使 TextureView + 开了这个开关也一帧都拿不到
            // （用户实测「不行，拿不到图像」）。现在本视图露在界面上（可见），不需要它。
            // 与主实例的朝向保持一致（车头朝上），否则会出现「手机与投屏画面朝向不一致」
            view.setRotateMode(IMultiNaviView.Map_Rotate_Mode.Map_Rotate_Route);
            view.setNaviMapMargin(0, 0, 0, 0);
            // 投屏取跟车视角（非全览），与手表上应看到的导航态一致
            view.setNaviMapViewAllStatus(false);
            // 减内容：POI 图标/文字、3D 建筑、装饰性覆盖物都会显著抬高单帧字节数（见各常量说明）
            applyContentOptions(view);
            JL_Log.d(tag, "prepare", "tag : " + view.getViewTag() + ", setNaviType : " + typeOk
                    + ", transport size : " + transportWidth + "x" + transportHeight
                    + ", multiViewCount : " + MultiNaviViewProvider.getInstance().getAllMultiNaviView().size()
                    // 出图尺寸 = 容器布局尺寸（此刻还没 attach，读出来是 0），
                    // 真实值看 BaiduNaviEngine.logCaptureContainerState() 打的那条日志
                    + " | capture size = container layout size (see logCaptureContainerState)");
            return true;
        } catch (Exception e) {
            JL_Log.e(tag, "prepare", "prepare failed. " + e);
            release();
            return false;
        }
    }

    /**
     * 更新投屏尺寸（出图后按该尺寸缩放）
     * <p>
     * 注意改不了出图尺寸：出图尺寸 = 承载容器的布局尺寸（见类注释），
     * 本方法只影响 {@link #scaleToTransport} 的目标尺寸。
     * </p>
     *
     * @param transportWidth  投屏宽（px）
     * @param transportHeight 投屏高（px）
     */
    public void resize(int transportWidth, int transportHeight) {
        if (transportWidth <= 0 || transportHeight <= 0) return;
        if (transportWidth == this.transportWidth && transportHeight == this.transportHeight) return;
        this.transportWidth = transportWidth;
        this.transportHeight = transportHeight;
        JL_Log.d(tag, "resize", "transport size : " + transportWidth + "x" + transportHeight);
        applyCaptureSize();
    }

    /**
     * 是否已准备完成（可以尝试出图）
     */
    public boolean isPrepared() {
        return null != multiNaviView && !released;
    }

    /**
     * 是否已绑定导航会话
     * <p>
     * 未绑定时 {@code screenshot} 拿不到有效画面，调用方应跳过该帧而不是投空白。
     * </p>
     */
    public boolean isReady() {
        return bound && isPrepared();
    }

    /**
     * 取一帧快照
     * <p>
     * 异步回调，回调已切回主线程；失败或无画面时回调 null。
     * 回调拿到的是<b>本类新建</b>的位图（已缩放到投屏尺寸），调用方可以安全 recycle。
     * </p>
     *
     * @param callback 结果回调
     */
    public void screenshot(@NonNull OnBitmapCallback callback) {
        final MultiNaviViewProvider.IMultiNaviViewProxy view = multiNaviView;
        if (null == view || released) {
            JL_Log.w(tag, "screenshot", "capture view is not available.");
            callback.onBitmap(null);
            return;
        }
        final long start = System.currentTimeMillis();
        try {
            // 第二个参数传 false：不要把快照位图同时塞进 SDK 内部的预览 ImageView，避免 SDK 复用该位图
            view.screenshot(bitmap -> {
                Bitmap frame = scaleToTransport(bitmap);
                JL_Log.d(tag, "screenshot", "shot size : "
                        + (null == bitmap ? "null" : bitmap.getWidth() + "x" + bitmap.getHeight())
                        + ", out size : "
                        + (null == frame ? "null" : frame.getWidth() + "x" + frame.getHeight())
                        + ", cost : " + (System.currentTimeMillis() - start) + " ms");
                mainHandler.post(() -> callback.onBitmap(frame));
            }, false);
        } catch (Exception e) {
            JL_Log.e(tag, "screenshot", "screenshot failed. " + e);
            callback.onBitmap(null);
        }
    }

    /**
     * 设置地图缩放层级（百度 zoom：3=全国，11=城市，16=街道，19=最大）
     * <p>
     * <b>调小 = 视野更宽</b>，投屏画面能看到的范围更大。
     * 跟车模式下导航引擎可能自己驱动相机，本设置未必生效——返回值与日志便于核对。
     * </p>
     *
     * @param level 缩放层级
     */
    public void setMapLevel(float level) {
        final MultiNaviViewProvider.IMultiNaviViewProxy view = multiNaviView;
        if (null == view || released) return;
        try {
            boolean result = view.setDefaultLevel(level);
            JL_Log.d(tag, "setMapLevel", "level : " + level + ", result : " + result);
        } catch (Exception e) {
            JL_Log.e(tag, "setMapLevel", "set map level failed. " + e);
        }
    }

    public void onResume() {
        final MultiNaviViewProvider.IMultiNaviViewProxy view = multiNaviView;
        if (null == view || released) return;
        try {
            view.onResume();
        } catch (Exception e) {
            JL_Log.e(tag, "onResume", "resume failed. " + e);
        }
    }

    public void onPause() {
        final MultiNaviViewProvider.IMultiNaviViewProxy view = multiNaviView;
        if (null == view || released) return;
        try {
            view.onPause();
        } catch (Exception e) {
            JL_Log.e(tag, "onPause", "pause failed. " + e);
        }
    }

    /**
     * 释放多实例视图
     * <p>
     * {@code MultiNaviViewProvider} 没有 remove/clear 接口，多实例配额靠
     * {@code onDestroy()} 自己解除绑定，因此本方法必须被可靠调用，否则反复进出导航页会耗尽配额。
     * </p>
     */
    public void release() {
        final MultiNaviViewProvider.IMultiNaviViewProxy view = multiNaviView;
        multiNaviView = null;
        bound = false;
        released = true;
        final FrameLayout target = container;
        container = null;
        if (null != view) {
            try {
                view.onDestroy();
                JL_Log.d(tag, "release", "capture view destroyed, multiViewCount : "
                        + MultiNaviViewProvider.getInstance().getAllMultiNaviView().size());
            } catch (Exception e) {
                JL_Log.e(tag, "release", "destroy failed. " + e);
            }
        }
        if (null != target) {
            runOnMain(target::removeAllViews);
        }
    }

    /**
     * 构造捕获容器的布局参数：固定尺寸（= 出图尺寸）+ 左上角 + 一点边距
     * <p>
     * 容器尺寸就是 {@code screenshot()} 的出图尺寸（SDK 读的是它的布局尺寸），
     * 所以这里按「投屏尺寸 × {@link #CAPTURE_SCALE}」给固定尺寸，出图后再由
     * {@link #scaleToTransport} 缩回投屏尺寸。
     * </p>
     * <p>
     * ⚠️ 放在左上角、且<b>必须可见</b>：这块地图要渲染才会有帧，而遮挡/隐藏时<b>从不渲染</b> ——
     * 2026-10-12 实测：即使已经是 TextureView 渲染 + 开 {@code setSupBackgroundDraw(true)}，
     * 把它压在主地图<b>下层</b>（被遮住）依然一帧都拿不到（用户实测「不行，拿不到图像」）。
     * 所以它只能露在界面上（主地图仍是 APP 的主显示，见
     * {@code BaiduNaviEngine.wrapCaptureContainer}）。
     * </p>
     */
    public static FrameLayout.LayoutParams buildCaptureParams(int transportWidth, int transportHeight) {
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                captureWidth(transportWidth, transportHeight),
                captureHeight(transportWidth, transportHeight),
                Gravity.TOP | Gravity.START);
        params.setMargins(CONTAINER_MARGIN_PX, CONTAINER_MARGIN_PX, 0, 0);
        return params;
    }

    /**
     * 实际生效的捕获倍数（受 {@link #MAX_CAPTURE_SIZE} 约束，可能小于 {@link #CAPTURE_SCALE}）
     */
    private static float captureScale(int transportWidth, int transportHeight) {
        int maxSide = Math.max(transportWidth, transportHeight) * CAPTURE_SCALE;
        if (maxSide <= MAX_CAPTURE_SIZE) return CAPTURE_SCALE;
        return (float) MAX_CAPTURE_SIZE / Math.max(transportWidth, transportHeight);
    }

    private static int captureWidth(int transportWidth, int transportHeight) {
        return Math.max(1, Math.round(transportWidth * captureScale(transportWidth, transportHeight)));
    }

    private static int captureHeight(int transportWidth, int transportHeight) {
        return Math.max(1, Math.round(transportHeight * captureScale(transportWidth, transportHeight)));
    }

    /**
     * 按当前投屏尺寸刷新容器尺寸（投屏尺寸由设备协商决定，可能变化）
     */
    private void applyCaptureSize() {
        final FrameLayout target = container;
        if (null == target) return;
        final FrameLayout.LayoutParams params = buildCaptureParams(transportWidth, transportHeight);
        runOnMain(() -> {
            target.setLayoutParams(params);
            JL_Log.d(tag, "applyCaptureSize", "container : " + params.width + "x" + params.height
                    + ", transport size : " + transportWidth + "x" + transportHeight);
        });
    }

    /**
     * 构造投屏中「按投屏宽高比适配、居中」的容器参数
     * <p>
     * ⚠️ 不能直接铺满地图容器：出图尺寸 = 容器尺寸，而容器（约 1176x1115，接近正方形）与投屏尺寸
     * （240x320，3:4）宽高比不一致，缩到投屏尺寸时会被<b>横向压扁约 1.4 倍</b> —— 用户反馈
     * 「铺满屏幕会让投屏画面拉伸严重」（2026-10-12）。
     * 所以按投屏宽高比取「能放下的最大尺寸」并居中：出图等比缩放，画面不变形，同时也尽量利用屏幕。
     * </p>
     *
     * @param transportWidth  投屏宽（px）
     * @param transportHeight 投屏高（px）
     * @param availableWidth  可用宽（px），{@code <= 0} 表示尚未布局，退回铺满
     * @param availableHeight 可用高（px），{@code <= 0} 表示尚未布局，退回铺满
     * @return 容器布局参数
     */
    public static FrameLayout.LayoutParams buildMirroringParams(int transportWidth, int transportHeight,
                                                                int availableWidth, int availableHeight) {
        if (availableWidth <= 0 || availableHeight <= 0 || transportWidth <= 0 || transportHeight <= 0) {
            JL_Log.w(TAG, "buildMirroringParams", "available size is invalid (" + availableWidth + "x"
                    + availableHeight + "), fill parent.");
            return new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT);
        }
        final float ratio = (float) transportWidth / transportHeight;
        int width = availableWidth;
        int height = Math.round(width / ratio);
        if (height > availableHeight) {
            height = availableHeight;
            width = Math.round(height * ratio);
        }
        return new FrameLayout.LayoutParams(width, height, Gravity.CENTER);
    }

    /**
     * 应用「减内容」选项（提帧率用，各项开关见对应常量的说明）
     * <p>
     * 三项都是<b>实例级</b>设置，只作用于这块多实例地图（主实例另有自己的设置）。
     * 只有 {@code setNaviDrawElementsShow} 有返回值，另两项是 void——是否真的生效
     * 只能看推流日志里的 {@code jpeg bytes}（关掉 POI/建筑后单帧应明显变小）。
     * </p>
     *
     * @param view 多实例导航视图
     */
    private void applyContentOptions(@NonNull IMultiNaviView view) {
        boolean drawElementsOk = false;
        try {
            if (HIDE_POI_MARK) {
                view.showPoiMark(false);
            }
            if (DISABLE_BUILDINGS) {
                view.setBuildingsEnabled(false);
            }
            if (HIDE_NAVI_DRAW_ELEMENTS) {
                drawElementsOk = view.setNaviDrawElementsShow(false, HIDDEN_NAVI_DRAW_ELEMENTS);
            }
            if (SHOW_TRAFFIC) {
                setTraffic(view, true);
            }
            JL_Log.d(tag, "applyContentOptions", "hidePoiMark : " + HIDE_POI_MARK
                    + ", disableBuildings : " + DISABLE_BUILDINGS
                    + ", hideNaviDrawElements : " + HIDE_NAVI_DRAW_ELEMENTS
                    + ", setNaviDrawElementsShow result : " + drawElementsOk
                    + ", showTraffic : " + SHOW_TRAFFIC);
        } catch (Exception e) {
            JL_Log.e(tag, "applyContentOptions", "apply content options failed. " + e);
        }
    }

    /**
     * 开关多实例地图的实时路况
     * <p>
     * ⚠️ 只能走底层视图：{@code IMultiNaviView} 没有这个接口，
     * 而 {@code MapViewInterface} 只声明了 {@code isTraffic()}，所以这里按渲染类型取具体视图来调。
     * </p>
     *
     * @param view    多实例导航视图
     * @param enabled 是否显示路况
     */
    private void setTraffic(@NonNull IMultiNaviView view, boolean enabled) {
        MapTextureView textureView = view.getMapTextureView();
        if (null != textureView) {
            textureView.setTraffic(enabled);
            // ⚠️ 不打印 isTraffic()：它的字节码是 iconst_0; ireturn，**恒返回 false**（与
            // isStreetRoad/isBaseIndoorMap 一样是桩），拿它当判据会误判成「路况没开」。
            // setTraffic 本身是真调用：MapTextureView.setTraffic → AppBaseMap.ShowTrafficMap(JNI)。
            JL_Log.d(tag, "setTraffic", "applied on texture view. enabled : " + enabled);
            return;
        }
        MapSurfaceView surfaceView = view.getMapSurfaceView();
        if (null != surfaceView) {
            surfaceView.setTraffic(enabled);
            JL_Log.d(tag, "setTraffic", "applied on surface view. enabled : " + enabled);
            return;
        }
        JL_Log.w(tag, "setTraffic", "map view is not available, skip.");
    }

    /**
     * 把快照缩放到投屏尺寸
     * <p>
     * 返回的是<b>本类新建</b>的位图，调用方可以安全 recycle；SDK 给的源位图不回收（归属未知），交给 GC。
     * </p>
     *
     * @param bitmap SDK 快照
     * @return 投屏尺寸的位图，null 表示不可用
     */
    @Nullable
    private Bitmap scaleToTransport(@Nullable Bitmap bitmap) {
        if (null == bitmap || bitmap.isRecycled()) return null;
        if (bitmap.getWidth() == transportWidth && bitmap.getHeight() == transportHeight) {
            // 尺寸已经一致：仍需拷贝一份，避免把归属不明的位图交出去
            return bitmap.copy(Bitmap.Config.ARGB_8888, false);
        }
        try {
            return Bitmap.createScaledBitmap(bitmap, transportWidth, transportHeight, true);
        } catch (Exception e) {
            JL_Log.e(tag, "scaleToTransport", "scale failed. " + e);
            return null;
        }
    }

    /**
     * 将动作切到主线程执行（已在主线程时直接执行，避免多一次消息调度）
     */
    private void runOnMain(@NonNull Runnable action) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            action.run();
        } else {
            mainHandler.post(action);
        }
    }

    /**
     * 多实例视图的创建/解绑回调（就绪信号）
     */
    private final IMultiNaviView.OnMultiViewCreateCallback multiViewCreateCallback =
            new IMultiNaviView.OnMultiViewCreateCallback() {
                @Override
                public void onBind() {
                    bound = true;
                    JL_Log.d(tag, "onBind", "multi navi view bound.");
                }

                @Override
                public void onUnbind() {
                    bound = false;
                    JL_Log.d(tag, "onUnbind", "multi navi view unbound.");
                }
            };

    /**
     * 快照结果回调（主线程）
     */
    public interface OnBitmapCallback {

        /**
         * @param bitmap 快照位图（投屏尺寸，本类新建），null 表示本帧不可用
         */
        void onBitmap(@Nullable Bitmap bitmap);
    }
}
