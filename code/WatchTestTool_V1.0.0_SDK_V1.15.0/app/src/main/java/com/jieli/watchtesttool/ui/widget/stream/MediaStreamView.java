package com.jieli.watchtesttool.ui.widget.stream;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.util.AttributeSet;
import android.view.SurfaceHolder;
import android.view.SurfaceView;

import androidx.annotation.NonNull;

import com.jieli.jl_rcsp.constant.RcspConstant;
import com.jieli.jl_rcsp.constant.WatchError;
import com.jieli.jl_rcsp.model.command.streaming.data.FrameData;
import com.jieli.jl_rcsp.model.command.streaming.transfer.CameraParam;
import com.jieli.jl_rcsp.model.command.streaming.transfer.MicParam;
import com.jieli.jl_rcsp.model.command.streaming.transfer.PeripheralParam;
import com.jieli.jl_rcsp.util.JL_Log;
import com.jieli.jl_rcsp.util.RcspUtil;
import com.jieli.watchtesttool.ui.widget.stream.audio.AudioStreamPlayer;
import com.jieli.watchtesttool.ui.widget.stream.audio.OnAudioStreamCallback;
import com.jieli.watchtesttool.ui.widget.stream.decoder.H264Decoder;
import com.jieli.watchtesttool.ui.widget.stream.decoder.IStreamingDecoder;
import com.jieli.watchtesttool.ui.widget.stream.decoder.JpegDecoder;
import com.jieli.watchtesttool.ui.widget.stream.decoder.OnDecoderListener;
import com.jieli.watchtesttool.ui.widget.stream.recorder.AviRecorder;
import com.jieli.watchtesttool.ui.widget.stream.recorder.OnRecordListener;
import com.jieli.watchtesttool.ui.widget.stream.tool.FrameRateInfo;
import com.jieli.watchtesttool.ui.widget.stream.tool.StreamStatistics;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * MediaStreamView
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/4/29
 * note: 媒体流播放控件
 */
public class MediaStreamView extends SurfaceView implements SurfaceHolder.Callback {

    private static final String TAG = "MediaStreamView";

    private static final long FRAME_RATE_CALLBACK_INTERVAL = 1000;

    public static boolean isJpegHeader(byte[] data) {
        if (null == data || data.length < 2) return false;
        return (data[0] & 0xFF) == 0xFF && (data[1] & 0xFF) == 0xD8;
    }

    public static boolean isH264Nalu(byte[] data) {
        if (null == data || data.length < 4) return false;
        int startCode = ((data[0] & 0xFF) << 24) |
                ((data[1] & 0xFF) << 16) |
                ((data[2] & 0xFF) << 8) |
                (data[3] & 0xFF);
        return startCode == 0x00000001;
    }


    public interface OnFrameCallback {
        /**
         * 回调解码的图片(子线程)
         * <p>
         * 1. 如果返回true，则使用Bitmap数据，自行处理Bitmap回收问题<br/>
         * 2. 如果返回false，则控件自行处理Bitmap回收问题<br/>
         * 3. 该回调处于子线程，需要调度到主线程进行UI操作
         * </p>
         *
         * @param frame  FrameData 帧数据
         * @param bitmap Bitmap 解码后的图片
         * @return 是否使用Bitmap数据
         */
        boolean onFrameDecoded(FrameData frame, Bitmap bitmap);

        /**
         * 回调解码错误(主线程)
         *
         * @param frame   FrameData 帧数据
         * @param code    int 原因码
         * @param message String 错误信息
         */
        void onDecodeError(FrameData frame, int code, String message);

        /**
         * 回调帧同步信息(主线程)
         *
         * @param videoTimestamp long 视频帧时间戳
         * @param audioTimestamp long 音频帧时间戳
         */
        void onFrameSync(long videoTimestamp, long audioTimestamp);

        /**
         * 回调帧率统计信息(主线程)
         *
         * @param info 帧率统计信息
         */
        void onFrameRateInfo(FrameRateInfo info);

