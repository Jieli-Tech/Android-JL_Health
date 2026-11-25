package com.jieli.watchtesttool.streaming;

import android.bluetooth.BluetoothDevice;

import com.jieli.bluetooth_connect.bean.ble.BleSendParam;
import com.jieli.bluetooth_connect.constant.BluetoothConstant;
import com.jieli.bluetooth_connect.impl.BluetoothCore;
import com.jieli.bluetooth_connect.impl.BluetoothManager;
import com.jieli.bluetooth_connect.interfaces.callback.BluetoothEventCallback;
import com.jieli.bluetooth_connect.util.BluetoothUtil;
import com.jieli.bluetooth_connect.util.UuidUtil;
import com.jieli.jl_rcsp.constant.Command;
import com.jieli.jl_rcsp.constant.RcspConstant;
import com.jieli.jl_rcsp.constant.RcspErrorCode;
import com.jieli.jl_rcsp.constant.WatchError;
import com.jieli.jl_rcsp.impl.streaming.StreamingTransferImpl;
import com.jieli.jl_rcsp.interfaces.OnOperationCallback;
import com.jieli.jl_rcsp.interfaces.streaming.IStreamingDataProxy;
import com.jieli.jl_rcsp.interfaces.streaming.OnStreamingDataListener;
import com.jieli.jl_rcsp.interfaces.streaming.OnStreamingStateCallback;
import com.jieli.jl_rcsp.model.base.BaseError;
import com.jieli.jl_rcsp.model.command.streaming.StreamingCtrlCmd;
import com.jieli.jl_rcsp.model.command.streaming.data.FrameData;
import com.jieli.jl_rcsp.model.command.streaming.data.FrameError;
import com.jieli.jl_rcsp.model.command.streaming.data.StreamingData;
import com.jieli.jl_rcsp.model.command.streaming.peripheral.LocalDeviceInfo;
import com.jieli.jl_rcsp.model.command.streaming.peripheral.PeripheralInfo;
import com.jieli.jl_rcsp.model.command.streaming.transfer.CameraParam;
import com.jieli.jl_rcsp.model.command.streaming.transfer.CameraResult;
import com.jieli.jl_rcsp.model.command.streaming.transfer.PeripheralParam;
import com.jieli.jl_rcsp.model.command.streaming.transfer.PeripheralResult;
import com.jieli.jl_rcsp.util.CryptoUtil;
import com.jieli.jl_rcsp.util.RcspUtil;
import com.jieli.jl_rcsp.util.WatchFileUtil;
import com.jieli.watchtesttool.WatchApplication;
import com.jieli.watchtesttool.tool.watch.WatchManager;
import com.jieli.watchtesttool.util.AppUtil;
import com.jieli.watchtesttool.util.FFmpegUtil;
import com.jieli.watchtesttool.util.FileUtil;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * PushStreamingDemo
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/6/23 19:35
 * note: 推送媒体流示例代码
 */
public class PushStreamingDemo {

    /**
     * 流媒体传输对象
     */
    private StreamingTransferImpl streamingTransfer;
    /**
     * 目标设备
     */
    private BluetoothDevice targetDevice;
    /**
     * 流媒体数据监听器
     */
    private OnStreamingDataListener streamingDataListener;

    /**
     * 会话ID
     */
    private int sessionId;
    /**
     * 帧序号
     */
    private int frameSeq;
    /**
     * 已发送帧数
     */
    private volatile int sendFrameCount = 0;
    /**
     * 开始检查发送帧数
     */
    private volatile boolean isStartCheck = false;

    /**
     * 转码Mp4视频信息
     */
    private volatile FFmpegUtil.ConvertMp4Param convertMp4Param;

