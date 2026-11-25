package com.jieli.watchtesttool.ui.widget.stream.recorder;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;

import com.arthenica.ffmpegkit.FFmpegKit;
import com.arthenica.ffmpegkit.FFmpegSession;
import com.arthenica.ffmpegkit.ReturnCode;
import com.jieli.component.utils.FileUtil;
import com.jieli.jl_bt_ota.util.CommonUtil;
import com.jieli.jl_rcsp.constant.WatchConstant;
import com.jieli.jl_rcsp.constant.WatchError;
import com.jieli.jl_rcsp.model.command.streaming.data.FrameData;
import com.jieli.jl_rcsp.model.command.streaming.transfer.CameraParam;
import com.jieli.jl_rcsp.util.JL_Log;
import com.jieli.jl_rcsp.util.RcspUtil;
import com.jieli.watchtesttool.util.WatchTestConstant;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Locale;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * AviRecorder
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/5/21
 * note: AVI录制器
 */
public class AviRecorder {

    private static final String TAG = "AviRecorder";
    private static final int DEFAULT_FPS = 25;
    private static final int MAX_QUEUE_SIZE = 500;

    /**
     * 是否存储JPEG
     */
    private static final boolean IS_SAVE_JPEG = false;

    private static final SimpleDateFormat sdf = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US);

    private final Context context;
    private final AtomicBoolean isRecording = new AtomicBoolean(false);

    private FFmpegSession ffmpegSession;
    private FileOutputStream videoOutputStream;
    private String outputFilePath;

    private String outputDirPath;

    private int fps = DEFAULT_FPS;
    private int frameCount = 0;
    private long startTime = 0;

    private LinkedBlockingQueue<FrameData> frameQueue;
    private Thread writeThread;
    private final Object queueLock = new Object();

    private final Handler uiHandler;

    private OnRecordListener listener;

    public AviRecorder(@NonNull Context context) {
        this.context = context;
        uiHandler = new Handler(context.getMainLooper());
    }

    public boolean isRecording() {
        return isRecording.get();
    }

    public int getFrameCount() {
        return frameCount;
    }

    public boolean startRecording(OnRecordListener listener) {
        if (isRecording()) {
            JL_Log.w(TAG, "startRecording", "Already recording");
            return false;
        }
        try {
            this.listener = listener;
            createOutputStream();

            frameCount = 0;
            fps = DEFAULT_FPS;
            startTime = getCurrentTime();
            isRecording.set(true);
            synchronized (queueLock) {
                frameQueue = new LinkedBlockingQueue<>(MAX_QUEUE_SIZE);
                writeThread = new Thread(this::writeLoop, "AviRecorder-WriteThread");
                writeThread.start();
            }

            notifyRecordStart();
            JL_Log.d(TAG, "startRecording", "Recording started: " + outputFilePath);
            return true;
        } catch (IOException e) {
            stopRecording(WatchError.ERR_IO_EXCEPTION, "Failed to start recording: " + e.getMessage(), null);
            return false;
        }
    }

    public boolean writeFrameData(FrameData frameData) {
        if (!isRecording()) {
            return false;
        }
        if (null == frameData || !(frameData.getPeripheral() instanceof CameraParam)) {
            JL_Log.w(TAG, "writeFrameData", "Peripheral type inconsistency.");
            return false;
        }
        CameraParam cameraParam = (CameraParam) frameData.getPeripheral();
        //FIXME: 不是JPEG数据，暂不处理
        if (cameraParam.getCodec() != WatchConstant.VIDEO_TYPE_JPEG) {
            JL_Log.w(TAG, "writeFrameData", "Not JPEG encoding.");
            return false;
        }
        byte[] jpegData = frameData.getData();
        if (null == jpegData || jpegData.length == 0) {
            JL_Log.w(TAG, "writeFrameData", "Invalid JPEG data.");
            return false;
        }
        LinkedBlockingQueue<FrameData> queue;
        synchronized (queueLock) {
            queue = frameQueue;
            if (queue == null) {
                return false;
            }
        }
        try {
            boolean added = queue.offer(frameData);
            if (!added) {
                JL_Log.w(TAG, "writeFrameData", RcspUtil.formatString("Frame queue is full, dropping frame (seq=%d).", frameData.getSeq()));
            }
            return added;
        } catch (Exception e) {
            JL_Log.e(TAG, "writeFrameData", "Frame enqueue interrupted: " + e.getMessage()
                    + ", Lost frame : " + frameData.getSeq());
            return false;
        }
    }

    public boolean stopRecording() {
        return stopRecording(WatchError.ERR_NONE, "Success", outputFilePath);
    }

    public void release() {
        stopRecording();
        uiHandler.removeCallbacksAndMessages(null);
        if (ffmpegSession != null) {
            ffmpegSession.cancel();
            ffmpegSession = null;
        }

        synchronized (queueLock) {
            if (writeThread != null) {
                writeThread.interrupt();
                writeThread = null;
            }
            if (frameQueue != null) {
                frameQueue.clear();
                frameQueue = null;
            }
        }
        listener = null;
    }

    private long getCurrentTime() {
        return System.currentTimeMillis();
    }

    private String formatTime(long time) {
        return sdf.format(time);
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

    private void createOutputStream() throws IOException {
        if (null != videoOutputStream) {
            closeOutputStream();
        }

        String dirPath = FileUtil.createFilePath(context, WatchTestConstant.DIR_RECORD);
        String dateStr = formatTime(getCurrentTime());
        String fileName = RcspUtil.formatString("REC_VID_%s.tmp", dateStr);
        String outputPath = dirPath + File.separator + fileName;
        if(IS_SAVE_JPEG){
            outputDirPath = FileUtil.createFilePath(context, WatchTestConstant.DIR_RECORD, dateStr);
        }
        outputFilePath = outputPath;

        File outputFile = new File(outputPath);
        deleteFile(outputPath);
        videoOutputStream = new FileOutputStream(outputFile);
    }

    private void closeOutputStream() {
        if (null != videoOutputStream) {
            try {
                videoOutputStream.close();
            } catch (IOException e) {
                JL_Log.e(TAG, "closeOutputStream", "Failed to close stream: " + e.getMessage());
            } finally {
                videoOutputStream = null;
            }
        }
    }

    private void writeLoop() {
        JL_Log.d(TAG, "writeLoop", "Write thread started.");
        while (isRecording()) {
            FrameData frameData = null;
            try {
                LinkedBlockingQueue<FrameData> queue;
                synchronized (queueLock) {
                    queue = frameQueue;
                }
                if (queue != null) {
                    frameData = queue.take();
                }

                if (frameData != null) {
                    processFrameData(frameData);
                }

            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                JL_Log.w(TAG, "writeLoop", "Write thread interrupted.");
                break;
            } catch (Exception e) {
                JL_Log.e(TAG, "writeLoop", "Error in write loop: " + e.getMessage());
            }
        }
        JL_Log.d(TAG, "writeLoop", "Write thread stopped.");
    }

    private void processFrameData(FrameData frameData) {
        if (null == frameData || !(frameData.getPeripheral() instanceof CameraParam)) {
            return;
        }

        CameraParam cameraParam = (CameraParam) frameData.getPeripheral();
        if (cameraParam.getCodec() != WatchConstant.VIDEO_TYPE_JPEG) {
            return;
        }

        byte[] jpegData = frameData.getData();
        if (null == jpegData || jpegData.length == 0) {
            return;
        }

        if (fps != cameraParam.getFps() && cameraParam.getFps() > 0) {
            fps = cameraParam.getFps();
        }

        try {
            if (null == videoOutputStream) return;
            final FileOutputStream outputStream = videoOutputStream;
            outputStream.write(jpegData);
            outputStream.flush();
            if (outputDirPath != null) {
                String jpegPath = outputDirPath + File.separator + "frame_" + frameData.getSeq() + ".jpg";
                File jpegFile = new File(jpegPath);
                if (jpegFile.exists()) {
                    jpegFile.delete();
                }
                if (!FileUtil.bytesToFile(jpegData, jpegPath)) {
                    JL_Log.w(TAG, "processFrameData", CommonUtil.formatString("Failed to save frame(%d).", frameData.getSeq()));
                }
            }
            frameCount++;

            if (frameCount % 10 == 0) {
                long duration = getCurrentTime() - startTime;
                notifyRecordProgress(frameCount, duration);
            }
        } catch (IOException e) {
            stopRecording(WatchError.ERR_IO_EXCEPTION, CommonUtil.formatString("Failed to write frame(%s) : %s", frameData.getSeq(), e.getMessage()), null);
        }
    }

    private boolean stopRecording(int code, String message, String filePath) {
        if (!isRecording.compareAndSet(true, false)) {
            return false;
        }
        synchronized (queueLock) {
            if (writeThread != null) {
                writeThread.interrupt();
                try {
                    writeThread.join(1000);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    JL_Log.w(TAG, "stopRecording", "Wait for write thread interrupted.");
                }
                writeThread = null;
            }

            if (frameQueue != null) {
                frameQueue.clear();
                frameQueue = null;
            }
        }
        closeOutputStream();
        if (code == WatchError.ERR_NONE) {
            long duration = getCurrentTime() - startTime;
            JL_Log.d(TAG, "stopRecording", "Recording stopped. Frames: " + frameCount + ", Duration: " + duration + "ms.\n" +
                    "outputFilePath : " + outputFilePath);
            convertToAvi();
        } else {
            notifyRecordStop("stopRecording", code, message, filePath);
        }
        return true;
    }

    private void convertToAvi() {
        if (outputFilePath == null || !new File(outputFilePath).exists()) {
            notifyRecordStop("convertToAvi", WatchError.ERR_FAT_NO_FILE, "Output file does not exist. " + outputFilePath, null);
            return;
        }

        final String aviPath = outputFilePath.replace(".tmp", ".avi");
        String command = RcspUtil.formatString("-f image2pipe -framerate %d -i %s -c:v mjpeg -qscale:v 2 %s",
                fps, outputFilePath, aviPath);

        JL_Log.d(TAG, "convertToAvi", "FFmpeg command: " + command);
        ffmpegSession = FFmpegKit.executeAsync(command, session -> {
            ReturnCode returnCode = session.getReturnCode();
            if (ReturnCode.isSuccess(returnCode)) {
                deleteFile(outputFilePath);
                outputFilePath = null;
                notifyRecordStop("convertToAvi", WatchError.ERR_NONE, "AVI conversion successful", aviPath);
            } else {
                String errorMsg = session.getFailStackTrace();
                deleteFile(aviPath);
                notifyRecordStop("convertToAvi", WatchError.ERR_OP_FAILED, "AVI conversion failed: " + errorMsg, null);
            }
        });
    }

    private void deleteFile(String filePath) {
        if (null == filePath) return;
        File file = new File(filePath);
        if (file.exists()) {
            FileUtil.deleteFile(file);
        }
    }

    private void notifyRecordStart() {

        isRecording.set(true);

        runInMainThread(() -> {
            if (listener != null) {
                listener.onRecordStart();
            }
        });
    }

    private void notifyRecordProgress(int frameCount, long duration) {
        runInMainThread(() -> {
            if (listener != null) {
                listener.onRecordProgress(frameCount, duration);
            }
        });
    }

    private void notifyRecordStop(String method, int code, String message, String filePath) {
        if (code != WatchError.ERR_NONE) {
            deleteFile(outputFilePath);
            outputFilePath = null;
        }
        String log = RcspUtil.formatString("(%s) ---> code : %s, %s. filePath : %s.", method,
                RcspUtil.formatInt(code), message, filePath);
        if (code == WatchError.ERR_NONE) {
            JL_Log.i(TAG, "notifyRecordStop", log);
        } else {
            JL_Log.e(TAG, "notifyRecordStop", log);
        }
        final OnRecordListener listener = this.listener;
        outputDirPath = null;
        this.listener = null;
        runInMainThread(() -> {
            if (listener != null) {
                listener.onRecordStop(code, message, filePath);
            }
        });
    }
}