        /**
         * 回调播放模式切换信息(主线程)
         *
         * @param mode PlaybackMode 播放模式
         */
        void onPlaybackModeChanged(PlaybackMode mode);

        /**
         * 回调播放状态切换信息(主线程)
         *
         * @param state PlaybackState 播放状态
         */
        void onStateChanged(PlaybackState state);
    }

    public enum PlaybackMode {
        /**
         * 音视频同步模式
         */
        SYNC_MODE,
        /**
         * 非音视频同步模式
         */
        NO_SYNC_MODE
    }

    public enum PlaybackState {

        /**
         * 停止状态
         */
        STOPPED(0),
        /**
         * 准备状态/等待数据
         */
        PREPARING(1),
        /**
         * 播放状态
         */
        PLAYING(2),
        /**
         * 暂停状态
         */
        PAUSED(3);

        private final int value;

        PlaybackState(int value) {
            this.value = value;
        }

        public int getValue() {
            return value;
        }

        public static PlaybackState getByValue(int value) {
            for (PlaybackState state : values()) {
                if (state.getValue() == value) {
                    return state;
                }
            }
            return null;
        }
    }

    private final AtomicBoolean isRunning = new AtomicBoolean(false);
    private final AtomicBoolean surfaceReady = new AtomicBoolean(false);

    private final AtomicLong latestAudioTimestamp = new AtomicLong(-1);
    private final AtomicLong latestVideoTimestamp = new AtomicLong(-1);
    private final AtomicLong lastRenderTime = new AtomicLong(-1);
    private final AtomicLong lastVideoTimestamp = new AtomicLong(-1);

    private final AtomicBoolean isProcessingScheduled = new AtomicBoolean(false);

    private final List<FrameData> videoFrameBuffer = new ArrayList<>();
    private final List<FrameData> audioFrameBuffer = new ArrayList<>();
    private final Object bufferLock = new Object();

    private HandlerThread renderThread;
    private Handler renderHandler;
    private Handler uiHandler;
    private OnFrameCallback frameCallback;

    /**
     * 音频流播放器
     */
    @NonNull
    private AudioStreamPlayer audioPlayer;
    /**
     * AVI录像器
     */
    private AviRecorder aviRecorder;

    /**
     * 控件宽度
     */
    private int viewWidth;
    /**
     * 控件高度
     */
    private int viewHeight;

    private final AtomicInteger videoFps = new AtomicInteger(25);
    private final AtomicInteger videoSyncThreshold = new AtomicInteger(3);
    /**
     * 当前播放模式
     */
    private volatile PlaybackMode currentMode = PlaybackMode.NO_SYNC_MODE;
    /**
     * 当前播放状态
     */
    private volatile PlaybackState currentState = PlaybackState.STOPPED;

    private long lastFrameRateCallbackTime = 0;

    /**
     * 是否显示统计数据
     */
    private boolean isShowFrameRateInfo = false;


    /**
     * 流媒体解码器
     */
    private volatile IStreamingDecoder streamingDecoder;

    /**
     * 流媒体统计信息
     */
    @NonNull
    private StreamStatistics statistics;


    public MediaStreamView(Context context) {
        this(context, null);
    }

    public MediaStreamView(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public MediaStreamView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        getHolder().addCallback(this);
        setZOrderOnTop(false);
        uiHandler = new Handler(Looper.getMainLooper());
        audioPlayer = new AudioStreamPlayer();
        statistics = new StreamStatistics();
    }

    @Override
    public void surfaceCreated(@NonNull SurfaceHolder holder) {
        surfaceReady.set(true);
        startRendering();
        audioPlayer.start(new OnAudioStreamCallback() {
            @Override
            public void onStart() {

            }

            @Override
            public void onReceivedAudioStreaming(FrameData frameData) {

            }

            @Override
            public void onStop(int code, String message) {

            }
        });
    }

    @Override
    public void surfaceChanged(@NonNull SurfaceHolder holder, int format, int width, int height) {
        this.viewWidth = width;
        this.viewHeight = height;
    }

