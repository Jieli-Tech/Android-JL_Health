package com.jieli.watchtesttool.ui.function.navigation.engine;

import android.app.Activity;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.jieli.watchtesttool.ui.function.navigation.model.NaviInfoData;
import com.jieli.watchtesttool.ui.function.navigation.model.NaviLocationData;
import com.jieli.watchtesttool.ui.function.navigation.model.NaviPoint;

/**
 * INaviEngine
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/10/08
 * note: 导航引擎统一接口，屏蔽高德 AMapNavi 与百度 BikeNavigateHelper 的差异
 * <p>
 * 调用方约定：
 * <ol>
 *     <li>{@link #setCallback} 先于 {@link #init}；</li>
 *     <li>{@link #onCreateView} 通过回调返回视图，由调用方加入容器，并转发 onResume/onPause/onDestroyView；</li>
 *     <li>{@link #startCapture} 回调返回的 Bitmap 所有权交给调用方（调用方负责 recycle），
 *     且回调统一在主线程；</li>
 * </ol>
 * </p>
 */
public interface INaviEngine {

    /**
     * 设置引擎事件回调
     */
    void setCallback(@NonNull OnNaviEngineCallback callback);

    /**
     * 创建导航/地图视图
     * <p>
     * 百度要求「算路成功之后」才能创建视图（其 UI 控制器构造时要用规划路线建起终点/车标 marker，
     * 没有路线会抛 {@code marker's position can not be null}），因此这里是异步回调：
     * 实现可在条件满足后再回调，调用方在回调里把视图加入容器。
     * 高德等可同步创建的实现直接回调即可。
     * </p>
     *
     * @param activity           宿主 Activity
     * @param savedInstanceState 保存的实例状态
     * @param callback           视图创建结果回调
     */
    void onCreateView(@NonNull Activity activity, @Nullable Bundle savedInstanceState,
                      @NonNull OnViewCreatedCallback callback);

    /**
     * 视图可见，恢复绘制/导航
     */
    void onResume();

    /**
     * 视图不可见，暂停绘制/导航
     */
    void onPause();

    /**
     * 视图销毁（释放视图相关资源，但保留引擎以便重新进入）
     */
    void onDestroyView();

    /**
     * 初始化导航引擎（隐私政策已告知后调用）
     */
    void init();

    /**
     * 销毁引擎与厂商单例，确保下次进入能重新初始化
     */
    void destroy();

    /**
     * 算路
     * <p>
     * {@code autoStartNavi=false} 表示<b>待机态</b>：准备地图视图，但不开始导航、不推流。
     * 各厂商落地方式不同——百度必须「算路成功 → onCreate」才能建视图（否则 SDK 抛
     * {@code marker's position can not be null}），故会真的算一次路但不调 {@code startBikeNavi}，
     * 画面上因此没有路线；高德视图已同步建好，且算路会把路线画到视图上，故为空操作。
     * </p>
     *
     * @param start          起点
     * @param end            终点
     * @param autoStartNavi  true：算路成功后开始模拟导航并推流；false：待机，仅准备视图
     */
    void calculateRoute(@NonNull NaviPoint start, @NonNull NaviPoint end, boolean autoStartNavi);

    /**
     * 停止导航
     */
    void stopNavi();

    /**
     * 取帧节拍：固定间隔（毫秒）
     * <p>
     * 引擎按该间隔自排队取帧，多余的帧由调用方的「最新帧优先」策略丢掉。
     * 适合<b>推式</b>取帧——SDK 渲染一帧回调一次，我们只是去读它缓存的最近一帧，
     * 多读几次不花钱（实测蓝牙只发得出去约 2.7 fps，5Hz 读缓存本身就是过采样）。
     * </p>
     */
    long CAPTURE_INTERVAL_DEFAULT_MS = 200L;

    /**
     * 取帧节拍：按需取帧
     * <p>
     * 引擎<b>不</b>自排队：产出一帧后等调用方消费完（整帧发送完成）再调
     * {@link #requestCapture()} 驱动下一帧。适合<b>请求式</b>取帧——调一次出一张，
     * 每次都要真渲染并读回整屏（实测 41 ms + 5.2 MB 分配），固定节拍会把大量帧
     * 白取之后丢掉（实测 577 次取帧只发出 177 帧，浪费 69%）。
     * </p>
     */
    long CAPTURE_INTERVAL_ON_DEMAND = 0L;

