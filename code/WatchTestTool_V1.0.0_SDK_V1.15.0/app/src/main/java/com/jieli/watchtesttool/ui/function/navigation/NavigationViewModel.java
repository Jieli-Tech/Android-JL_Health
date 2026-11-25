package com.jieli.watchtesttool.ui.function.navigation;

import static com.jieli.watchtesttool.ui.function.streaming.StreamingCtrlViewModel.OP_READ_PERIPHERAL_INFO;
import static com.jieli.watchtesttool.ui.function.streaming.StreamingCtrlViewModel.OP_START_STREAMING_TRANSFER;
import static com.jieli.watchtesttool.ui.function.streaming.StreamingCtrlViewModel.OP_STOP_STREAMING_TRANSFER;
import static com.jieli.watchtesttool.ui.function.streaming.StreamingCtrlViewModel.STATE_FRAME_LOST;
import static com.jieli.watchtesttool.ui.function.streaming.StreamingCtrlViewModel.STATE_PROCESSING_VIDEO;
import static com.jieli.watchtesttool.ui.function.streaming.StreamingCtrlViewModel.STATE_TRANSMISSION_START;
import static com.jieli.watchtesttool.ui.function.streaming.StreamingCtrlViewModel.STATE_TRANSMISSION_STOP;

import android.bluetooth.BluetoothDevice;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.jieli.bluetooth_connect.bean.ble.BleSendParam;
import com.jieli.bluetooth_connect.constant.BluetoothConstant;
import com.jieli.bluetooth_connect.interfaces.callback.BluetoothEventCallback;
import com.jieli.bluetooth_connect.util.BluetoothUtil;
import com.jieli.bluetooth_connect.util.UuidUtil;
import com.jieli.jl_rcsp.constant.RcspConstant;
import com.jieli.jl_rcsp.constant.WatchError;
import com.jieli.jl_rcsp.impl.streaming.StreamingTransferImpl;
import com.jieli.jl_rcsp.interfaces.OnOperationCallback;
import com.jieli.jl_rcsp.interfaces.streaming.IStreamingDataProxy;
import com.jieli.jl_rcsp.interfaces.streaming.OnStreamingDataListener;
import com.jieli.jl_rcsp.interfaces.streaming.OnStreamingStateCallback;
import com.jieli.jl_rcsp.model.base.BaseError;
import com.jieli.jl_rcsp.model.command.streaming.StreamingCtrlCmd;
import com.jieli.jl_rcsp.model.command.streaming.data.FrameData;
import com.jieli.jl_rcsp.model.command.streaming.data.FrameError;
import com.jieli.jl_rcsp.model.command.streaming.data.StreamingData;
import com.jieli.jl_rcsp.model.command.streaming.peripheral.LocalDeviceInfo;
import com.jieli.jl_rcsp.model.command.streaming.peripheral.PeripheralInfo;
import com.jieli.jl_rcsp.model.command.streaming.transfer.CameraParam;
import com.jieli.jl_rcsp.model.command.streaming.transfer.CameraResult;
import com.jieli.jl_rcsp.model.command.streaming.transfer.PeripheralParam;
import com.jieli.jl_rcsp.model.command.streaming.transfer.PeripheralResult;
import com.jieli.jl_rcsp.util.CryptoUtil;
import com.jieli.jl_rcsp.util.JL_Log;
import com.jieli.jl_rcsp.util.RcspUtil;
import com.jieli.watchtesttool.R;
import com.jieli.watchtesttool.WatchApplication;
import com.jieli.watchtesttool.data.bean.result.OpResult;
import com.jieli.watchtesttool.data.bean.result.StateResult;
import com.jieli.watchtesttool.tool.bluetooth.BluetoothViewModel;
import com.jieli.watchtesttool.tool.config.ConfigHelper;
import com.jieli.watchtesttool.ui.function.navigation.engine.INaviEngine;
import com.jieli.watchtesttool.ui.function.navigation.model.NaviInfoData;
import com.jieli.watchtesttool.ui.function.navigation.model.NaviLocationData;
import com.jieli.watchtesttool.ui.function.navigation.model.NaviPoint;
import com.jieli.watchtesttool.util.H264MediaCodecEncoder;
import com.jieli.watchtesttool.util.JpegProcessor;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * NavigationViewModel
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/8/27
 * note: 导航投屏逻辑实现
 * <p>
 * 本类只负责与地图厂商无关的部分：设备推流/编码、帧发送与去重、帧率与丢帧统计；
 * 地图导航相关能力（算路、导航、地图视图、截图）由 {@link INaviEngine} 承载，
 * 具体厂商由调用方通过 {@link #attachNaviEngine(INaviEngine)} 注入。
 * </p>
 */
public class NavigationViewModel extends BluetoothViewModel {

    /**
     * 推送媒体流设备ID
     * <p>
     * 虚拟的设备ID，用于区分不同来源
     * </p>
     */
    private static final int PUSH_VIDEO_STREAMING_ID = 0x81;

    /**
     * 兜底推流分辨率与帧率
     * <p>
     * 设备没上报视频能力（{@code LocalDeviceInfo.VideoConfiguration}）时用它。
     * </p>
     * <p>
     * ⚠️ <b>不要改用设备上报的屏幕尺寸</b>（{@code ExternalFlashMsgResponse} 的
     * {@code screenWidth/screenHeight}）：那是<b>面板分辨率</b>，不是设备能解码的视频分辨率。
     * 2026-10-10 真机实测：按面板尺寸 454x454 推送会让手表死机（随后 BLE 断开，
     * 日志为 {@code callbackTransferError ... The remote device is not connected}）。
     * 240x320 是本工程另一条投屏链路（{@code PushStreamingViewModel}）长期在用的已知可用尺寸。
     * </p>
     */
    private static final int DEFAULT_FPS = 15;
    private static final int DEFAULT_WIDTH = 240;
    private static final int DEFAULT_HEIGHT = 320;

    /**
     * JPEG 质量调节范围与默认值（%）
     */
    public static final int JPEG_QUALITY_MIN = 10;
    public static final int JPEG_QUALITY_MAX = 100;
    public static final int JPEG_QUALITY_DEFAULT = 50;
    /**
     * H264 码率调节范围与默认值（kbps）
     */
    public static final int H264_BITRATE_MIN = 200;
    public static final int H264_BITRATE_MAX = 1600;
    public static final int H264_BITRATE_DEFAULT = 400;
    /**
     * H264 编码器帧率（fps）
     * <p>
     * 与协商给设备的 {@code CameraParam} 帧率一致（设备上报的能力上限 15）：
     * 取帧已改为「发送等待期间并行截图 + 编码」，实际帧率可以贴近 15 fps。
     * （2026-11-20 日志里的 11.2 fps 是「等发送完成再取帧」的串行版本；5~8 fps 是 JPEG 链路的）
     * </p>
     * <p>
     * 编码器把 {@code KEY_I_FRAME_INTERVAL} 的「秒」换算成「帧」后按帧计数，不认墙钟 ——
     * 15 fps 下 GOP 为 15 帧 ≈ 1 秒；帧率掉下来时由编码器的同步帧请求兜底。
     * </p>
     */
    private static final int H264_ENCODER_FPS = 15;
    /**
     * 单帧写入超时（毫秒）
     * <p>
     * encodeAndPush 阻塞等待「整帧发送完成」的最大时长；超时后放弃本帧继续下一帧，
     * 避免设备异常时编码线程永久阻塞。
     * </p>
     */
    private static final long WRITE_TIMEOUT_MS = 3000L;

    /**
     * 调试开关：把即将编码的帧落盘成 PNG
     * <p>
     * 排查「投屏画面很空 / 全黑 / 尺寸不对」时打开：把前 {@link #DUMP_FRAME_LIMIT} 帧写到
     * {@code Android/data/<包名>/files/navi_dump/} 下，用图片查看器直接看画面内容，
     * 比在手表上猜快得多。默认关闭（写文件会占编码线程时间）。
     * </p>
     */
    private static final boolean DUMP_FRAME = false;
    /**
     * 落盘帧数上限
     */
    private static final int DUMP_FRAME_LIMIT = 10;

    /**
     * 操作设备
     */
    private final BluetoothDevice device;
    /**
     * 流媒体传输实现
     */
    private final StreamingTransferImpl streamingTransfer;
    /**
     * 配置辅助工具
     */
    private final ConfigHelper configHelper;
    /**
     * 流媒体数据事件监听器
     */
    private OnStreamingDataListener dataListener;
    /**
     * 导航引擎（由调用方注入，屏蔽地图厂商差异）
     */
    private INaviEngine naviEngine;
    /**
     * 是否正在停止导航
     * <p>
     * 引擎的 {@code stopNavi()} 可能同步回调「导航已退出」，若该回调又回到 {@link #stopNavigation()}，
     * 会形成无限递归（百度 {@code quit()} 即如此，实测 StackOverflowError）。
     * 这里做一层与厂商无关的重入保护。
     * </p>
     */
    private volatile boolean stoppingNavigation = false;

    /**
     * ViewModel 是否已销毁
     * <p>
     * 销毁后编码线程与流媒体传输都已关闭，此时再进来的截图直接回收丢弃，避免位图滞留在
     * {@link #pendingFrame} 里（编码线程已 shutdown，取不走也没人回收）。
     * </p>
     */
    private volatile boolean destroyed = false;

    /**
     * 主线程 Handler（仅用于投屏预热延时）
     */
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    /**
     * 投屏预热代次：自增即作废尚未触发的预热任务
     * <p>
     * 预热期间镜像按钮被禁用（{@code STATE_PROCESSING_VIDEO}），正常路径下用户取消不了；
     * 但页面销毁、或引擎主动回调「导航已退出」仍可能落在等待期内，用代次兜底避免「已停止又开播」。
     * </p>
     */
    private int warmUpGeneration = 0;

    /**
     * 会议ID
     */
    private volatile int sessionId = 0;
    /**
     * 帧序号
     */
    private volatile int frameSeq = 0;
    /**
     * 已推送的完整视频帧数量（用于帧率统计）
     */
    private volatile long frameSentCount = 0;
    /**
     * 丢帧数量（设备端上报）
     */
    private volatile long frameLostCount = 0;

    /**
     * 当前编码格式
     */
    private volatile int currentCodec = RcspConstant.VIDEO_TYPE_JPEG;
    /**
     * 当前质量调节值（JPEG：质量百分比；H264：码率kbps）
     */
    private volatile int currentQuality = JPEG_QUALITY_DEFAULT;
    /**
     * 协商后的目标分辨率
     */
    private volatile int targetWidth = DEFAULT_WIDTH;
    private volatile int targetHeight = DEFAULT_HEIGHT;
    /**
     * 设备本机上报的视频能力（readPeripheralInfos 缓存，用于动态调整推流尺寸）
     * <p>
     * 默认 240x320，读到设备本机信息后覆盖；下次开始推流时生效。
     * </p>
     */
    private volatile LocalDeviceInfo.VideoConfiguration deviceVideoCfg;

    /**
     * 上一次打日志的 JPEG 格式（用于「格式变化才打」）
     */
    private String lastJpegFormat;

    /**
     * H264 硬编码器
     */
    private H264MediaCodecEncoder h264Encoder;

    /**
     * 帧编码线程（单线程，保证顺序）
     */
    private final ExecutorService encodeExecutor = Executors.newSingleThreadExecutor();
    /**
     * 编码线程是否正在运行
     */
    private final AtomicBoolean isEncoding = new AtomicBoolean(false);
    /**
     * 待编码的最新帧（单帧缓冲，新帧覆盖旧帧，保证编码的下一帧永远是最新帧）
     */
    private final AtomicReference<Bitmap> pendingFrame = new AtomicReference<>();
    /**
     * 已落盘的调试帧数（仅 {@link #DUMP_FRAME} 打开时使用）
     */
    private final AtomicInteger dumpedFrameCount = new AtomicInteger();
    /**
     * 本次推流是否已打过首帧像素信息（见 {@link #logFramePixelsOnce}）
     */
    private boolean framePixelLogged = false;

    /**
     * 初始化状态
     */
    private final MutableLiveData<StateResult<Boolean>> initMLD = new MutableLiveData<>();
    /**
     * 外设信息
     */
    private final MutableLiveData<List<PeripheralInfo>> peripheralInfoMLD = new MutableLiveData<>();
    /**
     * 流媒体传输状态
     */
    private final MutableLiveData<StateResult<Object>> streamingStateMLD = new MutableLiveData<>();
    /**
     * 算路成功并开始导航事件
     */
    private final MutableLiveData<Boolean> routeStartMLD = new MutableLiveData<>();
    /**
     * 导航信息更新
     */
    private final MutableLiveData<NaviInfoData> naviInfoUpdateMLD = new MutableLiveData<>();
    /**
     * 位置信息更新
     */
    private final MutableLiveData<NaviLocationData> locationInfoUpdateMLD = new MutableLiveData<>();

    public NavigationViewModel() {
        super();
        configHelper = ConfigHelper.getInstance();
        device = getConnectedDevice();

        streamingTransfer = StreamingTransferImpl.instance(mWatchManager, new IStreamingDataProxy() {
            @Override
            public BluetoothDevice getDevice() {
                return device;
            }

            @Override
            public void setOnStreamingDataListener(OnStreamingDataListener listener) {
                dataListener = listener;
            }

            @Override
            public void writeStreamingData(BluetoothDevice device, byte[] data, OnOperationCallback<Boolean> callback) {
                //流媒体SPP通道已连接时优先走SPP，否则回退BLE
                if (isStreamingSppConnected(device)) {
                    boolean ret = mBluetoothHelper.getBluetoothOp()
                            .writeDataToSppDevice(device, WatchApplication.UUID_SPP_STREAMING, data);
                    if (null != callback) callback.onSuccess(ret);
                    return;
                }
                //writeDataByBleAsync内部已按BLE MTU分片
                mBluetoothHelper.getBluetoothOp().writeDataByBleAsync(new BleSendParam(device, BluetoothConstant.UUID_SERVICE,
                        WatchApplication.UUID_DATA_WRITE, data,
                        (device1, serviceUUID, characteristicUUID, result, data1) -> {
                            if (null != callback) callback.onSuccess(result);
                        }));
            }
        });
        mBluetoothHelper.getBluetoothOp().registerBluetoothCallback(btEventCallback);
        streamingTransfer.addOnStreamingStateCallback(streamingStateCallback);
    }

    @Override
    public void destroy() {
        destroyed = true;
        cancelStreamingWarmUp();
        // 先停取帧，再销毁引擎：避免引擎销毁与编码线程 shutdownNow 之间还有帧进来
        stopEngineCapture();
        if (null != naviEngine) {
            naviEngine.destroy();
            naviEngine = null;
        }
        mBluetoothHelper.getBluetoothOp().unregisterBluetoothCallback(btEventCallback);
        streamingTransfer.removeOnStreamingStateCallback(streamingStateCallback);
        streamingTransfer.destroy();
        releaseH264Encoder();
        encodeExecutor.shutdownNow();
        Bitmap stale = pendingFrame.getAndSet(null);
        if (null != stale && !stale.isRecycled()) {
            stale.recycle();
        }
        super.destroy();
    }

    /**
     * 注入导航引擎（需在 {@link #init()} 之前调用）
     *
     * @param engine 地图厂商的导航引擎实现
     */
    public void attachNaviEngine(@NonNull INaviEngine engine) {
        naviEngine = engine;
        engine.setCallback(naviEngineCallback);
    }

    public INaviEngine getNaviEngine() {
        return naviEngine;
    }

    public LiveData<StateResult<Boolean>> getInitMLD() {
        return initMLD;
    }

    public LiveData<List<PeripheralInfo>> getPeripheralInfoMLD() {
        return peripheralInfoMLD;
    }

    public LiveData<StateResult<Object>> getStreamingStateMLD() {
        return streamingStateMLD;
    }

    public LiveData<Boolean> getRouteStartMLD() {
        return routeStartMLD;
    }

    public LiveData<NaviInfoData> getNaviInfoUpdateMLD() {
        return naviInfoUpdateMLD;
    }

    public LiveData<NaviLocationData> getLocationInfoUpdateMLD() {
        return locationInfoUpdateMLD;
    }

    public long getFrameSentCount() {
        return frameSentCount;
    }

    public long getFrameLostCount() {
        return frameLostCount;
    }

    public boolean isSupportStreamingTransfer() {
        return streamingTransfer.isSupportStreamTransfer();
    }

    /**
     * 本页会话是否已成功初始化过
     * <p>
     * ⚠️ 这是「曾经成功过」的<b>闩锁</b>，不是实时引擎健康状态：{@code initMLD} 一旦成功就
     * 保持 {@code STATE_STOP + success}，{@code stopNavi()} 不会重置它。这<b>正是</b>停止后
     * 再次投屏所需的语义——停止会异步重建引擎，{@code calculateRoute} 自己会 defer 到
     * {@code engineInitSuccess}。不要为了「修正」它而在停止时重置 {@code initMLD}，
     * 否则停止后再点开始投屏会被 {@code ERR_FAT_INIT} 挡掉。
     * </p>
     */
    public boolean isInitCompleted() {
        final StateResult<Boolean> stateResult = initMLD.getValue();
        return stateResult != null && stateResult.getState() == StateResult.STATE_STOP && stateResult.isSuccess();
    }

    /**
     * 获取本机信息（含设备视频编码能力）
     */
    public LocalDeviceInfo getLocalDeviceInfo() {
        return findLocalDeviceInfo(streamingTransfer.getPeripheralInfos());
    }

    private LocalDeviceInfo findLocalDeviceInfo(@Nullable List<PeripheralInfo> peripheralInfos) {
        if (null == peripheralInfos || peripheralInfos.isEmpty()) return null;
        for (PeripheralInfo info : peripheralInfos) {
            if (info.getType() == RcspConstant.DEVICE_TYPE_LOCAL) {
                return (LocalDeviceInfo) info;
            }
        }
        return null;
    }

    /**
     * 缓存设备本机上报的视频能力，并动态调整推流尺寸
     * <p>
     * 推流尺寸默认 {@link #DEFAULT_WIDTH}x{@link #DEFAULT_HEIGHT}（240x320）；
     * 读到设备本机信息里的 {@link LocalDeviceInfo.VideoConfiguration} 后覆盖默认值。
     * 推流过程中只更新缓存、不改当前 {@code targetWidth/targetHeight}，避免帧尺寸与设备
     * 协商结果不一致；新尺寸在下一次开始推流时生效。
     * </p>
     *
     * @param peripheralInfos 外设信息列表
     */
    private void updateDeviceVideoConfig(@Nullable List<PeripheralInfo> peripheralInfos) {
        LocalDeviceInfo localDeviceInfo = findLocalDeviceInfo(peripheralInfos);
        LocalDeviceInfo.VideoConfiguration videoCfg = null == localDeviceInfo ? null : localDeviceInfo.getVideoCfg();
        if (null == videoCfg || videoCfg.getWidth() <= 0 || videoCfg.getHeight() <= 0) {
            JL_Log.w(tag, "updateDeviceVideoConfig", "device video config unavailable, keep "
                    + targetWidth + "x" + targetHeight + ".");
            return;
        }
        deviceVideoCfg = videoCfg;
        JL_Log.i(tag, "updateDeviceVideoConfig", "device video config : " + videoCfg);
        if (isTransferring()) {
            JL_Log.i(tag, "updateDeviceVideoConfig", "transferring, apply on next session.");
            return;
        }
        targetWidth = videoCfg.getWidth();
        targetHeight = videoCfg.getHeight();
        if (null != naviEngine) {
            naviEngine.onTargetFrameSizeChanged(targetWidth, targetHeight);
        }
    }

    public boolean isTransferring() {
        return streamingTransfer.isTransferring();
    }

    public boolean isStreamPushing() {
        StateResult<Object> stateResult = streamingStateMLD.getValue();
        return stateResult != null && stateResult.getState() != STATE_TRANSMISSION_STOP;
    }

    /**
     * 初始化流程入口（需先注入导航引擎）
     * <p>
     * 1. 检查设备是否支持流媒体功能，不支持则退出流程<br/>
     * 2. 初始化导航引擎（厂商相关的隐私告知与鉴权由调用方在进入本页面前完成）
     * </p>
     */
    public void init() {
        StateResult<Boolean> stateResult = initMLD.getValue();
        if (stateResult != null && stateResult.getState() == StateResult.STATE_WORKING) {
            JL_Log.d(tag, "init", "Initializing, please try again later.");
            return;
        }
        initMLD.postValue(new StateResult<Boolean>()
                .setState(StateResult.STATE_WORKING)
                .setCode(WatchError.ERR_NONE));
        // 1. 检查设备是否支持流媒体功能
        if (!isSupportStreamingTransfer()) {
            JL_Log.w(tag, "init", "Device does not support streaming transfer.");
            notifyInitFailed(WatchError.ERR_FUNC_NOT_SUPPORT, getContext().getString(R.string.tips_unsupported_function));
            return;
        }
        // 2. 初始化导航引擎
        if (null == naviEngine) {
            JL_Log.e(tag, "init", "Navi engine has not been attached.");
            notifyInitFailed(WatchError.ERR_FAT_INIT, getContext().getString(R.string.navigation_init_failed));
            return;
        }
        naviEngine.init();
    }

    /**
     * 开始导航并投屏
     *
     * @param start   起点坐标
     * @param end     终点坐标
     * @param codec   编码格式（JPEG/H264）
     * @param quality 质量调节值（JPEG：质量百分比；H264：码率kbps）
     */
    public void startNavigation(@NonNull NaviPoint start, @NonNull NaviPoint end, int codec, int quality) {
        if (!isInitCompleted()) {
            // 初始化流程尚未完成，暂存请求，等待初始化成功后继续
            callbackPushStreamingStop("startNavigation", new BaseError(WatchError.ERR_FAT_INIT, "Initialization incomplete or failed."));
            return;
        }
        if (isStreamPushing()) {
            JL_Log.d(tag, "startNavigation", "Pushing streaming media.");
            return;
        }
        if (null == naviEngine) {
            JL_Log.e(tag, "startNavigation", "Navi engine has not been attached.");
            return;
        }
        currentCodec = codec;
        currentQuality = quality;
        streamingStateMLD.setValue(new StateResult<>(OP_START_STREAMING_TRANSFER, WatchError.ERR_NONE)
                .setState(STATE_PROCESSING_VIDEO));
        JL_Log.d(tag, "startNavigation", "start : " + start + ", end : " + end
                + ", codec : " + (codec == RcspConstant.VIDEO_TYPE_H264 ? "H264" : "JPEG")
                + ", quality : " + quality);
        // 算路成功后由引擎回调 onRouteCalculated 统一开始模拟导航并推流
        naviEngine.calculateRoute(start, end, true);
    }

    /**
     * 进入待机态：准备地图视图，但不启动导航、不推流
     * <p>
     * 百度必须「算路成功 → onCreate」才能建视图，因此待机也要算一次路（但不 {@code startBikeNavi}，
     * 所以不渲染路线、不起模拟导航）；高德视图已同步建好，其实现内为空操作。
     * 用户编辑起终点时<b>不</b>调用，留到点击「开始投屏」时统一处理。
     * </p>
     *
     * @param start 起点坐标
     * @param end   终点坐标
     */
    public void prepareStandby(@NonNull NaviPoint start, @NonNull NaviPoint end) {
        if (!isInitCompleted()) return;
        if (isStreamPushing()) return;
        if (null == naviEngine) return;
        JL_Log.d(tag, "prepareStandby", "start : " + start + ", end : " + end);
        naviEngine.calculateRoute(start, end, false);
    }

    /**
     * 停止导航与投屏
     */
    public void stopNavigation() {
        if (stoppingNavigation) {
            JL_Log.d(tag, "stopNavigation", "already stopping, ignore re-entrant call.");
            return;
        }
        stoppingNavigation = true;
        try {
            JL_Log.i(tag, "stopNavigation", "user call.");
            // 先停取帧：stopPushStreaming 拿不到外设参数时会直接 return，
            // 那条分支不会走到 callbackPushStreamingStop，只靠停止漏斗会漏掉
            stopEngineCapture();
            cancelStreamingWarmUp();
            stopPushStreaming();
            if (null != naviEngine) {
                naviEngine.stopNavi();
            }
        } finally {
            stoppingNavigation = false;
        }
    }

    /**
     * 让引擎开始产帧（推流真正开始时调用，幂等）
     * <p>
     * 取帧节拍、同步/异步差异、防重叠与超时重发全部由引擎侧承担（见 {@code AbsNaviEngine}），
     * 本类只负责「推流开始 → 开取帧、推流结束 → 停取帧」。
     * </p>
     */
    private void startEngineCapture() {
        if (null == naviEngine) return;
        JL_Log.d(tag, "startEngineCapture", "");
        // 投屏开始：通知引擎切换视图结构（百度多实例方案：隐藏主地图、取帧视图铺满）
        naviEngine.setMirroring(true);
        naviEngine.startCapture(this::onEngineFrameCaptured);
    }

    /**
     * 让引擎停止产帧（幂等，可在任意停止/销毁路径上重复调用）
     */
    private void stopEngineCapture() {
        if (null == naviEngine) return;
        JL_Log.d(tag, "stopEngineCapture", "");
        naviEngine.stopCapture();
        // 投屏结束：切回待机视图结构（显示主地图，供选点/定位/待机相机）
        naviEngine.setMirroring(false);
    }

    /**
     * 驱动引擎取下一帧（按需取帧模式）
     * <p>
     * 引擎不自排队时（{@link INaviEngine#getCaptureIntervalMs()} 返回
     * {@link INaviEngine#CAPTURE_INTERVAL_ON_DEMAND}），只有调用方在「上一帧已消费完」之后
     * 驱动，取帧才会继续；固定节拍模式下引擎自己排队，这里是空实现。
     * </p>
     * <p>
     * 只在「整帧发送完成」之后调用。本帧被丢弃（未在传输 / 已销毁）时不驱动：
     * 那些情况都伴随 {@link #stopEngineCapture()}，而下次推流会由
     * {@link #startEngineCapture()} 重新开跑。
     * </p>
     */
    private void requestNextCapture() {
        if (null == naviEngine) return;
        naviEngine.requestCapture();
    }

    /**
     * 引擎产出一帧截图 → 交给编码线程推流
     * <p>
     * 空帧（本帧没有可用画面）不需要在这里驱动下一次取帧：引擎自己会延迟重试，
     * 见 {@code AbsNaviEngine.scheduleOnDemandRetry()}。
     * </p>
     *
     * @param frame 截图帧，null 表示本帧没有可用画面
     */
    private void onEngineFrameCaptured(@Nullable Bitmap frame) {
        if (null == frame) return;
        pushFrame(frame);
    }

    /**
     * 推送一帧导航截图到设备
     * <p>
     * 采用「最新帧优先」策略：新帧覆盖待编码的旧帧，编码线程空闲时总是取当前最新帧进行编码
     * </p>
     *
     * @param bitmap 导航截图
     */
    public void pushFrame(@NonNull Bitmap bitmap) {
        if (destroyed) {
            // 已销毁：编码线程与传输都关了，直接回收，避免位图滞留
            if (!bitmap.isRecycled()) {
                bitmap.recycle();
            }
            return;
        }
        if (bitmap.isRecycled()) return;
        if (!streamingTransfer.isTransferring()) {
            // 未在传输中，丢弃并回收该帧（截图监听可能在流媒体开始前就已开启）
            bitmap.recycle();
            return;
        }
        // 最新帧覆盖旧帧，被覆盖的旧帧直接回收
        Bitmap stale = pendingFrame.getAndSet(bitmap);
        if (null != stale && stale != bitmap && !stale.isRecycled()) {
            stale.recycle();
        }
        startEncodeIfIdle();
    }

    /**
     * 若编码线程空闲则启动编码任务
     */
    private void startEncodeIfIdle() {
        if (!isEncoding.compareAndSet(false, true)) return;
        try {
            encodeExecutor.execute(this::encodeLoop);
        } catch (RuntimeException e) {
            isEncoding.set(false);
        }
    }

    /**
     * 编码循环：每次取走当前最新帧进行编码，编码完成后继续取下一帧（即编码期间更新的最新帧）
     * <p>
     * JPEG：encodeAndPush 阻塞到「整帧发送完成」才返回，这里天然实现最新帧优先、不积压。
     * H264：下一帧取帧在 {@link #encodeAndPush} 把本帧交给编码器时驱动，与「编码 + 上一帧的
     * 发送等待（SDK 节流 66 ms）」并行；否则两者串行累加，帧率会被压到 11 fps 左右。
     * </p>
     */
    private void encodeLoop() {
        try {
            Bitmap bitmap;
            while ((bitmap = pendingFrame.getAndSet(null)) != null) {
                if (streamingTransfer.isTransferring()) {
                    try {
                        encodeAndPush(bitmap);
                    } catch (Exception e) {
                        JL_Log.e(tag, "encodeLoop", "encode frame failed. " + e);
                    }
                    // H264 的下一帧在 encodeAndPush 里驱动（与编码、上一帧的发送等待并行）；
                    // JPEG 是同步转换 + 阻塞发送，这里等发送完成后再驱动
                    if (currentCodec != RcspConstant.VIDEO_TYPE_H264) {
                        requestNextCapture();
                    }
                }
                if (!bitmap.isRecycled()) {
                    bitmap.recycle();
                }
            }
        } finally {
            isEncoding.set(false);
            // 防止漏调度：编码期间可能有新帧写入缓冲
            if (!encodeExecutor.isShutdown() && pendingFrame.get() != null && isEncoding.compareAndSet(false, true)) {
                try {
                    encodeExecutor.execute(this::encodeLoop);
                } catch (RuntimeException e) {
                    isEncoding.set(false);
                }
            }
        }
    }

    /**
     * 调度开始推流：按引擎给出的预热时长延迟启动
     * <p>
     * 百度投屏取帧走离屏多实例地图，需预热数秒才有首帧，期间维持
     * {@code STATE_PROCESSING_VIDEO} 的阻塞 loading；高德预热时长为 0，直接开始推流。
     * </p>
     */
    private void scheduleStreamingStart() {
        long warmUpMs = null == naviEngine ? 0L : naviEngine.getStreamingWarmUpMs();
        // ⚠️ 先切到投屏视图结构（百度多实例：隐藏主地图、显示取帧视图铺满），**再**预热。
        // 取帧视图必须已渲染才有帧（遮挡/隐藏都不渲染），而它在待机态是隐藏的 ——
        // 所以必须让它在预热这段时间里先渲染起来，否则推流刚开始的几帧会是空白。
        if (null != naviEngine) {
            naviEngine.setMirroring(true);
        }
        if (warmUpMs <= 0L) {
            startStreamingTransfer();
            return;
        }
        final int generation = ++warmUpGeneration;
        JL_Log.d(tag, "scheduleStreamingStart", "warm up " + warmUpMs + " ms before streaming.");
        mainHandler.postDelayed(() -> {
            if (generation != warmUpGeneration) {
                JL_Log.d(tag, "scheduleStreamingStart", "warm up cancelled, skip streaming start.");
                return;
            }
            startStreamingTransfer();
        }, warmUpMs);
    }

    /**
     * 取消尚未触发的投屏预热任务
     */
    private void cancelStreamingWarmUp() {
        warmUpGeneration++;
        mainHandler.removeCallbacksAndMessages(null);
    }

    /**
     * 开始流媒体传输
     */
    private void startStreamingTransfer() {
        // 推流尺寸默认 240x320；readPeripheralInfos() 读到设备本机信息后由
        // updateDeviceVideoConfig() 缓存并覆盖默认值。
        LocalDeviceInfo localDeviceInfo = getLocalDeviceInfo();
        LocalDeviceInfo.VideoConfiguration videoCfg = null == localDeviceInfo ? null : localDeviceInfo.getVideoCfg();
        if (null == videoCfg) {
            videoCfg = deviceVideoCfg;
        }
        // 这里连「上报了但没有有效尺寸/帧率」也一并兜住，避免把 0x0 或 fps=0 发下去。
        boolean hasVideoCfg = null != videoCfg && videoCfg.getWidth() > 0 && videoCfg.getHeight() > 0;
        int fps = null != videoCfg && videoCfg.getFps() > 0 ? videoCfg.getFps() : DEFAULT_FPS;
        int width = hasVideoCfg ? videoCfg.getWidth() : DEFAULT_WIDTH;
        int height = hasVideoCfg ? videoCfg.getHeight() : DEFAULT_HEIGHT;
        JL_Log.d(tag, "startStreamingTransfer", "video cfg source : "
                + (null != localDeviceInfo && null != localDeviceInfo.getVideoCfg() ? "peripheral info"
                : null != deviceVideoCfg ? "cached device info" : "default")
                + ", " + width + "x" + height + ", fps " + fps);
        List<PeripheralParam> params = new ArrayList<>();
        CameraParam cameraParam = new CameraParam(obtainSessionId(), PUSH_VIDEO_STREAMING_ID, currentCodec,
                fps, width, height);
        params.add(cameraParam);
        JL_Log.d(tag, "startStreamingTransfer", "param : " + cameraParam);
        streamingTransfer.startStreamingTransfer(StreamingCtrlCmd.WAY_PUSH_DATA, params, new OnOperationCallback<List<PeripheralResult>>() {
            @Override
            public void onSuccess(List<PeripheralResult> result) {
                if (null == result || result.isEmpty()) {
                    callbackPushStreamingStop("startStreamingTransfer", new BaseError(WatchError.ERR_OP_FAILED));
                    return;
                }
                PeripheralResult peripheralResult = result.get(0);
                int code = StreamingCtrlCmd.code2Error(peripheralResult.getCode());
                if (code != WatchError.ERR_NONE) {
                    callbackPushStreamingStop("startStreamingTransfer", new BaseError(code));
                    return;
                }
                if (peripheralResult instanceof CameraResult) {
                    CameraResult cs = (CameraResult) peripheralResult;
                    targetWidth = cs.getWidth() > 0 ? cs.getWidth() : width;
                    targetHeight = cs.getHeight() > 0 ? cs.getHeight() : height;
                }
                // 告知引擎设备协商出的目标分辨率，便于其按真实尺寸渲染，省掉一次缩放
                if (null != naviEngine) {
                    naviEngine.onTargetFrameSizeChanged(targetWidth, targetHeight);
                }
                if (currentCodec == RcspConstant.VIDEO_TYPE_H264) {
                    // 编码器按实际可达帧率配（协商给设备的 fps 仍是设备能力上限）
                    startH264Encoder(H264_ENCODER_FPS);
                }
                frameSeq = 0;
                lastJpegFormat = null;
                framePixelLogged = false;
                frameSentCount = 0;
                frameLostCount = 0;
                // 会话已就绪（分辨率协商、编码器都准备好了），这里才让引擎开始产帧。
                // 不要提前到预热阶段或设备确认回调：前者传输还没建立（帧会被 pushFrame 丢掉），
                // 后者不负责会话初始化（H264 编码器可能还没建）
                startEngineCapture();
                streamingStateMLD.setValue(new StateResult<>(OP_START_STREAMING_TRANSFER, WatchError.ERR_NONE)
                        .setState(STATE_TRANSMISSION_START));
            }

            @Override
            public void onFailed(BaseError error) {
                callbackPushStreamingStop("startStreamingTransfer", error);
            }
        });
    }

    private void stopPushStreaming() {
        releaseH264Encoder();
        List<PeripheralParam> params = streamingTransfer.getPeripheralParams(null);
        if (null == params || params.isEmpty()) return;
        JL_Log.i(tag, "stopPushStreaming", "user call.");
        streamingTransfer.stopStreamingTransfer(params, new OnOperationCallback<Boolean>() {
            @Override
            public void onSuccess(Boolean result) {
                opResultMLD.postValue(new OpResult<>(OP_STOP_STREAMING_TRANSFER, WatchError.ERR_NONE)
                        .setResult(result));
            }

            @Override
            public void onFailed(BaseError error) {
                if (null == error) return;
                opResultMLD.postValue(new OpResult<>(OP_STOP_STREAMING_TRANSFER, error.getSubCode(), error.getMessage()));
            }
        });
    }

    private int obtainSessionId() {
        int index = sessionId + 1;
        sessionId = index % 256;
        return sessionId;
    }

    private void callbackPushStreamingStop(String method, BaseError error) {
        frameSeq = 0;
        releaseH264Encoder();
        // 先停取帧再置状态：避免界面观察到「已停止」时取帧节拍还在跑
        stopEngineCapture();
        if (null == error) return;
        boolean isSuccess = error.getSubCode() == WatchError.ERR_NONE;
        String log = "(" + method + ") ---> code : " + RcspUtil.formatInt(error.getSubCode()) + ", message : " + error.getMessage();
        if (isSuccess) {
            JL_Log.i(tag, "callbackPushStreamingStop", log);
        } else {
            JL_Log.e(tag, "callbackPushStreamingStop", log);
        }
        streamingStateMLD.postValue(new StateResult<>(OP_START_STREAMING_TRANSFER, error.getSubCode())
                .setState(STATE_TRANSMISSION_STOP)
                .setProgress(isSuccess ? 100f : 0.0f)
                .setMessage(error.getMessage()));
    }

    /**
     * 将截图编码并推送到设备端
     */
    private void encodeAndPush(@NonNull Bitmap bitmap) {
        if (currentCodec == RcspConstant.VIDEO_TYPE_H264) {
            if (null == h264Encoder) {
                JL_Log.e(tag, "encodeAndPush", "H264 encoder not ready.");
                return;
            }
            // 本帧即将交给编码器 → 立刻驱动下一帧取帧：截图与「本帧编码 + 上一帧的发送等待
            // （SDK 节流 66 ms）」并行。⚠️ 不要改成按「有输出帧」驱动：编码器 drain 不出数据时
            // （实测约 30% 的迭代）会多取一帧，被「最新帧优先」丢掉，白占主线程
            requestNextCapture();
            h264Encoder.encode(bitmap);
        } else {
            int width = targetWidth > 0 ? targetWidth : bitmap.getWidth();
            int height = targetHeight > 0 ? targetHeight : bitmap.getHeight();
            convertBitmapToJpeg(bitmap, width, height, new OnBitmapConvertCallback() {
                @Override
                public void onSuccess(byte[] data, boolean isKeyFrame) {
                    writeJpegFrame(data);
                }

                @Override
                public void onFailed(BaseError error) {
                    JL_Log.e(tag, "encodeAndPush", "convert JPEG failed. " + error);
                }
            });
        }
    }

    /**
     * 启动 H264 硬编码器
     *
     * @param fps 编码器帧率（取链路实际可达值，见 {@link #H264_ENCODER_FPS}；不是协商给设备的帧率）
     */
    private void startH264Encoder(int fps) {
        releaseH264Encoder();
        h264Encoder = new H264MediaCodecEncoder();
        h264Encoder.start(targetWidth, targetHeight, currentQuality, fps, (data, isKeyFrame) -> writeH264Frame(data));
    }

    /**
     * 释放 H264 硬编码器
     */
    private void releaseH264Encoder() {
        if (null != h264Encoder) {
            h264Encoder.release();
            h264Encoder = null;
        }
    }

    /**
     * 将Bitmap内存压缩为JPEG（基线，无DRI）
     * <p>
     * Android/Skia 的 JPEG 编码输出天然为基线(SOF0)、YUV420、无 DRI，满足设备端解码约束。
     * </p>
     */
    private void convertBitmapToJpeg(@NonNull Bitmap bitmap, int width, int height, @NonNull OnBitmapConvertCallback callback) {
        Bitmap scaled = bitmap;
        try {
            if (width > 0 && height > 0 && (bitmap.getWidth() != width || bitmap.getHeight() != height)) {
                scaled = Bitmap.createScaledBitmap(bitmap, width, height, true);
            }
            dumpFrameIfNeeded(scaled);
            logFramePixelsOnce(scaled);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            if (!scaled.compress(Bitmap.CompressFormat.JPEG, currentQuality, bos)) {
                callback.onFailed(new BaseError(WatchError.ERR_OP_FAILED, "JPEG compress failed."));
                return;
            }
            callback.onSuccess(bos.toByteArray(), true);
        } catch (Exception e) {
            callback.onFailed(new BaseError(WatchError.ERR_IO_EXCEPTION, e.getMessage()));
        } finally {
            if (scaled != bitmap && !scaled.isRecycled()) {
                scaled.recycle();
            }
        }
    }

    /**
     * 调试用：打一帧的像素信息（每次推流只打首帧）
     * <p>
     * 排查「投屏画面很空」时用：一帧只有几百字节的扫描数据说明画面接近纯色，
     * 这条日志能直接看出是<b>透明</b>（alpha=0，多半是离屏视图没画）、<b>纯黑</b>还是某个底色，
     * 不用落盘看图也能定性。
     * </p>
     *
     * @param bitmap 投屏尺寸的帧
     */
    private void logFramePixelsOnce(@NonNull Bitmap bitmap) {
        if (framePixelLogged) return;
        framePixelLogged = true;
        try {
            final int centerX = bitmap.getWidth() / 2;
            final int centerY = bitmap.getHeight() / 2;
            JL_Log.d(tag, "logFramePixelsOnce", "hasAlpha : " + bitmap.hasAlpha()
                    + ", config : " + bitmap.getConfig()
                    + ", pixel(0,0) : " + Integer.toHexString(bitmap.getPixel(0, 0))
                    + ", pixel(center) : " + Integer.toHexString(bitmap.getPixel(centerX, centerY))
                    + ", pixel(end) : " + Integer.toHexString(
                            bitmap.getPixel(bitmap.getWidth() - 1, bitmap.getHeight() - 1)));
        } catch (Exception e) {
            JL_Log.e(tag, "logFramePixelsOnce", "read pixels failed. " + e);
        }
    }

    /**
     * 调试用：把即将编码的帧落盘成 PNG（见 {@link #DUMP_FRAME}）
     * <p>
     * 由编码线程调用，不阻塞主线程。
     * </p>
     *
     * @param bitmap 投屏尺寸的帧
     */
    private void dumpFrameIfNeeded(@NonNull Bitmap bitmap) {
        if (!DUMP_FRAME) return;
        final int index = dumpedFrameCount.getAndIncrement();
        if (index >= DUMP_FRAME_LIMIT) return;
        try {
            File externalDir = getContext().getExternalFilesDir(null);
            if (null == externalDir) {
                JL_Log.e(tag, "dumpFrameIfNeeded", "external files dir is null.");
                return;
            }
            File dir = new File(externalDir, "navi_dump");
            if (!dir.exists() && !dir.mkdirs()) {
                JL_Log.e(tag, "dumpFrameIfNeeded", "create dir failed. " + dir);
                return;
            }
            File file = new File(dir, "frame_" + index + "_"
                    + bitmap.getWidth() + "x" + bitmap.getHeight() + ".png");
            try (FileOutputStream fos = new FileOutputStream(file)) {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos);
            }
            JL_Log.d(tag, "dumpFrameIfNeeded", "dumped : " + file.getAbsolutePath());
        } catch (Exception e) {
            JL_Log.e(tag, "dumpFrameIfNeeded", "dump frame failed. " + e);
        }
    }

    /**
     * 推送JPEG帧（整帧下发，DATA_TYPE_FRAME）
     * <p>
     * 固件支持完整流媒体帧，所以这里把 SOI…EOI 作为一帧下发，不再拆 HEAD+RAW。原因：
     * <ul>
     *     <li><b>拆分不省带宽</b>：表头（实测 326~353 B）每帧都要发，只占整帧 4.3%；
     *     拆开后反而多一个 FrameData 封装头（23 B）；</li>
     *     <li><b>拆分有实打实的延迟代价</b>：SDK 的 fps 节流按 FrameData 计，HEAD 与 RAW
     *     各占一个 {@code 1000/fps} 的槽。2026-11-03 日志实测两者间隔恒为 66 ms（fps=15），
     *     即每帧白等 66 ms（约占 349 ms/帧的 19%）；</li>
     *     <li><b>表头也不能像文件推流路径那样去重</b>：本路径 JPEG 由 Skia 生成，
     *     libjpeg-turbo 默认 {@code optimize_coding}，DHT 逐帧重算（69 帧 = 69 种表头）。
     *     设备端会缓存表头、去重是安全的，但这里去重不可能命中；若将来换成固定哈夫曼表
     *     编码器（{@code -huffman default} / {@code optimize_coding=0}），可改回 HEAD+RAW 并按需发头。</li>
     * </ul>
     * 阻塞等待整帧发送完成后再返回。
     * </p>
     */
    private void writeJpegFrame(@NonNull byte[] jpegData) {
        try {
            // 移除 JFIF/ICC 等 APPn 段，减小表头体积，腾出带宽给更高帧率
            byte[] stripped = stripJpegAppMarkers(jpegData);
            // 设备端对 JPEG 编码格式有明确要求（YCrCb 三分量 + SOF0 基线 + 4:4:4/4:2:2/4:2:0 + 无 DRI/重启标记）。
            // 这里逐帧校验：不合规的帧宁可丢掉，也不要发下去让设备解码报错/卡死。
            // Android 的 Skia 编码器默认就是 SOF0 + YUV420 + 无 DRI，正常不会触发丢弃，日志会打出实际格式。
            JpegProcessor.JpegFormat format = JpegProcessor.parseFormat(stripped);
            logJpegFormatIfChanged(format);
            // headerSize <= 0 说明没找到 SOS（不是可解码的完整 JPEG），一并丢弃
            if (!format.supported || format.headerSize <= 0) {
                JL_Log.e(tag, "writeJpegFrame", "unsupported jpeg format, drop frame. " + format);
                return;
            }
            // 每帧实际大小是帧率差异的直接来源（真实地图帧的熵远高于离屏矢量底图），
            // 对比两套取帧方案时看这条即可
            JL_Log.d(tag, "writeJpegFrame", "jpeg bytes : " + stripped.length
                    + ", header bytes : " + format.headerSize
                    + ", raw bytes : " + (stripped.length - format.headerSize));
            // 整帧一个 FrameData：固件支持完整流媒体帧（DATA_TYPE_FRAME）。
            // 拆成 HEAD+RAW 会让 SDK 的 fps 节流按两个 FrameData 计，每帧白等一个 1000/fps。
            CountDownLatch latch = new CountDownLatch(1);
            writeFrameData(stripped, StreamingData.DATA_TYPE_FRAME, latch);
            if (awaitFrameSent(latch)) {
                long count = frameSentCount;
                frameSentCount = count + 1;
            }
        } catch (Exception e) {
            JL_Log.e(tag, "writeJpegFrame", "write jpeg frame failed. " + e);
        }
    }

    /**
     * JPEG 格式日志（首帧、以及格式变化时各打一次）
     * <p>
     * 设备端对 JPEG 的编码格式有要求，格式异常时靠这条日志定位；
     * 正常情况只会打一条，不会刷屏。
     * </p>
     *
     * @param format 本帧格式
     */
    private void logJpegFormatIfChanged(@NonNull JpegProcessor.JpegFormat format) {
        final String text = format.toString();
        if (text.equals(lastJpegFormat)) return;
        lastJpegFormat = text;
        JL_Log.d(tag, "writeJpegFrame", "jpeg format : " + text);
    }

    /**
     * 推送H264帧
     * <p>
     * 阻塞等待整帧发送完成后再返回。下一帧取帧不在这里驱动——本帧交给编码器时已经驱动
     * （见 {@link #encodeAndPush}），这里只负责等发送完成。
     * </p>
     */
    private void writeH264Frame(@NonNull byte[] data) {
        CountDownLatch latch = new CountDownLatch(1);
        writeFrameData(data, StreamingData.DATA_TYPE_FRAME, latch);
        if (awaitFrameSent(latch)) {
            long count = frameSentCount;
            frameSentCount = count + 1;
        }
    }

    /**
     * 阻塞等待整帧发送完成
     *
     * @return true 表示在超时时间内发送完成，false 表示超时或被打断
     */
    private boolean awaitFrameSent(@NonNull CountDownLatch latch) {
        try {
            if (!latch.await(WRITE_TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
                JL_Log.w(tag, "awaitFrameSent", "write frame timeout.");
                return false;
            }
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    /**
     * 移除 JPEG 中的 APPn 段（JFIF/ICC 等），减小表头体积
     * <p>
     * Skia 内存压缩的 JPEG 会附带 APP0(JFIF) 与 APP2(ICC 色彩描述，约 570 字节)，
     * 设备端基线解码器并不需要这些段，移除后可显著降低每帧表头开销，
     * 在相同 BLE 吞吐下换取更高的帧率。
     * </p>
     */
    private static byte[] stripJpegAppMarkers(@NonNull byte[] jpeg) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(jpeg.length);
        out.write(0xFF);
        out.write(0xD8); // SOI
        int len = jpeg.length;
        int pos = 2;
        while (pos + 3 < len) {
            if ((jpeg[pos] & 0xFF) != 0xFF) { // 非标记字节，原样拷贝
                out.write(jpeg[pos]);
                pos++;
                continue;
            }
            int marker = jpeg[pos + 1] & 0xFF;
            if (marker == 0x00) { // 填充字节
                out.write(jpeg[pos]);
                pos++;
                continue;
            }
            if (marker == 0xDA) { // SOS：后续熵编码数据原样拷贝
                out.write(jpeg, pos, len - pos);
                return out.toByteArray();
            }
            int segLen = ((jpeg[pos + 2] & 0xFF) << 8) | (jpeg[pos + 3] & 0xFF);
            if (segLen < 2 || pos + 2 + segLen > len) { // 非法段长，原样拷贝剩余
                out.write(jpeg, pos, len - pos);
                return out.toByteArray();
            }
            if (marker >= 0xE0 && marker <= 0xEF) { // APPn：跳过
                pos += 2 + segLen;
            } else { // 其它段（DQT/SOF0/DHT 等）：保留
                out.write(jpeg, pos, 2 + segLen);
                pos += 2 + segLen;
            }
        }
        if (pos < len) {
            out.write(jpeg, pos, len - pos);
        }
        return out.toByteArray();
    }

    private void writeFrameData(@NonNull byte[] data, int dataType, @NonNull CountDownLatch latch) {
        if (data.length == 0) {
            latch.countDown();
            return;
        }
        PeripheralParam param = getPeripheralParam();
        if (null == param) {
            JL_Log.w(tag, "writeFrameData", "The streaming media push process has been terminated.");
            latch.countDown();
            return;
        }
        int temp = frameSeq;
        frameSeq = temp + 1;
        int seq = frameSeq;
        FrameData frameData = new FrameData()
                .setPeripheral(param)
                .setDataType(dataType)
                .setSeq(seq)
                .setFrameSize(data.length)
                .setTimestamp(System.currentTimeMillis())
                .setData(data)
                .setCrc(CryptoUtil.CRC16(data, (short) 0));
        JL_Log.d(tag, "writeFrameData", "dataType : " + StreamingData.printDataType(dataType) + ", seq : " + seq);
        streamingTransfer.writeFrameData(frameData, new OnOperationCallback<Boolean>() {
            @Override
            public void onSuccess(Boolean result) {
                latch.countDown();
            }

            @Override
            public void onFailed(BaseError error) {
                latch.countDown();
                JL_Log.e(tag, "writeFrameData", "write frame failed. " + error);
            }
        });
    }

    private PeripheralParam getPeripheralParam() {
        List<PeripheralParam> params = streamingTransfer.getPeripheralParams(null);
        if (null == params || params.isEmpty()) return null;
        return params.get(0);
    }

    /**
     * 读取外设信息（同步本机信息，获取设备视频编码能力）
     */
    public void readPeripheralInfos() {
        streamingTransfer.readPeripheralInfos(new OnOperationCallback<List<PeripheralInfo>>() {
            @Override
            public void onSuccess(List<PeripheralInfo> result) {
                // 同步本机信息：缓存设备视频能力，尺寸默认 240x320，设备上报后动态覆盖
                updateDeviceVideoConfig(result);
                JL_Log.d(tag, "readPeripheralInfos", "localDeviceInfo : " + getLocalDeviceInfo());
                opResultMLD.postValue(new OpResult<>(OP_READ_PERIPHERAL_INFO, OpResult.ERR_NONE)
                        .setResult(result));
            }

            @Override
            public void onFailed(BaseError error) {
                if (null == error) return;
                JL_Log.e(tag, "readPeripheralInfos", "read peripheral infos failed. " + error);
                opResultMLD.postValue(new OpResult<>(OP_READ_PERIPHERAL_INFO, error.getSubCode())
                        .setMessage(error.getMessage()));
            }
        });
    }

    /**
     * 回调初始化成功
     */
    private void notifyInitSuccess() {
        JL_Log.i(tag, "notifyInitSuccess", "");
        initMLD.postValue(new StateResult<Boolean>(0, WatchError.ERR_NONE)
                .setState(StateResult.STATE_STOP)
                .setResult(true));
    }

    /**
     * 回调初始化失败，界面收到后退出
     *
     * @param code    错误码
     * @param message 错误描述
     */
    private void notifyInitFailed(int code, String message) {
        if (TextUtils.isEmpty(message)) {
            message = WatchError.getErrorDesc(code);
        }
        JL_Log.e(tag, "notifyInitFailed", "code : " + RcspUtil.formatInt(code) + ", message : " + message);
        initMLD.postValue(new StateResult<Boolean>(0, code)
                .setState(StateResult.STATE_STOP)
                .setResult(false).setMessage(message));
    }

    private interface OnBitmapConvertCallback {
        void onSuccess(byte[] data, boolean isKeyFrame);

        void onFailed(BaseError error);
    }

    private final OnStreamingStateCallback streamingStateCallback = new OnStreamingStateCallback() {
        @Override
        public void onPeripheralInfoChange(List<PeripheralInfo> peripheralInfos) {
            // 设备本机能力可能在会话中变化：缓存下来，尺寸在非推流态立即生效、推流中留到下次
            updateDeviceVideoConfig(peripheralInfos);
            peripheralInfoMLD.postValue(peripheralInfos);
        }

        @Override
        public void onStartTransfer(int reason, List<PeripheralParam> params) {
            streamingStateMLD.setValue(new StateResult<>(OP_START_STREAMING_TRANSFER, reason)
                    .setState(STATE_TRANSMISSION_START)
                    .setResult(params));
        }

        @Override
        public void onReceiveFrame(FrameData frameData) {
        }

        @Override
        public void onFrameLost(int reason, FrameError frameError) {
            long count = frameSentCount;
            frameLostCount = count + 1;
            streamingStateMLD.setValue(new StateResult<>(OP_START_STREAMING_TRANSFER, reason)
                    .setState(STATE_FRAME_LOST)
                    .setResult(frameError));
        }

        @Override
        public void onStopTransfer(int reason, boolean isFinish, List<PeripheralResult> results) {
            int code = null == results || results.isEmpty() ? isFinish ? WatchError.ERR_NONE : -1
                    : StreamingCtrlCmd.code2Error(results.get(0).getCode());
            callbackPushStreamingStop("onStopTransfer", new BaseError(code, WatchError.getErrorDesc(code)));
        }
    };

    /**
     * 流媒体SPP通道是否已连接
     */
    private boolean isStreamingSppConnected(BluetoothDevice device) {
        return null != device && mBluetoothHelper.getBluetoothOp()
                .isConnectedSppDevice(device, WatchApplication.UUID_SPP_STREAMING);
    }

    private final BluetoothEventCallback btEventCallback = new BluetoothEventCallback() {
        @Override
        public void onBleDataNotification(BluetoothDevice device, UUID serviceUuid, UUID characteristicsUuid, byte[] data) {
            if (!BluetoothUtil.deviceEquals(NavigationViewModel.this.device, device)) return;
            if (!UuidUtil.equalUUID(BluetoothConstant.UUID_SERVICE, serviceUuid) ||
                    !UuidUtil.equalUUID(WatchApplication.UUID_DATA_NOTIFICATION, characteristicsUuid))
                return;
            //流媒体SPP通道已连接时以SPP数据为准，避免两个通道的数据混杂解析
            if (isStreamingSppConnected(device)) return;
            if (null != dataListener) {
                dataListener.onStreamingData(device, data);
            }
        }

        @Override
        public void onSppDataNotification(BluetoothDevice device, UUID sppUUID, byte[] data) {
            if (null == data || data.length == 0) return;
            if (!BluetoothUtil.deviceEquals(NavigationViewModel.this.device, device)) return;
            if (!UuidUtil.equalUUID(WatchApplication.UUID_SPP_STREAMING, sppUUID)) return;
            if (null != dataListener) {
                dataListener.onStreamingData(device, data);
            }
        }

        @Override
        public void onSppChannelStatus(BluetoothDevice device, UUID sppUUID, int status) {
            if (!BluetoothUtil.deviceEquals(NavigationViewModel.this.device, device)) return;
            if (!UuidUtil.equalUUID(WatchApplication.UUID_SPP_STREAMING, sppUUID)) return;
            JL_Log.i(tag, "onSppChannelStatus", "streaming spp status : "
                    + BluetoothUtil.printConnectionState(status));
            if (status == BluetoothConstant.CONNECT_STATE_DISCONNECT && isStreamPushing()) {
                // 流媒体 SPP 是独立通道，BLE 与 SPP 默认不共存：通道断开后无法继续投屏；
                // 设备级连接回调也可能因 SDK 先移除设备记录而丢失，必须在这里主动收口
                JL_Log.w(tag, "onSppChannelStatus", "streaming spp disconnected, stop navigation.");
                stopNavigation();
            }
        }
    };

    /**
     * 导航引擎事件：转换为界面可观察的 LiveData，并在算路成功后启动推流
     */
    private final INaviEngine.OnNaviEngineCallback naviEngineCallback = new INaviEngine.OnNaviEngineCallback() {
        @Override
        public void onInitSuccess() {
            notifyInitSuccess();
        }

        @Override
        public void onInitFailed(int code, String message) {
            notifyInitFailed(code, message);
        }

        @Override
        public void onRouteCalculated(boolean naviStarted) {
            JL_Log.d(tag, "onRouteCalculated", "naviStarted : " + naviStarted);
            routeStartMLD.postValue(naviStarted);
            scheduleStreamingStart();
        }

        @Override
        public void onRouteCalculateFailed(int code, String message) {
            JL_Log.e(tag, "onRouteCalculateFailed", "code : " + code + ", message : " + message);
            callbackPushStreamingStop("onRouteCalculateFailed", new BaseError(code, message));
        }

        @Override
        public void onNaviInfoUpdate(@NonNull NaviInfoData info) {
            naviInfoUpdateMLD.postValue(info);
        }

        @Override
        public void onLocationUpdate(@NonNull NaviLocationData location) {
            locationInfoUpdateMLD.postValue(location);
        }

        @Override
        public void onArriveDestination() {
            JL_Log.d(tag, "onArriveDestination", "arrive destination.");
            stopNavigation();
        }

        @Override
        public void onNaviExited() {
            JL_Log.d(tag, "onNaviExited", "navi exited by user.");
            stopNavigation();
        }
    };
}
