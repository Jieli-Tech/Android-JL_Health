package com.jieli.watchtesttool.util;

import androidx.annotation.NonNull;

import com.arthenica.ffmpegkit.FFmpegKit;
import com.arthenica.ffmpegkit.FFprobeKit;
import com.arthenica.ffmpegkit.MediaInformation;
import com.arthenica.ffmpegkit.ReturnCode;
import com.arthenica.ffmpegkit.StreamInformation;
import com.jieli.jl_rcsp.constant.WatchError;
import com.jieli.jl_rcsp.interfaces.OnOperationCallback;
import com.jieli.jl_rcsp.model.base.BaseError;
import com.jieli.jl_rcsp.util.JL_Log;
import com.jieli.jl_rcsp.util.RcspUtil;
import com.jieli.jl_rcsp.util.WatchUtil;
import com.jieli.watchtesttool.data.bean.streaming.VideoInfo;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.List;
import java.util.Locale;

/**
 * FFmpegUtil
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/5/27 15:47
 * note: FFmpeg工具类
 */
public class FFmpegUtil {
    private static final String TAG = "FFmpegUtil";

    /// YUV格式

    public static final String YUV_FORMAT_J_420 = "yuvj420p";
    public static final String YUV_FORMAT_J_422 = "yuvj422p";
    public static final String YUV_FORMAT_J_444 = "yuvj444p";

    /// 显示效果
    /**
     * 填充效果(平铺)
     *
     * <p>
     * 效果说明: 直接把画面缩放到指定的分辨率<br/>
     * 优点: 画面完整，处理速度较快<br/>
     * 缺点: 可能会导致画面拉伸
     * </p>
     */
    public static final String EFFECT_FILL = "fill";
    /**
     * 居中效果
     * <p>
     * 效果说明: 保持原视频宽高比，将画面缩放到指定的分辨率，并居中显示，其他区域补充黑色<br/>
     * 优点: 画面完整且不会拉伸，处理速度中等<br/>
     * 缺点: 可能会导致画面显示黑边
     * </p>
     */
    public static final String EFFECT_CENTER = "center";
    /**
     * 居中裁剪效果(推荐)
     * <p>
     * 效果说明: 以原视频最小边按照指定的分辨率宽高比进行缩放，再居中裁剪<br/>
     * 优点: 画面不会拉伸，铺满屏幕<br/>
     * 缺点: 画面可能不全，处理速度较慢
     * </p>
     */
    public static final String EFFECT_CENTER_CROP = "center_crop";


    /**
     * 默认图片质量
     */
    public static final int DEFAULT_IMAGER_QUALITY = 2;
    /**
     * 默认视频质量
     * <p>
     * 27 对应 {@link #getH264BitrateKbps(int)} 的 900kbps：实测设备端软解约 10 fps，
     * 原先 23（1200kbps）运动时 P 帧会涨到 20KB 以上、瞬时解码不过来导致花屏，
     * 适当提高质量值换取更小的帧体积。用户仍可在界面上手动调整（18~35）。
     * </p>
     */
    public static final int DEFAULT_VIDEO_QUALITY = 27;

    /**
     * H264流媒体数据回调接口
     */
    public interface OnH264StreamCallback {
        /**
         * 转码开始
         */
        void onTranscodeStart();

        /**
         * H264流媒体数据回调
         *
         * @param data       H264数据帧
         * @param isKeyFrame 是否为关键帧
         */
        void onH264Data(byte[] data, boolean isKeyFrame);

        /**
         * 转码结束
         *
         * @param filePath   输入文件路径
         * @param resultCode 结果码
         * @param message    描述信息
         */
        void onTranscodeEnd(String filePath, int resultCode, String message);
    }


