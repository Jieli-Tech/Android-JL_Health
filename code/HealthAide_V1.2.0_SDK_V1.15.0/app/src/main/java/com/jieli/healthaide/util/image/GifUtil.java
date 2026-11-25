package com.jieli.healthaide.util.image;

import android.graphics.Bitmap;

import androidx.annotation.NonNull;

import com.arthenica.ffmpegkit.FFmpegKit;
import com.arthenica.ffmpegkit.ReturnCode;
import com.bumptech.glide.gifdecoder.GifDecoder;
import com.bumptech.glide.gifdecoder.StandardGifDecoder;
import com.bumptech.glide.load.engine.bitmap_recycle.LruBitmapPool;
import com.jieli.healthaide.data.constant.Shape;
import com.jieli.healthaide.util.CustomDialUtil;
import com.jieli.healthaide.util.FileUtil;
import com.jieli.jl_rcsp.constant.WatchError;
import com.jieli.jl_rcsp.interfaces.rcsp.OnActionCallback;
import com.jieli.jl_rcsp.model.base.BaseError;
import com.jieli.jl_rcsp.util.JL_Log;
import com.jieli.jl_rcsp.util.RcspUtil;
import com.jieli.jl_rcsp.util.WatchFileUtil;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * GifUtil
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/2/28
 * note: GIF工具类
 */
public class GifUtil {
    private static final String TAG = "GifUtil";

    /**
     * 最小时长
     */
    private static final float MIN_DURATION = 0.5f;
    /**
     * 16MB 内存池
     */
    private static final int BITMAP_POOL_SIZE = 16 * 1024 * 1024;
    /**
     *  支持的后缀
     */
    private static final List<String> SUPPORT_EXTENSIONS = Arrays.asList(".jpg", ".jpeg", ".png");

    public static final ExecutorService threadPool = Executors.newSingleThreadExecutor();


    /**
     * 处理GIF文件
     *
     * @param inputPath  输入路径 (可以是文件夹路径，也可以是 .gif 文件路径)
     * @param outputPath 输出 GIF 路径
     * @param targetWidth 目标宽度
     * @param targetHeight 目标高度
     * @param duration 总时长 (秒)
     * @param maxFrameRate 最大帧率
     * @param shape 形状模式
     * @param radius 圆角半径 (仅 ROUNDED_RECT 有效)
     * @param callback 回调接口
     */
    public static void processGif(
            @NonNull String inputPath,
            @NonNull String outputPath,
            int targetWidth,
            int targetHeight,
            float duration,
            int maxFrameRate,
            @NonNull Shape shape,
            int radius,
            OnActionCallback<String> callback) {

        final File inputFile = new File(inputPath);

        if (!inputFile.exists()) {
            callbackFailed("processGif", callback, new BaseError(WatchError.ERR_FAT_NO_FILE,
                    "Invalid file path.\ninputPath : " + inputPath));
            return;
        }
        threadPool.submit(() -> {
            // 判断输入类型
            if (inputFile.isDirectory()) {
                // --- 场景 A: 输入是文件夹 (图片序列) ---
                // 因为文件夹方案需要保留裁剪图像，所以跳过裁剪图像的处理
                processFolder(inputFile, outputPath, targetWidth, targetHeight, duration, maxFrameRate, false, callback);
            } else if (FileUtil.isGif(inputFile.getName())) {
                // --- 场景 B: 输入是单个 GIF 文件 --
                processGifInput(inputFile, outputPath, targetWidth, targetHeight, duration, maxFrameRate, shape, radius, callback);
            } else {
                callbackFailed("processGif", callback, new BaseError(WatchError.ERR_INVALID_PARAMETER,
                        "Unsupported file types. Please enter a folder or a .gif file.\ninputPath : " + inputPath));
            }
        });
    }