    @Override
    public void surfaceDestroyed(@NonNull SurfaceHolder holder) {
        surfaceReady.set(false);
        stopRendering();
        audioPlayer.stop();
    }

    /**
     * 设置帧数据回调
     *
     * @param callback 帧数据回调
     */
    public void setOnFrameCallback(OnFrameCallback callback) {
        this.frameCallback = callback;
        runInMainThread(() -> {
            if (frameCallback != null) {
                frameCallback.onPlaybackModeChanged(currentMode);
                frameCallback.onStateChanged(currentState);
            }
        });
    }

    /**
     * 获取当前播放模式
     *
     * @return 当前播放模式
     */
    public PlaybackMode getPlaybackMode() {
        return currentMode;
    }

    /**
     * 获取当前播放状态
     *
     * @return 当前播放状态
     */
    public PlaybackState getPlaybackState() {
        return currentState;
    }

    public long getLatestAudioTimestamp() {
        return latestAudioTimestamp.get();
    }

    public long getLatestVideoTimestamp() {
        return latestVideoTimestamp.get();
    }

    /**
     * 获取流媒体统计信息
     *
     * @return StreamStatistics
     */
    @NonNull
    public StreamStatistics getStatistics() {
        return statistics;
    }

    /**
     * 是否显示统计数据
     *
     * @return 结果
     */
    public boolean isShowFrameRateInfo() {
        return isShowFrameRateInfo;
    }

    /**
     * 设置是否显示统计数据
     *
     * @param showFrameRateInfo 是否显示统计数据
     */
    public void setShowFrameRateInfo(boolean showFrameRateInfo) {
        isShowFrameRateInfo = showFrameRateInfo;
    }

    /**
     * 处理通用帧数据
     *
     * @param frame 帧数据
     */
    public void onFrameReceived(FrameData frame) {
        if (frame == null) {
            return;
        }
        JL_Log.d(TAG, "onFrameReceived", "isVideoFrame : " + frame.isVideoFrame()
                + ", isAudioFrame: " + frame.isAudioFrame()
                + ", seq : " + RcspUtil.formatInt(frame.getSeq()));
        updateStatistics(frame);

        if (frame.isVideoFrame()) {
            onVideoFrameReceived(frame);
        } else if (frame.isAudioFrame()) {
            onAudioFrameReceived(frame);
        }
    }

    /**
     * 重置同步状态和缓冲队列
     */
    public void resetSync() {
        uiHandler.removeCallbacksAndMessages(null);
        synchronized (bufferLock) {
            latestAudioTimestamp.set(-1);
            latestVideoTimestamp.set(-1);
            lastRenderTime.set(-1);
            lastVideoTimestamp.set(-1);
            videoFrameBuffer.clear();
            audioFrameBuffer.clear();
            switchPlaybackMode("resetSync", PlaybackMode.NO_SYNC_MODE);
            switchPlaybackState("resetSync", PlaybackState.STOPPED);
        }
        audioPlayer.reset();
        releaseStreamingDecoder();
        statistics.reset();
    }

    /**
     * 释放资源
     */
    public void release() {
        uiHandler.removeCallbacksAndMessages(null);
        stopRendering();
        releaseStreamingDecoder();
        audioPlayer.release();
        if (aviRecorder != null) {
            aviRecorder.release();
            aviRecorder = null;
        }
    }

    /**
     * 是否正在录像
     *
     * @return 结果
     */
    public boolean isRecording() {
        return aviRecorder != null && aviRecorder.isRecording();
    }

    /**
     * 获取录像总帧数
     *
     * @return 帧数
     */
    public int getFrameCount() {
        return aviRecorder != null ? aviRecorder.getFrameCount() : 0;
    }

    /**
     * 开始录像
     *
     * @param listener 录像监听器
     * @return 操作结果
     */
    public boolean startRecording(OnRecordListener listener) {
        if (null == aviRecorder) {
            aviRecorder = new AviRecorder(getContext());
        }
        return aviRecorder.startRecording(listener);
    }