    /**
     * 获取视频信息
     *
     * @param filePath 文件路径
     * @param callback 结果回调(子线程回调)
     */
    public static void getVideoInfo(@NonNull String filePath, OnOperationCallback<VideoInfo> callback) {
        FFprobeKit.getMediaInformationAsync(filePath, session -> {
            MediaInformation info = session.getMediaInformation();
            if (null == info) {
                WatchUtil.callbackOperationFailed(TAG, "getVideoInfo", callback,
                        new BaseError(WatchError.ERR_PARSE_DATA, "ffprobe returned null"));
                return;
            }
            try {
                VideoInfo videoInfo = new VideoInfo(filePath)
                        .setFormatName(info.getFormat())
                        .setDuration(Double.parseDouble(info.getDuration()))
                        .setBitRate(Long.parseLong(info.getBitrate()));
                // 解析视频流
                List<StreamInformation> streams = info.getStreams();
                if (null != streams) {
                    for (StreamInformation stream : streams) {
                        String type = stream.getType();
                        if ("video".equalsIgnoreCase(type)) {
                            videoInfo.setVideoStreamIndex(Math.toIntExact(stream.getIndex()))
                                    .setVideoCodec(stream.getCodec())
                                    .setWidth(Math.toIntExact(stream.getWidth()))
                                    .setHeight(Math.toIntExact(stream.getHeight()));
                            // 平均帧率
                            String avgFps = stream.getAverageFrameRate();
                            videoInfo.setFps(parseFraction(avgFps))
                                    .setPixelFormat(stream.getStringProperty("pix_fmt"));

                            String vBitrate = stream.getBitrate();
                            if (vBitrate != null && !vBitrate.isEmpty()) {
                                videoInfo.setVideoBitRate(Long.parseLong(vBitrate));
                            }
                        } else if ("audio".equalsIgnoreCase(type)) {
                            videoInfo.setAudioStreamIndex(Math.toIntExact(stream.getIndex()))
                                    .setAudioCodec(stream.getCodec());
                            String sRate = stream.getSampleRate();
                            if (sRate != null && !sRate.isEmpty()) {
                                videoInfo.setSampleRate(Integer.parseInt(sRate));
                            }
                            String ch = stream.getChannelLayout();
                            if (ch != null && !ch.isEmpty()) {
                                // ⚠️ getChannelLayout() 返回的是 "mono"/"stereo"/"5.1" 这类布局名，不是声道数；
                                // 直接 parseInt 会在任何带音轨的视频上抛 NumberFormatException，
                                // 让整个 getVideoInfo 失败（实测 SVID_*.mp4、360x360_裁切.mp4 都因此推流失败）。
                                // 声道数取 ffprobe 的数值字段 channels
                                Long channels = stream.getNumberProperty("channels");
                                if (null != channels) {
                                    videoInfo.setChannels(channels.intValue());
                                }
                            }
                        }
                    }
                }
                if (null != callback) {
                    callback.onSuccess(videoInfo);
                }
            } catch (Exception e) {
                WatchUtil.callbackOperationFailed(TAG, "getVideoInfo", callback, new BaseError(WatchError.ERR_IO_EXCEPTION,
                        "Failed to parse video information : " + e.getMessage() + ",\n File path : " + filePath));
            }
        });
    }


    /**
     * 视频转为JPEG图像序列
     *
     * <p>
     * 完整流程：输入视频 -> AVI -> JPEG 序列。
     * </p>
     *
     * @param param    视频转码图片序列参数
     * @param callback 结果回调(子线程回调)
     */
    public static void processVideoToJpeg(@NonNull ProcessVideoToJpegParam param, OnOperationCallback<ProcessVideoToJpegParam> callback) {
        ConvertAviParam convertAviParam = new ConvertAviParam(param.inputPath, param.outputAviPath,
                param.width, param.height, param.fps, param.yuvFormat, param.quality, param.displayEffect);
        convertToAvi(convertAviParam, new OnOperationCallback<String>() {
            @Override
            public void onSuccess(String result) {
                ExtractJpegParam extractJpegParam = new ExtractJpegParam(param.outputAviPath, param.outputDirPath,
                        param.outputPattern, param.yuvFormat, param.quality);
                extractJpegSequence(extractJpegParam, new OnOperationCallback<String>() {
                    @Override
                    public void onSuccess(String result) {
                        JL_Log.d(TAG, "processVideoToJpeg", "Video processing successful.");
                        if (null != callback) {
                            callback.onSuccess(param);
                        }
                    }

                    @Override
                    public void onFailed(BaseError error) {
                        WatchUtil.callbackOperationFailed(TAG, "processVideoToJpeg", callback, error);
                    }
                });
            }

            @Override
            public void onFailed(BaseError error) {
                WatchUtil.callbackOperationFailed(TAG, "processVideoToJpeg", callback, error);
            }
        });
    }


    /**
     * 将视频转为 MJPEG 编码的 AVI 文件
     *
     * @param param    转码AVI参数
     * @param callback 结果回调(子线程回调)
     */
    public static void convertToAvi(@NonNull ConvertAviParam param, OnOperationCallback<String> callback) {
        final String outputAviPath = param.outputAviPath;
        // 构建 AVI 转码命令
        String cmd = param.buildCommand();
        JL_Log.d(TAG, "convertAvi", "cmd : " + cmd);
        // 执行ffmpeg 命令
        FFmpegKit.executeAsync(cmd, fFmpegSession -> {
            if (ReturnCode.isSuccess(fFmpegSession.getReturnCode())) {
                JL_Log.d(TAG, "convertAvi", "AVI video transcoding successful. File path : " + outputAviPath);
                if (null != callback) {
                    callback.onSuccess(outputAviPath);
                }
                return;
            }
            FileUtil.deleteFile(outputAviPath);
            String message = "AVI video transcoding failed. Message : " + fFmpegSession.getFailStackTrace();
            WatchUtil.callbackOperationFailed(TAG, "convertAvi", callback, new BaseError(WatchError.ERR_OP_FAILED, message));
        });
    }

