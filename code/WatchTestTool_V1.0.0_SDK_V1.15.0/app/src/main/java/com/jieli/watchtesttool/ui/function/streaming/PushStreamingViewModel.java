package com.jieli.watchtesttool.ui.function.streaming;

import static com.jieli.watchtesttool.ui.function.streaming.StreamingCtrlViewModel.OP_READ_PERIPHERAL_INFO;
import static com.jieli.watchtesttool.ui.function.streaming.StreamingCtrlViewModel.OP_START_STREAMING_TRANSFER;
import static com.jieli.watchtesttool.ui.function.streaming.StreamingCtrlViewModel.OP_STOP_STREAMING_TRANSFER;
import static com.jieli.watchtesttool.ui.function.streaming.StreamingCtrlViewModel.STATE_PROCESSING_VIDEO;
import static com.jieli.watchtesttool.ui.function.streaming.StreamingCtrlViewModel.STATE_RECEIVE_FRAME;
import static com.jieli.watchtesttool.ui.function.streaming.StreamingCtrlViewModel.STATE_TRANSMISSION_START;
import static com.jieli.watchtesttool.ui.function.streaming.StreamingCtrlViewModel.STATE_TRANSMISSION_STOP;

import android.bluetooth.BluetoothDevice;
import android.util.Size;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.camera.core.ImageProxy;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.jieli.bluetooth_connect.bean.ble.BleSendParam;
import com.jieli.bluetooth_connect.constant.BluetoothConstant;
import com.jieli.bluetooth_connect.interfaces.callback.BluetoothEventCallback;
import com.jieli.bluetooth_connect.util.BluetoothUtil;
import com.jieli.bluetooth_connect.util.UuidUtil;
import com.jieli.jl_rcsp.constant.Command;
import com.jieli.jl_rcsp.constant.RcspConstant;
import com.jieli.jl_rcsp.constant.RcspErrorCode;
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
import com.jieli.jl_rcsp.util.CHexConver;
import com.jieli.jl_rcsp.util.CryptoUtil;
import com.jieli.jl_rcsp.util.JL_Log;
import com.jieli.jl_rcsp.util.RcspUtil;
import com.jieli.jl_rcsp.util.WatchFileUtil;
import com.jieli.watchtesttool.WatchApplication;
import com.jieli.watchtesttool.data.bean.result.OpResult;
import com.jieli.watchtesttool.data.bean.result.StateResult;
import com.jieli.watchtesttool.data.bean.streaming.VideoInfo;
import com.jieli.watchtesttool.tool.bluetooth.BluetoothViewModel;
import com.jieli.watchtesttool.util.AppUtil;
import com.jieli.watchtesttool.util.FFmpegUtil;
import com.jieli.watchtesttool.util.FileUtil;
import com.jieli.watchtesttool.util.H264MediaCodecEncoder;
import com.jieli.watchtesttool.util.JpegProcessor;
import com.jieli.watchtesttool.util.WatchTestConstant;
import com.jieli.watchtesttool.util.YuvFrameProcessor;

import java.io.File;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

/**
 * PushStreamingViewModel
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/5/28 11:22
 * note: 推送流媒体逻辑实现
 */
public class PushStreamingViewModel extends BluetoothViewModel {

    /**
     * 是否测试本地视频转码功能
     */
    public static final boolean IS_TEST_LOCAL_VIDEO_CONVERT = false;

    /**
     * 是否拆分JPEG
     */
    private static final boolean IS_SPLIT_JPEG = true;

    /**
     * 设备未上报视频能力时的默认推流帧率
     */
    private static final int DEFAULT_STREAM_FPS = 15;

    /**
     * 文件推流等待单帧发送结果的最长时间(毫秒)
     * <p>
     * 文件转码按「提交一帧 → 等 SDK 回调 → 再提交下一帧」的方式背压：SDK 发送队列容量有限
     * （{@code SendFrameThread.MAX_FRAME_QUEUE_SIZE} 为 200），整段视频瞬时灌进去会溢出，
     * 溢出帧直接丢弃且不重投（subCode 0x1004），设备端只能等下一个 I 帧恢复。
     * 正常一帧 3~30ms 就能收到回调；超时只记日志并继续，避免一次异常发送把转码线程永久卡住。
     * </p>
     */
    private static final long FRAME_RESULT_WAIT_TIMEOUT_MS = 5000L;

    /**
     * 摄像头实时流允许的在途帧数（已提交 SDK、尚未回调发送结果）
     * <p>
     * 实测窗口 2 会让 SDK 队列常驻两帧：第二帧要等前一帧发送完成、再过一个 66ms 节流周期才轮到，
     * 「编码输出 → 发送完成」从 42ms 涨到 177ms；而编码器批量输出并没有减少
     * （KEY_LATENCY 被 c2.qti 忽略）。所以取 1：发送完成后立刻取最新帧，排队延迟最低。
     * </p>
     */
    private static final int MAX_IN_FLIGHT_CAMERA_FRAME_COUNT = 1;

    /**
     * 等待在途帧窗口释放的最长时间(毫秒)
     * <p>
     * 正常每 1/fps 秒就会有一帧回调，2 秒足够；超时说明发送链路异常或推流已停止，
     * 丢弃当前帧而不是把编码线程永久卡住。
     * </p>
     */
    private static final long IN_FLIGHT_WAIT_TIMEOUT_MS = 2000L;

    /**
     * 记录最近发送的 I 帧 seq 数量上限
     * <p>
     * 设备端上报丢帧可能滞后几帧，只保留最近若干个 I 帧（每秒一个）足够匹配；
     * 限制长度避免长时间推流下集合无限增长。
     * </p>
     */
    private static final int MAX_TRACKED_KEY_FRAME_COUNT = 8;

    /**
     * 摄像头推流默认分辨率（设备未上报 videoCfg 时使用）
     */
    private static final int DEFAULT_CAMERA_WIDTH = 240;
    private static final int DEFAULT_CAMERA_HEIGHT = 320;

    /**
     * 摄像头编码线程等待新帧的轮询间隔(毫秒)
     * <p>
     * 相机未出帧时短暂等待，避免空转占满 CPU；线程被 shutdownNow 中断时立即退出。
     * </p>
     */
    private static final int CAMERA_FRAME_IDLE_WAIT_MS = 5;

    /**
     * 摄像头 I420 帧复用池的最大容量
     * <p>
     * 同时在用的最多两帧（槽里一帧、编码线程一帧），多留一帧余量即可；
     * 池满时归还的帧直接交给 GC，避免内存无限增长。
     * </p>
     */
    private static final int MAX_CAMERA_FRAME_POOL_SIZE = 3;

    /**
     * 是否在日志里打印每帧完整 H264 数据（hex）
     * <p>
     * 默认关闭：一帧约 7~10 KB，hex 后 20 KB 左右，实时推流会把日志刷爆并拖慢提交节奏。
     * 需要复现码流/核对 SPS/PPS 时临时改成 true，可从事后日志重建裸流。
     * </p>
     */
    private static final boolean IS_LOG_FRAME_HEX = false;

    /**
     * 是否把实际发送的 H264 码流落盘
     * <p>
     * 设备端出现花屏/灰屏时，先用它自证 APP 发出的画面是否完整：落盘的是
     * {@link #handleH264Stream(byte[], boolean)} 提交给 SDK 的原始 Annex-B 码流，
     * 拉取后可直接用 ffplay/ffprobe 解码查看。
     * 文件路径：{@code Android/data/com.jieli.watchtesttool/files/streaming/dump/}。
     * ⚠️ 码流约 1~2 MB/s，验证完改回 false，避免长期占用存储。
     * </p>
     */
    private static final boolean IS_DUMP_H264_STREAM = false;

    /**
     * 推送媒体流设备ID
     * <p>
     * <o> 注意事项
     * <li>虚拟的设备ID，可用于区分不同来源</li>
     * <li>原则上，APP端和SDK端的设备ID是单独管理的，可以相同</li>
     * </o>
     * </p>
     */
    private static final int PUSH_VIDEO_STREAMING_ID = 0x81;


    /**
     * 操作设备
     */
    private final BluetoothDevice device;
    /**
     * 流媒体传输实现
     */
    private final StreamingTransferImpl streamingTransfer;
    /**
     * 流媒体数据事件监听器
     */
    private OnStreamingDataListener dataListener;