    /**
     * 停止录像
     *
     * @return 操作结果
     */
    public boolean stopRecording() {
        return aviRecorder != null && aviRecorder.stopRecording();
    }

    private void runInMainThread(Runnable runnable) {
        if (null == runnable) return;
        boolean isInMainThread = Thread.currentThread() == Looper.getMainLooper().getThread();
        if (isInMainThread) {
            runnable.run();
            return;
        }
        uiHandler.post(runnable);
    }

    private boolean callbackFrameDecoded(FrameData frameData, Bitmap bitmap) {
        final OnFrameCallback callback = frameCallback;
        if (null == callback) return false;
        return callback.onFrameDecoded(frameData, bitmap);
    }

    private void callbackDecodeError(FrameData frameData, int code, String message) {
        final OnFrameCallback callback = frameCallback;
        if (null == callback) return;
        runInMainThread(() -> callback.onDecodeError(frameData, code, message));
    }

    private void callbackFrameSync(long syncVideoTs, long syncAudioTs) {
        final OnFrameCallback callback = frameCallback;
        if (null == callback) return;
        runInMainThread(() -> callback.onFrameSync(syncVideoTs, syncAudioTs));
    }

    private void switchPlaybackMode(String method, PlaybackMode mode) {
        if (currentMode != mode) {
            currentMode = mode;
            JL_Log.d(TAG, "switchPlaybackMode", RcspUtil.formatString("(%s) ---> Switching to %s.", method, mode));
            final OnFrameCallback callback = frameCallback;
            if (null == callback) return;
            runInMainThread(() -> callback.onPlaybackModeChanged(mode));
        }
    }

    private void switchPlaybackState(String method, PlaybackState state) {
        if (currentState == state) return;
        currentState = state;
        JL_Log.d(TAG, "switchPlaybackState", RcspUtil.formatString("(%s) ---> Switching to %s.", method, state));
        final OnFrameCallback callback = frameCallback;
        if (null == callback) return;
        runInMainThread(() -> callback.onStateChanged(state));
    }

    private void startRendering() {
        renderThread = new HandlerThread("MediaRenderThread");
        renderThread.start();
        renderHandler = new Handler(renderThread.getLooper());
        isRunning.set(true);
    }

    private void stopRendering() {
        isRunning.set(false);
        synchronized (bufferLock) {
            bufferLock.notifyAll();
        }
        if (renderThread != null) {
            renderThread.quitSafely();
            renderThread = null;
        }
        synchronized (bufferLock) {
            videoFrameBuffer.clear();
            audioFrameBuffer.clear();
        }
    }

    private void updateStatistics(FrameData frame) {

        int frameSize = frame.getData() != null ? frame.getData().length : 0;
        long timestamp = frame.getTimestamp();

        if (frame.isVideoFrame()) {
            statistics.recordVideoFrame(frameSize, timestamp);

            PeripheralParam param = frame.getPeripheral();
            if (param instanceof CameraParam) {
                CameraParam cameraParam = (CameraParam) param;
                statistics.setVideoResolution(cameraParam.getWidth(), cameraParam.getHeight());
                statistics.setVideoFps(cameraParam.getFps());
            }
        } else if (frame.isAudioFrame()) {
            statistics.recordAudioFrame(frameSize, timestamp);

            PeripheralParam param = frame.getPeripheral();
            if (param instanceof MicParam) {
                MicParam micParam = (MicParam) param;
                statistics.setAudioSampleRate(micParam.getSampleRate());
            }
        }
    }

    /**
     * 处理接收到的音频帧
     *
     * @param frame 音频帧数据
     */
    private void onAudioFrameReceived(FrameData frame) {
        if (frame == null || !frame.isAudioFrame() || frame.getData() == null) {
            return;
        }

        long audioTs = frame.getTimestamp();

        synchronized (bufferLock) {
            audioFrameBuffer.add(frame);
            latestAudioTimestamp.set(audioTs);
        }

        triggerFrameProcessing();
    }