    /**
     * 从AVI视频提取JPEG图片序列（无 DRI，基线 SOF0）
     *
     * @param param    提取参数
     * @param callback 结果回调(子线程回调)
     */
    public static void extractJpegSequence(@NonNull ExtractJpegParam param, OnOperationCallback<String> callback) {
        final String outputDirPath = param.outputDirPath;
        File dirFile = new File(outputDirPath);
        if (dirFile.exists()) { //删除旧的文件夹
            FileUtil.deleteFile(dirFile);
        }
        if (!dirFile.mkdir()) { //创建文件夹失败
            WatchUtil.callbackOperationFailed(TAG, "extractJpegSequence", callback,
                    new BaseError(WatchError.ERR_IO_EXCEPTION, "Failed to create output folder. " + outputDirPath));
            return;
        }
        String cmd = param.buildCommand();
        JL_Log.d(TAG, "extractJpegSequence", "cmd : " + cmd);
        // 执行ffmpeg 命令
        FFmpegKit.executeAsync(cmd, fFmpegSession -> {
            if (ReturnCode.isSuccess(fFmpegSession.getReturnCode())) {
                JL_Log.d(TAG, "extractJpegSequence", "JPEG sequence extraction successful. Folder path : " + outputDirPath);
                if (null != callback) {
                    callback.onSuccess(outputDirPath);
                }
                return;
            }
            FileUtil.deleteFile(outputDirPath);
            String message = "Failed to extract JPEG sequence. " + fFmpegSession.getFailStackTrace();
            WatchUtil.callbackOperationFailed(TAG, "extractJpegSequence", callback,
                    new BaseError(WatchError.ERR_OP_FAILED, message));
        });
    }

    /**
     * 将视频转为H264流
     *
     * @param param    转码Mp4参数
     * @param callback H264流媒体数据回调(子线程回调)
     */
    public static void processVideoToH264(@NonNull ConvertMp4Param param, OnH264StreamCallback callback) {
        final String inputPath = param.inputPath;
        convertToMp4(param, new OnOperationCallback<String>() {

            @Override
            public void onSuccess(String result) {
                convertH264Stream(result, callback);
            }

            @Override
            public void onFailed(BaseError error) {
                callbackConvertH264Error(callback, inputPath, error.getSubCode(), error.getMessage());
            }
        });
    }

    /**
     * 将MP4/AVI格式视频转码为MP4视频
     *
     * @param param    转码MP4参数
     * @param callback 结果回调(子线程回调)
     */
    public static void convertToMp4(@NonNull ConvertMp4Param param, OnOperationCallback<String> callback) {
        File inputFile = new File(param.inputPath);
        if (!inputFile.exists() || !inputFile.isFile()) {
            WatchUtil.callbackOperationFailed(TAG, "convertToMp4", callback,
                    new BaseError(WatchError.ERR_FAT_NO_FILE, "Input file not found: " + param.inputPath));
            return;
        }

        String fileName = inputFile.getName().toLowerCase(Locale.ENGLISH);
        if (!fileName.endsWith(".mp4") && !fileName.endsWith(".avi")) {
            WatchUtil.callbackOperationFailed(TAG, "convertToMp4", callback,
                    new BaseError(WatchError.ERR_INVALID_PARAMETER, "Input file is not MP4 or AVI format: " + param.inputPath));
            return;
        }

        final String outputMp4Path = param.outputMp4Path;
        String cmd = param.buildCommand();
        JL_Log.d(TAG, "convertToMp4", "cmd : " + cmd);

        FFmpegKit.executeAsync(cmd, session -> {
            if (ReturnCode.isSuccess(session.getReturnCode())) {
                JL_Log.d(TAG, "convertToMp4", "MP4 transcoding successful. File path : " + outputMp4Path);
                if (null != callback) {
                    callback.onSuccess(outputMp4Path);
                }
                return;
            }
            FileUtil.deleteFile(outputMp4Path);
            String message = "MP4 transcoding failed. Message : " + session.getFailStackTrace();
            WatchUtil.callbackOperationFailed(TAG, "convertToMp4", callback, new BaseError(WatchError.ERR_OP_FAILED, message));
        });
    }

