package com.jieli.watchtesttool.ui.function.navigation.engine;

import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.jieli.jl_rcsp.util.JL_Log;
import com.jieli.watchtesttool.ui.function.navigation.model.NaviInfoData;
import com.jieli.watchtesttool.ui.function.navigation.model.NaviLocationData;

/**
 * AbsNaviEngine
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/10/08
 * note: 导航引擎公共基类，集中承载事件回调的保存与分发，避免各厂商实现重复样板代码
 * <p>
 * 另外承担投屏取帧的<b>节拍</b>：定时取帧、防重叠、超时重发都在这里实现，
 * 厂商只需实现 {@link #onCaptureFrame}「产出一帧」（同步或异步皆可），
 * 调用方（{@code NavigationViewModel}）只负责在推流起停时调 {@link #startCapture}/{@link #stopCapture}。
 * </p>
 * <p>
 * 取帧节拍有两种，由 {@link #getCaptureIntervalMs()} 决定（厂商按自己的取帧方案返回）：
 * <ol>
 *     <li><b>固定节拍</b>（{@link INaviEngine#CAPTURE_INTERVAL_DEFAULT_MS}）：引擎按间隔自排队取帧。
 *     适合推式取帧——SDK 渲染一帧回调一次，我们只是去读它缓存的最近一帧，多读几次不花钱；</li>
 *     <li><b>按需取帧</b>（{@link INaviEngine#CAPTURE_INTERVAL_ON_DEMAND}）：引擎不自排队，
 *     产出一帧后等调用方消费完（整帧发送完成）再调 {@link #requestCapture()} 驱动下一帧。
 *     适合请求式取帧——调一次出一张，每次都要真渲染并读回整屏，固定节拍会把大量帧白取之后丢掉。
 *     实测（2026-10-12，百度多实例）：固定 5Hz 请求下 577 次取帧只发出 177 帧，浪费 69%，
 *     每次浪费还都真付了 41 ms 主线程时间与 5.2 MB 位图分配。</li>
 * </ol>
 * 按需模式没有节拍兜底，所以另加了两道自愈：请求发出后挂超时看门狗
 * （SDK 不回调时重发），以及取到空帧后延迟重试（否则取帧会永久停住）。
 * </p>
 */
public abstract class AbsNaviEngine implements INaviEngine {

    /**
     * 取帧节拍的日志标签（与厂商无关，故用固定标签）
     */
    private static final String CAPTURE_TAG = "AbsNaviEngine";

    /**
     * 单次取帧的超时（毫秒）
     * <p>
     * 异步实现（百度）可能不回调，超时后重发请求，避免后续取帧被永久跳过。
     * </p>
     */
    private static final long CAPTURE_TIMEOUT_MS = 1000L;

    /**
     * 按需取帧模式下「本帧没有可用画面」的重试延迟（毫秒）
     * <p>
     * 按需模式没有节拍兜底，取到空帧后必须自己接上，否则取帧会永久停住；
     * 又不能立即重发——空帧多半是「还没渲染好 / 还没就绪」，立即重发就是空转。
     * </p>
     */
    private static final long ON_DEMAND_RETRY_DELAY_MS = 100L;

    /**
     * 引擎事件回调
     */
    protected OnNaviEngineCallback callback;