    /**
     * 开始产出截图并回调（推模型）
     * <p>
     * 取帧节奏、防重叠、超时重试全部由引擎实现自管：高德是同步截图（{@code getMapScreenShot()}），
     * 百度是异步快照（离屏 {@code screenShot} / 多实例 {@code screenshot}），
     * 同步与异步的差异收在实现里。调用方只负责「推流开始时调用本方法、停止时调用 {@link #stopCapture()}」。
     * </p>
     * <p>
     * 约定：
     * <ol>
     *     <li>回调统一在<b>主线程</b>触发；</li>
     *     <li>回调里的 {@code Bitmap} <b>所有权交给调用方</b>（调用方负责 recycle）；</li>
     *     <li>{@code null} 表示本帧没有可用画面，调用方应跳过该帧；</li>
     *     <li>重复调用幂等（以最后一次传入的 callback 为准）。</li>
     * </ol>
     * </p>
     *
     * @param callback 每帧回调
     */
    void startCapture(@NonNull OnFrameCapturedCallback callback);

    /**
     * 取帧节拍（毫秒）
     * <p>
     * 返回 {@link #CAPTURE_INTERVAL_ON_DEMAND}（0）表示按需取帧，此时由调用方在消费完一帧后
     * 调 {@link #requestCapture()} 驱动下一帧；返回正数表示引擎按该间隔自排队。
     * 同一引擎的取帧方式可能随取帧方案而变（百度多实例是请求式、离屏矢量是推式），
     * 故由实现按当前方案给出，调用方在 {@link #startCapture} 时读取一次。
     * </p>
     *
     * @return 取帧间隔（毫秒），0 表示按需取帧
     */
    long getCaptureIntervalMs();

    /**
     * 请求取一帧（仅按需取帧模式需要）
     * <p>
     * 调用方在「上一帧已消费完」（整帧发送完成 / 编码失败 / 本帧无可用画面）后调用，
     * 驱动下一帧。固定节拍模式下为空实现（引擎自己排队）；已有在途请求时忽略本次
     * （不重发、不排队——在途请求的结果回来后自然会接上）。
     * </p>
     */
    void requestCapture();

    /**
     * 停止产出截图（幂等）
     * <p>
     * 停止后不得再回调 listener；引擎内部应丢弃迟到的在途请求结果。
     * </p>
     */
    void stopCapture();

    /**
     * 投屏状态变化（投屏开始 / 结束）
     * <p>
     * 给实现方一个「按投屏状态调整视图结构」的钩子。百度多实例方案靠它切换：
     * <b>待机态显示主地图</b>（选点、定位、待机相机都靠它，多实例地图此时相机不可控）、
     * <b>投屏中隐藏主地图、把取帧视图铺满</b>（导航中多实例是跟车的，APP 显示的就是投屏内容）。
     * 高德只有一块地图，空实现即可。
     * </p>
     * <p>
     * 调用时机与 {@link #startCapture}/{@link #stopCapture} 一致（流媒体会话就绪 / 停止）。
     * </p>
     *
     * @param mirroring true：投屏中；false：待机/已停止
     */
    default void setMirroring(boolean mirroring) {
    }

    /**
     * 把地图视野移动到指定坐标
     * <p>
     * 用于「定位到当前位置」后让地图跟过去。作用对象是<b>当前显示的那块地图</b>——
     * 多实例方案下显示的就是投屏取帧那块（主地图被设为 INVISIBLE），
     * 所以此时调用会<b>同时改变投屏内容</b>；可见地图方案下只影响手机画面。
     * 导航中调用会短暂打断跟车/全览视角——厂商 SDK 会在下一次定位更新时重新接管相机。
     * </p>
     *
     * @param point 目标坐标
     */
    void moveToLocation(@NonNull NaviPoint point);

    /**
     * 目标帧尺寸变化（设备协商出的推流分辨率）
     * <p>
     * 引擎可据此调整渲染尺寸，避免后续缩放带来的画面变形与清晰度损失。
     * 不具备该能力的实现留空即可。
     * </p>
     *
     * @param width  目标宽（px）
     * @param height 目标高（px）
     */
    void onTargetFrameSizeChanged(int width, int height);

