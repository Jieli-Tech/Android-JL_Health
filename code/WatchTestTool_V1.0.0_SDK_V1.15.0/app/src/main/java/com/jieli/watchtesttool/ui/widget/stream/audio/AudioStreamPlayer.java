package com.jieli.watchtesttool.ui.widget.stream.audio;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;

import com.jieli.jl_rcsp.constant.WatchError;
import com.jieli.jl_rcsp.model.command.streaming.data.FrameData;
import com.jieli.jl_rcsp.model.command.streaming.transfer.MicParam;
import com.jieli.jl_rcsp.model.command.streaming.transfer.PeripheralParam;
import com.jieli.jl_rcsp.util.JL_Log;
import com.jieli.jl_rcsp.util.RcspUtil;

import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * AudioStreamPlayer
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/4/20
 * note: 音频流播放器
 */
public class AudioStreamPlayer {

    private static final String TAG = "AudioStreamPlayer";
    /**
     * 默认采样率 --- 16K
     */
    public static final int SAMPLE_RATE = 16000;
    /**
     * 默认声道数 --- 单声道
     */
    public static final int CHANNELS = AudioFormat.CHANNEL_OUT_MONO;
    /**
     * 默认音频格式 --- PCM_16Bit
     */
    public static final int AUDIO_FORMAT = AudioFormat.ENCODING_PCM_16BIT;

    private static final int MIN_BUFFER_SIZE = 2048;
    private static final long QUEUE_POLL_TIMEOUT_MS = 100;

    private final BlockingQueue<FrameData> audioQueue = new LinkedBlockingQueue<>();
    private final AtomicBoolean isPlaying = new AtomicBoolean(false);
    private final AtomicBoolean isRunning = new AtomicBoolean(false);

    private AudioTrack audioTrack;
    private Thread playThread;
    private final Handler uiHandler;

    private volatile OnAudioStreamCallback callback;

    public AudioStreamPlayer() {
        uiHandler = new Handler(Looper.getMainLooper());
    }

    public boolean isRunning() {
        return isRunning.get();
    }

    public boolean isPlaying() {
        return isPlaying.get();
    }

    public void start(OnAudioStreamCallback callback) {
        if (isRunning()) {
            JL_Log.i(TAG, "start", "Player is already running");
            return;
        }
        this.callback = callback;
        onStart();
    }

