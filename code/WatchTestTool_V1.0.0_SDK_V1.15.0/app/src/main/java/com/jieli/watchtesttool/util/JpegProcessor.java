package com.jieli.watchtesttool.util;

import androidx.annotation.NonNull;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.Arrays;

/**
 * JpegProcessor
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/5/27 16:47
 * note: JPEG图像处理器
 */
public class JpegProcessor {

    private static final String TAG = "JpegProcessor";


    /**
     * 分割JPEG图像
     *
     * @param jpegFile JPEG文件
     */
    public static JpegData splitJpeg(@NonNull File jpegFile) throws RuntimeException, IOException {
        return splitJpeg(readAllBytes(jpegFile));
    }

    /**
     * 分割JPEG图像数据
     *
     * @param jpegData JPEG图像数据
     * @return JPEG数据
     */
    public static JpegData splitJpeg(@NonNull byte[] jpegData) throws RuntimeException {
        if (jpegData.length < 2 || jpegData[0] != (byte) 0xFF || jpegData[1] != (byte) 0xD8) {
            throw new RuntimeException("Invalid JPEG: missing SOI marker.");
        }
        final int dataLen = jpegData.length;
        int pos = 2;
        while (pos < dataLen - 1) {
            if (jpegData[pos] == (byte) 0xFF && jpegData[pos + 1] != (byte) 0x00) {
                int marker = jpegData[pos + 1] & 0xFF;
                if (marker == 0xDA) { // SOS
                    // 读取 SOS 段长度
                    int len = ((jpegData[pos + 2] & 0xFF) << 8) | (jpegData[pos + 3] & 0xFF);
                    int headerEnd = pos + 2 + len; // SOS 段之后的第一个字节索引
                    byte[] header = Arrays.copyOfRange(jpegData, 0, headerEnd);
                    byte[] imageData = Arrays.copyOfRange(jpegData, headerEnd, dataLen);
                    return new JpegData(header, imageData);
                }
                // 跳过其他段
                if (pos + 3 >= dataLen) break;
                int segmentLen = ((jpegData[pos + 2] & 0xFF) << 8) | (jpegData[pos + 3] & 0xFF);
                pos += 2 + segmentLen;
            } else {
                pos++;
            }
        }
        throw new RuntimeException("SOS marker not found in JPEG data.");
    }

