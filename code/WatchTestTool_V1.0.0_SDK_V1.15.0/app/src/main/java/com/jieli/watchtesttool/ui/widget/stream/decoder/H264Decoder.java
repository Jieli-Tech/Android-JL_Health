package com.jieli.watchtesttool.ui.widget.stream.decoder;

import android.content.Context;
import android.graphics.Bitmap;

import androidx.annotation.NonNull;

import com.arthenica.ffmpegkit.FFmpegKit;
import com.arthenica.ffmpegkit.FFmpegKitConfig;
import com.arthenica.ffmpegkit.FFmpegSession;
import com.jieli.jl_rcsp.constant.RcspConstant;
import com.jieli.jl_rcsp.constant.WatchError;
import com.jieli.jl_rcsp.model.command.streaming.data.FrameData;
import com.jieli.jl_rcsp.model.command.streaming.transfer.CameraParam;
import com.jieli.jl_rcsp.model.command.streaming.transfer.PeripheralParam;
import com.jieli.jl_rcsp.util.JL_Log;
import com.jieli.jl_rcsp.util.RcspUtil;
import com.jieli.watchtesttool.WatchApplication;
import com.jieli.watchtesttool.util.FFmpegUtil;

import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * H264Decoder
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/4/29
 * note: H264解码器
 */
public class H264Decoder extends BaseDecoder {

    private final LinkedBlockingQueue<FrameData> frameQueue = new LinkedBlockingQueue<>();
    private final LinkedBlockingQueue<FrameData> writeFrameQueue = new LinkedBlockingQueue<>();

    private FFmpegSession ffmpegSession;
    private String stdinPipePath;
    private String stdoutPipePath;
    private FileOutputStream stdinStream;
    private FileInputStream stdoutStream;

    private Thread writeThread;
    private Thread readThread;

    private volatile boolean dropFrames = false;
    private volatile int droppedFrameCount = 0;

    @Override
    public int getCodec() {
        return RcspConstant.VIDEO_TYPE_H264;
    }

    @Override
    public void start(OnDecoderListener listener) {
        if (isDecoding()) {
            JL_Log.w(tag, "start", "The decoder is already running.");
            return;
        }
        super.start(listener);
        initFfmpeg();
    }

    @Override
    public boolean writeFrame(@NonNull FrameData frameData) {
        if (!isDecoding() || null == ffmpegSession) {
            return false;
        }
        return addFrameData(frameData);
    }

    @Override
    public boolean stop() {
        if (!isDecoding()) {
            return false;
        }
        stop(WatchError.ERR_NONE, WatchError.getErrorDesc(WatchError.ERR_NONE));
        return true;
    }

    private void initFfmpeg() {
        releaseFfmpeg();
        try {
            final Context context = WatchApplication.getWatchApplication();
            if (context == null) {
                JL_Log.e(tag, "initFfmpeg", "Application context is null");
                return;
            }
            stdinPipePath = FFmpegKitConfig.registerNewFFmpegPipe(context);
            stdoutPipePath = FFmpegKitConfig.registerNewFFmpegPipe(context);
            String command = String.format("-f h264 -i %s -f rawvideo -pix_fmt rgba %s", stdinPipePath, stdoutPipePath);
            JL_Log.d(tag, "initFfmpeg", "FFmpeg command: " + command);
            ffmpegSession = FFmpegKit.executeAsync(command, session -> {
                JL_Log.d(tag, "initFfmpeg", "FFmpeg session completed with return code: " + session.getReturnCode());
                int code;
                String message;
                if (session.getReturnCode().isValueSuccess()) {
                    code = WatchError.ERR_NONE;
                    message = WatchError.getErrorDesc(code);
                } else if (session.getReturnCode().isValueCancel()) {
                    code = WatchError.ERR_CANCEL_OP;
                    message = WatchError.getErrorDesc(code);
                } else {
                    code = WatchError.ERR_OP_FAILED;
                    message = "FFmpeg execution failed:  " + session.getFailStackTrace();
                }
                stop(code, message);
            });

            stdinStream = new FileOutputStream(stdinPipePath);
            stdoutStream = new FileInputStream(stdoutPipePath);

            isDecoding.set(true);

            writeThread = new Thread(this::writeLoop);
            writeThread.start();

            readThread = new Thread(this::readLoop);
            readThread.start();

            onDecoderStart();
        } catch (Exception e) {
            JL_Log.e(tag, "initFfmpeg", "Failed: " + e.getMessage());
            releaseFfmpeg();
        }
    }

    private void releaseFfmpeg() {
        frameQueue.clear();
        writeFrameQueue.clear();
        dropFrames = false;
        droppedFrameCount = 0;

        shutdownThread(writeThread, "writeThread");
        writeThread = null;
        shutdownThread(readThread, "readThread");
        readThread = null;

        if (ffmpegSession != null) {
            FFmpegKit.cancel(ffmpegSession.getSessionId());
            ffmpegSession = null;
        }

        closeStream(stdinStream, "stdinStream");
        stdinStream = null;
        closeStream(stdoutStream, "stdoutStream");
        stdoutStream = null;

        closePipe(stdinPipePath, "stdinPipePath");
        stdinPipePath = null;
        closePipe(stdoutPipePath, "stdoutPipePath");
        stdoutPipePath = null;
    }