    /**
     * 主线程 Handler
     * <p>
     * 各厂商 SDK 的回调线程未定义，而回调里往往会调 {@code startBikeNavi}、
     * {@code createBackgroundDrawMapView} 这类涉及 View/Surface 的接口，因此统一切回主线程执行。
     * </p>
     */
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    /**
     * 取帧结果的接收方（{@link #startCapture} 传入）
     */
    private OnFrameCapturedCallback captureCallback;
    /**
     * 是否正在采集
     */
    private boolean capturing = false;
    /**
     * 当前取帧节拍（毫秒）
     * <p>
     * {@link INaviEngine#CAPTURE_INTERVAL_ON_DEMAND} 表示按需取帧（不自排队）；
     * 正数表示固定节拍。取值在 {@link #startCapture} 时从 {@link #getCaptureIntervalMs()} 读一次。
     * </p>
     */
    private long captureIntervalMs = CAPTURE_INTERVAL_DEFAULT_MS;
    /**
     * 在途取帧的请求号（0 表示没有在途请求）
     */
    private int pendingRequestId = 0;
    /**
     * 请求号发号器（每发起一次取帧自增）
     */
    private int requestIdSeq = 0;
    /**
     * 在途取帧的发起时刻（毫秒）
     */
    private long captureRequestTime = 0L;
    /**
     * 固定节拍的取帧任务（仅固定节拍模式使用）
     */
    private final Runnable captureRunnable = this::onCaptureTick;
    /**
     * 按需取帧的超时自愈任务
     * <p>
     * 按需模式没有节拍兜底：若某次取帧的 SDK 回调始终不来，调用方就等不到帧、也就不会再驱动下一帧，
     * 取帧会永久停住。故请求发出时挂一个看门狗，超时仍未回调就重发。
     * </p>
     */
    private final Runnable captureWatchdog = this::onCaptureWatchdog;
    /**
     * 按需取帧模式下「本帧没有可用画面」的重试任务
     */
    private final Runnable captureRetryRunnable = this::onCaptureRetry;

    @Override
    public final void startCapture(@NonNull OnFrameCapturedCallback callback) {
        runOnMain(() -> {
            if (capturing) {
                // 已在采集：更新接收方（幂等）；按需模式再驱动一次——上一帧之后可能停住了
                // （例如那一帧被调用方丢弃），重入本方法正是调用方给出的「重新开跑」信号
                captureCallback = callback;
                requestCapture();
                return;
            }
            capturing = true;
            captureCallback = callback;
            captureIntervalMs = getCaptureIntervalMs();
            pendingRequestId = 0;
            captureRequestTime = 0L;
            mainHandler.removeCallbacks(captureRunnable);
            mainHandler.removeCallbacks(captureWatchdog);
            mainHandler.removeCallbacks(captureRetryRunnable);
            JL_Log.d(CAPTURE_TAG, "startCapture", "interval : " + captureIntervalMs
                    + (isFixedTick() ? " ms (fixed tick)" : " (on demand)"));
            if (isFixedTick()) {
                mainHandler.post(captureRunnable);
            } else {
                issueCaptureRequest();
            }
        });
    }

    @Override
    public long getCaptureIntervalMs() {
        return CAPTURE_INTERVAL_DEFAULT_MS;
    }

    @Override
    public final void requestCapture() {
        runOnMain(() -> {
            if (!capturing || isFixedTick()) return;
            if (pendingRequestId != 0) {
                // 已有在途请求：不重发（重发会作废它、白丢一次渲染），等它回来自然会接上；
                // 它要是永远不回来，由 captureWatchdog 兜底
                return;
            }
            issueCaptureRequest();
        });
    }

    @Override
    public final void stopCapture() {
        runOnMain(() -> {
            if (!capturing && null == captureCallback) return;
            capturing = false;
            // 作废在途请求：迟到的结果会被 onFrameProduced 丢弃
            pendingRequestId = 0;
            captureCallback = null;
            captureRequestTime = 0L;
            mainHandler.removeCallbacks(captureRunnable);
            mainHandler.removeCallbacks(captureWatchdog);
            mainHandler.removeCallbacks(captureRetryRunnable);
        });
    }

    /**
     * 产出一帧截图（厂商实现）
     * <p>
     * 同步实现直接调 {@code callback.onFrameCaptured(bitmap)} 即可；异步实现在 SDK 回调里再调，
     * 线程不限（基类会切回主线程）。本帧没有可用画面时传 {@code null}
     * （例如离屏地图这一轮没有渲染出新内容）。
     * </p>
     * <p>
     * ⚠️ 交出的位图必须是<b>本次请求独占</b>的：基类在「已停止采集」或「该请求已被超时重发作废」时会回收它。
     * 若厂商 SDK 给的是内部复用的位图，实现里要先拷贝一份再交出。
     * </p>
     *
     * @param callback 单帧结果回调
     */
    protected abstract void onCaptureFrame(@NonNull OnFrameCapturedCallback callback);

