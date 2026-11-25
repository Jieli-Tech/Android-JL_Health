package com.jieli.healthaide.demos;

import android.bluetooth.BluetoothDevice;

import com.jieli.bluetooth_connect.bean.ble.BleSendParam;
import com.jieli.bluetooth_connect.constant.BluetoothConstant;
import com.jieli.bluetooth_connect.interfaces.callback.BluetoothEventCallback;
import com.jieli.bluetooth_connect.util.BluetoothUtil;
import com.jieli.bluetooth_connect.util.UuidUtil;
import com.jieli.healthaide.tool.bluetooth.BluetoothHelper;
import com.jieli.healthaide.tool.watch.WatchManager;
import com.jieli.jl_rcsp.constant.RcspConstant;
import com.jieli.jl_rcsp.constant.WatchError;
import com.jieli.jl_rcsp.impl.streaming.StreamingTransferImpl;
import com.jieli.jl_rcsp.interfaces.OnOperationCallback;
import com.jieli.jl_rcsp.interfaces.streaming.IStreamingDataProxy;
import com.jieli.jl_rcsp.interfaces.streaming.OnStreamingDataListener;
import com.jieli.jl_rcsp.interfaces.streaming.OnStreamingStateCallback;
import com.jieli.jl_rcsp.model.base.BaseError;
import com.jieli.jl_rcsp.model.command.streaming.data.FrameData;
import com.jieli.jl_rcsp.model.command.streaming.data.FrameError;
import com.jieli.jl_rcsp.model.command.streaming.peripheral.CameraInfo;
import com.jieli.jl_rcsp.model.command.streaming.peripheral.MicInfo;
import com.jieli.jl_rcsp.model.command.streaming.peripheral.PeripheralInfo;
import com.jieli.jl_rcsp.model.command.streaming.transfer.CameraParam;
import com.jieli.jl_rcsp.model.command.streaming.transfer.MicParam;
import com.jieli.jl_rcsp.model.command.streaming.transfer.PeripheralParam;
import com.jieli.jl_rcsp.model.command.streaming.transfer.PeripheralResult;
import com.jieli.jl_rcsp.util.JL_Log;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * StreamingTransferDemo
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/4/24
 * note: 流媒体传输功能示例
 */
public class StreamingTransferDemo {

    /**
     * 杰理服务UUID
     */
    public static final UUID UUID_SERVICE = BluetoothConstant.UUID_SERVICE;
    /**
     * 用于发送媒体数据到设备
     */
    public static final UUID UUID_DATA_WRITE = UUID.fromString("0000ae03-0000-1000-8000-00805f9b34fb");
    /**
     * 用于接收设备发送的媒体数据
     */
    public static final UUID UUID_DATA_NOTIFICATION = UUID.fromString("0000ae04-0000-1000-8000-00805f9b34fb");
    /**
     * 用于SPP通道接收和推送流媒体数据
     * <p>需要在初始化蓝牙库时通过 BluetoothOption#addSppUUID 添加到SPP连接参数中</p>
     */
    public static final UUID UUID_SPP_STREAMING = UUID.fromString("fe020001-1234-5678-abcd-00805f9b34fb");

    /**
     * 蓝牙实现，可以修改成客户的蓝牙库实现
     */
    private final BluetoothHelper bluetoothHelper = BluetoothHelper.getInstance();
    /**
     * 流媒体传输功能实现类
     */
    private StreamingTransferImpl mStreamingTransfer;
    /**
     * 流媒体数据监听器
     */
    private OnStreamingDataListener mStreamingDataListener;


