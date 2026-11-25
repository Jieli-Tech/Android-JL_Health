package com.jieli.healthaide.util.image;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.RectF;
import android.net.Uri;

import androidx.annotation.NonNull;

import com.jieli.healthaide.data.constant.Shape;
import com.jieli.healthaide.util.FileUtil;
import com.jieli.jl_rcsp.util.JL_Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * ImageCropper
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/3/2
 * note: 图像裁剪
 */
public class ImageCropper {

    private static final String TAG = ImageCropper.class.getSimpleName();

    public static boolean cropAndSaveImage(
            @NonNull Context context,
            @NonNull Uri inputUri,
            @NonNull String outputPath,
            int outputWidth,
            int outputHeight,
            @NonNull Shape shape,
            int cornerRadius) {
        try {
            Bitmap bitmap = getBitmapFromUri(context, inputUri);
            if (null == bitmap) return false;
            return cropAndSaveImage(bitmap, outputPath, outputWidth, outputHeight, shape, cornerRadius);
        } catch (IOException ignore) {
        }
        return false;

    }

    public static boolean cropAndSaveImage(
            @NonNull String inputPath,
            @NonNull String outputPath,
            int outputWidth,
            int outputHeight,
            @NonNull Shape shape,
            int cornerRadius) {
        Bitmap bitmap = BitmapFactory.decodeFile(inputPath);
        if (null == bitmap) return false;
        return cropAndSaveImage(bitmap, outputPath, outputWidth, outputHeight, shape, cornerRadius);
    }

    /**
     * 裁剪并保存图像（支持自定义输出宽高）
     *
     * @param sourceBitmap  原始 Bitmap
     * @param outputPath    输出文件路径
     * @param outputWidth   输出宽度（px）
     * @param outputHeight  输出高度（px）
     * @param shape         裁剪形状
     * @param cornerRadius  圆角半径（仅 ROUNDED_RECT 有效）
     * @return 是否保存成功
     */
    public static boolean cropAndSaveImage(
            @NonNull Bitmap sourceBitmap,
            @NonNull String outputPath,
            int outputWidth,
            int outputHeight,
            @NonNull Shape shape,
            int cornerRadius) {
        try {
            Bitmap cropped = cropBitmap(sourceBitmap, outputWidth, outputHeight, shape, cornerRadius);
            File outputFile = new File(outputPath);
            boolean result = saveBitmapToFile(cropped, outputFile);
            cropped.recycle();
            if (!result) {
                FileUtil.deleteFile(outputFile);
            }
            return result;
        } catch (Exception ignore) {

        }
        return false;
    }

    private static Bitmap cropBitmap(Bitmap source, int outW, int outH,
                                     @NonNull Shape shape, int cornerRadius) {
        if (source == null || source.getWidth() == 0 || source.getHeight() == 0) {
            throw new IllegalArgumentException("Source bitmap is invalid");
        }

        // 对于圆形，强制输出为正方形
        int finalOutW = outW;
        int finalOutH = outH;
        if (shape == Shape.CIRCLE) {
            int size = Math.min(outW, outH);
            finalOutW = finalOutH = size;
        }

        // 第一步：从原始图中裁剪出与目标宽高比例一致的区域（居中裁剪）
        Bitmap proportionalBitmap = cropToAspectRatio(source, finalOutW, finalOutH);

        // 第二步：缩放到目标尺寸
        Bitmap scaled = Bitmap.createScaledBitmap(proportionalBitmap, finalOutW, finalOutH, true);
        if (proportionalBitmap != scaled) {
            proportionalBitmap.recycle();
        }

        // 第三步：根据形状应用遮罩
        switch (shape) {
            case CIRCLE:
                return toCircleBitmap(scaled);
            case ROUNDED_RECT:
                return toRoundedBitmap(scaled, cornerRadius);
            case SQUARE:
            default:
                return scaled;
        }
    }