    /**
     * 会议ID
     */
    private volatile int sessionId = 0;
    /**
     * 帧序号
     */
    private volatile int frameSeq = 0;
    /**
     * 最近发送过的 I 帧 seq（用于识别设备端上报的 I 帧丢失）
     * <p>
     * 实时流丢 IDR 后必须尽快补 I 帧；文件推流丢 IDR 后，后续 P 帧都不可解码，
     * 只能丢弃到下一个 I 帧。写入在编码/转码线程，读取在 SDK 回调线程，访问统一加锁。
     * </p>
     */
    private final LinkedHashSet<Integer> sentKeyFrameSeqSet = new LinkedHashSet<>();
    /**
     * 文件推流是否处于「丢弃 P 帧直到下一个 I 帧」状态
     */
    private volatile boolean isDiscardUntilKeyFrame = false;
    /**
     * 已发送帧数
     */
    private volatile int sendFrameCount = 0;
    /**
     * 开始检查发送帧数
     */
    private volatile boolean isStartCheck = false;

    /**
     * 是否正在推送摄像头画面
     */
    private volatile boolean isCameraStreaming = false;
    /**
     * 摄像头推流启动中（防止连点重复启动）
     */
    private volatile boolean isCameraStarting = false;
    /**
     * 摄像头推流会话令牌
     * <p>
     * 启动请求发出到应答返回之间，用户可能已经点了停止；停止会立即把令牌递增。
     * 启动应答回来时令牌不一致，说明本次会话已被取消，不能再把编码器和推流状态拉起来，
     * 否则会出现「SDK 已停止传输、App 仍认为在推流」的卡死状态。
     * </p>
     */
    private volatile int cameraSessionToken = 0;
    /**
     * 摄像头实时编码器
     */
    private volatile H264MediaCodecEncoder h264Encoder;
    /**
     * 摄像头编码目标宽高与帧率
     */
    private volatile int cameraWidth = DEFAULT_CAMERA_WIDTH;
    private volatile int cameraHeight = DEFAULT_CAMERA_HEIGHT;
    private volatile int cameraFps = DEFAULT_STREAM_FPS;
    /**
     * 摄像头最新帧槽（相机线程写入，编码线程取走）
     * <p>
     * 相机线程只负责更新最新帧，不参与编码/发送；编码线程按「上一帧发送完成」的节奏取走并下发。
     * </p>
     */
    private CameraFrame pendingCameraFrame;
    /**
     * 最新帧槽的锁：写入时整体替换、取走时置空，避免相机线程与编码线程同时持有同一帧
     */
    private final Object cameraFrameLock = new Object();
    /**
     * 摄像头 I420 帧复用池（相机线程取、编码线程用完归还），减少逐帧数组分配
     * <p>
     * 由 {@link #cameraFrameLock} 保护：槽里被替换的帧和编码线程用完的帧都会归还到这里。
     * </p>
     */
    private final ArrayDeque<YuvFrameProcessor.I420Frame> cameraFramePool = new ArrayDeque<>();
    /**
     * 摄像头编码/下发线程：每帧等 SDK 发送完成后再取最新帧
     */
    private ExecutorService cameraEncodeExecutor;
    /**
     * 摄像头编码线程的 YUV 输出缓冲（复用，避免每帧分配约 190KB）
     */
    private byte[] cameraYuvBuffer;
    /**
     * 摄像头实时流在途帧许可
     * <p>
     * 控制「已提交 SDK、尚未回调发送结果」的帧数：窗口满时编码线程阻塞，空出来后继续，
     * 既不让发送节流阻塞编码器的 drain，也不让帧无限堆在 SDK 队列里。
     * </p>
     */
    private volatile Semaphore cameraFramePermits = new Semaphore(MAX_IN_FLIGHT_CAMERA_FRAME_COUNT);
    /**
     * 摄像头画面的显示效果（fill / center / center_crop）
     */
    @NonNull
    private volatile String cameraDisplayEffect = FFmpegUtil.EFFECT_CENTER_CROP;

    /**
     * 解析视频信息
     */
    private volatile FFmpegUtil.ProcessVideoToJpegParam processVideoToJpegParam;
    /**
     * 转码Mp4视频信息
     */
    private volatile FFmpegUtil.ConvertMp4Param convertMp4Param;
    /**
     * H264 码流落盘输出流（编码/转码线程写入，启动/停止在主线程，访问统一加锁）
     */
    private FileOutputStream h264DumpStream;
    /**
     * H264 码流落盘路径（日志与收尾用）
     */
    private String h264DumpPath;

    /**
     * 初始化状态
     */
    private final MutableLiveData<Boolean> initMLD = new MutableLiveData<>();
    /**
     * 外设信息
     */
    private final MutableLiveData<List<PeripheralInfo>> peripheralInfoMLD = new MutableLiveData<>();
    /**
     * 流媒体传输状态
     */
    private final MutableLiveData<StateResult<Object>> streamingStateMLD = new MutableLiveData<>();

    public PushStreamingViewModel() {
        super();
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

        initMLD.postValue(isSupportStreamingTransfer());
    }

    @Override
    public void destroy() {
        releaseCameraStreaming();
        mBluetoothHelper.getBluetoothOp().unregisterBluetoothCallback(btEventCallback);
        streamingTransfer.removeOnStreamingStateCallback(streamingStateCallback);
        streamingTransfer.destroy();
        super.destroy();
    }

    public LiveData<Boolean> getInitMLD() {
        return initMLD;
    }

    public LiveData<List<PeripheralInfo>> getPeripheralInfoMLD() {
        return peripheralInfoMLD;
    }

    public LiveData<StateResult<Object>> getStreamingStateMLD() {
        return streamingStateMLD;
    }

    public boolean isSupportStreamingTransfer() {
        if (IS_TEST_LOCAL_VIDEO_CONVERT) return true;
        return streamingTransfer.isSupportStreamTransfer();
    }

    public LocalDeviceInfo getLocalDeviceInfo() {
        if (IS_TEST_LOCAL_VIDEO_CONVERT) {
            return new LocalDeviceInfo(PUSH_VIDEO_STREAMING_ID, new LocalDeviceInfo.VideoConfiguration()
                    .setCodecs(new int[]{RcspConstant.VIDEO_TYPE_JPEG, RcspConstant.VIDEO_TYPE_H264})
                    .setWidth(240).setHeight(320).setFps(15), null);
        }
        List<PeripheralInfo> peripheralInfos = streamingTransfer.getPeripheralInfos();
        if (null == peripheralInfos || peripheralInfos.isEmpty()) return null;
        for (PeripheralInfo info : peripheralInfos) {
            if (info.getType() == RcspConstant.DEVICE_TYPE_LOCAL) {
                return (LocalDeviceInfo) info;
            }
        }
        return null;
    }

    public void readPeripheralInfos() {
        if (IS_TEST_LOCAL_VIDEO_CONVERT) {
            peripheralInfoMLD.postValue(Collections.singletonList(getLocalDeviceInfo()));
            return;
        }
        streamingTransfer.readPeripheralInfos(new OnOperationCallback<List<PeripheralInfo>>() {
            @Override
            public void onSuccess(List<PeripheralInfo> result) {
                opResultMLD.postValue(new OpResult<>(OP_READ_PERIPHERAL_INFO, OpResult.ERR_NONE)
                        .setResult(result));
            }

            @Override
            public void onFailed(BaseError error) {
                if (null == error) return;
                opResultMLD.postValue(new OpResult<>(OP_READ_PERIPHERAL_INFO, error.getSubCode())
                        .setMessage(error.getMessage()));
            }
        });
    }

    public boolean isTransferring() {
        return streamingTransfer.isTransferring();
    }

    public boolean isStreamPushing() {
        StateResult<Object> stateResult = streamingStateMLD.getValue();
        return stateResult != null && stateResult.getState() != STATE_TRANSMISSION_STOP;
    }

    /**
     * 摄像头是否正在推流
     */
    public boolean isCameraStreaming() {
        return isCameraStreaming;
    }

    /**
     * 获取摄像头推流的编码尺寸（设备 videoCfg）
     * <p>
     * CameraX 的 ImageAnalysis 应直接按该尺寸出图。此前固定 640x480 分析、再逐帧居中裁剪缩放到
     * 编码尺寸，多出来的大图拷贝与缩放会把单帧处理耗时推到 60ms 量级，15 fps 被压到 8 fps 左右。
     * </p>
     *
     * @return 编码目标尺寸
     */
    @NonNull
    public Size getCameraTargetSize() {
        return new Size(cameraWidth, cameraHeight);
    }