    private void closeStream(java.io.Closeable stream, String name) {
        if (stream != null) {
            try {
                stream.close();
            } catch (Exception e) {
                JL_Log.e(tag, "closeStream", "Error closing " + name + ": " + e.getMessage());
            }
        }
    }

    private void closePipe(String pipePath, String name) {
        if (pipePath != null) {
            try {
                FFmpegKitConfig.closeFFmpegPipe(pipePath);
            } catch (Exception e) {
                JL_Log.e(tag, "closePipe", "Error closing " + name + ": " + e.getMessage());
            }
        }
    }

    private void shutdownThread(Thread thread, String name) {
        if (thread != null) {
            thread.interrupt();
            try {
                thread.join(1000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                JL_Log.w(tag, "shutdownThread", name + " join interrupted");
            }
        }
    }

    private void stop(int code, String message) {
        releaseFfmpeg();
        onDecoderStop(code, message);
    }

    private void writeLoop() {
        JL_Log.d(tag, "writeLoop", "Write thread started");
        int fps = 30; // 默认fps

        while (isDecoding() && !Thread.currentThread().isInterrupted()) {
            if (null == stdinStream) {
                JL_Log.w(tag, "writeLoop", "stdinStream is null, exiting write loop");
                return;
            }
            try {
                FrameData frame = frameQueue.take();
                if (frame == null) {
                    continue;
                }

                // 获取当前fps
                PeripheralParam param = frame.getPeripheral();
                if (param instanceof CameraParam) {
                    int frameFps = ((CameraParam) param).getFps();
                    if (frameFps > 0) {
                        fps = frameFps;
                    }
                }

                byte[] frameData = frame.getData();
                if (frameData != null && frameData.length > 0) {
                    if (dropFrames) {
                        if (FFmpegUtil.isKeyFrame(frameData)) {
                            dropFrames = false;
                            droppedFrameCount = 0;
                            JL_Log.d(tag, "writeLoop", "Found I-frame, resuming decoding. seq=" + frame.getSeq());
                        } else {
                            int count = droppedFrameCount;
                            droppedFrameCount = count + 1;
                            // 防止无限丢帧：如果丢帧数超过fps*2，则停止丢帧
                            if (droppedFrameCount >= fps * 2) {
                                dropFrames = false;
                                droppedFrameCount = 0;
                                JL_Log.w(tag, "writeLoop", "Dropped frame count exceeds limit, resuming decoding. seq=" + frame.getSeq());
                            } else if (containsSpsOrPps(frameData)) {
                                JL_Log.d(tag, "writeLoop", "Retaining SPS/PPS during frame drop. seq=" + frame.getSeq());
                            } else {
                                JL_Log.d(tag, "writeLoop", "Dropping P-frame due to previous I-frame failure. seq=" + frame.getSeq() + ", droppedCount=" + droppedFrameCount);
                                continue;
                            }
                        }
                    }
                    stdinStream.write(frameData);
                    stdinStream.flush();
                    writeFrameQueue.offer(frame);
                } else {
                    JL_Log.w(tag, "writeLoop", "Received empty frame data");
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                JL_Log.d(tag, "writeLoop", "Write thread interrupted");
                break;
            } catch (Exception e) {
                JL_Log.e(tag, "writeLoop", "Error: " + e.getMessage());
                break;
            }
        }
        JL_Log.d(tag, "writeLoop", "Write thread stopped");
    }

    private void readLoop() {
        JL_Log.d(tag, "readLoop", "Read thread started");

        while (isDecoding() && !Thread.currentThread().isInterrupted()) {
            if (null == stdoutStream) {
                JL_Log.w(tag, "readLoop", "stdoutStream is null, exiting read loop");
                break;
            }

            FrameData frameData;
            try {
                frameData = writeFrameQueue.poll();
                if (frameData == null) {
                    Thread.sleep(10);
                    continue;
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                JL_Log.d(tag, "readLoop", "Read thread interrupted while waiting for frame");
                break;
            }

            PeripheralParam param = frameData.getPeripheral();
            if (!(param instanceof CameraParam)) {
                JL_Log.w(tag, "readLoop", "Invalid peripheral parameter type");
                continue;
            }
            CameraParam cameraParam = (CameraParam) param;
            int videoWidth = viewWidth > 0 ? viewWidth : cameraParam.getWidth();
            int videoHeight = viewHeight > 0 ? viewHeight : cameraParam.getHeight();
            if (videoWidth <= 0 || videoHeight <= 0) {
                JL_Log.w(tag, "readLoop", "Invalid video dimensions: " + videoWidth + "x" + videoHeight);
                continue;
            }

            int frameSize = videoWidth * videoHeight * 4;
            byte[] rgbaBuffer = new byte[frameSize];

            try {
                int totalRead = 0;
                while (totalRead < frameSize && isDecoding() && !Thread.currentThread().isInterrupted()) {
                    int read = stdoutStream.read(rgbaBuffer, totalRead, frameSize - totalRead);
                    if (read == -1) {
                        JL_Log.w(tag, "readLoop", "End of stream");
                        break;
                    }
                    totalRead += read;
                }

                if (totalRead == frameSize) {
                    decodeBitmap(frameData, rgbaBuffer, videoWidth, videoHeight);
                } else if (totalRead > 0) {
                    if (FFmpegUtil.isKeyFrame(frameData.getData())) {
                        dropFrames = true;
                        JL_Log.e(tag, "readLoop", "I-frame decode failed, dropping subsequent P-frames. seq=" + frameData.getSeq());
                    }
                    onDecodeError("readLoop", frameData, WatchError.ERR_PARSE_DATA,
                            "Incomplete frame data, read " + totalRead + " of " + frameSize + " bytes");
                }
            } catch (Exception e) {
                if (FFmpegUtil.isKeyFrame(frameData.getData())) {
                    dropFrames = true;
                    JL_Log.e(tag, "readLoop", "I-frame decode exception, dropping subsequent P-frames. seq=" + frameData.getSeq());
                }
                onDecodeError("readLoop", frameData, WatchError.ERR_IO_EXCEPTION,
                        "Error reading frame: " + e.getMessage());
            }
        }
        JL_Log.d(tag, "readLoop", "Read thread stopped");
    }

    private void decodeBitmap(FrameData frameData, byte[] rgba, int width, int height) {
        Bitmap bitmap = null;
        try {
            bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            bitmap.copyPixelsFromBuffer(ByteBuffer.wrap(rgba));
            boolean used = onFrameDecoded(frameData, bitmap);
            if (!used && !bitmap.isRecycled()) {
                bitmap.recycle();
            }
        } catch (Exception e) {
            if (FFmpegUtil.isKeyFrame(frameData.getData())) {
                dropFrames = true;
                JL_Log.e(tag, "decodeBitmap", "I-frame decode exception, dropping subsequent P-frames. seq=" + frameData.getSeq());
            }
            onDecodeError("decodeBitmap", frameData, WatchError.ERR_IO_EXCEPTION, "Error decoding bitmap: " + e.getMessage());
            if (bitmap != null && !bitmap.isRecycled()) {
                bitmap.recycle();
            }
        }
    }

    /**
     * 判断数据是否包含 SPS (7) 或 PPS (8) NAL 单元
     * 注意：一帧可能包含多个 NAL，只要存在一个 SPS/PPS 就返回 true
     */
    private boolean containsSpsOrPps(byte[] data) {
        if (data == null || data.length < 5) {
            return false;
        }

        int i = 0;
        while (i < data.length - 4) {
            int offset = -1;
            if (data[i] == 0 && data[i + 1] == 0 && data[i + 2] == 0 && data[i + 3] == 1) {
                offset = i + 4;
            } else if (data[i] == 0 && data[i + 1] == 0 && data[i + 2] == 1) {
                offset = i + 3;
            }

            if (offset > 0 && offset < data.length) {
                int nalType = data[offset] & 0x1F;
                if (nalType == 7 || nalType == 8) {
                    return true;
                }
                // 跳过当前 NAL 的起始码，继续查找下一个
                // 简单跳到 offset + 1，避免死循环（但精准跳过需解析 NAL 长度，此处忽略）
                i = offset + 1;
            } else {
                i++;
            }
        }
        return false;
    }

    private boolean addFrameData(@NonNull FrameData frameData) {
        if (!frameData.isVideoFrame()) {
            onDecodeError("addFrameData", frameData, WatchError.ERR_INVALID_PARAMETER,
                    "Not a video frame.");
            return false;
        }
        if (!(frameData.getPeripheral() instanceof CameraParam)) {
            onDecodeError("addFrameData", frameData, WatchError.ERR_INVALID_PARAMETER,
                    "Invalid peripheral parameter.");
            return false;
        }
        byte[] h264Data = frameData.getData();
        if (null == h264Data || h264Data.length == 0) {
            onDecodeError("addFrameData", frameData, WatchError.ERR_MISSING_FILE_DATA,
                    "The data is empty.");
            return false;
        }
        boolean added;
        try {
            added = frameQueue.offer(frameData);
            if (!added) {
                onDecodeError("addFrameData", frameData, WatchError.ERR_OP_FAILED,
                        RcspUtil.formatString("Frame queue is full, dropping frame(%d).", frameData.getSeq()));
            }
            return added;
        } catch (Exception e) {
            onDecodeError("addFrameData", frameData, WatchError.ERR_IO_EXCEPTION,
                    "Joining the queue failed. " + e.getMessage());
            return false;
        }
    }
}