    /**
     * 初始化
     */
    public void init() {
        // 获取手表管理对象
        final WatchManager watchManager = WatchManager.getInstance();
        //需要保证设备已初始化完成RCSP协议 和 蓝牙管理器已初始化
        if (!watchManager.isRcspInit() || !BluetoothCore.isInit()) return;
        targetDevice = watchManager.getConnectedDevice();
        final BluetoothManager btManager = BluetoothManager.getInstance(); // 可以替换成自行实现的蓝牙库
        streamingTransfer = StreamingTransferImpl.instance(watchManager, new IStreamingDataProxy() {
            @Override
            public BluetoothDevice getDevice() {
                return targetDevice;
            }

            @Override
            public void setOnStreamingDataListener(OnStreamingDataListener listener) {
                streamingDataListener = listener;
            }

            @Override
            public void writeStreamingData(BluetoothDevice device, byte[] data, OnOperationCallback<Boolean> callback) {
                btManager.writeDataByBleAsync(new BleSendParam(device, BluetoothConstant.UUID_SERVICE,
                        WatchApplication.UUID_DATA_WRITE, data,
                        (device1, serviceUUID, characteristicUUID, result, data1) -> {
                            if (null != callback) callback.onSuccess(result);
                        }));
            }
        });
        btManager.registerBluetoothCallback(btEventCallback);
        if (!streamingTransfer.isSupportStreamTransfer()) { //不支持流媒体传输功能
            destroy();
            return;
        }
        streamingTransfer.addOnStreamingStateCallback(streamingStateCallback);
    }

    /**
     * 销毁
     */
    public void destroy() {
        if (null != streamingTransfer) {
            streamingTransfer.removeOnStreamingStateCallback(streamingStateCallback);
            streamingTransfer.destroy();
            streamingTransfer = null;
        }
        BluetoothManager.getInstance().unregisterBluetoothCallback(btEventCallback);
    }

    /**
     * 第一步，需要获取在线外设信息
     */
    public void getAllPeripheralInfos() {
        if (null == streamingTransfer) return; //未完成初始化
        streamingTransfer.readPeripheralInfos(new OnOperationCallback<List<PeripheralInfo>>() {
            @Override
            public void onSuccess(List<PeripheralInfo> result) {
                // 回调操作成功
                // result - 外设信息列表
                // 同时会在 OnStreamingStateCallback#onPeripheralInfoChange 回调外设信息
            }

            @Override
            public void onFailed(BaseError error) {
                // 回调操作失败
                // error - 错误信息
            }
        });
    }

    /**
     * 第二步，开始推送媒体流
     *
     * @param videoPath 视频文件路径
     */
    public void startPushStreaming(String videoPath) {
        if (null == streamingTransfer) return; //未完成初始化
        List<PeripheralInfo> peripheralInfos = streamingTransfer.getPeripheralInfos();
        int codec = RcspConstant.VIDEO_TYPE_JPEG;
        int fps = 15;
        int width = 240;
        int height = 320;
        if (!peripheralInfos.isEmpty()) { //如果设备没有返回本机设备信息，则按照默认参数测试
            for (PeripheralInfo info : peripheralInfos) {
                if (info.getType() == RcspConstant.DEVICE_TYPE_LOCAL) { //本机设备
                    LocalDeviceInfo localDeviceInfo = (LocalDeviceInfo) info;
                    LocalDeviceInfo.VideoConfiguration videoCfg = localDeviceInfo.getVideoCfg();
                    if (null == videoCfg) return;
                    //优先H264，其次是JPEG
                    codec = (RcspConstant.findArrayIndex(videoCfg.getCodecs(), RcspConstant.VIDEO_TYPE_H264) != -1)
                            ? RcspConstant.VIDEO_TYPE_H264 : RcspConstant.VIDEO_TYPE_JPEG; //获取支持的视频格式
                    fps = videoCfg.getFps(); //最大帧率
                    width = videoCfg.getWidth(); //分辨率-宽度
                    height = videoCfg.getHeight(); //分辨率-高度
                    break;
                }
            }
        }
        List<PeripheralParam> params = new ArrayList<>();
        sessionId++;
        int pushStreamingDeviceNum = 0x81; //虚拟推送流媒体设备编号
        params.add(new CameraParam(sessionId, pushStreamingDeviceNum, codec, fps, width, height));
        //设置传输方式为 推送数据方式
        streamingTransfer.startStreamingTransfer(StreamingCtrlCmd.WAY_PUSH_DATA, params, new OnOperationCallback<List<PeripheralResult>>() {
            @Override
            public void onSuccess(List<PeripheralResult> result) {
                // 回调操作成功
                // result - 外设结果列表
                PeripheralResult opResult = result.get(0); //因为只推送一个外设参数，所以这里取第一个
                int code = StreamingCtrlCmd.code2Error(opResult.getCode()); //转换为通用错误码
                if (code != WatchError.ERR_NONE) return; //开启失败
                // 开启成功
                // 开始循环发送流媒体数据
                if (opResult.getType() == RcspConstant.DEVICE_TYPE_CAMERA) {
                    CameraResult cameraResult = (CameraResult) opResult;
                    handlerPeripheralResult(videoPath, cameraResult.getCodec(), cameraResult.getFps(),
                            cameraResult.getWidth(), cameraResult.getHeight());
                }
            }

            @Override
            public void onFailed(BaseError error) {
                // 回调操作失败
                // error - 错误信息
            }
        });
    }