    public PeripheralInfo findPeripheralInfo(int index) {
        return streamingTransfer.findPeripheralInfo(index);
    }

    public File[] readVideoFiles() {
        String dirPath = AppUtil.createFilePath(getContext(), WatchTestConstant.DIR_STREAMING, WatchTestConstant.DIR_VIDEO);
        File dir = new File(dirPath);
        if (!dir.exists()) return new File[0];
        if (dir.isFile()) return new File[]{dir};
        File[] files = dir.listFiles((dir1, name) -> name.toLowerCase().endsWith(".mp4")
                || name.toLowerCase().endsWith(".avi"));
        if (files == null || files.length == 0) {
            return new File[0];
        }
        Arrays.sort(files);
        return files;
    }

    public void startPushStreaming(@NonNull File video, int codec, @NonNull String displayEffect, String yuvFormat, int quality) {
        if (isStreamPushing()) {
            JL_Log.d(tag, "startPushStreaming", "Pushing streaming media.");
            return;
        }
        streamingStateMLD.setValue(new StateResult<>(OP_START_STREAMING_TRANSFER, WatchError.ERR_NONE)
                .setState(STATE_PROCESSING_VIDEO));
        JL_Log.d(tag, "startPushStreaming", "file path : " + video.getPath()
                + ",\ncodec : " + PeripheralStateAdapter.videoCodecToString(codec) + ", displayEffect : " + displayEffect
                + ",\nyuvFormat : " + yuvFormat + ", quality : " + quality);
        FFmpegUtil.getVideoInfo(video.getPath(), new OnOperationCallback<VideoInfo>() {
            @Override
            public void onSuccess(VideoInfo videoInfo) {
                LocalDeviceInfo.VideoConfiguration videoCfg = obtainDeviceVideoCfg();
                int fps = obtainStreamFps((int) Math.round(videoInfo.getFps()));
                int width = clampStreamSize(videoInfo.getWidth(), null == videoCfg ? 0 : videoCfg.getWidth());
                int height = clampStreamSize(videoInfo.getHeight(), null == videoCfg ? 0 : videoCfg.getHeight());
                List<PeripheralParam> list = new ArrayList<>();
                CameraParam cameraParam = new CameraParam(obtainSessionId(), PUSH_VIDEO_STREAMING_ID, codec,
                        fps, width, height);
                list.add(cameraParam);
                JL_Log.d(tag, "startPushStreaming", "getVideoInfo : " + videoInfo
                        + ",\nstream size : " + width + "x" + height + ", fps : " + fps);
                if (IS_TEST_LOCAL_VIDEO_CONVERT) {
                    CameraResult result = new CameraResult(sessionId, 0, codec, 15, 240, 320);
                    handlerPeripheralResult(videoInfo, result, codec, displayEffect, yuvFormat, quality);
                    return;
                }
                streamingTransfer.startStreamingTransfer(StreamingCtrlCmd.WAY_PUSH_DATA, list, new OnOperationCallback<List<PeripheralResult>>() {
                    @Override
                    public void onSuccess(List<PeripheralResult> result) {
                        PeripheralResult peripheralResult = result.get(0); //因为入参只有一个, 所以这样处理
                        int code = StreamingCtrlCmd.code2Error(peripheralResult.getCode());
                        if(code != WatchError.ERR_NONE){
                            callbackPushStreamingStop("startPushStreaming", new BaseError(code));
                            return;
                        }
                        handlerPeripheralResult(videoInfo, peripheralResult, codec, displayEffect, yuvFormat, quality);
                    }

                    @Override
                    public void onFailed(BaseError error) {
                        callbackPushStreamingStop("startPushStreaming", error);
                    }
                });
            }

            @Override
            public void onFailed(BaseError error) {
                callbackPushStreamingStop("startPushStreaming#getVideoInfo", error);
            }
        });
    }

    public void stopPushStreaming() {
        JL_Log.i(tag, "stopPushStreaming", "user call.");
        // 先本地停摄像头编码并复位标识：SDK 的停止应答可能失败或超时，
        // 不能等 onStopTransfer 才复位，否则页面会一直停在推流中，无法再次开始
        releaseCameraStreaming();
        if (!isTransferring()) {
            // SDK 已不在传输流程里，没有可停止的对象，直接结束本地推流状态
            JL_Log.d(tag, "stopPushStreaming", "transfer already stopped.");
            callbackPushStreamingStop("stopPushStreaming",
                    new BaseError(WatchError.ERR_NONE, "Push streaming stopped."), true);
            return;
        }
        stopPushStreaming(new OnOperationCallback<Boolean>() {
            @Override
            public void onSuccess(Boolean result) {
                opResultMLD.postValue(new OpResult<>(OP_STOP_STREAMING_TRANSFER, WatchError.ERR_NONE)
                        .setResult(result));
            }

            @Override
            public void onFailed(BaseError error) {
                if (null == error) return;
                opResultMLD.postValue(new OpResult<>(OP_STOP_STREAMING_TRANSFER, error.getSubCode(), error.getMessage()));
                // 停止请求失败时 SDK 不会派发 onStopTransfer，这里主动收尾；
                // isSkipStopPush 置 true，避免再次下发停止命令造成失败重试递归
                callbackPushStreamingStop("stopPushStreaming", error, true);
            }
        });
    }

    /**
     * 开始推送摄像头画面
     * <p>
     * 与文件推送共用同一条流媒体传输链路，区别是不做文件转码：摄像头帧由
     * {@link H264MediaCodecEncoder} 实时编码后直接下发。分辨率/帧率取设备 videoCfg，
     * 码率取质量等级对应的目标码率。
     * </p>
     *
     * @param quality       质量等级(18~35)
     * @param displayEffect 显示效果(fill / center / center_crop)
     */
    public void startCameraStreaming(int quality, @NonNull String displayEffect) {
        if (isCameraStarting || isCameraStreaming || isStreamPushing()) {
            JL_Log.d(tag, "startCameraStreaming", "Pushing streaming media.");
            return;
        }
        cameraDisplayEffect = displayEffect.isEmpty() ? FFmpegUtil.EFFECT_CENTER_CROP : displayEffect;
        LocalDeviceInfo.VideoConfiguration videoCfg = obtainDeviceVideoCfg();
        // 摄像头按设备最大能力出图；这里不能用 clampStreamSize，否则 240x320 的兜底值会压过设备的 360x360
        int width = (null != videoCfg && videoCfg.getWidth() > 0 ? videoCfg.getWidth() : DEFAULT_CAMERA_WIDTH) & ~1;
        int height = (null != videoCfg && videoCfg.getHeight() > 0 ? videoCfg.getHeight() : DEFAULT_CAMERA_HEIGHT) & ~1;
        int fps = obtainDeviceFps();
        int bitrate = FFmpegUtil.getH264BitrateKbps(quality);
        isCameraStarting = true;
        final int sessionToken = ++cameraSessionToken;
        JL_Log.d(tag, "startCameraStreaming", "stream size : " + width + "x" + height
                + ", fps : " + fps + ", bitrate : " + bitrate + "k, quality : " + quality
                + ", displayEffect : " + cameraDisplayEffect);
        List<PeripheralParam> list = new ArrayList<>();
        CameraParam cameraParam = new CameraParam(obtainSessionId(), PUSH_VIDEO_STREAMING_ID,
                RcspConstant.VIDEO_TYPE_H264, fps, width, height);
        list.add(cameraParam);
        streamingTransfer.startStreamingTransfer(StreamingCtrlCmd.WAY_PUSH_DATA, list, new OnOperationCallback<List<PeripheralResult>>() {
            @Override
            public void onSuccess(List<PeripheralResult> result) {
                isCameraStarting = false;
                if (sessionToken != cameraSessionToken) {
                    // 请求期间用户已停止推流：会话已结束，不能再启动编码器
                    JL_Log.d(tag, "startCameraStreaming", "streaming session cancelled, skip start.");
                    return;
                }
                if (null == result || result.isEmpty()) {
                    callbackPushStreamingStop("startCameraStreaming", new BaseError(WatchError.ERR_OP_FAILED));
                    return;
                }
                int code = StreamingCtrlCmd.code2Error(result.get(0).getCode());
                if (code != WatchError.ERR_NONE) {
                    callbackPushStreamingStop("startCameraStreaming", new BaseError(code));
                    return;
                }
                // 先置位再启动编码线程：编码循环以 isCameraStreaming 作为运行条件，
                // 晚置位会让刚启动的循环立刻退出
                resetKeyFrameTrack();
                startH264Dump();
                isCameraStreaming = true;
                startCameraEncoder(width, height, fps, bitrate);
                frameSeq = 0;
                sendFrameCount = 0;
                // 实时流没有总帧数，不能走「已发送帧数 == 总帧数」的完成判断
                isStartCheck = false;
                streamingStateMLD.postValue(new StateResult<>(OP_START_STREAMING_TRANSFER, WatchError.ERR_NONE)
                        .setState(STATE_TRANSMISSION_START).setResult(list));
                JL_Log.i(tag, "startCameraStreaming", "Camera streaming started.");
            }

            @Override
            public void onFailed(BaseError error) {
                isCameraStarting = false;
                if (sessionToken != cameraSessionToken) {
                    // 请求期间用户已停止推流：停止流程会自行收尾，这里不再重复上报
                    JL_Log.d(tag, "startCameraStreaming", "streaming session cancelled, skip stop callback.");
                    return;
                }
                callbackPushStreamingStop("startCameraStreaming", error);
            }
        });
    }