    /**
     * 取帧方式：截可见地图
     * <p>
     * 内容与朝向都与手机端一致，但帧的熵高、单帧大，帧率受蓝牙带宽限制。
     * 高德的「截屏」就是它；百度<b>不</b>把它作为可选项，只用它做兜底出帧
     * （多实例 / 离屏地图不可用时），所以两家的 UI 选项都叫「截屏」、常量却不同。
     * </p>
     */
    int CAPTURE_MODE_VISIBLE_MAP = 0;

    /**
     * 取帧方式：离屏矢量底图
     * <p>
     * 只有道路几何 + 道路名 + 路线，内容明显偏少，且<b>朝向与手机不一致</b>（取的是离屏实例）。
     * </p>
     */
    int CAPTURE_MODE_VECTOR = 1;

    /**
     * 取帧方式：真实地图多实例
     * <p>
     * 与手机主图同源的真实地图，APP 上显示的就是它（投屏内容与 APP 显示一致）。
     * </p>
     */
    int CAPTURE_MODE_MULTI_VIEW = 2;

    /**
     * 设置取帧方式（<b>下次进入导航页时生效</b>）
     * <p>
     * 取帧方式决定的是<b>视图结构</b>，而结构在进页面时一次性定好，所以切换只写值、不即时重建视图。
     * 调用方在「开始投屏」前让用户从 {@link #getSupportedCaptureModes()} 里选即可。
     * </p>
     *
     * @param mode 取帧方式常量，须在 {@link #getSupportedCaptureModes()} 的返回里
     */
    void setCaptureMode(int mode);

    /**
     * 当前取帧方式
     *
     * @return 见 {@link #CAPTURE_MODE_VISIBLE_MAP} 等常量
     */
    int getCaptureMode();

    /**
     * 是否支持切换取帧方式
     * <p>
     * 返回 false 时调用方应<b>隐藏</b>该选项（只有一种方案时没有可选项）。
     * </p>
     *
     * @return true 表示支持切换
     */
    default boolean isCaptureModeSupported() {
        return false;
    }

    /**
     * 支持的取帧方案列表（顺序即 UI 显示顺序）
     * <p>
     * 默认只支持 {@link #CAPTURE_MODE_VISIBLE_MAP}（截屏）；实现了多套方案的厂商覆写本方法。
     * 调用方据此生成下拉项，所以厂商<b>不要</b>在这里返回自己不支持的方案。
     * </p>
     *
     * @return 取帧方案常量数组
     */
    default int[] getSupportedCaptureModes() {
        return new int[]{CAPTURE_MODE_VISIBLE_MAP};
    }

    /**
     * 投屏取帧前的预热时长（毫秒）
     * <p>
     * 百度骑行导航的投屏取帧走<b>离屏多实例地图</b>，其 Surface 创建后需要数秒才渲染出第一帧；
     * 不预热就直接取帧，手表端开头约 2 秒是黑屏。故由引擎给出预热时长，调用方在开始推流前等待。
     * 高德截图取自可见的 AMapNaviView（同步返回），无需预热，返回 0。
     * </p>
     *
     * @return 预热时长（毫秒），0 表示无需预热
     */
    long getStreamingWarmUpMs();

    interface OnViewCreatedCallback {

        /**
         * @param view 导航/地图视图，由调用方加入容器；null 表示创建失败
         */
        void onViewCreated(@Nullable View view);
    }

    interface OnNaviEngineCallback {

        /**
         * 引擎初始化成功
         */
        void onInitSuccess();

        /**
         * 引擎初始化失败
         *
         * @param code    错误码
         * @param message 错误描述
         */
        void onInitFailed(int code, String message);

        /**
         * 算路成功
         *
         * @param naviStarted 是否已开始模拟导航
         */
        void onRouteCalculated(boolean naviStarted);

        /**
         * 算路失败
         *
         * @param code    错误码
         * @param message 错误描述
         */
        void onRouteCalculateFailed(int code, String message);

        /**
         * 导航信息更新
         */
        void onNaviInfoUpdate(@NonNull NaviInfoData info);

        /**
         * 定位信息更新
         */
        void onLocationUpdate(@NonNull NaviLocationData location);

        /**
         * 到达终点
         */
        void onArriveDestination();

        /**
         * 导航被退出（如用户点击厂商 SDK 自带的退出按钮）
         */
        void onNaviExited();
    }

    /**
     * 截图帧回调（主线程触发）
     */
    interface OnFrameCapturedCallback {

        /**
         * @param frame 截图帧（所有权交给调用方），null 表示本帧没有可用画面
         */
        void onFrameCaptured(@Nullable Bitmap frame);
    }
}