    private static void processFolder(@NonNull File inputFolder, @NonNull String outputPath, int outW, int outH, float duration, int maxFrameRate,
                                      boolean isDeleteFolder, OnActionCallback<String> callback) {
        File[] files = inputFolder.listFiles((d, name) -> {
            String low = name.toLowerCase();
            for (String ext : SUPPORT_EXTENSIONS) if (low.endsWith(ext)) return true;
            return false;
        });

        if (files == null || files.length == 0) {
            callbackFailed("processFolder", callback, new BaseError(WatchError.ERR_IO_EXCEPTION, "No valid images found in folder"));
            return;
        }
        // 自然排序
        Arrays.sort(files, (f1, f2) -> f1.getName().compareToIgnoreCase(f2.getName()));

        int imageCount;
        File workDir;
        if (isDeleteFolder) {
            workDir = inputFolder;
            imageCount = files.length;
        } else {
            workDir = new File(inputFolder.getParentFile(), "temp");
            if (!workDir.exists() && !workDir.mkdirs()) {
                callbackFailed("processFolder", callback, new BaseError(WatchError.ERR_IO_EXCEPTION, "Cannot create temp dir"));
                return;
            }
            imageCount = 0;
            for (File file : files) {
                File tempFile = new File(workDir, file.getName());
                if (FileUtil.copyFile(file.getPath(), tempFile.getPath())) {
                    imageCount++;
                } else {
                    FileUtil.deleteFile(tempFile);
                }
            }
        }
        if (imageCount == 0) {
            FileUtil.deleteFile(workDir);
            callbackFailed("processFolder", callback, new BaseError(WatchError.ERR_FAT_NO_FILE,
                    "Not found file.\ntemp folder : " + workDir.getAbsolutePath()));
            return;
        }
        String command = buildCommand(workDir, outputPath, imageCount, outW, outH, duration, maxFrameRate);
        JL_Log.d(TAG, "processFolder", "command : " + command);
        FFmpegKit.executeAsync(command, session -> {
            FileUtil.deleteFile(workDir);
            if (ReturnCode.isSuccess(session.getReturnCode())) {
                JL_Log.d(TAG, "processFolder", "✅ GIF file generated successfully. \noutputPath : " + outputPath);
                if (callback != null) callback.onSuccess(outputPath);
            } else {
                FileUtil.deleteFile(new File(outputPath));
                callbackFailed("processFolder", callback, new BaseError(WatchError.ERR_OP_FAILED,
                        "❌ GIF file generation failed. reason : " + session.getReturnCode() + ", " + session.getFailStackTrace()));
            }
        });
    }

    private static void processGifInput(@NonNull File gifFile, @NonNull String outputPath,
                                        int outW, int outH, float duration, int maxFrameRate,
                                        @NonNull Shape shape, int radius, OnActionCallback<String> callback) {
        List<GifFrame> frames = extractFrames(gifFile);
        if (frames.isEmpty()) { //读取GIF帧信息失败
            callbackFailed("processGifInput", callback, new BaseError(WatchError.ERR_IO_EXCEPTION, "Failed to extract frames from GIF.\n file path : "
                    + gifFile.getAbsolutePath()));
            return;
        }
        int totalDuration = 0;
        String cropDirPath = WatchFileUtil.getDirPath(CustomDialUtil.getCropFilePath(gifFile.getPath()));
        if (null == cropDirPath) {
            callbackFailed("processGifInput", callback, new BaseError(WatchError.ERR_IO_EXCEPTION, "Failed to crop folder.\n file path : "
                    + gifFile.getAbsolutePath()));
            return;
        }
        final File folderFile = new File(cropDirPath);
        for (int i = 0; i < frames.size(); i++) {
            GifFrame frame = frames.get(i);
            File cropFile = new File(folderFile, CustomDialUtil.IMAGE_FILE_PREFIX + i + CustomDialUtil.IMAGE_SUFFIX);
            boolean ret = ImageCropper.cropAndSaveImage(frame.bitmap, cropFile.getPath(), outW, outH, shape, radius);
            frame.bitmap.recycle();
            /*JL_Log.d(TAG, "processGifInput", "cropAndSaveImage ---> " + ret + ", duration : "
                    + frame.durationMs + ", \nfilePath : " + cropFile.getPath());*/
            if (!ret) continue;
            totalDuration += frame.durationMs;
            if (totalDuration >= duration * 1000) break;
        }
        float realDuration = totalDuration / 1000f;
        processFolder(folderFile, outputPath, outW, outH, realDuration, maxFrameRate, true, callback);
    }

    /**
     * 提取 GIF 的所有帧和对应的延迟时间
     *
     * @param gifFile GIF 文件
     * @return 帧列表
     */
    public static List<GifFrame> extractFrames(File gifFile) {
        if (!gifFile.exists() || gifFile.isDirectory()) {
            JL_Log.w(TAG, "extractFrames", "File not found: " + gifFile.getAbsolutePath());
            return new ArrayList<>();
        }

        // 1. 读取文件字节
        byte[] data = readBytesByPath(gifFile.getPath());
        if (data.length == 0) {
            JL_Log.w(TAG, "extractFrames", "File is empty or unreadable");
            return new ArrayList<>();
        }

        // 2. 初始化 Bitmap 池 (复用内存，减少 GC)
        LruBitmapPool bitmapPool = new LruBitmapPool(BITMAP_POOL_SIZE);
        // 3. 初始化解码器
        StandardGifDecoder decoder = new StandardGifDecoder(new PoolAdapter(bitmapPool));
        // 4. 设置数据
        decoder.read(data);
        int frameCount = decoder.getFrameCount();
        if (frameCount <= 0) {
            JL_Log.w(TAG, "extractFrames", "Invalid GIF: No frames found.\ngif path : " + gifFile.getAbsolutePath());
            return new ArrayList<>();
        }
        List<GifFrame> frames = new ArrayList<>(frameCount);
        // 5. 逐帧提取
        for (int i = 0; i < frameCount; i++) {
            decoder.advance(); // 移动到下一帧
            // 获取当前帧的延迟时间 (毫秒) - 这是 Movie 做不到的精准度
            int delay = decoder.getNextDelay();
            // 获取当前帧的 Bitmap
            Bitmap bitmap = decoder.getNextFrame();
            if (bitmap != null) {
                // 复制一份 Bitmap，因为 decoder 内部可能会复用或回收源 Bitmap
                // 如果确定后续立即使用且不依赖 decoder 生命周期，可以直接用，但 copy 最安全
                Bitmap.Config config = bitmap.getConfig();
                if (null == config) continue;
                frames.add(new GifFrame(bitmap.copy(config, false), delay));
            }
        }
        // 6. 清理
        bitmapPool.clearMemory();
        return frames;
    }