    public void init() {
        //WatchManager是WatchOpImpl的子类，须在1.3配置好sdk
        WatchManager watchManager = WatchManager.getInstance();
        /// 初始化流媒体传输功能实现类
        // WatchOpImpl 是 RcspOpImpl 的子类，可以直接输入
        // RcspOpImpl是RCSP协议实现的基类
        // IStreamingDataProxy 流媒体数据代理接口， 由于采取命令交互和数据交互分离的策略，所以需要实现流媒体数据传入
        mStreamingTransfer = StreamingTransferImpl.instance(watchManager, new IStreamingDataProxy() {
            @Override
            public BluetoothDevice getDevice() {
                // 该函数实现获取当前连接的设备, 操作设备
                return bluetoothHelper.getConnectedBtDevice();
            }

            @Override
            public void setOnStreamingDataListener(OnStreamingDataListener listener) {
                // 该函数实现流媒体数据监听，需要接收到流媒体数据后通过监听器回调
                // 以下是示例实现
                mStreamingDataListener = listener;
            }

            @Override
            public void writeStreamingData(BluetoothDevice device, byte[] data, OnOperationCallback<Boolean> callback) {
                // 该函数实现流媒体数据发送功能，需要自行实现
                // 以下是示例实现
                // 流媒体SPP通道已连接时优先走SPP，否则回退BLE
                if (isStreamingSppConnected(device)) {
                    if (bluetoothHelper.getBluetoothOp().writeDataToSppDevice(device, UUID_SPP_STREAMING, data)) {
                        if (null != callback) callback.onSuccess(true);
                    } else if (null != callback) {
                        callback.onFailed(new BaseError(WatchError.ERR_IO_EXCEPTION,
                                "Failed to write streaming data by SPP."));
                    }
                    return;
                }
                bluetoothHelper.getBluetoothOp().writeDataByBleAsync(new BleSendParam(device, UUID_SERVICE,
                        UUID_DATA_WRITE, data,
                        (device1, serviceUUID, characteristicUUID, result, data1) -> {
                            if (null != callback) callback.onSuccess(result);
                        }));
            }
        });
        // 注册蓝牙事件监听器
        bluetoothHelper.getBluetoothOp().registerBluetoothCallback(btEventCallback);
        // 注册流媒体状态监听器
        mStreamingTransfer.addOnStreamingStateCallback(streamingStateCallback);

        // 判断设备是否支持流媒体传输功能
        if (mStreamingTransfer.isSupportStreamTransfer()) {
            //初始化成功
        } else {
            //设备不支持流媒体传输功能
            destroy();
        }
    }

    public void destroy() {
        // 不再使用流媒体功能时，记得释放流媒体功能实现，避免内存泄漏
        bluetoothHelper.getBluetoothOp().unregisterBluetoothCallback(btEventCallback);
        if (null != mStreamingTransfer) {
            mStreamingTransfer.destroy();
            mStreamingTransfer = null;
        }
    }

    public void readPeripheralInfos() {
        if (null == mStreamingTransfer) {
            // 请先初始化
            return;
        }
        // 读取外设信息
        mStreamingTransfer.readPeripheralInfos(new OnOperationCallback<List<PeripheralInfo>>() {
            @Override
            public void onSuccess(List<PeripheralInfo> result) {
                // 回调操作成功结果
                // result - 外设信息列表

                // 结果也会通过 OnStreamingStateCallback#onPeripheralInfoChange(peripheralInfos) 回调
            }

            @Override
            public void onFailed(BaseError error) {
                // 回调操作失败结果
                // error - 错误信息
            }
        });
    }