    public void stopStreamingTransfer() {
        if (null == streamingTransfer) return; //未完成初始化
        if (!streamingTransfer.isTransferring()) return; //不处于流媒体传输
        //获取外设参数
        // 传入null, 视为获取全部外设参数
        // 传入指定外设信息，则只获取指定外设参数
        List<PeripheralParam> params = streamingTransfer.getPeripheralParams(null);
        if (params.isEmpty()) return; //没有正在传输的参数
        streamingTransfer.stopStreamingTransfer(params, new OnOperationCallback<Boolean>() {
            @Override
            public void onSuccess(Boolean result) {
                // 回调操作成功
                // result - 是否成功
            }

            @Override
            public void onFailed(BaseError error) {
                // 回调操作失败
                // error - 错误信息
            }
        });
    }

    private void handlerPeripheralResult(String videoPath, int codec, int fps, int width, int height) {
        //下面只演示H264的处理
        String fileName = AppUtil.getFileNameByPath(videoPath);
        String fileNameNoSuffix = WatchFileUtil.getNameNoSuffix(fileName);
        String tempDirPath = "保存输出文件的文件夹路径";
        String outMp4Path = tempDirPath + File.separator + fileNameNoSuffix + ".mp4";
        FFmpegUtil.ConvertMp4Param param = new FFmpegUtil.ConvertMp4Param(videoPath, outMp4Path, width, height, fps,
                FFmpegUtil.EFFECT_CENTER_CROP, FFmpegUtil.DEFAULT_VIDEO_QUALITY);
        frameSeq = 0;
        sendFrameCount = 0;
        isStartCheck = false;
        FFmpegUtil.processVideoToH264(param, new FFmpegUtil.OnH264StreamCallback() {
            @Override
            public void onTranscodeStart() {

            }

            @Override
            public void onH264Data(byte[] data, boolean isKeyFrame) {
                handleH264Stream(data, isKeyFrame);
            }

            @Override
            public void onTranscodeEnd(String filePath, int resultCode, String message) {
                BaseError error = resultCode == WatchError.ERR_NONE ? new BaseError(WatchError.ERR_NONE)
                        : RcspErrorCode.buildJsonError(Command.CMD_STREAMING_CTRL, 0,
                        RcspErrorCode.ERR_RESPONSE_BAD_RESULT, resultCode, message);
                if (resultCode != WatchError.ERR_NONE) { //转码失败
                    return;
                }
                //这里只是转码结束，需要等待发送帧数据结束
                isStartCheck = true;
                checkPushStreamingStop("h264", false);
            }
        });
    }

    private void handleH264Stream(byte[] data, boolean isKeyFrame) {
        if (null == streamingTransfer) return;
        if (null == data || data.length == 0) { //数据无效
            return;
        }
        List<PeripheralParam> params = streamingTransfer.getPeripheralParams(null);
        if (null == params || params.isEmpty()) { //没有处于传输流程
            return;
        }
        PeripheralParam param = params.get(0);
        int seq = frameSeq;
        frameSeq = seq + 1;
        final FrameData frameData = new FrameData()
                .setPeripheral(param)
                .setDataType(StreamingData.DATA_TYPE_FRAME)
                .setSeq(frameSeq)
                .setFrameSize(data.length)
                .setTimestamp(System.currentTimeMillis())
                .setData(data)
                .setCrc(CryptoUtil.CRC16(data, (short) 0));
        //发送帧数据
        streamingTransfer.writeFrameData(frameData, new OnOperationCallback<Boolean>() {
            @Override
            public void onSuccess(Boolean result) {
                checkPushStreamingStop("h264");
            }

            @Override
            public void onFailed(BaseError error) {
                FrameError frameError = new FrameError()
                        .setFrameData(frameData)
                        .setReason(error.getCode());
                // 回调帧数据异常情况
                // 检查是否推送完帧数据
                checkPushStreamingStop("h264");
            }
        });
    }

    private void checkPushStreamingStop(String format) {
        checkPushStreamingStop(format, true);
    }

