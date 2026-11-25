package com.jieli.healthaide.util.video;

import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.util.Consumer;

import com.arthenica.ffmpegkit.FFmpegKit;
import com.arthenica.ffmpegkit.ReturnCode;
import com.jieli.healthaide.tool.aiui.model.OpResult;
import com.jieli.healthaide.util.BitmapUtil;
import com.jieli.healthaide.util.CustomDialUtil;
import com.jieli.healthaide.util.FileUtil;
import com.jieli.healthaide.util.image.GifUtil;
import com.jieli.healthaide.util.video.model.ConvertGifConfig;
import com.jieli.healthaide.util.video.model.FrameInfo;
import com.jieli.healthaide.util.video.model.VideoTrimConfig;
import com.jieli.jl_rcsp.constant.WatchError;
import com.jieli.jl_rcsp.interfaces.rcsp.OnActionCallback;
import com.jieli.jl_rcsp.model.base.BaseError;
import com.jieli.jl_rcsp.util.JL_Log;
import com.jieli.jl_rcsp.util.RcspUtil;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;

/**
 * VideoKit
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/3/4
 * note: 视频工具类
 */
public class VideoKit {
    private static final String TAG = VideoKit.class.getSimpleName();
    /***
     * 最大时长 --- 20秒
     */
    private static final int MAX_DURATION = 20;

    /**
     * 截取视频
     *
     * @param config   截取视频配置
     * @param callback 结果回调
     */
    public static void trimVideo(@NonNull VideoTrimConfig config, OnActionCallback<String> callback) {
        String command = config.buildCommand();
        JL_Log.d(TAG, "trimVideo", "command : " + command);
        final String outputPath = config.getOutputPath();
        FFmpegKit.executeAsync(command, session -> {
            if (ReturnCode.isSuccess(session.getReturnCode())) {
                JL_Log.d(TAG, "trimVideo", "✅ Video captured successfully. \noutputPath : " + outputPath);
                if (callback != null) callback.onSuccess(outputPath);
            } else {
                FileUtil.deleteFile(new File(outputPath));
                String msg = "❌ Video capture failed. reason : " + session.getReturnCode() + ", " + session.getFailStackTrace();
                JL_Log.d(TAG, "trimVideo", msg);
                if (null != callback) {
                    callback.onFail(new BaseError(WatchError.ERR_OP_FAILED, msg));
                }
            }
        });
    }

    /**
     * 视频转换GIF文件
     *
     * @param config 转换GIF配置
     * @param callback 结果回调
     */
    public static void videoToGif(@NonNull ConvertGifConfig config, OnActionCallback<String> callback) {
        String command = config.buildCommand();
        JL_Log.d(TAG, "videoToGif", "command : " + command);
        final String outputPath = config.getOutputGifPath();
        FFmpegKit.executeAsync(command, session -> {
            if (ReturnCode.isSuccess(session.getReturnCode())) {
                JL_Log.d(TAG, "videoToGif", "✅ GIF conversion successful. \noutputPath : " + outputPath);
                if (callback != null) callback.onSuccess(outputPath);
            } else {
                FileUtil.deleteFile(new File(outputPath));
                String msg = "❌ GIF conversion failed. reason : " + session.getReturnCode() + ", " + session.getFailStackTrace();
                JL_Log.d(TAG, "videoToGif", msg);
                if (null != callback) {
                    callback.onFail(new BaseError(WatchError.ERR_OP_FAILED, msg));
                }
            }
        });
    }

    /**
     * 每秒提取一帧
     *
     * @param videoPath 视频路径
     * @param outputDir 输出目录
     *                  <p>
     *                  (可选，如果只需要内存中的 Bitmap 可传 null)
     *                  </p>
     * @param interval  抽取间隔
     * @param callback  结果回调
     */
    public static void extractSecondFrames(@NonNull String videoPath, @Nullable File outputDir, int interval, Consumer<OpResult<List<FrameInfo>>> callback) {
        ExecutorService service = GifUtil.threadPool;
        if (null == service || service.isShutdown()) {
            callbackFailed("extractSecondFrame", callback, WatchError.ERR_IO_EXCEPTION, "Thread poll is shutdown.");
            return;
        }
        service.submit(() -> tryToExtractFrames(videoPath, outputDir, interval, callback));
    }

    private static void tryToExtractFrames(@NonNull String videoPath, File outputDir, int interval,
                                           Consumer<OpResult<List<FrameInfo>>> callback) {
        try {
            MediaMetadataRetriever retriever = new MediaMetadataRetriever();
            // 1. 设置视频源
            retriever.setDataSource(videoPath);

            // 2. 获取视频时长（毫秒）
            String durationStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            if (TextUtils.isEmpty(durationStr)) {
                callbackFailed("tryToExtractFrames", callback, WatchError.ERR_INVALID_PARAMETER,
                        "No video track found. \nvideoPath : " + videoPath);
                return;
            }
            List<FrameInfo> frameInfos = new ArrayList<>();
            long totalMs = Long.parseLong(durationStr);
            totalMs = Math.min(MAX_DURATION * 1000, totalMs); //最多20秒

            // 3. 循环遍历每一秒（1000毫秒）
            for (long timeMs = 0; timeMs < totalMs; timeMs += interval) {
                // 4. 抓取指定毫秒数的帧
                Bitmap frame = retriever.getFrameAtTime(timeMs * 1000, // 注意：参数单位是微秒
                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                if (null == frame) continue;
                FrameInfo frameInfo = new FrameInfo(timeMs, interval, true, frame);
                frameInfos.add(frameInfo);
                if (null != outputDir) {
                    // 5. 保存图片
                    String suffix = CustomDialUtil.IMAGE_SUFFIX;
                    String fileName = String.format(Locale.ENGLISH, "frame_%04d%s", timeMs, suffix);
                    File file = new File(outputDir, fileName);
                    if (BitmapUtil.bitmapToFile(frame, file.getPath(), 100)) {
                        frameInfo.setFilePath(file.getPath());
                    }
                }
            }
            if (frameInfos.isEmpty()) {
                callbackFailed("tryToExtractFrames", callback, WatchError.ERR_OP_FAILED, "Not found valid frame.");
                return;
            }
            JL_Log.d(TAG, "tryToExtractFrames", "Frame information extraction successful, total : " + frameInfos.size());
            if (null != callback) {
                callback.accept(new OpResult<List<FrameInfo>>()
                        .setCode(OpResult.ERR_NONE)
                        .setResult(frameInfos));
            }
            retriever.close(); // 6. 释放资源
        } catch (Exception e) {
            callbackFailed("tryToExtractFrames", callback, WatchError.ERR_IO_EXCEPTION,
                    "Extraction failed. reason : " + e.getMessage());
        }
    }

    private static void callbackFailed(String method, Consumer<OpResult<List<FrameInfo>>> callback, int code, String message) {
        JL_Log.e(TAG, "callbackFailed", RcspUtil.formatString("(%s) ---> code : %s, %s", method, RcspUtil.formatInt(code), message));
        if (null == callback) return;
        callback.accept(new OpResult<List<FrameInfo>>()
                .setCode(code)
                .setMessage(message));
    }
}
