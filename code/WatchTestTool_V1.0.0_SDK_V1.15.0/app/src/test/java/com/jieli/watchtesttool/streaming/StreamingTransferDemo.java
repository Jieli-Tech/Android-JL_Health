package com.jieli.watchtesttool.streaming;

import android.bluetooth.BluetoothDevice;

import com.jieli.bluetooth_connect.bean.ble.BleSendParam;
import com.jieli.bluetooth_connect.constant.BluetoothConstant;
import com.jieli.bluetooth_connect.impl.BluetoothCore;
import com.jieli.bluetooth_connect.impl.BluetoothManager;
import com.jieli.bluetooth_connect.interfaces.callback.BluetoothEventCallback;
import com.jieli.bluetooth_connect.util.BluetoothUtil;
import com.jieli.bluetooth_connect.util.UuidUtil;
import com.jieli.jl_rcsp.constant.RcspConstant;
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
import com.jieli.jl_rcsp.model.command.streaming.peripheral.CameraInfo;
import com.jieli.jl_rcsp.model.command.streaming.peripheral.PeripheralInfo;
import com.jieli.jl_rcsp.model.command.streaming.transfer.CameraParam;
import com.jieli.jl_rcsp.model.command.streaming.transfer.PeripheralParam;
import com.jieli.jl_rcsp.model.command.streaming.transfer.PeripheralResult;
import com.jieli.watchtesttool.WatchApplication;
import com.jieli.watchtesttool.tool.watch.WatchManager;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * StreamingTransferDemo
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/6/23 19:02
 * note: 流媒体传输示例代码
 */
public class StreamingTransferDemo {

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
     * 第二步，选择合适的外设开始流媒体传输
     */
    public void startStreamingTransfer() {
        if (null == streamingTransfer) return; //未完成初始化
        // 需要根据在线外设信息 构造流媒体传输参数
        List<PeripheralInfo> peripheralInfos = streamingTransfer.getPeripheralInfos();
        if (peripheralInfos.isEmpty()) return; //没有在线外设
        List<PeripheralParam> params = new ArrayList<>();
        for (PeripheralInfo info : peripheralInfos) {
            if (info.getType() != RcspConstant.DEVICE_TYPE_CAMERA) continue; //跳过非摄像头的外设
            sessionId++; // 会话ID
            CameraInfo cameraInfo = (CameraInfo) info;
            //优先使用H264编码， 其次是JPEG编码
            int codec = (RcspConstant.findArrayIndex(cameraInfo.getCodecs(), RcspConstant.VIDEO_TYPE_H264) != -1)
                    ? RcspConstant.VIDEO_TYPE_H264 : RcspConstant.VIDEO_TYPE_JPEG;
            PeripheralParam param = new CameraParam(sessionId, info.getNumber(), codec, cameraInfo.getMaxFps(),
                    cameraInfo.getWidth(), cameraInfo.getHeight());
            params.add(param);
            break;
        }
        if (params.isEmpty()) return; //没有可用的外设
        streamingTransfer.startStreamingTransfer(params, new OnOperationCallback<List<PeripheralResult>>() {
            @Override
            public void onSuccess(List<PeripheralResult> result) {
                // 回调操作成功
                // result - 外设结果列表
                PeripheralResult opResult = result.get(0); //因为只一个外设参数，所以这里取第一个
                int code = StreamingCtrlCmd.code2Error(opResult.getCode()); //转换为通用错误码
                if(code != WatchError.ERR_NONE) return; //开启失败
                // 开启成功，等待流媒体传输事件回调， 记得提前注册 OnStreamingStateCallback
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
        }
    };
}