    /**
     * 将MP4文件转码为H264流并推送数据
     *
     * @param inputMp4Path 输入MP4文件路径
     * @param callback     H264流回调接口(子线程回调)
     */
    public static void convertH264Stream(@NonNull String inputMp4Path, @NonNull OnH264StreamCallback callback) {
        File inputFile = new File(inputMp4Path);
        if (!inputFile.exists() || !inputFile.isFile()) {
            callbackConvertH264Error(callback, inputMp4Path, WatchError.ERR_FAT_NO_FILE,
                    "Input file not found: " + inputMp4Path);
            return;
        }

        String fileName = inputFile.getName();
        if (!fileName.toLowerCase().endsWith(".mp4")) {
            callbackConvertH264Error(callback, inputMp4Path, WatchError.ERR_INVALID_PARAMETER,
                    "Input file is not MP4 format: " + inputMp4Path);
            return;
        }

        File tempH264File;
        try {
            tempH264File = File.createTempFile("h264_stream_", ".h264");
        } catch (IOException e) {
            callbackConvertH264Error(callback, inputMp4Path, WatchError.ERR_IO_EXCEPTION,
                    "Failed to create temp file: " + e.getMessage());
            return;
        }

        final String tempH264Path = tempH264File.getAbsolutePath();
        String cmd = String.format(Locale.ENGLISH, "-i %s -c:v copy -bsf:v h264_mp4toannexb -f h264 -y %s",
                inputMp4Path, tempH264Path);
        JL_Log.d(TAG, "convertH264Stream", "cmd : " + cmd);
        callback.onTranscodeStart();
        FFmpegKit.executeAsync(cmd, session -> {
            if (ReturnCode.isSuccess(session.getReturnCode())) {
                JL_Log.d(TAG, "convertH264Stream", "H264 transcoding successful. File path : " + tempH264Path);
                try {
                    readAndPushH264Data(tempH264Path, callback);
                    callbackConvertH264Error(callback, inputMp4Path, WatchError.ERR_NONE,
                            "H264 stream conversion completed successfully");
                } catch (IOException e) {
                    callbackConvertH264Error(callback, inputMp4Path, WatchError.ERR_IO_EXCEPTION,
                            "Failed to read H264 data: " + e.getMessage());
                } finally {
                    FileUtil.deleteFile(tempH264Path);
                }
                return;
            }
            FileUtil.deleteFile(tempH264Path);
            callbackConvertH264Error(callback, inputMp4Path, WatchError.ERR_OP_FAILED,
                    "H264 transcoding failed. Message : " + session.getFailStackTrace());
        });
    }

    /**
     * 停止所有正在进行的ffmpeg的操作
     */
    public static void cancelAllSessions() {
        JL_Log.d(TAG, "cancelAllSessions", "Stop all sessions.");
        FFmpegKit.cancel();
    }

    /**
     * 读取H264文件并推送数据帧
     * <p>
     * H264流格式：每个帧以起始码(00 00 00 01 或 00 00 01)开始<br/>
     * 一帧包含多个NAL单元：SPS(7) + PPS(8) + IDR(5) 或 P(1)<br/>
     * 帧边界：SPS/PPS 视为<b>下一个</b> IDR 帧的起始。遇到 slice NAL(type 1或5) 时，
     * 上一帧截到 SPS 起点（若有），新帧从 SPS 起点开始 —— 保证每个 IDR 帧都自带参数集。<br/>
     * 第一帧必须包含SPS+PPS+IDR，后续帧为P帧
     * </p>
     *
     * @param h264FilePath H264文件路径
     * @param callback     H264流回调接口
     * @throws IOException IO异常
     */
    private static void readAndPushH264Data(String h264FilePath, OnH264StreamCallback callback) throws IOException {
        FileInputStream fis = new FileInputStream(h264FilePath);
        byte[] fileBuffer = new byte[fis.available()];
        int totalBytes = fis.read(fileBuffer);
        fis.close();

        if (totalBytes <= 0) {
            return;
        }

        java.util.List<int[]> nalUnits = new java.util.ArrayList<>();

        for (int i = 0; i < totalBytes - 3; ) {
            int nalOffset = -1;
            int skip = 1;

            if (fileBuffer[i] == 0 && fileBuffer[i + 1] == 0 && fileBuffer[i + 2] == 0 && fileBuffer[i + 3] == 1) {
                nalOffset = i + 4;
                skip = 4;
            } else if (fileBuffer[i] == 0 && fileBuffer[i + 1] == 0 && fileBuffer[i + 2] == 1) {
                nalOffset = i + 3;
                skip = 3;
            }

            if (nalOffset > 0 && nalOffset < totalBytes) {
                int nalType = fileBuffer[nalOffset] & 0x1F;
                nalUnits.add(new int[]{i, nalType});
                i = nalOffset + 1;
            } else {
                i += skip;
            }
        }

        if (nalUnits.isEmpty()) {
            return;
        }

        int frameStart = -1;
        boolean isKeyFrame = false;
        int spsPpsStart = -1;

        for (int i = 0; i < nalUnits.size(); i++) {
            int nalStart = nalUnits.get(i)[0];
            int nalType = nalUnits.get(i)[1];

            if (nalType == 7 || nalType == 8) {
                // SPS/PPS 属于下一个 IDR 帧，先记下起点；重复出现的参数集以最后一组 SPS 为准
                if (nalType == 7 || spsPpsStart < 0) {
                    spsPpsStart = nalStart;
                }
            } else if (nalType == 5 || nalType == 1) {
                // ⚠️ 上一帧必须截到 SPS 起点，而不是当前 slice 起点：
                // 否则 SPS/PPS 会被粘到上一帧尾部，而 IDR 帧本身反而不带参数集，
                // 设备端会报 h264 decode err（实测 2026-11-20 日志）。
                if (frameStart >= 0) {
                    int frameEnd = (spsPpsStart > frameStart) ? spsPpsStart : nalStart;
                    int frameSize = frameEnd - frameStart;
                    byte[] frameData = new byte[frameSize];
                    System.arraycopy(fileBuffer, frameStart, frameData, 0, frameSize);

                    if (callback != null) {
                        callback.onH264Data(frameData, isKeyFrame);
                    }
                }

                // 新帧从参数集开始（如果有），保证每个 IDR 帧都自带 SPS/PPS
                frameStart = spsPpsStart >= 0 ? spsPpsStart : nalStart;
                spsPpsStart = -1;
                isKeyFrame = (nalType == 5);
            }
        }

        if (frameStart >= 0 && frameStart < totalBytes) {
            // 文件尾部如果残留一组没有后续 slice 的 SPS/PPS，不并入最后一帧
            int frameEnd = (spsPpsStart > frameStart) ? spsPpsStart : totalBytes;
            int frameSize = frameEnd - frameStart;
            byte[] frameData = new byte[frameSize];
            System.arraycopy(fileBuffer, frameStart, frameData, 0, frameSize);

            if (callback != null) {
                callback.onH264Data(frameData, isKeyFrame);
            }
        }
    }