    /**
     * 推送一帧摄像头画面（CameraX 分析线程回调）
     * <p>
     * 只更新「最新帧槽」，不做编码和任何等待：真正的编码/下发由
     * {@link #runCameraEncodeLoop()} 在独立线程里按 SDK 发送完成的节奏推进。
     * </p>
     * <p>
     * ⚠️ 这里不再按帧率丢帧：编码线程本身就是每 {@code 1000 / fps} 取一帧。如果相机侧再按
     * 15 fps 丢帧，帧率相位错开时槽在「发送完成」那一刻经常是空的，编码线程只能干等下一帧，
     * 反而把帧率从 15 fps 拉到 10 fps 左右。
     * </p>
     *
     * @param image            CameraX 图像（本方法内完成 YUV 拷贝，返回后调用方可 close）
     * @param rotationDegrees  画面需要旋转的角度
     * @param mirror           是否需要水平镜像（前置摄像头）
     * @param captureTimeNanos 图像传感器采集时刻（{@link android.media.Image#getTimestamp()}），用于统计端到端延迟
     */
    public void pushCameraFrame(@NonNull ImageProxy image, int rotationDegrees, boolean mirror,
                                long captureTimeNanos) {
        if (!isCameraStreaming || null == h264Encoder) {
            return;
        }
        YuvFrameProcessor.I420Frame reusable;
        synchronized (cameraFrameLock) {
            reusable = cameraFramePool.pollFirst();
        }
        // 拷贝在相机线程完成（约 1~3ms）；帧槽只由相机线程写入，拷贝不需要持锁
        YuvFrameProcessor.I420Frame frame = YuvFrameProcessor.copyToI420(image, reusable);
        synchronized (cameraFrameLock) {
            YuvFrameProcessor.I420Frame replaced = null;
            if (null != pendingCameraFrame) {
                replaced = pendingCameraFrame.frame;
            }
            pendingCameraFrame = new CameraFrame(frame, rotationDegrees, mirror, captureTimeNanos);
            if (null != replaced && cameraFramePool.size() < MAX_CAMERA_FRAME_POOL_SIZE) {
                cameraFramePool.addLast(replaced);
            }
        }
    }

    /**
     * 释放摄像头推流资源
     * <p>
     * 停止推流、页面销毁时调用；编码器释放后，CameraX 再送帧也不会继续编码。
     * </p>
     */
    public void releaseCameraStreaming() {
        // 令牌自增让在途的启动应答失效，避免停止后启动回调又把状态置回推流中
        cameraSessionToken++;
        isCameraStreaming = false;
        isCameraStarting = false;
        releaseCameraEncoder();
    }

    private void stopPushStreaming(OnOperationCallback<Boolean> callback) {
        List<PeripheralParam> params = streamingTransfer.getPeripheralParams(null);
        if (null == params || params.isEmpty()) {
            // 不在传输流程中：静默返回会让调用方一直等回调，推流状态也就复位不了
            JL_Log.w(tag, "stopPushStreaming", "no peripheral params, transfer already stopped.");
            if (null != callback) {
                callback.onFailed(new BaseError(WatchError.ERR_OP_FAILED, "Not in streaming mode."));
            }
            return;
        }
        streamingTransfer.stopStreamingTransfer(params, callback);
    }

    private int obtainSessionId() {
        int index = sessionId + 1;
        sessionId = index % 256;
        return sessionId;
    }

    /**
     * 计算推流帧率
     * <p>
     * 源视频帧率可能高于设备解码能力（实测 360x360 视频 30 fps、设备上报 15 fps）。
     * 按源帧率转码后，SDK 还会按协商帧率再节流一次，多编码的帧只能堆在发送队列里，
     * 推流总时长会被拉长到源视频的数倍。这里取源帧率与设备帧率的较小值。
     * </p>
     *
     * @param sourceFps 源视频帧率
     * @return 推流帧率
     */
    private int obtainStreamFps(int sourceFps) {
        int deviceFps = obtainDeviceFps();
        return sourceFps > 0 ? Math.min(sourceFps, deviceFps) : deviceFps;
    }

    /**
     * 获取设备上报的视频能力
     */
    private LocalDeviceInfo.VideoConfiguration obtainDeviceVideoCfg() {
        LocalDeviceInfo localDeviceInfo = getLocalDeviceInfo();
        return null == localDeviceInfo ? null : localDeviceInfo.getVideoCfg();
    }

    /**
     * 获取设备上报的视频帧率
     */
    private int obtainDeviceFps() {
        LocalDeviceInfo.VideoConfiguration videoCfg = obtainDeviceVideoCfg();
        int fps = null == videoCfg ? 0 : videoCfg.getFps();
        return fps > 0 ? fps : DEFAULT_STREAM_FPS;
    }

    /**
     * 按设备能力限制推流尺寸
     * <p>
     * 设备上报的是解码/显示上限，源视频超过时按上限缩放（配合 center_crop 铺满屏幕）；
     * 源视频比设备小时保持原尺寸，不做无意义的上采样，避免白白增加帧体积。
     * </p>
     *
     * @param sourceSize 源视频宽或高
     * @param deviceSize 设备上报的宽或高
     * @return 实际推流尺寸
     */
    private int clampStreamSize(int sourceSize, int deviceSize) {
        if (sourceSize <= 0) return deviceSize > 0 ? deviceSize : 0;
        if (deviceSize <= 0) return sourceSize;
        return Math.min(sourceSize, deviceSize);
    }

    /**
     * 启动摄像头实时编码器
     */
    private void startCameraEncoder(int width, int height, int fps, int bitrate) {
        releaseCameraEncoder();
        cameraWidth = width;
        cameraHeight = height;
        cameraFps = Math.max(1, fps);
        H264MediaCodecEncoder encoder = new H264MediaCodecEncoder();
        h264Encoder = encoder;
        encoder.start(width, height, bitrate, cameraFps,
                (data, isKeyFrame) -> handleH264Stream(data, isKeyFrame));
        // 每次开始推流重建窗口：上一次会话若有回调丢失，许可数可能不准，不能沿用
        cameraFramePermits = new Semaphore(MAX_IN_FLIGHT_CAMERA_FRAME_COUNT);
        // 编码/下发放在独立线程：相机分析线程只更新最新帧，不能被 SDK 发送耗时拖慢
        cameraEncodeExecutor = Executors.newSingleThreadExecutor(
                runnable -> new Thread(runnable, "CameraEncodeThread"));
        startCameraEncodeLoop();
        JL_Log.i(tag, "startCameraEncoder", "encoder started. " + width + "x" + height
                + ", " + cameraFps + " fps, " + bitrate + "k");
    }

    /**
     * 启动摄像头编码循环
     */
    private void startCameraEncodeLoop() {
        ExecutorService executor = cameraEncodeExecutor;
        if (null != executor) {
            executor.execute(this::runCameraEncodeLoop);
        }
    }

