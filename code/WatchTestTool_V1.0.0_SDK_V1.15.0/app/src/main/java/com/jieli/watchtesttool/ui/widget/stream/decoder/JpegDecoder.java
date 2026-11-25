package com.jieli.watchtesttool.ui.widget.stream.decoder;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import androidx.annotation.NonNull;

import com.jieli.jl_rcsp.constant.RcspConstant;
import com.jieli.jl_rcsp.constant.WatchError;
import com.jieli.jl_rcsp.model.command.streaming.data.FrameData;
import com.jieli.jl_rcsp.model.command.streaming.transfer.CameraParam;
import com.jieli.jl_rcsp.model.command.streaming.transfer.PeripheralParam;
import com.jieli.jl_rcsp.util.JL_Log;
import com.jieli.jl_rcsp.util.RcspUtil;

import java.util.concurrent.LinkedBlockingQueue;

/**
 * JpegDecoder
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/4/29
 * note: JPEG解码器
 */
public class JpegDecoder extends BaseDecoder {

    private final BitmapFactory.Options decodeOptions;

    private DecoderThread decoderThread;

    public JpegDecoder() {
        decodeOptions = new BitmapFactory.Options();
        decodeOptions.inPreferredConfig = Bitmap.Config.RGB_565;
    }

    @Override
    public int getCodec() {
        return RcspConstant.VIDEO_TYPE_JPEG;
    }

    @Override
    public void start(OnDecoderListener listener) {
        if (isDecoding()) {
            JL_Log.w(tag, "start", "The decoder is already running.");
            return;
        }
        super.start(listener);
        stopDecoderThread();
        isDecoding.set(true);
        decoderThread = new DecoderThread();
        decoderThread.start();
        onDecoderStart();
    }

    @Override
    public boolean writeFrame(@NonNull FrameData frameData) {
        if (!isDecoding() || null == decoderThread) {
            return false;
        }
        return decoderThread.addFrameData(frameData);
    }

    @Override
    public boolean stop() {
        if (!isDecoding()) {
            return false;
        }
        isDecoding.set(false);
        stopDecoderThread();
        onDecoderStop(WatchError.ERR_NONE);
        return true;
    }


    private void stopDecoderThread() {
        if (null != decoderThread) {
            decoderThread.stopThread();
            try {
                decoderThread.join(1000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                JL_Log.w(tag, "stopDecoderThread", "Thread join interrupted");
            }
            decoderThread = null;
        }
    }

    private class DecoderThread extends Thread {
        private final LinkedBlockingQueue<FrameData> frameQueue = new LinkedBlockingQueue<>();

        public DecoderThread() {
            super("JpegDecoderThread");
        }

        @Override
        public void run() {
            JL_Log.d(tag, "DecoderThread", "Decode thread started");

            while (isDecoding() && !Thread.currentThread().isInterrupted()) {
                try {
                    FrameData frame = frameQueue.take();
                    if (frame == null) {
                        continue;
                    }
                    decodeJpeg(frame);
                } catch (InterruptedException e) {
                    JL_Log.w(tag, "DecoderThread", "Thread interrupted, exiting");
                    Thread.currentThread().interrupt();
                    break;
                } catch (Exception e) {
                    JL_Log.e(tag, "DecoderThread", "Error decoding frame: " + e.getMessage());
                    break;
                }
            }
            frameQueue.clear();
            JL_Log.d(tag, "DecoderThread", "Decode thread stopped");
        }

        public boolean addFrameData(@NonNull FrameData frameData) {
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
            byte[] jpegData = frameData.getData();
            if (null == jpegData || jpegData.length == 0) {
                onDecodeError("addFrameData", frameData, WatchError.ERR_MISSING_FILE_DATA,
                        "The data is empty.");
                return false;
            }
            try {
                boolean added = frameQueue.offer(frameData);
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

        public void stopThread() {
            interrupt();
        }

        private void decodeJpeg(@NonNull FrameData frameData) {
            Bitmap bitmap = null;

            try {
                PeripheralParam param = frameData.getPeripheral();
                if (!(param instanceof CameraParam)) return;
                CameraParam cameraParam = (CameraParam) param;

                int width = viewWidth > 0 ? viewWidth : cameraParam.getWidth();
                int height = viewHeight > 0 ? viewHeight : cameraParam.getHeight();
                byte[] jpegData = frameData.getData();
                if (null == jpegData || jpegData.length == 0) {
                    return;
                }
                Bitmap original = BitmapFactory.decodeByteArray(jpegData, 0, jpegData.length, decodeOptions);
                if (null == original) {
                    onDecodeError("decodeJpeg", frameData, WatchError.ERR_PARSE_DATA,
                            "Bitmap rendering failed.");
                    return;
                }
                if (width > 0 && height > 0 &&
                        (original.getWidth() != width || original.getHeight() != height)) {
                    bitmap = Bitmap.createScaledBitmap(original, width, height, true);
                    original.recycle();
                } else {
                    bitmap = original;
                }
                boolean used = onFrameDecoded(frameData, bitmap);
                if (!used && !bitmap.isRecycled()) {
                    bitmap.recycle();
                }
            } catch (OutOfMemoryError e) {
                onDecodeError("decodeJpeg", frameData, WatchError.ERR_IO_EXCEPTION,
                        "Out of memory while decoding JPEG: " + e.getMessage());
                if (bitmap != null && !bitmap.isRecycled()) {
                    bitmap.recycle();
                }
            } catch (Exception e) {
                onDecodeError("decodeJpeg", frameData, WatchError.ERR_IO_EXCEPTION,
                        "Failed to decode JPEG. " + e.getMessage());
                if (bitmap != null && !bitmap.isRecycled()) {
                    bitmap.recycle();
                }
            }
        }
    }
}