    public void stop() {
        if (!isRunning()) {
            JL_Log.i(TAG, "stop", "Player is not running");
            return;
        }
        isRunning.set(false);
        isPlaying.set(false);

        audioQueue.clear();
        if (playThread != null) {
            playThread.interrupt();
            try {
                playThread.join(1000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                JL_Log.e(TAG, "stop", "Play thread join interrupted");
            }
            playThread = null;
        }
        releaseAudioTrack();
        onStop("stop", WatchError.ERR_NONE, WatchError.getErrorDesc(WatchError.ERR_NONE));
    }

    /**
     * 接收音频帧数据
     *
     * @param frame 包含PCM数据和时间戳的音频帧
     */
    public void onAudioFrameReceived(FrameData frame) {
        if (frame == null || !frame.isAudioFrame() || frame.getData() == null) {
            JL_Log.w(TAG, "onAudioFrameReceived", "Invalid frame data");
            return;
        }

        if (!isRunning()) {
            JL_Log.w(TAG, "onAudioFrameReceived", "Player is not running, frame seq: " + frame.getSeq());
            return;
        }

        try {
            audioQueue.put(frame);
            if (!isPlaying()) {
                initAudioTrack(frame);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            JL_Log.w(TAG, "onAudioFrameReceived", "Audio queue put interrupted, frame seq: " + frame.getSeq());
        }
    }

    public void pause() {
        if (!isPlaying()) {
            return;
        }
        isPlaying.set(false);
        if (audioTrack != null) {
            try {
                audioTrack.pause();
                JL_Log.d(TAG, "pause", "Audio track paused");
            } catch (Exception e) {
                JL_Log.e(TAG, "pause", "Error pausing audio track: " + e.getMessage());
            }
        }
    }

    public void resume() {
        if (isPlaying.get() || !isRunning.get()) {
            return;
        }
        isPlaying.set(true);
        if (audioTrack != null) {
            try {
                audioTrack.play();
                JL_Log.d(TAG, "resume", "Audio track resumed");
            } catch (Exception e) {
                JL_Log.e(TAG, "resume", "Error resuming audio track: " + e.getMessage());
                isPlaying.set(false);
            }
        }
    }

    public void reset() {
        audioQueue.clear();
        JL_Log.d(TAG, "reset", "Audio queue cleared");
    }

    public void release() {
        stop();
        uiHandler.removeCallbacksAndMessages(null);
        callback = null;
    }

    private void initAudioTrack(@NonNull FrameData audioFrame) {
        if (audioTrack != null) {
            return;
        }
        int sampleRate = SAMPLE_RATE;
        int channels = CHANNELS;
        int format = AUDIO_FORMAT;

        PeripheralParam param = audioFrame.getPeripheral();
        if (param instanceof MicParam) {
            MicParam micParam = (MicParam) param;
            if (micParam.getSampleRate() > 0) {
                sampleRate = micParam.getSampleRate();
            }
        }
        createAudioTrack(sampleRate, channels, format);
        if (null == audioTrack) {
            onStop("initAudioTrack", WatchError.ERR_OP_FAILED, "AudioTrack initialization failed.");
            return;
        }
        try {
            audioTrack.play();
            isPlaying.set(true);
            JL_Log.d(TAG, "initAudioTrack", "AudioTrack started, sampleRate: " + sampleRate);
        } catch (Exception e) {
            onStop("initAudioTrack", WatchError.ERR_OP_FAILED, "Error starting audio track: " + e.getMessage());
            return;
        }

        playThread = new Thread(this::playLoop, "AudioPlayThread");
        playThread.start();
    }

    private void createAudioTrack(int sampleRate, int channels, int format) {
        int bufferSize = Math.max(AudioTrack.getMinBufferSize(sampleRate, channels, format),
                MIN_BUFFER_SIZE) * 2;

        try {
            AudioAttributes audioAttributes = new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build();

            AudioFormat audioFormat = new AudioFormat.Builder()
                    .setSampleRate(sampleRate)
                    .setChannelMask(channels)
                    .setEncoding(format)
                    .build();

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                audioTrack = new AudioTrack.Builder()
                        .setAudioAttributes(audioAttributes)
                        .setAudioFormat(audioFormat)
                        .setBufferSizeInBytes(bufferSize)
                        .setTransferMode(AudioTrack.MODE_STREAM)
                        .build();
            } else {
                audioTrack = new AudioTrack(audioAttributes, audioFormat, bufferSize,
                        AudioTrack.MODE_STREAM, AudioManager.AUDIO_SESSION_ID_GENERATE);
            }

            if (audioTrack.getState() != AudioTrack.STATE_INITIALIZED) {
                JL_Log.e(TAG, "createAudioTrack", "AudioTrack state not initialized");
                audioTrack.release();
                audioTrack = null;
            }
        } catch (Exception e) {
            JL_Log.e(TAG, "createAudioTrack", "Error creating AudioTrack: " + e.getMessage());
            audioTrack = null;
        }
    }

    private void releaseAudioTrack() {
        if (audioTrack != null) {
            try {
                audioTrack.stop();
                audioTrack.release();
                JL_Log.i(TAG, "releaseAudioTrack", "AudioTrack released");
            } catch (Exception e) {
                JL_Log.e(TAG, "releaseAudioTrack", "Error releasing audio track: " + e.getMessage());
            } finally {
                audioTrack = null;
            }
        }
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

    private void onStart() {
        if (!isRunning()) {
            isRunning.set(true);
        }
        final OnAudioStreamCallback streamCallback = callback;
        if (null == streamCallback) return;
        runInMainThread(streamCallback::onStart);
    }

    private void onReceivedAudioStreaming(FrameData frameData) {
        if (!isRunning()) return;
        final OnAudioStreamCallback streamCallback = callback;
        if (null == streamCallback) return;
        streamCallback.onReceivedAudioStreaming(frameData);
    }

    private void onStop(String method, int code, String message) {
        if (isRunning()) {
            isRunning.set(false);
        }
        String log = RcspUtil.formatString("(%s) ---> code : %s, %s", method, RcspUtil.formatInt(code), message);
        if (code == WatchError.ERR_NONE) {
            JL_Log.i(TAG, "onStop", log);
        } else {
            JL_Log.e(TAG, "onStop", log);
        }
        final OnAudioStreamCallback streamCallback = callback;
        if (null == streamCallback) return;
        runInMainThread(() -> streamCallback.onStop(code, message));
        this.callback = null;
    }

    /**
     * 播放循环
     */
    private void playLoop() {
        JL_Log.d(TAG, "playLoop", "Play loop started");
        while (isRunning()) {
            try {
                FrameData frameData = audioQueue.poll(QUEUE_POLL_TIMEOUT_MS, TimeUnit.MILLISECONDS);
                if (null == frameData) {
                    continue;
                }
                if (!isPlaying()) {
                    continue;
                }
                if (audioTrack == null) {
                    JL_Log.w(TAG, "playLoop", "AudioTrack is null");
                    continue;
                }
                byte[] audioData = frameData.getData();
                if (audioData == null || audioData.length == 0) {
                    JL_Log.w(TAG, "playLoop", "Empty audio data, frame seq: " + frameData.getSeq());
                    continue;
                }
                int writeResult = audioTrack.write(audioData, 0, audioData.length);
                if (writeResult < 0) {
                    JL_Log.e(TAG, "playLoop", "AudioTrack write error: " + writeResult);
                    continue;
                }
                onReceivedAudioStreaming(frameData);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                JL_Log.i(TAG, "playLoop", "Play loop interrupted");
                break;
            } catch (Exception e) {
                onStop("playLoop", WatchError.ERR_IO_EXCEPTION, "Error playing audio. " + e.getMessage());
                break;
            }
        }
        JL_Log.i(TAG, "playLoop", "Play loop ended");
    }
}