    /**
     * 判断是否为关键帧
     * <p>
     * H264 NAL单元起始码为00 00 00 01或00 00 01
     * 关键帧的NAL类型为5(IDR帧)，非关键帧为1(P帧)
     * 需要遍历所有NAL单元，找到第一个slice类型的NAL(type 1或5)
     * </p>
     */
    public static boolean isKeyFrame(byte[] data) {
        if (data == null || data.length < 5) {
            return false;
        }
        int i = 0;
        while (i < data.length - 4) {
            int offset = -1;
            // 查找起始码 0x00 00 00 01 或 0x00 00 01
            if (data[i] == 0 && data[i + 1] == 0 && data[i + 2] == 0 && data[i + 3] == 1) {
                offset = i + 4;
            } else if (data[i] == 0 && data[i + 1] == 0 && data[i + 2] == 1) {
                offset = i + 3;
            }

            if (offset > 0 && offset < data.length) {
                int nalType = data[offset] & 0x1F;
                // 1. 如果是 IDR 帧，直接返回 true
                if (nalType == 5) {
                    return true;
                }
                // 2. 如果是单帧切片（NAL类型 1 或 21），需要进一步判断 slice_type
                if (nalType == 1 || nalType == 21) {
                    // 切片头部紧跟在 NAL Header 之后（通常偏移 + 1），取第1字节的 slice_type
                    // slice_type 占 5 bit，值 2、3、4、7 代表 I 帧或 SI 帧
                    if (offset + 1 < data.length) {
                        int sliceType = data[offset + 1] & 0x1F;
                        // slice_type: 2=I_SLICE, 3=SI_SLICE, 4=I_SLICE, 7=SI_SLICE (具体值视熵编码模式)
                        if (sliceType == 2 || sliceType == 4 || sliceType == 7) {
                            return true;
                        }
                    }
                    // 如果是 P 帧切片（slice_type 0, 5），直接返回 false（但继续遍历后面的 NAL）
                    // 注意：不能直接 return false，因为后面可能还有 IDR
                }
                // 跳过当前 NAL 单元，继续查找下一个
                i = offset + 1;
            } else {
                i++;
            }
        }
        // 遍历完所有 NAL 单元，没找到关键帧
        return false;
    }

    /**
     * 质量等级转 H264 目标码率(kbps)
     * <p>
     * 文件转码（{@link ConvertMp4Param}）与摄像头实时编码共用一张表，
     * 避免两条链路的码率策略不一致。旧表把默认质量 23 映射到 3000 kbps，
     * 360x360@15 fps 平均每帧 25 KB，单帧要拆 25 个 1000 B 的 SPP 分包，
     * 发送耗时超过 SDK 的 66 ms 帧节流窗口，实测设备端只能收到 9~11 fps。
     * 现按「默认档每帧约 10 KB」重排，让 15 fps 的发送预算能覆盖整帧传输。
     * </p>
     *
     * @param quality 质量等级(18~35)
     * @return 目标码率(kbps)
     */
    public static int getH264BitrateKbps(int quality) {
        if (quality <= 18) return 2400;
        if (quality <= 22) return 1800;
        if (quality <= 26) return 1200;
        if (quality <= 30) return 900;
        if (quality <= 35) return 600;
        return 400;
    }

    /**
     * 解析形如 "30/1" 或 "30000/1001" 的分数帧率字符串为 double
     */
    private static double parseFraction(String fpsStr) {
        if (fpsStr == null || fpsStr.isEmpty()) return 0.0;
        if (fpsStr.contains("/")) {
            String[] parts = fpsStr.split("/");
            if (parts.length == 2) {
                try {
                    return Double.parseDouble(parts[0]) / Double.parseDouble(parts[1]);
                } catch (NumberFormatException ignored) {
                }
            }
        }
        try {
            return Double.parseDouble(fpsStr);
        } catch (NumberFormatException e) {
            return 0.0;
        }
    }