    /**
     * 处理接收到的视频帧
     *
     * @param frame 视频帧数据
     */
    private void onVideoFrameReceived(FrameData frame) {
        if (frame == null || !frame.isVideoFrame() || frame.getData() == null) {
            return;
        }

        if (!surfaceReady.get()) {
            return;
        }

        if (null == streamingDecoder) {
            initStreamingDecoder(frame);
        }

        if (null == streamingDecoder) {
            //初始化失败
            callbackDecodeError(frame, WatchError.ERR_FUNC_NOT_SUPPORT, "Unsupported encoding formats.");
            return;
        }

        PeripheralParam param = frame.getPeripheral();
        if (param instanceof CameraParam) {
            CameraParam cameraParam = (CameraParam) param;
            int fps = cameraParam.getFps();
            videoFps.set(fps > 0 ? fps : 25);
            videoSyncThreshold.set(Math.max(fps / 3, 2));
        }

        statistics.recordFrameReceived();

        synchronized (bufferLock) {
            videoFrameBuffer.add(frame);
            if (aviRecorder != null && aviRecorder.isRecording()) {
                aviRecorder.writeFrameData(frame);
            }
        }

        triggerFrameProcessing();
    }

    private int detectCodec(@NonNull FrameData frame) {
        PeripheralParam param = frame.getPeripheral();
        if (param instanceof CameraParam) {
            CameraParam cameraParam = (CameraParam) param;
            return cameraParam.getCodec();
        }

        if (frame.isVideoFrame()) {
            byte[] data = frame.getData();
            if (isJpegHeader(data)) {
                return RcspConstant.VIDEO_TYPE_JPEG;
            } else if (isH264Nalu(data)) {
                return RcspConstant.VIDEO_TYPE_H264;
            }
        }

        return -1;
    }

    private void initStreamingDecoder(@NonNull FrameData frameData) {
        int codec = detectCodec(frameData);
        JL_Log.i(TAG, "initDecoder", "Initialize decoder for codec: " + codec);
        statistics.setCurrentCodec(codec);
        if (codec == RcspConstant.VIDEO_TYPE_JPEG) {
            streamingDecoder = new JpegDecoder();
        } else if (codec == RcspConstant.VIDEO_TYPE_H264) {
            streamingDecoder = new H264Decoder();
        } else {
            JL_Log.e(TAG, "initDecoder", "Unknown codec : " + codec);
        }

        if (streamingDecoder != null) {
            streamingDecoder.setViewSize(viewWidth, viewHeight);
            streamingDecoder.start(new OnDecoderListener() {
                @Override
                public void onDecoderStart(int codec) {
                    JL_Log.d(TAG, "onDecoderStart", RcspConstant.printVideoType(codec) + " Decoder started.");
                }

                @Override
                public boolean onFrameDecoded(FrameData frame, Bitmap bitmap) {
                    if (bitmap == null) {
                        return false;
                    }
                    long startTime = System.currentTimeMillis();
                    boolean rendered = renderBitmap(frame, bitmap);
                    long renderTime = System.currentTimeMillis() - startTime;
                    statistics.setRenderTime((int) renderTime);
                    if (rendered) {
                        statistics.recordFrameRendered();
                    }
                    return callbackFrameDecoded(frame, bitmap);
                }

                @Override
                public void onDecodeError(FrameData frame, int code, String message) {
                    callbackDecodeError(frame, code, message);
                }

                @Override
                public void onDecoderStop(int codec, int code, String message) {
                    JL_Log.d(TAG, "onDecoderStop", RcspConstant.printVideoType(codec) + " Decoder stopped.");

                }
            });
        }
    }

    private void releaseStreamingDecoder() {
        if (streamingDecoder != null) {
            streamingDecoder.release();
            streamingDecoder = null;
        }
    }

    private void triggerFrameProcessing() {
        if (isProcessingScheduled.compareAndSet(false, true)) {
            renderHandler.post(() -> {
                try {
                    processFrame();
                } finally {
                    isProcessingScheduled.set(false);
                }
            });
        }
    }