    /**
     * 摄像头编码循环：持续取最新帧编码下发
     * <p>
     * 相机线程只更新最新帧，不受发送耗时影响；编码线程每轮取槽里最新的一张编码。
     * 发送节奏由 {@link #writeFrameDataAsync(FrameData, String)} 的在途帧窗口控制：
     * 窗口满时短暂阻塞，空出来后立即继续。这样编码器不会因为等单帧发送而停止 drain
     * （旧实现一次吐出 2~4 帧、滞留 1~3 帧 ≈ 66~200ms），也不会把帧无限堆进 SDK 队列。
     * </p>
     */
    private void runCameraEncodeLoop() {
        JL_Log.d(tag, "runCameraEncodeLoop", "Camera encode loop started.");
        while (isCameraStreaming && !Thread.currentThread().isInterrupted()) {
            CameraFrame frame = takeLatestCameraFrame();
            if (null == frame) {
                try {
                    Thread.sleep(CAMERA_FRAME_IDLE_WAIT_MS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
                continue;
            }
            try {
                encodeCameraFrame(frame);
            } catch (Exception e) {
                if (!isCameraStreaming) {
                    JL_Log.d(tag, "runCameraEncodeLoop", "encoder released, stop encode loop.");
                    break;
                }
                JL_Log.e(tag, "runCameraEncodeLoop", "encode camera frame failed. " + e);
            } finally {
                recycleCameraFrame(frame.frame);
            }
        }
        JL_Log.d(tag, "runCameraEncodeLoop", "Camera encode loop stopped.");
    }

    /**
     * 归还 I420 帧到复用池
     */
    private void recycleCameraFrame(@Nullable YuvFrameProcessor.I420Frame frame) {
        if (null == frame) return;
        synchronized (cameraFrameLock) {
            if (cameraFramePool.size() < MAX_CAMERA_FRAME_POOL_SIZE) {
                cameraFramePool.addLast(frame);
            }
        }
    }

    /**
     * 从最新帧槽取走一帧（I420 数据所有权随之转移给调用方）
     */
    private CameraFrame takeLatestCameraFrame() {
        synchronized (cameraFrameLock) {
            CameraFrame frame = pendingCameraFrame;
            pendingCameraFrame = null;
            return frame;
        }
    }

    /**
     * 编码并下发一帧摄像头画面
     * <p>
     * 由 {@link YuvFrameProcessor} 在 YUV 平面上完成旋转/镜像/裁剪缩放，直接交给
     * {@link H264MediaCodecEncoder#encodeYuv(byte[], long)}；实时流只在在途帧窗口满时阻塞，
     * 不会等单帧发送完成，编码器 pipeline 得以持续输出。
     * </p>
     */
    private void encodeCameraFrame(@NonNull CameraFrame frame) {
        H264MediaCodecEncoder encoder = h264Encoder;
        if (null == encoder) return;
        cameraYuvBuffer = YuvFrameProcessor.transformToEncoderYuv(frame.frame, frame.rotationDegrees, frame.mirror,
                cameraWidth, cameraHeight, cameraDisplayEffect, encoder.isSemiPlanarColorFormat(), cameraYuvBuffer);
        encoder.encodeYuv(cameraYuvBuffer, frame.captureTimeNanos);
    }

    private void releaseCameraEncoder() {
        // 先停编码线程：shutdownNow 会中断正在等待 SDK 回调的 await，
        // 让循环尽快退出，再释放编码器
        ExecutorService executor = cameraEncodeExecutor;
        cameraEncodeExecutor = null;
        if (null != executor) {
            executor.shutdownNow();
        }
        // 清空最新帧槽与复用池，I420 字节数组交给 GC
        takeLatestCameraFrame();
        synchronized (cameraFrameLock) {
            cameraFramePool.clear();
        }
        cameraYuvBuffer = null;
        H264MediaCodecEncoder encoder = h264Encoder;
        h264Encoder = null;
        if (null != encoder) {
            encoder.release();
        }
    }

    /**
     * 开始 H264 码流落盘
     * <p>
     * 每次推流会话一个文件，文件名带开始时刻，便于和设备端现象对齐。
     * </p>
     */
    private void startH264Dump() {
        if (!IS_DUMP_H264_STREAM) return;
        stopH264Dump();
        String dirPath = AppUtil.createFilePath(getContext(), WatchTestConstant.DIR_STREAMING, "dump");
        if (null == dirPath) {
            JL_Log.w(tag, "startH264Dump", "dump dir is null.");
            return;
        }
        String fileName = "dump_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ENGLISH).format(new Date()) + ".h264";
        File file = new File(dirPath, fileName);
        try {
            FileOutputStream stream = new FileOutputStream(file, false);
            synchronized (this) {
                h264DumpStream = stream;
                h264DumpPath = file.getAbsolutePath();
            }
            JL_Log.i(tag, "startH264Dump", "dump file : " + file.getAbsolutePath());
        } catch (Exception e) {
            JL_Log.e(tag, "startH264Dump", "create dump file failed. " + e);
        }
    }

    /**
     * 结束码流落盘
     */
    private void stopH264Dump() {
        FileOutputStream stream;
        String path;
        synchronized (this) {
            stream = h264DumpStream;
            path = h264DumpPath;
            h264DumpStream = null;
            h264DumpPath = null;
        }
        if (null == stream) return;
        try {
            stream.close();
            JL_Log.i(tag, "stopH264Dump", "dump file : " + path);
        } catch (Exception e) {
            JL_Log.e(tag, "stopH264Dump", "close dump file failed. " + e);
        }
    }

    /**
     * 写入一帧码流（Annex-B，含关键帧的 SPS/PPS）
     */
    private void writeH264Dump(@NonNull byte[] data) {
        if (!IS_DUMP_H264_STREAM) return;
        synchronized (this) {
            FileOutputStream stream = h264DumpStream;
            if (null == stream) return;
            try {
                stream.write(data);
            } catch (Exception e) {
                JL_Log.e(tag, "writeH264Dump", "write dump file failed. " + e);
            }
        }
    }

    private void callbackPushStreamingStop(String method, BaseError error) {
        callbackPushStreamingStop(method, error, false);
    }

    private void callbackPushStreamingStop(String method, BaseError error, boolean isSkipStopPush) {
        stopH264Dump();
        // 摄像头链路要先停编码器：传输已经结束时继续编码没有意义，还会拖慢分析线程
        releaseCameraStreaming();
        FFmpegUtil.cancelAllSessions();
        if (null != processVideoToJpegParam) { //删除临时文件
            FileUtil.deleteFile(processVideoToJpegParam.outputAviPath);
            FileUtil.deleteFile(processVideoToJpegParam.outputDirPath);
            processVideoToJpegParam = null;
        }
        if (null != convertMp4Param) {
            FileUtil.deleteFile(convertMp4Param.outputMp4Path);
            convertMp4Param = null;
        }
        resetKeyFrameTrack();
        frameSeq = 0;
        sendFrameCount = 0;
        isStartCheck = false;
        if (!IS_TEST_LOCAL_VIDEO_CONVERT && isTransferring() && !isSkipStopPush) {
            JL_Log.i(tag, "callbackPushStreamingStop", "(stopPushStreaming) ---> sdk call.");
            stopPushStreaming(new OnOperationCallback<Boolean>() {
                @Override
                public void onSuccess(Boolean result) {

                }

                @Override
                public void onFailed(BaseError error) {
                    callbackPushStreamingStop(method, error, true);
                }
            });
            return;
        }
        if (null == error) return;
        String log = RcspUtil.formatString("(%s) ---> %s", method, error);
        boolean isSuccess = error.getSubCode() == WatchError.ERR_NONE;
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

    private void handlerPeripheralResult(@NonNull VideoInfo videoInfo, PeripheralResult peripheralResult, int codec,
                                         @NonNull String displayEffect, String yuvFormat, int quality) {
        String inputFilePath = videoInfo.getFilePath();
        String fileName = AppUtil.getFileNameByPath(inputFilePath);
        String fileNameNoSuffix = WatchFileUtil.getNameNoSuffix(fileName);
        String tempDirPath = AppUtil.createFilePath(getContext(), WatchTestConstant.DIR_STREAMING, WatchTestConstant.DIR_TEMP);
        int width = videoInfo.getWidth();
        int height = videoInfo.getHeight();
        int fps = (int) videoInfo.getFps();
        if (peripheralResult instanceof CameraResult) {
            CameraResult cameraResult = (CameraResult) peripheralResult;
            int cameraWidth = cameraResult.getWidth();
            if (cameraWidth > 0 && width != cameraWidth) {
                width = cameraWidth;
            }
            int cameraHeight = cameraResult.getHeight();
            if (cameraHeight > 0 && height != cameraHeight) {
                height = cameraHeight;
            }
            int cameraFps = cameraResult.getFps();
            if (cameraFps > 0 && fps != cameraFps) {
                fps = cameraFps;
            }
        }
        // 协商结果仍可能高于设备能力（如源视频 1080p、设备 360x360；源视频 30 fps、设备 15 fps）：
        // 不按设备上限收口的话，单帧体积和发送队列都会失控，把 20 秒的视频推成 60 秒以上。
        LocalDeviceInfo.VideoConfiguration videoCfg = obtainDeviceVideoCfg();
        width = clampStreamSize(width, null == videoCfg ? 0 : videoCfg.getWidth());
        height = clampStreamSize(height, null == videoCfg ? 0 : videoCfg.getHeight());
        fps = obtainStreamFps(fps);
        JL_Log.d(tag, "handlerPeripheralResult", "stream size : " + width + "x" + height + ", fps : " + fps);
        if (codec == RcspConstant.VIDEO_TYPE_H264) {
            String outMp4Path = tempDirPath + File.separator + fileNameNoSuffix + ".mp4";
            FFmpegUtil.ConvertMp4Param param = new FFmpegUtil.ConvertMp4Param(inputFilePath, outMp4Path, width, height, fps,
                    displayEffect, quality);
            convertMp4Param = param;
            resetKeyFrameTrack();
            startH264Dump();
            frameSeq = 0;
            sendFrameCount = 0;
            isStartCheck = false;
            FFmpegUtil.processVideoToH264(param, new FFmpegUtil.OnH264StreamCallback() {
                @Override
                public void onTranscodeStart() {

                }

                @Override
                public void onH264Data(byte[] data, boolean isKeyFrame) {
                    handleH264Stream(data, isKeyFrame);
                }

                @Override
                public void onTranscodeEnd(String filePath, int resultCode, String message) {
                    BaseError error = resultCode == WatchError.ERR_NONE ? new BaseError(WatchError.ERR_NONE)
                            : RcspErrorCode.buildJsonError(Command.CMD_STREAMING_CTRL, 0,
                            RcspErrorCode.ERR_RESPONSE_BAD_RESULT, resultCode, message);
                    if (IS_TEST_LOCAL_VIDEO_CONVERT) {
                        callbackPushStreamingStop("handlerPeripheralResult", error);
                        return;
                    }
                    if (resultCode != WatchError.ERR_NONE) { //转码失败
                        callbackPushStreamingStop("handlerPeripheralResult", error);
                    } else {
                        //这里只是转码结束，需要等待发送帧数据结束
                        isStartCheck = true;
                        checkPushStreamingStop("h264", false);
                    }
                }
            });
        } else {
            String outAviPath = tempDirPath + File.separator + fileNameNoSuffix + ".avi";
            String outJpegDirPath = AppUtil.createFilePath(getContext(), WatchTestConstant.DIR_STREAMING,
                    WatchTestConstant.DIR_TEMP, fileNameNoSuffix);
            String outJpegNamePattern = "frame_%04d.jpg";
            FFmpegUtil.ProcessVideoToJpegParam param = new FFmpegUtil.ProcessVideoToJpegParam(inputFilePath, outAviPath,
                    outJpegDirPath, outJpegNamePattern, width, height, fps, yuvFormat, quality, displayEffect);
            processVideoToJpegParam = param;
            FFmpegUtil.processVideoToJpeg(param, new OnOperationCallback<FFmpegUtil.ProcessVideoToJpegParam>() {
                @Override
                public void onSuccess(FFmpegUtil.ProcessVideoToJpegParam result) {
                    handleJpegFolder(result, IS_SPLIT_JPEG);
                }

                @Override
                public void onFailed(BaseError error) {
                    callbackPushStreamingStop("handlerPeripheralResult", error);
                }
            });
        }
    }

    private void handleJpegFolder(FFmpegUtil.ProcessVideoToJpegParam processVideoToJpegParam, boolean isSplitJpeg) {
        final String jpegFolder = processVideoToJpegParam.outputDirPath;
        File dir = new File(jpegFolder);
        if (!dir.exists() || dir.isFile()) {
            callbackPushStreamingStop("handleJpegFolder", new BaseError(WatchError.ERR_INVALID_PARAMETER,
                    "Invalid jpeg folder. " + jpegFolder));
            return;
        }
        File[] jpegs = dir.listFiles((dir1, name) -> name.endsWith(".jpg"));
        if (null == jpegs || jpegs.length == 0) {
            callbackPushStreamingStop("handleJpegFolder", new BaseError(WatchError.ERR_FAT_NO_FILE,
                    "Not found jpeg. " + jpegFolder));
            return;
        }
        Arrays.sort(jpegs); // 保证顺序
        try {
            PeripheralParam param;
            if (IS_TEST_LOCAL_VIDEO_CONVERT) {
                param = new CameraParam(sessionId, PUSH_VIDEO_STREAMING_ID, RcspConstant.VIDEO_TYPE_H264,
                        15, 240, 320);
            } else {
                List<PeripheralParam> params = streamingTransfer.getPeripheralParams(null);
                if (null == params || params.isEmpty()) { //没有处于传输流程
                    JL_Log.w(tag, "handleJpegFolder", "The streaming media push process has been terminated.");
                    return;
                }
                param = params.get(0);
            }

            List<FrameData> frameDatas = new ArrayList<>();
            byte[] jpegHeader = null;
            int seq = 0;
            for (File file : jpegs) {
                long currentTime = System.currentTimeMillis();
                String fileName = file.getName();
                if (!isSplitJpeg) {
                    byte[] data = JpegProcessor.readAllBytes(file);
                    JL_Log.d(tag, "handleJpegFolder", "fileName : " + fileName + ", data Type : "
                            + StreamingData.printDataType(StreamingData.DATA_TYPE_FRAME) + ", seq : " + RcspUtil.formatInt(seq));
                    frameDatas.add(new FrameData()
                            .setPeripheral(param)
                            .setDataType(StreamingData.DATA_TYPE_FRAME)
                            .setSeq(seq++)
                            .setFrameSize(data.length)
                            .setTimestamp(currentTime)
                            .setData(data)
                            .setCrc(CryptoUtil.CRC16(data, (short) 0)));
                } else {
                    JpegProcessor.JpegData jpegData = JpegProcessor.splitJpeg(file);
                    byte[] headerData = jpegData.headerData;
                    boolean isSameHeader = Arrays.equals(jpegHeader, headerData);
                    if (null != headerData && headerData.length > 0 && !isSameHeader) {
                        JL_Log.d(tag, "handleJpegFolder", "fileName : " + fileName + ", data Type : "
                                + StreamingData.printDataType(StreamingData.DATA_TYPE_HEAD) + ", seq : " + RcspUtil.formatInt(seq)
                                + "\n headerData : " + CHexConver.byte2HexStr(headerData)
                                + "\n jpegHeader : " + CHexConver.byte2HexStr(jpegHeader));
                        jpegHeader = headerData;
                        frameDatas.add(new FrameData()
                                .setPeripheral(param)
                                .setDataType(StreamingData.DATA_TYPE_HEAD)
                                .setSeq(seq++)
                                .setFrameSize(headerData.length)
                                .setTimestamp(currentTime)
                                .setData(headerData)
                                .setCrc(CryptoUtil.CRC16(headerData, (short) 0)));
                    }
                    final byte[] rawData = jpegData.imageData;
                    if (rawData != null && rawData.length > 0) {
                        JL_Log.d(tag, "handleJpegFolder", "fileName : " + fileName + ", data Type : "
                                + StreamingData.printDataType(StreamingData.DATA_TYPE_RAW) + ", seq : " + RcspUtil.formatInt(seq));
                        frameDatas.add(new FrameData()
                                .setPeripheral(param)
                                .setDataType(StreamingData.DATA_TYPE_RAW)
                                .setSeq(seq++)
                                .setFrameSize(rawData.length)
                                .setTimestamp(currentTime)
                                .setData(rawData)
                                .setCrc(CryptoUtil.CRC16(rawData, (short) 0)));
                    }
                }
            }
            if (frameDatas.isEmpty()) {
                callbackPushStreamingStop("handleJpegFolder", new BaseError(WatchError.ERR_PARSE_DATA,
                        "No valid frame data."));
                return;
            }
            resetKeyFrameTrack();
            frameSeq = frameDatas.size();
            sendFrameCount = 0;
            isStartCheck = true;
            if (IS_TEST_LOCAL_VIDEO_CONVERT) {
                callbackPushStreamingStop("handleJpegFolder", new BaseError(WatchError.ERR_NONE,
                        "Push streaming success."));
                return;
            }
            // 一次只提交一帧，等 SDK 回调结果再提交下一帧：发送队列里最多一帧，不会溢出；
            // 速率由 SDK 发送线程的 1000/fps 节流决定，不再需要按固定帧间隔睡眠。
            for (FrameData frameData : frameDatas) {
                boolean isSuccess = writeFrameDataAndWait(frameData, "jpeg");
                if (!isSuccess && !streamingTransfer.isTransferring()) {
                    // 推流已被停止（或 SDK 已退出传输流程）：剩余帧没有意义，立即退出，避免空转
                    JL_Log.d(tag, "handleJpegFolder", "transfer stopped, abort remaining frames. seq : " + frameData.getSeq());
                    break;
                }
            }
        } catch (Exception e) {
            callbackPushStreamingStop("handleJpegFolder", new BaseError(WatchError.ERR_IO_EXCEPTION,
                    "JPEG sequence processing failed. " + e.getMessage()));
        }
    }

    /**
     * 提交一帧并等待 SDK 回调结果（文件推流背压）
     * <p>
     * 文件转码会一次性产出整段视频的帧，而 SDK 发送队列只有 {@code MAX_FRAME_QUEUE_SIZE} 帧，
     * 灌满后直接丢帧且不重投。这里等「本帧发送完成」的回调再返回，让转码线程跟着发送线程走：
     * 队列里最多一帧，既不会溢出，速率也由 SDK 自己的 {@code 1000 / fps} 节流决定，
     * 不需要再按固定帧间隔睡眠。
     * </p>
     * <p>
     * ⚠️ 只能在文件转码线程调用，不能用于摄像头实时流：摄像头回调线程一旦阻塞，
     * CameraX 的 KEEP_ONLY_LATEST 会直接丢掉采集帧。
     * </p>
     *
     * @param frameData 帧数据
     * @param format    链路名（h264 / jpeg），用于完成状态统计
     * @return true 表示该帧发送成功
     */
    private boolean writeFrameDataAndWait(@NonNull FrameData frameData, @NonNull String format) {
        final CountDownLatch latch = new CountDownLatch(1);
        final boolean[] isSuccess = new boolean[]{false};
        streamingTransfer.writeFrameData(frameData, new OnOperationCallback<Boolean>() {
            @Override
            public void onSuccess(Boolean result) {
                isSuccess[0] = true;
                checkPushStreamingStop(format);
                latch.countDown();
            }

            @Override
            public void onFailed(BaseError error) {
                reportFrameLost(frameData, error);
                checkPushStreamingStop(format);
                latch.countDown();
            }
        });
        try {
            if (!latch.await(FRAME_RESULT_WAIT_TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
                JL_Log.w(tag, "writeFrameDataAndWait", "wait frame result timeout. seq : " + frameData.getSeq());
                return false;
            }
        } catch (InterruptedException e) {
            JL_Log.w(tag, "writeFrameDataAndWait", "wait frame result interrupted. seq : " + frameData.getSeq());
            Thread.currentThread().interrupt();
            return false;
        }
        return isSuccess[0];
    }

    /**
     * 异步提交一帧（摄像头实时流），受在途帧窗口约束
     * <p>
     * 与 {@link #writeFrameDataAndWait(FrameData, String)} 的区别：不等「本帧发送完成」，
     * 只在窗口满时阻塞。编码线程因此可以持续 drain 编码器，输出帧不会因为发送节流滞留在编码器里；
     * 同时在途帧数被限制在 {@link #MAX_IN_FLIGHT_CAMERA_FRAME_COUNT}，不会堆满 SDK 队列。
     * </p>
     *
     * @param frameData 帧数据
     * @param format    链路名（h264 / jpeg），用于完成状态统计
     */
    private void writeFrameDataAsync(@NonNull FrameData frameData, @NonNull String format) {
        final Semaphore permits = cameraFramePermits;
        try {
            if (!permits.tryAcquire(IN_FLIGHT_WAIT_TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
                JL_Log.w(tag, "writeFrameDataAsync", "wait in-flight window timeout, drop frame. seq : "
                        + frameData.getSeq());
                if (isSentKeyFrame(frameData.getSeq())) {
                    handleKeyFrameLost("drop by window timeout, seq : " + frameData.getSeq());
                }
                return;
            }
        } catch (InterruptedException e) {
            JL_Log.d(tag, "writeFrameDataAsync", "wait in-flight window interrupted. seq : " + frameData.getSeq());
            Thread.currentThread().interrupt();
            return;
        }
        streamingTransfer.writeFrameData(frameData, new OnOperationCallback<Boolean>() {
            @Override
            public void onSuccess(Boolean result) {
                permits.release();
                checkPushStreamingStop(format);
            }

            @Override
            public void onFailed(BaseError error) {
                permits.release();
                reportFrameLost(frameData, error);
                checkPushStreamingStop(format);
                // I 帧发送失败时设备端同样解码不了，走补 I 帧路径
                if (isSentKeyFrame(frameData.getSeq())) {
                    handleKeyFrameLost("send failed, seq : " + frameData.getSeq());
                }
            }
        });
    }

    /**
     * 上报丢帧状态
     */
    private void reportFrameLost(@NonNull FrameData frameData, @Nullable BaseError error) {
        FrameError frameError = new FrameError()
                .setFrameData(frameData)
                .setReason(null == error ? WatchError.ERR_OP_FAILED : error.getCode());
        streamingStateMLD.postValue(new StateResult<>(OP_START_STREAMING_TRANSFER,
                OnStreamingStateCallback.REASON_SDK)
                .setState(StreamingCtrlViewModel.STATE_FRAME_LOST)
                .setResult(frameError));
    }

    private void checkPushStreamingStop(String format) {
        checkPushStreamingStop(format, true);
    }

    private void checkPushStreamingStop(String format, boolean isAddCount) {
        if (isAddCount) {
            int count = sendFrameCount;
            sendFrameCount = count + 1;
        }
        if (isStartCheck && sendFrameCount == frameSeq) { //检查发送数据是否达标
            String log = RcspUtil.formatString("Push %s streaming success.", format);
            callbackPushStreamingStop("checkPushStreamingStop", new BaseError(WatchError.ERR_NONE, log));
        }
    }

    private void handleH264Stream(byte[] data, boolean isKeyFrame) {
        if (null == data || data.length == 0) {
            JL_Log.w(tag, "handleH264Stream", "Missing H264 Streaming data.");
            return;
        }
        // 文件推流丢失 I 帧后，后续 P 帧设备端无法解码，丢弃到下一个 I 帧为止；
        // 摄像头实时流走补 I 帧的路径，不进入这里的丢弃状态
        if (isDiscardUntilKeyFrame && !isCameraStreaming) {
            if (!isKeyFrame) {
                JL_Log.d(tag, "handleH264Stream", "key frame lost, drop p frame.");
                return;
            }
            isDiscardUntilKeyFrame = false;
            JL_Log.i(tag, "handleH264Stream", "key frame received, resume pushing.");
        }
        PeripheralParam param;
        if (IS_TEST_LOCAL_VIDEO_CONVERT) {
            param = new CameraParam(sessionId, PUSH_VIDEO_STREAMING_ID, RcspConstant.VIDEO_TYPE_H264,
                    15, 240, 320);
        } else {
            List<PeripheralParam> params = streamingTransfer.getPeripheralParams(null);
            if (null == params || params.isEmpty()) { //没有处于传输流程
                JL_Log.w(tag, "handleH264Stream", "The streaming media push process has been terminated.");
                return;
            }
            param = params.get(0);
        }

        int seq = frameSeq;
        frameSeq = seq + 1;
        final FrameData frameData = new FrameData()
                .setPeripheral(param)
                .setDataType(StreamingData.DATA_TYPE_FRAME)
                .setSeq(frameSeq)
                .setFrameSize(data.length)
                .setTimestamp(System.currentTimeMillis())
                .setData(data)
                .setCrc(CryptoUtil.CRC16(data, (short) 0));
        // 先登记再提交：设备端的丢帧上报是异步的，提交后再登记可能漏掉刚发出的 IDR
        if (isKeyFrame) {
            recordSentKeyFrameSeq(frameData.getSeq());
        }
        // 落盘的是最终提交给 SDK 的码流（关键帧已补齐 SPS/PPS），可据此判断 APP 输出是否完整
        writeH264Dump(data);
        // ⚠️ 默认不打印完整 FrameData：它带整帧 hex（约 20 KB/帧），实时推流下会刷爆日志，
        // 同时拖慢提交节奏（实测 15 fps 被压到 13 fps 左右）。排查码流时打开 IS_LOG_FRAME_HEX。
        if (IS_LOG_FRAME_HEX) {
            JL_Log.d(tag, "handleH264Stream", "isKeyFrame : " + isKeyFrame + ", " + frameData);
        } else {
            JL_Log.d(tag, "handleH264Stream", "isKeyFrame : " + isKeyFrame
                    + ", seq : " + frameData.getSeq() + ", frameSize : " + frameData.getFrameSize());
        }
        if (!IS_TEST_LOCAL_VIDEO_CONVERT) {
            if (isCameraStreaming) {
                // 实时流不能等单帧发送完成：等待期间编码器没有输入、输出也取不走，
                // 实测一次 drain 会吐出 2~4 帧（编码器内滞留 1~3 帧）。改由在途帧窗口控速。
                writeFrameDataAsync(frameData, "h264");
            } else {
                // 文件推流：FFmpeg 转码线程会瞬间产出整段视频的帧，必须等上一帧发送完成再继续
                boolean isSuccess = writeFrameDataAndWait(frameData, "h264");
                // 发送失败/超时的 I 帧设备端同样解码不了，按「I 帧丢失」处理
                if (!isSuccess && isKeyFrame) {
                    handleKeyFrameLost("send failed, seq : " + frameData.getSeq());
                }
            }
        }
    }

    /**
     * 记录已发送 I 帧的 seq，只保留最近 {@link #MAX_TRACKED_KEY_FRAME_COUNT} 个
     */
    private void recordSentKeyFrameSeq(int seq) {
        synchronized (sentKeyFrameSeqSet) {
            sentKeyFrameSeqSet.add(seq);
            while (sentKeyFrameSeqSet.size() > MAX_TRACKED_KEY_FRAME_COUNT) {
                Integer oldest = sentKeyFrameSeqSet.iterator().next();
                sentKeyFrameSeqSet.remove(oldest);
            }
        }
    }

    /**
     * 指定 seq 是否为最近发送的 I 帧
     */
    private boolean isSentKeyFrame(int seq) {
        synchronized (sentKeyFrameSeqSet) {
            return sentKeyFrameSeqSet.contains(seq);
        }
    }

    /**
     * 重置 I 帧记录与丢帧等待状态（每次开始推流时调用）
     */
    private void resetKeyFrameTrack() {
        synchronized (sentKeyFrameSeqSet) {
            sentKeyFrameSeqSet.clear();
        }
        isDiscardUntilKeyFrame = false;
    }

    /**
     * 处理设备端上报的丢帧
     * <p>
     * 只处理「设备端报告丢失的 seq 命中已发送 I 帧」的情况：
     * 实时流丢 IDR 后，后续 P 帧全部无法解码，只能请求编码器立即补一个 IDR；
     * 文件推流丢 IDR 后，后续 P 帧同样无效，只能丢弃到下一个 I 帧。
     * </p>
     *
     * @param reason     丢帧原因（{@link OnStreamingStateCallback#REASON_REMOTE} 表示设备端上报）
     * @param frameError 丢帧信息
     */
    private void handleLostFrame(int reason, @Nullable FrameError frameError) {
        if (reason != OnStreamingStateCallback.REASON_REMOTE || null == frameError) return;
        FrameData frameData = frameError.getFrameData();
        if (null == frameData) return;
        int seq = frameData.getSeq();
        if (!isSentKeyFrame(seq)) return; // 丢的是 P 帧，无需特殊处理
        handleKeyFrameLost("device report, seq : " + seq);
    }

    /**
     * 处理 I 帧丢失
     * <p>
     * 实时流：请求编码器立即补一个 IDR，后续画面才能恢复；
     * 文件推流：等待中的 P 帧都依赖丢失的 IDR，全部丢弃，直到转码流的下一个 I 帧。
     * </p>
     *
     * @param source 丢失来源描述（设备上报 seq / 本端发送失败 seq）
     */
    private void handleKeyFrameLost(@NonNull String source) {
        if (isCameraStreaming) {
            H264MediaCodecEncoder encoder = h264Encoder;
            if (null != encoder) {
                encoder.requestKeyFrame();
            }
            JL_Log.w(tag, "handleKeyFrameLost", "key frame lost(" + source + "), request new IDR.");
        } else {
            isDiscardUntilKeyFrame = true;
            JL_Log.w(tag, "handleKeyFrameLost", "key frame lost(" + source + "), drop p frames until next key frame.");
        }
    }

    private final OnStreamingStateCallback streamingStateCallback = new OnStreamingStateCallback() {
        @Override
        public void onPeripheralInfoChange(List<PeripheralInfo> peripheralInfos) {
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
            streamingStateMLD.postValue(new StateResult<>(OP_START_STREAMING_TRANSFER, WatchError.ERR_NONE)
                    .setState(STATE_RECEIVE_FRAME)
                    .setResult(frameData));
        }

        @Override
        public void onFrameLost(int reason, FrameError frameError) {
            streamingStateMLD.setValue(new StateResult<>(OP_START_STREAMING_TRANSFER, reason)
                    .setState(StreamingCtrlViewModel.STATE_FRAME_LOST)
                    .setResult(frameError));
            handleLostFrame(reason, frameError);
        }

        @Override
        public void onStopTransfer(int reason, boolean isFinish, List<PeripheralResult> results) {
            int code = null == results || results.isEmpty() ? isFinish ? WatchError.ERR_NONE : -1 : StreamingCtrlCmd.code2Error(results.get(0).getCode()); //只有一个设备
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
            if (!BluetoothUtil.deviceEquals(PushStreamingViewModel.this.device, device)) return;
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
            if (!BluetoothUtil.deviceEquals(PushStreamingViewModel.this.device, device)) return;
            if (!UuidUtil.equalUUID(WatchApplication.UUID_SPP_STREAMING, sppUUID)) return;
            if (null != dataListener) {
                dataListener.onStreamingData(device, data);
            }
        }

        @Override
        public void onSppChannelStatus(BluetoothDevice device, UUID sppUUID, int status) {
            if (!BluetoothUtil.deviceEquals(PushStreamingViewModel.this.device, device)) return;
            if (!UuidUtil.equalUUID(WatchApplication.UUID_SPP_STREAMING, sppUUID)) return;
            JL_Log.i(tag, "onSppChannelStatus", "streaming spp status : "
                    + BluetoothUtil.printConnectionState(status));
            if (status == BluetoothConstant.CONNECT_STATE_DISCONNECT
                    && (isStreamPushing() || isCameraStreaming())) {
                // 流媒体 SPP 是独立通道，BLE 与 SPP 默认不共存：通道断开后没有可用的数据链路；
                // 设备级连接回调也可能因 SDK 先移除设备记录而丢失，必须在这里主动收口
                JL_Log.w(tag, "onSppChannelStatus", "streaming spp disconnected, stop push streaming.");
                callbackPushStreamingStop("onSppChannelStatus", new BaseError(WatchError.ERR_OP_FAILED,
                        "Streaming SPP disconnected."));
            }
        }
    };

    /**
     * 摄像头帧快照：最新帧槽里保存的画面与朝向信息
     */
    private static class CameraFrame {
        private final YuvFrameProcessor.I420Frame frame;
        private final int rotationDegrees;
        private final boolean mirror;
        /**
         * 图像传感器采集时刻（纳秒，与 System.nanoTime() 同源），用于统计端到端延迟
         */
        private final long captureTimeNanos;

        private CameraFrame(@NonNull YuvFrameProcessor.I420Frame frame, int rotationDegrees, boolean mirror,
                            long captureTimeNanos) {
            this.frame = frame;
            this.rotationDegrees = rotationDegrees;
            this.mirror = mirror;
            this.captureTimeNanos = captureTimeNanos;
        }
    }
}