    private void checkPushStreamingStop(String format, boolean isAddCount) {
        if (isAddCount) {
            int count = sendFrameCount;
            sendFrameCount = count + 1;
        }
        if (isStartCheck && sendFrameCount == frameSeq) { //检查发送数据是否达标
            String log = RcspUtil.formatString("Push %s streaming success.", format);
            callbackPushStreamingStop("checkPushStreamingStop", new BaseError(WatchError.ERR_NONE, log));
        }
    }

    private void callbackPushStreamingStop(String method, BaseError error) {
        callbackPushStreamingStop(method, error, false);
    }
    private void callbackPushStreamingStop(String method, BaseError error, boolean isSkipStopPush) {
        FFmpegUtil.cancelAllSessions();
        if (null != convertMp4Param) {
            FileUtil.deleteFile(convertMp4Param.outputMp4Path);
            convertMp4Param = null;
        }
        frameSeq = 0;
        sendFrameCount = 0;
        isStartCheck = false;
        if (streamingTransfer.isTransferring() && !isSkipStopPush) {
            stopStreamingTransfer();
        }
    }

    private final BluetoothEventCallback btEventCallback = new BluetoothEventCallback() {

        @Override
        public void onBleDataNotification(BluetoothDevice device, UUID serviceUuid, UUID characteristicsUuid, byte[] data) {
            if (!BluetoothUtil.deviceEquals(targetDevice, device)) return;
            if (!UuidUtil.equalUUID(BluetoothConstant.UUID_SERVICE, serviceUuid) ||
                    !UuidUtil.equalUUID(WatchApplication.UUID_DATA_NOTIFICATION, characteristicsUuid))
                return;
            if (null != streamingDataListener) {
                streamingDataListener.onStreamingData(device, data);
            }
        }
    };

    private final OnStreamingStateCallback streamingStateCallback = new OnStreamingStateCallback() {
        @Override
        public void onPeripheralInfoChange(List<PeripheralInfo> peripheralInfos) {
            // 回调在线外设信息

        }

        @Override
        public void onStartTransfer(int reason, List<PeripheralParam> params) {
            // 回调开始传输流媒体
            // reason --- 区分是设备端发起 还是 SDK端发起
            // params --- 外设请求参数列表
        }

        @Override
        public void onReceiveFrame(FrameData frameData) {
            // 回调接收到的帧数据 (在子线程回调)
            // frameData --- 接收到的帧数据
            // 注意： 回调在子线程，加快图像处理速度，直接渲染即可
            PeripheralParam param = frameData.getPeripheral();
            if (param.getType() == RcspConstant.DEVICE_TYPE_CAMERA) {
                CameraParam cameraParam = (CameraParam) param;
                cameraParam.getCodec(); //编码方式
                cameraParam.getFps(); //帧率
                cameraParam.getWidth(); //分辨率-宽
                cameraParam.getHeight(); //分辨率-高
            }
            frameData.getSeq(); //帧序号
            frameData.getDataType(); //数据类型
            // StreamingData.DATA_TYPE_HEAD,  --- 头数据
            //  StreamingData.DATA_TYPE_RAW,  ---  图像数据
            //  StreamingData.DATA_TYPE_FRAME; --- 完整帧数据
            frameData.getData(); //帧数据
        }

        @Override
        public void onFrameLost(int reason, FrameError frameError) {
            // 回调帧数据丢失
            // reason --- 丢失原因
            // frameError --- 丢失的帧信息
            FrameData frameData = frameError.getFrameData();
            if (null == frameData) return;
            PeripheralParam param = frameData.getPeripheral();
            if (param.getType() == RcspConstant.DEVICE_TYPE_CAMERA) {
                CameraParam cameraParam = (CameraParam) param;
            }
            frameData.getSeq(); //帧序号
            frameData.getDataType(); //数据类型
            // StreamingData.DATA_TYPE_HEAD,  --- 头数据
            //  StreamingData.DATA_TYPE_RAW,  ---  图像数据
            //  StreamingData.DATA_TYPE_FRAME; --- 完整帧数据
        }

        @Override
        public void onStopTransfer(int reason, boolean isFinish, List<PeripheralResult> results) {
            // 回调停止传输流媒体
            // reason --- 停止原因
            // isFinish --- 是否全部外设完成传输
            // results --- 外设返回结果列表
            int code = null == results || results.isEmpty() ? isFinish ? WatchError.ERR_NONE : -1 : results.get(0).getCode(); //只有一个设备
            callbackPushStreamingStop("onStopTransfer", new BaseError(code, WatchError.getErrorDesc(code)));
        }
    };
}