    private static void callbackConvertH264Error(OnH264StreamCallback callback,
                                                 @NonNull String inputPath, int code, String message) {
        String log = RcspUtil.formatString("(%s) ---> filePath : %s,\ncode : %s, message : %s",
                "onTranscodeEnd", inputPath, RcspUtil.formatInt(code), message);
        if (code == WatchError.ERR_NONE) {
            JL_Log.i(TAG, "convertH264Stream", log);
        } else {
            JL_Log.e(TAG, "convertH264Stream", log);
        }
        if (null != callback) {
            callback.onTranscodeEnd(inputPath, code, message);
        }
    }

    public static class ConvertAviParam {

        /**
         * 输入视频路径
         */
        @NonNull
        public final String inputPath;
        /**
         * 输出AVI视频路径
         */
        @NonNull
        public final String outputAviPath;
        /**
         * 输出宽度
         * <p>
         * 若值≤0，则不对原视频进行缩放处理
         * </p>
         */
        public final int width;
        /**
         * 输出高度
         * <p>
         * 若值≤0，则不对原视频进行缩放处理
         * </p>
         */
        public final int height;
        /**
         * 输出帧率
         * <p>
         * 若值≤0，则保持原视频帧率
         * </p>
         */
        public final int fps;
        /**
         * YUV采样格式
         */
        @NonNull
        public final String yuvFormat;
        /**
         * JPEG质量
         * <p>
         * 取值范围:[1, 31]<br/>
         * 数值越小，质量越高；推荐值是2;
         * </p>
         */
        public final int quality;
        /**
         * 显示效果
         * <p>
         * 可选值: "fill", "center", "center_crop"<br/>
         * 默认值: "center_crop"
         * </p>
         */
        @NonNull
        public final String displayEffect;


        public ConvertAviParam(@NonNull String inputPath, @NonNull String outputAviPath,
                               int width, int height, int fps) {
            this(inputPath, outputAviPath, width, height, fps, YUV_FORMAT_J_420, DEFAULT_IMAGER_QUALITY);
        }

        public ConvertAviParam(@NonNull String inputPath, @NonNull String outputAviPath,
                               int width, int height, int fps, @NonNull String yuvFormat,
                               int quality) {
            this(inputPath, outputAviPath, width, height, fps, yuvFormat, quality, EFFECT_CENTER_CROP);
        }

        public ConvertAviParam(@NonNull String inputPath, @NonNull String outputAviPath,
                               int width, int height, int fps, @NonNull String yuvFormat,
                               int quality, @NonNull String displayEffect) {
            this.inputPath = inputPath;
            this.outputAviPath = outputAviPath;
            this.width = width;
            this.height = height;
            this.fps = fps;
            this.yuvFormat = yuvFormat;
            this.quality = quality;
            this.displayEffect = displayEffect;
        }

        public String buildCommand() {
            StringBuilder cmdBuilder = new StringBuilder();
            cmdBuilder.append(String.format(Locale.ENGLISH, "-i %s -c:v mjpeg -pix_fmt %s -q:v %d -huffman default -c:a libmp3lame",
                    inputPath, yuvFormat, quality));

            // 构建视频滤镜链 (-vf)
            if (width > 0 && height > 0) {
                // 确保宽高是偶数
                int w = (width / 2) * 2;
                int h = (height / 2) * 2;
                String filter;
                switch (displayEffect) {
                    case EFFECT_CENTER:
                        filter = "scale=" + w + ":" + h + ":force_original_aspect_ratio=decrease:flags=lanczos," +
                                "pad=" + w + ":" + h + ":(ow-iw)/2:(oh-ih)/2:color=black";
                        break;
                    case EFFECT_CENTER_CROP:
                        double rateWH = (double) w / h;
                        double rateHW = (double) h / w;
                        filter = String.format(Locale.ENGLISH, "crop='if(gt(iw/ih,%f),ih*%f,iw):if(gt(iw/ih,%f),ih,iw*%f):(iw-ow)/2:(ih-oh)/2',scale=%d:%d:flags=lanczos",
                                rateWH, rateWH, rateWH, rateHW, w, h);
                        break;
                    case EFFECT_FILL:
                    default:
                        filter = "scale=" + w + ":" + h;
                        break;
                }
                if (!filter.isEmpty()) {
                    cmdBuilder.append(String.format(Locale.ENGLISH, " -vf \"%s\"", filter));
                }
            }

            if (fps > 0) {
                cmdBuilder.append(String.format(Locale.ENGLISH, " -r %d", fps));
            }

            cmdBuilder.append(String.format(Locale.ENGLISH, " -y %s", outputAviPath));

            return cmdBuilder.toString();
        }


        @NonNull
        @Override
        public String toString() {
            return "ConvertAviParam{" +
                    "inputPath='" + inputPath + '\'' +
                    ",\noutputAviPath='" + outputAviPath + '\'' +
                    ",\nWxH=" + width + "x" + height +
                    ", fps=" + fps +
                    ", yuvFormat='" + yuvFormat + '\'' +
                    ", quality=" + quality +
                    ", displayEffect=" + displayEffect +
                    '}';
        }
    }