    public void startStreamingTransfer() {
        if (null == mStreamingTransfer) {
            // 请先初始化
            return;
        }
        // 通过 readPeripheralInfos 来获取
        // 这里读取SDK缓存的外设信息
        List<PeripheralInfo> peripheralInfos = mStreamingTransfer.getPeripheralInfos();
        if (peripheralInfos.isEmpty()) {
            //没有可以操作的外设信息
            return;
        }
        PeripheralInfo info = peripheralInfos.get(0); //用户可以选择外设信息，这里默认选择第一个
        PeripheralParam param = null;
        int sessionId = Math.min(1, 255); //会话ID，用户自定义，范围: [1, 255]，
        // 记录外设的每一次传输会话，必须保证唯一性
        switch (info.getType()) {
            case RcspConstant.DEVICE_TYPE_MIC: { //麦克风
                MicInfo micInfo = (MicInfo) info;
                micInfo.getAudioTypes(); //外设支持的音频格式列表
                micInfo.getSampleRates(); //外设支持的音频采样率列表
                int audioType = RcspConstant.AUDIO_TYPE_PCM; //根据外设支持的音频格式列表选择，这里默认用PCM
                int sampleRate = 16000; //根据外设支持的音频采样率列表选择，这里默认使用16K
                param = new MicParam(sessionId, info.getNumber(), audioType, sampleRate);
                break;
            }
            case RcspConstant.DEVICE_TYPE_CAMERA: { //摄像头
                CameraInfo cameraInfo = (CameraInfo) info;
                cameraInfo.getCodecs(); //外设支持的编码格式列表
                int maxFps = cameraInfo.getMaxFps(); //外设支持的最大帧率
                int codec = RcspConstant.VIDEO_TYPE_JPEG; //根据外设支持的编码格式列表选择，这里默认使用JPEG
                int fps = Math.min(10, maxFps); //帧率不能超过外设支持的最大帧率，建议选择合适的帧率。
                param = new CameraParam(sessionId, info.getNumber(), codec, fps, cameraInfo.getWidth(), cameraInfo.getHeight());
                break;
            }
        }
        if (null == param) {
            //不支持的外设类型
            return;
        }
        List<PeripheralParam> params = new ArrayList<>();
        params.add(param);
        mStreamingTransfer.startStreamingTransfer(params, new OnOperationCallback<List<PeripheralResult>>() {
            @Override
            public void onSuccess(List<PeripheralResult> result) {
                // 回调操作成功结果
                // result - 外设结果列表

                // 结果也会通过 OnStreamingStateCallback#onStartTransfer(reason, params) 回调
                // 注意: 如果所有外设操作都失败了，会返回 OnStreamingStateCallback#onStopTransfer(reason, isFinish, results) 回调
            }

            @Override
            public void onFailed(BaseError error) {
                // 回调操作失败结果
                // error - 错误信息
            }
        });
    }

    public void stopStreamingTransfer() {
        if (null == mStreamingTransfer) {
            // 请先初始化
            return;
        }
        // 通过 readPeripheralInfos 来获取
        // 这里读取SDK缓存的外设信息
        List<PeripheralInfo> peripheralInfos = mStreamingTransfer.getPeripheralInfos();
        if (peripheralInfos.isEmpty()) {
            //没有可以操作的外设信息
            return;
        }
        PeripheralInfo info = peripheralInfos.get(0); //用户可以选择外设信息，这里默认选择第一个
        // 获取指定外设正在传输的参数列表
        // 若输入外设信息为 null， 则返回所有正在传输的参数列表
        List<PeripheralParam> params = mStreamingTransfer.getPeripheralParams(info);
        if (null == params || params.isEmpty()) {
            //没有正在传输的参数
            return;
        }
        mStreamingTransfer.stopStreamingTransfer(params, new OnOperationCallback<Boolean>() {
            @Override
            public void onSuccess(Boolean result) {
                // 回调操作成功结果
                // result - 是否成功， 必然是true

                // 结果也会通过 OnStreamingStateCallback#onStopTransfer(reason, isFinish, results) 回调
            }

            @Override
            public void onFailed(BaseError error) {
                // 回调操作失败结果
                // error - 错误信息
            }
        });
    }