    /**
     * 取帧节拍（固定节拍模式）
     * <p>
     * 到点发起一次取帧；在途请求未超时就跳过本次，超时则重新发起并<b>作废上一次的请求号</b>——
     * 这样迟到的旧结果既不会误清「在途」标记，也不会造成并发取帧（旧实现只有「在途布尔」，
     * 超时重发后旧回调会把标记清掉，导致同一时刻有多个请求在跑）。
     * </p>
     */
    private void onCaptureTick() {
        if (!capturing || !isFixedTick()) return;
        final long now = System.currentTimeMillis();
        if (pendingRequestId != 0 && now - captureRequestTime < CAPTURE_TIMEOUT_MS) {
            // 上一次取帧尚未返回，跳过本次（调用方本身就是「最新帧优先」，不会积压）
            mainHandler.postDelayed(captureRunnable, captureIntervalMs);
            return;
        }
        if (pendingRequestId != 0) {
            // 上一次取帧超时未回调，重新发起，避免后续取帧被永久跳过
            JL_Log.w(CAPTURE_TAG, "onCaptureTick", "previous capture timed out after "
                    + CAPTURE_TIMEOUT_MS + " ms, request again.");
        }
        issueCaptureRequest();
        mainHandler.postDelayed(captureRunnable, captureIntervalMs);
    }

    /**
     * 按需取帧的超时自愈
     * <p>
     * 只在「请求发出后超时仍未回调」时重发。若请求已经回来（{@code pendingRequestId == 0}），
     * 说明一切正常，这里什么都不做——否则就退化成 1 秒一次的定时节拍了。
     * </p>
     */
    private void onCaptureWatchdog() {
        if (!capturing || isFixedTick()) return;
        if (pendingRequestId == 0) return;
        if (System.currentTimeMillis() - captureRequestTime < CAPTURE_TIMEOUT_MS) return;
        JL_Log.w(CAPTURE_TAG, "onCaptureWatchdog", "previous capture timed out after "
                + CAPTURE_TIMEOUT_MS + " ms, request again.");
        issueCaptureRequest();
    }

    /**
     * 按需取帧：本帧没有可用画面时的重试
     */
    private void onCaptureRetry() {
        if (!capturing || isFixedTick()) return;
        if (pendingRequestId != 0) return;
        issueCaptureRequest();
    }

    /**
     * 发起一次取帧请求
     */
    private void issueCaptureRequest() {
        final int requestId = ++requestIdSeq;
        pendingRequestId = requestId;
        captureRequestTime = System.currentTimeMillis();
        if (!isFixedTick()) {
            // 按需模式：没有节拍兜底，请求一发出就挂上超时看门狗
            mainHandler.removeCallbacks(captureWatchdog);
            mainHandler.postDelayed(captureWatchdog, CAPTURE_TIMEOUT_MS);
        }
        try {
            onCaptureFrame(frame -> onFrameProduced(requestId, frame));
        } catch (Exception e) {
            JL_Log.e(CAPTURE_TAG, "issueCaptureRequest", "capture frame failed. " + e);
            if (pendingRequestId == requestId) {
                pendingRequestId = 0;
                // 按需模式：没人会再来驱动，这里自己接上，避免取帧永久停住
                scheduleOnDemandRetry();
            }
        }
    }

    /**
     * 按需模式：稍后重试取帧（固定节拍模式为空操作，下一拍自然会来）
     */
    private void scheduleOnDemandRetry() {
        if (!capturing || isFixedTick()) return;
        mainHandler.removeCallbacks(captureRetryRunnable);
        mainHandler.postDelayed(captureRetryRunnable, ON_DEMAND_RETRY_DELAY_MS);
    }