    private static byte[] readBytesByPath(String filePath) {
        File file = new File(filePath);
        if (!file.exists() || !file.isFile()) return new byte[0];
        try (FileInputStream fis = new FileInputStream(file)) {
            byte[] buffer = new byte[(int) file.length()];
            int bytesRead = fis.read(buffer);
            fis.close();
            if (bytesRead != buffer.length) {
                return new byte[0];
            }
            return buffer;
        } catch (IOException ignore) {
        }
        return new byte[0];
    }

    /**
     * 构建针对【图片序列】的命令
     */
    private static String buildCommand(@NonNull File workDir, @NonNull String outputPath, int frameCount,
                                       int width, int height, float duration, int maxFrameRate) {

        double fps = (double) frameCount / duration;
        fps = Math.max(MIN_DURATION, Math.min(fps, maxFrameRate));
        String frameRateStr = String.format(Locale.US, "%.2f", fps);

        String pattern = new File(workDir, CustomDialUtil.IMAGE_FILE_PREFIX + "%d" + CustomDialUtil.IMAGE_SUFFIX).getAbsolutePath();

        String filterComplex = "\"[0:v]split[v0][v1]; " +
                "[v0]palettegen=reserve_transparent=on:max_colors=128:stats_mode=diff[p]; " +
                "[v1][p]paletteuse=alpha_threshold=128:dither=none:diff_mode=rectangle\"";

        // -framerate: 输入速度
        // -i: 输入列表文件
        // -vf: 滤镜链 (布局 + fps输出)
        // -t: 限制时长
        // -loop 0: 无限循环
        // -pix_fmt: 指定像素格式
        // 【关键】指定像素格式为 rgb8 (GIF 的 RGBA 模式) 并强制格式为 gif。这确保了透明度不会被丢弃变成黑色背景
        StringBuilder cmd = new StringBuilder();
        cmd.append("-framerate ").append(frameRateStr).append(" ");
        cmd.append("-f image2 ");
        cmd.append("-i ").append(pattern).append(" ");
//        cmd.append("-vf ").append(filterComplex).append(" ");
        cmd.append("-filter_complex ").append(filterComplex).append(" ");
        cmd.append("-gifflags ").append("+transdiff").append(" ");
        cmd.append("-gifflags ").append("-offsetting").append(" ");
        cmd.append("-t ").append(duration).append(" ");
        cmd.append("-loop 0 ");
        // cmd.append("-pix_fmt rgb8 -f gif ");
        cmd.append("-y "); // 覆盖输出
        cmd.append("'").append(outputPath).append("'");

        return cmd.toString();
    }

    private static <T> void callbackFailed(String method, OnActionCallback<T> callback, BaseError error) {
        if (null == error) return;
        JL_Log.e(TAG, "callbackFailed", RcspUtil.formatString("(%s) ---> %s", method, error));
        if (null == callback) return;
        callback.onFail(error);
    }

    /**
     * 单帧数据模型
     */
    public static class GifFrame {
        public Bitmap bitmap;
        public int durationMs; // 该帧持续的时间 (毫秒)

        public GifFrame(Bitmap bitmap, int durationMs) {
            this.bitmap = bitmap;
            this.durationMs = durationMs;
        }

        public void recycle() {
            if (bitmap != null && !bitmap.isRecycled()) {
                bitmap.recycle();
            }
        }
    }


    /**
     * 内部适配器类：解决 LruBitmapPool 不实现 BitmapProvider 的问题
     */
    private static class PoolAdapter implements GifDecoder.BitmapProvider {
        private final LruBitmapPool pool;

        PoolAdapter(LruBitmapPool pool) {
            this.pool = pool;
        }

        @NonNull
        @Override
        public Bitmap obtain(int width, int height, @NonNull Bitmap.Config config) {
            return pool.get(width, height, config);
        }

        @Override
        public void release(@NonNull Bitmap bitmap) {
            pool.put(bitmap);
        }

        @NonNull
        @Override
        public byte[] obtainByteArray(int size) {
            return new byte[size];
        }

        @Override
        public void release(@NonNull byte[] bytes) {

        }

        @NonNull
        @Override
        public int[] obtainIntArray(int size) {
            return new int[size];
        }

        @Override
        public void release(@NonNull int[] array) {

        }
    }

}