    public static class ExtractJpegParam {

        /**
         * 输入AVI视频路径
         */
        @NonNull
        public final String inputAviPath;
        /**
         * 输出JPEG文件夹路径
         */
        @NonNull
        public final String outputDirPath;
        /**
         * 输出JPEG文件名格式
         */
        @NonNull
        public final String outputPattern;
        /**
         * YUV采样格式
         */
        @NonNull
        public final String yuvFormat;
        /**
         * JPEG质量
         * <p>
         * 取值范围:[1, 31]<br/>
         * 数值越小，质量越高；推荐值是2;
         * </p>
         */
        public final int quality;

        public ExtractJpegParam(@NonNull String inputAviPath, @NonNull String outputDirPath,
                                @NonNull String outputPattern) {
            this(inputAviPath, outputDirPath, outputPattern, YUV_FORMAT_J_420, DEFAULT_IMAGER_QUALITY);
        }

        public ExtractJpegParam(@NonNull String inputAviPath, @NonNull String outputDirPath,
                                @NonNull String outputPattern, @NonNull String yuvFormat, int quality) {
            this.inputAviPath = inputAviPath;
            this.outputDirPath = outputDirPath;
            this.outputPattern = outputPattern;
            this.yuvFormat = yuvFormat;
            this.quality = quality;
        }

        public String buildCommand() {
            String outputPath = outputDirPath + File.separator + outputPattern;
            return String.format(Locale.ENGLISH, "-i %s -c:v copy -f image2 %s",
                    inputAviPath, outputPath);
        }

        @NonNull
        @Override
        public String toString() {
            return "ExtractJpegParam{" +
                    "inputAviPath='" + inputAviPath + '\'' +
                    ",\noutputDirPath='" + outputDirPath + '\'' +
                    ",\noutputPattern='" + outputPattern + '\'' +
                    ", yuvFormat='" + yuvFormat + '\'' +
                    ", quality=" + quality +
                    '}';
        }
    }

    public static class ProcessVideoToJpegParam extends ConvertAviParam {
        /**
         * 输出JPEG文件夹路径
         */
        @NonNull
        public final String outputDirPath;
        /**
         * 输出JPEG文件名格式
         */
        @NonNull
        public final String outputPattern;

        public ProcessVideoToJpegParam(@NonNull String inputPath, @NonNull String outputAviPath,
                                       @NonNull String outputDirPath, @NonNull String outputPattern,
                                       int width, int height, int fps) {
            this(inputPath, outputAviPath, outputDirPath, outputPattern, width, height, fps, YUV_FORMAT_J_420, DEFAULT_IMAGER_QUALITY);
        }

        public ProcessVideoToJpegParam(@NonNull String inputPath, @NonNull String outputAviPath,
                                       @NonNull String outputDirPath, @NonNull String outputPattern,
                                       int width, int height, int fps, @NonNull String yuvFormat, int quality) {
            this(inputPath, outputAviPath, outputDirPath, outputPattern, width, height, fps, yuvFormat, quality, EFFECT_CENTER_CROP);
        }

        public ProcessVideoToJpegParam(@NonNull String inputPath, @NonNull String outputAviPath,
                                       @NonNull String outputDirPath, @NonNull String outputPattern,
                                       int width, int height, int fps, @NonNull String yuvFormat, int quality,
                                       @NonNull String displayEffect) {
            super(inputPath, outputAviPath, width, height, fps, yuvFormat, quality, displayEffect);
            this.outputDirPath = outputDirPath;
            this.outputPattern = outputPattern;
        }

        @NonNull
        @Override
        public String toString() {
            return "ProcessVideoParam{" +
                    "inputPath='" + inputPath + '\'' +
                    ",\noutputAviPath='" + outputAviPath + '\'' +
                    ",\noutputDirPath='" + outputDirPath + '\'' +
                    ", outputPattern='" + outputPattern + '\'' +
                    ",\nWxH=" + width + "x" + height +
                    ", fps=" + fps +
                    ", yuvFormat='" + yuvFormat + '\'' +
                    ", quality=" + quality +
                    ", displayEffect=" + displayEffect +
                    '}';
        }
    }

    public static class ConvertMp4Param {
        /**
         * GOP 时长(秒)
         * <p>
         * 15 fps 下 GOP 30 帧 ≈ 2 秒。GOP 取 1 秒时 I 帧约 30 KB，单帧就要拆 30 个 SPP 分包，
         * 明显挤占发送预算；2 秒是「随机接入延迟」与「单帧体积」的折中。
         * </p>
         */
        private static final int GOP_SECONDS = 2;
        /**
         * 默认视频帧率
         * <p>
         * 仅用于 fps ≤ 0（保持源帧率）时计算 GOP，取值与设备协商的常见上限一致。
         * </p>
         */
        private static final int DEFAULT_VIDEO_FPS = 15;