    /**
     * 处理视频帧
     * 检查是否需要切换同步模式
     */
    private void processFrame() {
        if (!isRunning.get() || !surfaceReady.get()) {
            return;
        }

        PlaybackMode mode;
        int videoBufferSize;
        int syncThreshold;

        synchronized (bufferLock) {
            mode = currentMode;
            videoBufferSize = videoFrameBuffer.size();
            syncThreshold = videoSyncThreshold.get();
        }
        if (mode == PlaybackMode.SYNC_MODE) {
            if (videoBufferSize < syncThreshold) {
                switchPlaybackState("processVideoFrame", PlaybackState.PREPARING);
            }
            processSyncWithAudio();
        } else {
            switchToNoSyncMode();
        }
    }

    /**
     * 切换到非同步模式
     */
    private void switchToNoSyncMode() {
        switchPlaybackMode("switchToNoSyncMode", PlaybackMode.NO_SYNC_MODE);
        processNoSyncMode();
    }

    /**
     * 处理音视频同步模式
     */
    private void processSyncWithAudio() {
        if (!isRunning.get() || !surfaceReady.get()) {
            return;
        }

        FrameData audioFrame = null;
        List<FrameData> matchedFrames = null;
        boolean shouldSwitchToNoSync = false;
        int audioFrameIndex;

        synchronized (bufferLock) {
            if (videoFrameBuffer.isEmpty()) {
                return;
            }

            if (audioFrameBuffer.isEmpty()) {
                if (videoFrameBuffer.size() >= videoSyncThreshold.get()) {
                    shouldSwitchToNoSync = true;
                }
            } else {
                for (int i = 0; i < audioFrameBuffer.size(); i++) {
                    FrameData currentAudio = audioFrameBuffer.get(i);
                    List<FrameData> frames = findVideoFramesForAudio(currentAudio);

                    if (!frames.isEmpty()) {
                        audioFrame = currentAudio;
                        matchedFrames = frames;
                        audioFrameIndex = i;

                        if (audioFrameIndex > 0) { // 删除旧的音频帧
                            audioFrameBuffer.subList(0, audioFrameIndex).clear();
                            JL_Log.d(TAG, "processSyncWithAudio", "Cleared " + audioFrameIndex + " old audio frames");
                        }

                        if (!matchedFrames.isEmpty()) { // 删除旧的视频帧
                            int firstMatchIndex = videoFrameBuffer.indexOf(matchedFrames.get(0));
                            if (firstMatchIndex > 0) {
                                videoFrameBuffer.subList(0, firstMatchIndex).clear();
                                statistics.recordFrameDropped(firstMatchIndex);
                                JL_Log.d(TAG, "processSyncWithAudio", "Cleared " + firstMatchIndex + " old video frames");
                            }
                        }

                        break;
                    }
                }

                if (matchedFrames == null || matchedFrames.isEmpty()) {
                    // 缓存视频帧数大于阈值，切换到非同步模式
                    if (videoFrameBuffer.size() >= videoSyncThreshold.get()) {
                        shouldSwitchToNoSync = true;
                    }
                }
            }
        }
        if (shouldSwitchToNoSync) {
            switchToNoSyncMode();
            return;
        }
        if (matchedFrames != null && !matchedFrames.isEmpty()) {
            playVideoFramesWithAudio(matchedFrames, audioFrame);
        }
    }

    /**
     * 计算音频帧持续时间
     *
     * @param audioFrame 音频帧
     * @return 持续时间(毫秒)
     */
    private long calculateAudioDuration(@NonNull FrameData audioFrame) {
        byte[] data = audioFrame.getData();
        if (data == null) return 0;

        int sampleRate = AudioStreamPlayer.SAMPLE_RATE;
        PeripheralParam param = audioFrame.getPeripheral();
        if (param instanceof MicParam) {
            MicParam micParam = (MicParam) param;
            if (micParam.getSampleRate() > 0) {
                sampleRate = micParam.getSampleRate();
            }
        }

        int bytesPerSample = AudioStreamPlayer.AUDIO_FORMAT * AudioStreamPlayer.CHANNELS;
        int samples = data.length / bytesPerSample;
        return (long) ((samples * 1000.0) / sampleRate);
    }