    /**
     * 是否为固定节拍模式（false 表示按需取帧）
     */
    private boolean isFixedTick() {
        return captureIntervalMs > 0;
    }

    /**
     * 取帧结果回传：切主线程、过滤「已停止 / 已作废」的结果、交给接收方
     *
     * @param requestId 发起该次取帧时的请求号
     * @param frame     截图帧，null 表示本帧没有可用画面
     */
    private void onFrameProduced(int requestId, @Nullable Bitmap frame) {
        runOnMain(() -> {
            final OnFrameCapturedCallback callback = captureCallback;
            if (!capturing || requestId != pendingRequestId || null == callback) {
                // 已停止采集 / 这次请求已被超时重发作废：不再交付；位图归我们，需自行回收
                if (null != frame && !frame.isRecycled()) {
                    frame.recycle();
                }
                return;
            }
            pendingRequestId = 0;
            // 按需模式下「空帧」等于没人再驱动下一帧，这里自己接上（固定节拍模式下一拍自然会来）
            if (null == frame) {
                scheduleOnDemandRetry();
            }
            callback.onFrameCaptured(frame);
        });
    }

    @Override
    public void setCallback(@NonNull OnNaviEngineCallback callback) {
        this.callback = callback;
    }

    /**
     * 将动作切到主线程执行（已在主线程时直接执行，避免多一次消息调度）
     *
     * @param action 待执行动作
     */
    protected void runOnMain(@NonNull Runnable action) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            action.run();
        } else {
            mainHandler.post(action);
        }
    }

    /**
     * 将动作延迟切到主线程执行
     * <p>
     * 与 {@link #runOnMain} 同一套线程模型，供「先做一次、隔一会儿再校验并按需重试」这类场景使用
     * （例：高德待机态的全览由 native 导航核异步框路线，需要延时校验它是否真的落到了路线上）。
     * </p>
     *
     * @param action  待执行动作
     * @param delayMs 延迟毫秒数
     */
    protected void runOnMainDelayed(@NonNull Runnable action, long delayMs) {
        mainHandler.postDelayed(action, delayMs);
    }

    /**
     * 取消某个已排队的延迟动作（配合 {@link #runOnMainDelayed} 使用）
     *
     * @param action 之前排队的动作
     */
    protected void cancelOnMain(@NonNull Runnable action) {
        mainHandler.removeCallbacks(action);
    }

    /**
     * 回调引擎初始化成功
     */
    protected void notifyInitSuccess() {
        if (null != callback) callback.onInitSuccess();
    }

    /**
     * 回调引擎初始化失败
     *
     * @param code    错误码
     * @param message 错误描述
     */
    protected void notifyInitFailed(int code, String message) {
        if (null != callback) callback.onInitFailed(code, message);
    }

    /**
     * 回调算路成功
     *
     * @param naviStarted 是否已开始模拟导航
     */
    protected void notifyRouteCalculated(boolean naviStarted) {
        if (null != callback) callback.onRouteCalculated(naviStarted);
    }

    /**
     * 回调算路失败
     *
     * @param code    错误码
     * @param message 错误描述
     */
    protected void notifyRouteCalculateFailed(int code, String message) {
        if (null != callback) callback.onRouteCalculateFailed(code, message);
    }

    /**
     * 回调导航信息更新
     */
    protected void notifyNaviInfoUpdate(@NonNull NaviInfoData info) {
        if (null != callback) callback.onNaviInfoUpdate(info);
    }

    /**
     * 回调定位信息更新
     */
    protected void notifyLocationUpdate(@NonNull NaviLocationData location) {
        if (null != callback) callback.onLocationUpdate(location);
    }

    /**
     * 回调到达终点
     */
    protected void notifyArriveDestination() {
        if (null != callback) callback.onArriveDestination();
    }

    /**
     * 回调导航被退出
     */
    protected void notifyNaviExited() {
        if (null != callback) callback.onNaviExited();
    }
}