    // ---------- 辅助方法 ----------
    public static byte[] readAllBytes(File file) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try (FileInputStream fis = new FileInputStream(file)) {
            byte[] buffer = new byte[4096];
            int bytesRead;
            while ((bytesRead = fis.read(buffer)) != -1) {
                bos.write(buffer, 0, bytesRead);
            }
        }
        return bos.toByteArray();
    }

    /**
     * 检查 JPEG 字节数组中是否包含 DRI 段 (0xFF 0xDD)
     */
    public static boolean hasDRI(byte[] jpegBytes) {
        for (int i = 0; i < jpegBytes.length - 1; i++) {
            if (jpegBytes[i] == (byte) 0xFF && jpegBytes[i + 1] == (byte) 0xDD) {
                return true;
            }
        }
        return false;
    }

    /**
     * 解析 JPEG 头，得到设备端解码所需的格式要素
     * <p>
     * 设备端对 JPEG 的要求：<b>YCrCb、SOF0（基线）、YUV 4:4:4 / 4:2:2 / 4:2:0、不带 DRI（重启间隔）</b>。
     * 本方法只做解析与判定，不修改数据；调用方据此决定这一帧要不要下发。
     * </p>
     *
     * @param jpegBytes 完整 JPEG 数据
     * @return 解析结果（不满足要求时 {@link JpegFormat#supported} 为 false，{@link JpegFormat#reason} 给出原因）
     */
    public static JpegFormat parseFormat(@NonNull byte[] jpegBytes) {
        final JpegFormat format = new JpegFormat();
        if (jpegBytes.length < 4
                || (jpegBytes[0] & 0xFF) != 0xFF || (jpegBytes[1] & 0xFF) != 0xD8) {
            format.reason = "缺少 SOI";
            return format;
        }
        int scanStart = -1;
        int pos = 2;
        while (pos + 3 < jpegBytes.length) {
            if ((jpegBytes[pos] & 0xFF) != 0xFF) {
                pos++;
                continue;
            }
            final int marker = jpegBytes[pos + 1] & 0xFF;
            // 填充字节、TEM、RSTn、EOI：无长度字段，直接跳过
            if (marker == 0x00 || marker == 0x01 || (marker >= 0xD0 && marker <= 0xD9)) {
                pos += 2;
                continue;
            }
            final int segLen = ((jpegBytes[pos + 2] & 0xFF) << 8) | (jpegBytes[pos + 3] & 0xFF);
            if (segLen < 2 || pos + 2 + segLen > jpegBytes.length) {
                format.reason = "段长度非法";
                return format;
            }
            if (marker >= 0xC0 && marker <= 0xCF && marker != 0xC4 && marker != 0xC8 && marker != 0xCC) {
                // SOFn：帧头
                format.sofMarker = marker;
                format.precision = jpegBytes[pos + 4] & 0xFF;
                format.height = ((jpegBytes[pos + 5] & 0xFF) << 8) | (jpegBytes[pos + 6] & 0xFF);
                format.width = ((jpegBytes[pos + 7] & 0xFF) << 8) | (jpegBytes[pos + 8] & 0xFF);
                format.components = jpegBytes[pos + 9] & 0xFF;
                int[] h = new int[format.components];
                int[] v = new int[format.components];
                for (int i = 0; i < format.components; i++) {
                    final int base = pos + 10 + i * 3 + 1;
                    if (base >= jpegBytes.length) break;
                    h[i] = (jpegBytes[base] >> 4) & 0x0F;
                    v[i] = jpegBytes[base] & 0x0F;
                }
                format.subsampling = describeSubsampling(h, v);
            } else if (marker == 0xDD) {
                format.hasDri = true;
            } else if (marker == 0xDA) {
                // SOS：扫描数据从本段之后开始
                scanStart = pos + 2 + segLen;
                format.headerSize = scanStart;
                break;
            }
            pos += 2 + segLen;
        }
        // 扫描数据里出现 RSTn（0xFFD0~0xFFD7）说明用了重启间隔；熵编码数据里的 0xFF 必须跟 0x00，
        // 所以这里不会误判
        if (scanStart > 0) {
            for (int i = scanStart; i + 1 < jpegBytes.length; i++) {
                if ((jpegBytes[i] & 0xFF) != 0xFF) continue;
                final int marker = jpegBytes[i + 1] & 0xFF;
                if (marker == 0x00 || marker == 0xFF) continue;
                if (marker >= 0xD0 && marker <= 0xD7) {
                    format.hasRestartMarker = true;
                    break;
                }
                if (marker == 0xD9) break; // EOI
            }
        }
        format.evaluate();
        return format;
    }

    /**
     * 由各分量的采样因子推断 YUV 采样格式
     *
     * @param h 各分量水平采样因子
     * @param v 各分量垂直采样因子
     * @return "4:4:4" / "4:2:2" / "4:2:0" / 其它形式的描述
     */
    private static String describeSubsampling(int[] h, int[] v) {
        if (h.length < 3 || v.length < 3) {
            return "分量数不足(" + h.length + ")";
        }
        final String factors = "(" + h[0] + "x" + v[0] + "," + h[1] + "x" + v[1] + "," + h[2] + "x" + v[2] + ")";
        if (h[0] == 1 && v[0] == 1 && h[1] == 1 && v[1] == 1 && h[2] == 1 && v[2] == 1) {
            return "4:4:4";
        }
        if (h[0] == 2 && v[0] == 1 && h[1] == 1 && v[1] == 1 && h[2] == 1 && v[2] == 1) {
            return "4:2:2";
        }
        if (h[0] == 2 && v[0] == 2 && h[1] == 1 && v[1] == 1 && h[2] == 1 && v[2] == 1) {
            return "4:2:0";
        }
        return "其它" + factors;
    }


    /**
     * JPEG 格式要素（供设备端兼容性判定）
     * <p>
     * 判定依据：设备要求 <b>YCrCb（3 分量）+ SOF0 基线 + YUV 4:4:4/4:2:2/4:2:0 + 无 DRI/重启标记</b>。
     * </p>
     */
    public static class JpegFormat {

        /**
         * SOF 标记（0xC0=SOF0 基线，0xC1=SOF1 扩展顺序，0xC2=SOF2 渐进…）
         */
        public int sofMarker = 0;
        /**
         * 位深（通常 8）
         */
        public int precision = 0;
        public int width = 0;
        public int height = 0;
        /**
         * 分量数（3 表示 YCrCb）
         */
        public int components = 0;
        /**
         * YUV 采样格式描述
         */
        public String subsampling = "未知";
        /**
         * SOS 段结束位置（等于表头字节数：SOI 到 SOS 段尾）
         */
        public int headerSize = 0;
        /**
         * 是否带 DRI 段（定义重启间隔）
         */
        public boolean hasDri = false;
        /**
         * 扫描数据里是否出现 RSTn 重启标记
         */
        public boolean hasRestartMarker = false;
        /**
         * 是否满足设备解码要求
         */
        public boolean supported = false;
        /**
         * 不满足要求的原因（supported 为 true 时为空）
         */
        public String reason = "";

        /**
         * 依据设备要求判定是否可用，并记录原因
         */
        void evaluate() {
            final StringBuilder reasonBuilder = new StringBuilder();
            if (sofMarker != 0xC0) {
                reasonBuilder.append("非SOF0基线(").append(sofName(sofMarker)).append(");");
            }
            if (components != 3) {
                reasonBuilder.append("非YCrCb三分量(").append(components).append(");");
            }
            if (!"4:4:4".equals(subsampling) && !"4:2:2".equals(subsampling) && !"4:2:0".equals(subsampling)) {
                reasonBuilder.append("采样格式不支持").append(subsampling).append(";");
            }
            if (hasDri) {
                reasonBuilder.append("带DRI;");
            }
            if (hasRestartMarker) {
                reasonBuilder.append("带RSTn重启标记;");
            }
            reason = reasonBuilder.toString();
            supported = reason.isEmpty();
        }

        private static String sofName(int marker) {
            switch (marker) {
                case 0xC0:
                    return "SOF0";
                case 0xC1:
                    return "SOF1";
                case 0xC2:
                    return "SOF2";
                case 0xC3:
                    return "SOF3";
                case 0xC9:
                    return "SOF9";
                case 0xCA:
                    return "SOF10";
                default:
                    return "0x" + Integer.toHexString(marker);
            }
        }

        @Override
        public String toString() {
            return "JpegFormat{" + sofName(sofMarker) + ", " + width + "x" + height
                    + ", components=" + components + ", " + subsampling
                    + ", dri=" + hasDri + ", rst=" + hasRestartMarker
                    + ", supported=" + supported
                    + (supported ? "" : ", reason='" + reason + "'") + "}";
        }
    }

    public static class JpegData {
        /**
         * 头部信息
         * <p>
         * 从 SOI 到 SOS 段结束的全部字节
         * </p>
         */
        public final byte[] headerData;
        /**
         * 图像数据
         * <p>
         * 压缩图像数据（含 EOI）
         * </p>
         */
        public final byte[] imageData;

        public JpegData(byte[] headerData, byte[] imageData) {
            this.headerData = headerData;
            this.imageData = imageData;
        }

        /**
         * 构建JPEG图像
         *
         * @return JPEG图像数据
         */
        public byte[] buildJpeg() {
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            try {
                if (null != headerData) {
                    output.write(headerData);
                }
                if (null != imageData) {
                    output.write(imageData);
                }
            } catch (IOException ignore) {

            }
            return output.toByteArray();
        }

    }
}