    /**
     * 查找与音频帧匹配的视频帧
     *
     * @param audioFrame 音频帧
     * @return 匹配的视频帧列表
     */
    private List<FrameData> findVideoFramesForAudio(FrameData audioFrame) {
        long audioTs = audioFrame.getTimestamp();
        long duration = calculateAudioDuration(audioFrame);
        long endTs = audioTs + duration;

        List<FrameData> matchedFrames = new ArrayList<>();
        for (FrameData videoFrame : videoFrameBuffer) {
            long videoTs = videoFrame.getTimestamp();
            if (videoTs > endTs) {
                break;
            }
            if (videoTs >= audioTs) {
                matchedFrames.add(videoFrame);
            }
        }
        return matchedFrames;
    }

    /**
     * 播放与音频帧匹配的视频帧
     *
     * @param videoFrames 视频帧列表
     * @param audioFrame  音频帧
     */
    private void playVideoFramesWithAudio(List<FrameData> videoFrames, FrameData audioFrame) {
        synchronized (bufferLock) {
            switchPlaybackMode("playVideoFramesWithAudio", PlaybackMode.SYNC_MODE);

            if (!videoFrames.isEmpty()) {
                // 从缓冲区中移除已匹配的视频帧
                for (FrameData frame : videoFrames) {
                    videoFrameBuffer.remove(frame);
                }
            }

            // 移除已处理的音频帧
            audioFrameBuffer.remove(audioFrame);
            audioPlayer.onAudioFrameReceived(audioFrame);
        }

        if (!videoFrames.isEmpty()) {
            long audioDuration = calculateAudioDuration(audioFrame);
            // 计算帧间隔，如果只有一帧则间隔为0
            long frameInterval = videoFrames.size() > 1 ? audioDuration / (videoFrames.size() - 1) : 0;

            final long syncVideoTs = videoFrames.get(0).getTimestamp();
            final long syncAudioTs = audioFrame.getTimestamp();
            // 回调同步状态
            callbackFrameSync(syncVideoTs, syncAudioTs);

            boolean interrupted = false;
            for (int i = 0; i < videoFrames.size(); i++) {
                FrameData frame = videoFrames.get(i);
                long videoTs = frame.getTimestamp();

                // 除了第一帧，其他帧根据计算出的间隔进行延时播放，以保持与音频同步
                if (i > 0 && frameInterval > 0) {
                    try {
//                        JL_Log.d(TAG, "playVideoFramesWithAudio", "frameInterval : " + frameInterval);
                        Thread.sleep(frameInterval);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        interrupted = true;
                        break; // 中断时退出循环
                    }
                }

                renderFrame(frame);
                lastVideoTimestamp.set(videoTs);
                lastRenderTime.set(System.currentTimeMillis());
                latestVideoTimestamp.set(videoTs);
            }

            if (interrupted) {
                JL_Log.w(TAG, "playVideoFramesWithAudio", "Playback interrupted, remaining frames skipped");
            }
        }
    }

    /**
     * 处理非同步模式
     */
    private void processNoSyncMode() {
        if (!isRunning.get() || !surfaceReady.get()) {
            return;
        }

        FrameData frame;
        long videoTs;
        List<FrameData> droppedFrames;

        synchronized (bufferLock) {
            if (videoFrameBuffer.isEmpty()) {
                return;
            }

            int lastIndex = videoFrameBuffer.size() - 1;
            frame = videoFrameBuffer.remove(lastIndex);
            droppedFrames = new ArrayList<>(videoFrameBuffer);
            videoFrameBuffer.clear();
            videoTs = frame.getTimestamp();
        }

        if (!droppedFrames.isEmpty()) {
            for (FrameData droppedFrame : droppedFrames) {
                JL_Log.i(TAG, "processNoSyncMode", RcspUtil.formatString("Dropped frame(seq=%d, ts=%s)",
                        droppedFrame.getSeq(), RcspUtil.formatTime(droppedFrame.getTimestamp())));
            }
        }

        renderFrame(frame);
        lastVideoTimestamp.set(videoTs);
        lastRenderTime.set(System.currentTimeMillis());
        latestVideoTimestamp.set(videoTs);
    }