    /**
     * 从原始 Bitmap 中裁剪出与目标宽高比一致的区域（居中裁剪）
     */
    private static Bitmap cropToAspectRatio(Bitmap source, int targetW, int targetH) {
        if (targetW <= 0 || targetH <= 0) {
            throw new IllegalArgumentException("Target width/height must be > 0");
        }

        float targetRatio = (float) targetW / targetH;
        int srcW = source.getWidth();
        int srcH = source.getHeight();
        float srcRatio = (float) srcW / srcH;

        int x = 0, y = 0, w = srcW, h = srcH;

        if (srcRatio > targetRatio) {
            // 源图更“宽”，需裁左右
            w = (int) (srcH * targetRatio);
            x = (srcW - w) / 2;
        } else if (srcRatio < targetRatio) {
            // 源图更“高”，需裁上下
            h = (int) (srcW / targetRatio);
            y = (srcH - h) / 2;
        }
        // 如果比例相同，则不裁剪

        return Bitmap.createBitmap(source, x, y, w, h);
    }

    // 转为圆形（输入必须是正方形）
    private static Bitmap toCircleBitmap(Bitmap bitmap) {
        if (bitmap.getWidth() != bitmap.getHeight()) {
            throw new IllegalArgumentException("Circle bitmap must be square");
        }
        Bitmap.Config config = bitmap.getConfig();
        if (null == config) {
            config = Bitmap.Config.ARGB_8888;
        }
        Bitmap output = Bitmap.createBitmap(bitmap.getWidth(), bitmap.getHeight(), config);
        Canvas canvas = new Canvas(output);
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Rect rect = new Rect(0, 0, bitmap.getWidth(), bitmap.getHeight());

        float radius = (float) Math.min(bitmap.getWidth(), bitmap.getHeight()) / 2f;

        canvas.drawARGB(0, 0, 0, 0);
        canvas.drawCircle(bitmap.getWidth() / 2f, bitmap.getHeight() / 2f,
                radius, paint);
        paint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_IN));
        canvas.drawBitmap(bitmap, rect, rect, paint);
        return output;
    }

    // 转为圆角矩形
    private static Bitmap toRoundedBitmap(Bitmap bitmap, int radius) {
        if (bitmap == null) return null;
        // 【重要修改】强制使用 ARGB_8888，因为 RGB_565 不支持透明通道
        // 即使原图是 RGB_565，输出也必须是 ARGB_8888 才能存住透明背景
        Bitmap.Config config = Bitmap.Config.ARGB_8888;

        Bitmap output = Bitmap.createBitmap(bitmap.getWidth(), bitmap.getHeight(), config);
        Canvas canvas = new Canvas(output);
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Rect rect = new Rect(0, 0, bitmap.getWidth(), bitmap.getHeight());
        final RectF rectF = new RectF(rect);

        canvas.drawARGB(0, 0, 0, 0);
        // 自动限制圆角不超过宽高的一半
        float r = Math.min(radius, Math.min(bitmap.getWidth(), bitmap.getHeight()) / 2f);
        JL_Log.d("ImageCropper", "toRoundedBitmap", "r : " + r + ", radius : " + radius);
        canvas.drawRoundRect(rectF, r, r, paint);
        paint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_IN));
        canvas.drawBitmap(bitmap, rect, rect, paint);
        return output;
    }

    // 保存 Bitmap 到文件
    private static boolean saveBitmapToFile(Bitmap bitmap, File file) {
        JL_Log.d("ImageCropper", "saveBitmapToFile", "file : " + file.getPath());
        try (FileOutputStream fos = new FileOutputStream(file)) {
            String ext = getFileExtension(file.getName()).toLowerCase();
            Bitmap.CompressFormat format = "png".equals(ext) ?
                    Bitmap.CompressFormat.PNG : Bitmap.CompressFormat.JPEG;
            return bitmap.compress(format, 100, fos);
        } catch (IOException ignore) {
            return false;
        }
    }

    private static String getFileExtension(String fileName) {
        int lastDot = fileName.lastIndexOf('.');
        return lastDot > 0 ? fileName.substring(lastDot + 1) : "jpg";
    }

    // 工具方法：从 Uri 获取 Bitmap
    public static Bitmap getBitmapFromUri(@NonNull Context context, @NonNull Uri uri) throws IOException {
        InputStream inputStream = context.getContentResolver().openInputStream(uri);
        return BitmapFactory.decodeStream(inputStream);
    }
}