    private final OnStreamingStateCallback streamingStateCallback = new OnStreamingStateCallback() {
        @Override
        public void onPeripheralInfoChange(List<PeripheralInfo> peripheralInfos) {
            // 回调外设信息
            // peripheralInfos : 外设信息列表
        }

        @Override
        public void onStartTransfer(int reason, List<PeripheralParam> params) {
            // 回调流媒体传输开始
            // reason : 原因码， 用于区分是SDK端触发还是设备端触发
            //   - OnStreamingStateCallback.REASON_SDK  --- SDK端触发
            //   - OnStreamingStateCallback.REASON_REMOTE --- 设备端触发
            // params : 外设参数列表
        }

        @Override
        public void onReceiveFrame(FrameData frameData) {
            // 回调接收到的帧数据 (必然是设备端触发)
            // frameData : 帧数据
            // 注意: 在子线程回调，去掉线程调度，加快帧数据处理速度
        }

        @Override
        public void onFrameLost(int reason, FrameError frameError) {
            // 回调帧数据丢失
            // reason : 原因码， 用于区分是SDK端触发还是设备端触发
            //   - OnStreamingStateCallback.REASON_SDK  --- SDK端触发
            //   - OnStreamingStateCallback.REASON_REMOTE --- 设备端触发
            // frameError : 帧数据错误信息
            //   - reason :  错误原因
            //   -- StreamingCtrlCmd.REASON_MISSING_HEADER_DATA --- 头信息丢失
            //   -- StreamingCtrlCmd.REASON_DATA_CORRUPTION --- 数据损坏
            //   -- StreamingCtrlCmd.REASON_CRC_ERROR --- CRC校验错误
        }

        @Override
        public void onStopTransfer(int reason, boolean isFinish, List<PeripheralResult> results) {
            // 回调流媒体传输结束
            // reason : 原因码， 用于区分是SDK端触发还是设备端触发
            //   - OnStreamingStateCallback.REASON_SDK  --- SDK端触发
            //   - OnStreamingStateCallback.REASON_REMOTE --- 设备端触发
            // isFinish : 是否完成停止流媒体传输
            // results : 结果列表
        }
    };

    private final BluetoothEventCallback btEventCallback = new BluetoothEventCallback() {
        @Override
        public void onBleDataNotification(BluetoothDevice device, UUID serviceUuid, UUID characteristicsUuid, byte[] data) {
            if (!BluetoothUtil.deviceEquals(bluetoothHelper.getConnectedBtDevice(), device)) return;
            if (!UuidUtil.equalUUID(UUID_SERVICE, serviceUuid) ||
                    !UuidUtil.equalUUID(UUID_DATA_NOTIFICATION, characteristicsUuid))
                return;
            // 流媒体SPP通道已连接时以SPP数据为准，避免两个通道的数据混杂解析
            if (isStreamingSppConnected(device)) return;
            // 收到流媒体数据，通过流媒体数据监听器回调到 流媒体传输实现类
            if (null != mStreamingDataListener) {
                mStreamingDataListener.onStreamingData(device, data);
            }
        }

        @Override
        public void onSppDataNotification(BluetoothDevice device, UUID sppUUID, byte[] data) {
            if (null == data || data.length == 0 || null == device) return;
            if (!BluetoothUtil.deviceEquals(bluetoothHelper.getConnectedBtDevice(), device)) return;
            if (!UuidUtil.equalUUID(UUID_SPP_STREAMING, sppUUID)) return;
            // 收到流媒体SPP通道数据，通过流媒体数据监听器回调到 流媒体传输实现类
            if (null != mStreamingDataListener) {
                mStreamingDataListener.onStreamingData(device, data);
            }
        }

        @Override
        public void onSppChannelStatus(BluetoothDevice device, UUID sppUUID, int status) {
            if (null == device || null == sppUUID) return;
            if (!BluetoothUtil.deviceEquals(bluetoothHelper.getConnectedBtDevice(), device)) return;
            if (!UuidUtil.equalUUID(UUID_SPP_STREAMING, sppUUID)) return;
            JL_Log.i("StreamingTransferDemo", "onSppChannelStatus", "streaming spp status : "
                    + BluetoothUtil.printConnectionState(status));
        }
    };

    /**
     * 流媒体SPP通道是否已连接
     */
    private boolean isStreamingSppConnected(BluetoothDevice device) {
        return null != device && bluetoothHelper.getBluetoothOp()
                .isConnectedSppDevice(device, UUID_SPP_STREAMING);
    }

}