        /**
         * 输入视频路径
         */
        @NonNull
        public final String inputPath;
        /**
         * 输出MP4视频路径
         */
        @NonNull
        public final String outputMp4Path;
        /**
         * 输出宽度
         * <p>
         * 若值≤0，则不对原视频进行缩放处理
         * </p>
         */
        public final int width;
        /**
         * 输出高度
         * <p>
         * 若值≤0，则不对原视频进行缩放处理
         * </p>
         */
        public final int height;
        /**
         * 输出帧率
         * <p>
         * 若值≤0，则保持原视频帧率
         * </p>
         */
        public final int fps;
        /**
         * 显示效果
         * <p>
         * 可选值: "fill", "center", "center_crop"<br/>
         * 默认值: "center_crop"
         * </p>
         */
        @NonNull
        public final String displayEffect;
        /**
         * 质量等级，映射为目标码率
         * <p>
         * 取值范围: 18-35（界面限制），数值越小质量越高、码率越大；
         * 实际码率见 {@link #calculateBitRate(int)}。
         * </p>
         */
        public final int crf;

        public ConvertMp4Param(@NonNull String inputPath, @NonNull String outputMp4Path,
                               int width, int height, int fps) {
            this(inputPath, outputMp4Path, width, height, fps, EFFECT_CENTER_CROP, DEFAULT_VIDEO_QUALITY);
        }

        public ConvertMp4Param(@NonNull String inputPath, @NonNull String outputMp4Path,
                               int width, int height, int fps, @NonNull String displayEffect, int crf) {
            this.inputPath = inputPath;
            this.outputMp4Path = outputMp4Path;
            this.width = width;
            this.height = height;
            this.fps = fps;
            this.displayEffect = displayEffect;
            this.crf = crf;
        }

        public String buildCommand() {
            StringBuilder cmdBuilder = new StringBuilder();

            cmdBuilder.append(String.format(Locale.ENGLISH, "-i %s", inputPath));

            boolean needReencode = (width > 0 && height > 0) || (fps > 0);

            if (needReencode) {
                if (width > 0 && height > 0) {
                    int w = (width / 2) * 2;
                    int h = (height / 2) * 2;
                    String filter;
                    switch (displayEffect) {
                        case EFFECT_CENTER:
                            filter = "scale=" + w + ":" + h + ":force_original_aspect_ratio=decrease:flags=lanczos," +
                                    "pad=" + w + ":" + h + ":(ow-iw)/2:(oh-ih)/2:color=black";
                            break;
                        case EFFECT_CENTER_CROP:
                            double rateWH = (double) w / h;
                            double rateHW = (double) h / w;
                            filter = String.format(Locale.ENGLISH, "crop='if(gt(iw/ih,%f),ih*%f,iw):if(gt(iw/ih,%f),ih,iw*%f):(iw-ow)/2:(ih-oh)/2',scale=%d:%d:flags=lanczos",
                                    rateWH, rateWH, rateWH, rateHW, w, h);
                            break;
                        case EFFECT_FILL:
                        default:
                            filter = "scale=" + w + ":" + h;
                            break;
                    }
                    cmdBuilder.append(String.format(Locale.ENGLISH, " -vf \"%s\"", filter));
                }

                if (fps > 0) {


                    cmdBuilder.append(String.format(Locale.ENGLISH, " -r %d", fps));
                }

                // ⚠️ 推流只发送视频帧，音频轨不参与传输；-c:a aac 会让 ffmpeg 白做一次音频编码
                // （实测 360x360_裁切.mp4 的 AAC 音轨约 320 kbps，几乎和视频轨一样大），故直接 -an。
                int bitRate = calculateBitRate(crf);
                int gopSize = (fps > 0 ? fps : DEFAULT_VIDEO_FPS) * GOP_SECONDS;
                cmdBuilder.append(String.format(Locale.ENGLISH, " -c:v libopenh264 -b:v %dk -g %d -keyint_min %d -an",
                        bitRate, gopSize, gopSize));
            } else {
                // 推流只取视频帧，音轨无需保留
                cmdBuilder.append(" -c:v copy -an");
            }

            cmdBuilder.append(String.format(Locale.ENGLISH, " -y %s", outputMp4Path));

            return cmdBuilder.toString();
        }

        /**
         * 质量等级转目标码率(kbps)
         * <p>
         * 统一走 {@link FFmpegUtil#getH264BitrateKbps(int)}，与摄像头实时编码保持一致。
         * </p>
         */
        private int calculateBitRate(int crfValue) {
            return getH264BitrateKbps(crfValue);
        }

        @NonNull
        @Override
        public String toString() {
            return "ConvertMp4Param{" +
                    "inputPath='" + inputPath + '\'' +
                    ",\noutputMp4Path='" + outputMp4Path + '\'' +
                    ",\nWxH=" + width + "x" + height +
                    ", fps=" + fps +
                    ", displayEffect='" + displayEffect + '\'' +
                    ", crf=" + crf +
                    '}';
        }

    }
}