    private void renderFrame(FrameData frame) {
        if (null == streamingDecoder) {
            JL_Log.w(TAG, "renderFrame", "Decoder not initialized");
            return;
        }
        long startTime = System.currentTimeMillis();
        boolean ret = streamingDecoder.writeFrame(frame);
        long decodeTime = System.currentTimeMillis() - startTime;
        if (ret) {
            switchPlaybackState("renderFrame", PlaybackState.PLAYING);

            notifyFrameRateInfo();
        }
        if (decodeTime > 50) {
            JL_Log.w(TAG, "renderFrame", RcspUtil.formatString("Frame(seq=%d) rendering slow: decode=%dms",
                    frame.getSeq(), decodeTime));
        }
    }

    private void notifyFrameRateInfo() {
        long now = System.currentTimeMillis();
        if (now - lastFrameRateCallbackTime >= FRAME_RATE_CALLBACK_INTERVAL) {
            lastFrameRateCallbackTime = now;

            final FrameRateInfo frameRateInfo = statistics.getFrameRateInfo();
            if (isShowFrameRateInfo && frameCallback != null) {
                final OnFrameCallback callback = frameCallback;
                runInMainThread(() -> callback.onFrameRateInfo(frameRateInfo));
            }
        }
    }

    private boolean renderBitmap(FrameData frameData, Bitmap bitmap) {
        if (!surfaceReady.get()) {
            return false;
        }
        if (bitmap == null || bitmap.isRecycled()) {
            JL_Log.w(TAG, "renderBitmap", "Bitmap is null or recycled");
            return false;
        }
        Canvas canvas = null;
        try {
            canvas = getHolder().lockCanvas();
            if (canvas != null) {
                int canvasWidth = canvas.getWidth();
                int canvasHeight = canvas.getHeight();
                int bitmapWidth = bitmap.getWidth();
                int bitmapHeight = bitmap.getHeight();

                if (canvasWidth <= 0 || canvasHeight <= 0 || bitmapWidth <= 0 || bitmapHeight <= 0) {
                    return false;
                }

//                canvas.drawColor(0xFF000000); // 黑色背景

                float canvasRatio = (float) canvasWidth / canvasHeight;
                float bitmapRatio = (float) bitmapWidth / bitmapHeight;

                Rect destRect = new Rect();

                if (bitmapRatio > canvasRatio) {
                    int destWidth = canvasWidth;
                    int destHeight = (int) (destWidth / bitmapRatio);
                    int top = (canvasHeight - destHeight) / 2;
                    destRect.set(0, top, destWidth, top + destHeight);
                } else {
                    int destHeight = canvasHeight;
                    int destWidth = (int) (destHeight * bitmapRatio);
                    int left = (canvasWidth - destWidth) / 2;
                    destRect.set(left, 0, left + destWidth, destHeight);
                }

                canvas.drawBitmap(bitmap, null, destRect, null);

                if (detectCodec(frameData) == RcspConstant.VIDEO_TYPE_JPEG) {
                    int seq = frameData.getSeq();
                    JL_Log.d(TAG, "renderBitmap", "Show bitmap(" + seq + ").");
                }
                return true;
            }
        } catch (Exception e) {
            JL_Log.e(TAG, "renderBitmap", "Render error. " + e.getMessage());
        } finally {
            if (canvas != null) {
                try {
                    getHolder().unlockCanvasAndPost(canvas);
                } catch (Exception e) {
                    JL_Log.e(TAG, "renderBitmap", "Unlock error. " + e.getMessage());
                }
            }
        }
        return false;
    }
}