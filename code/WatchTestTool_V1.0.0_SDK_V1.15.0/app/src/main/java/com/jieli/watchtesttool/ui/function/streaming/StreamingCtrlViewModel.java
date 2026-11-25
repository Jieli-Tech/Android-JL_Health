package com.jieli.watchtesttool.ui.function.streaming;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothDevice;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.jieli.bluetooth_connect.bean.ble.BleSendParam;
import com.jieli.bluetooth_connect.constant.BluetoothConstant;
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
import com.jieli.jl_rcsp.model.command.streaming.transfer.MicParam;
import com.jieli.jl_rcsp.model.command.streaming.transfer.PeripheralParam;
import com.jieli.jl_rcsp.model.command.streaming.transfer.PeripheralResult;
import com.jieli.jl_rcsp.util.JL_Log;
import com.jieli.jl_rcsp.util.RcspUtil;
import com.jieli.watchtesttool.WatchApplication;
import com.jieli.watchtesttool.data.bean.result.OpResult;
import com.jieli.watchtesttool.data.bean.result.StateResult;
import com.jieli.watchtesttool.data.bean.streaming.CameraState;
import com.jieli.watchtesttool.data.bean.streaming.MicState;
import com.jieli.watchtesttool.data.bean.streaming.PeripheralState;
import com.jieli.watchtesttool.tool.bluetooth.BluetoothViewModel;
import com.jieli.watchtesttool.ui.widget.stream.MediaStreamView;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;


public class StreamingCtrlViewModel extends BluetoothViewModel {

    public static final int OP_READ_PERIPHERAL_INFO = 0x3701;
    public static final int OP_START_STREAMING_TRANSFER = 0x3702;

    public static final int OP_STOP_STREAMING_TRANSFER = 0x3703;


    /**
     * 传输结束
     */
    public static final int STATE_TRANSMISSION_STOP = 0;
    /**
     * 传输开始
     */
    public static final int STATE_TRANSMISSION_START = 1;
    /**
     * 接收到帧数据
     */
    public static final int STATE_RECEIVE_FRAME = 2;
    /**
     * 帧丢失
     */
    public static final int STATE_FRAME_LOST = 3;
    /**
     * 处理视频数据
     */
    public static final int STATE_PROCESSING_VIDEO = 4;


    /**
     * 打印流媒体操作码
     *
     * @param op 操作码
     * @return 打印内容
     */
    public static String printStreamingOp(int op) {
        switch (op) {
            case OP_READ_PERIPHERAL_INFO:
                return "OP_READ_PERIPHERAL_INFO(" + RcspUtil.formatInt(op) + ")";
            case OP_START_STREAMING_TRANSFER:
                return "OP_START_STREAMING_TRANSFER(" + RcspUtil.formatInt(op) + ")";
            case OP_STOP_STREAMING_TRANSFER:
                return "OP_STOP_STREAMING_TRANSFER(" + RcspUtil.formatInt(op) + ")";
            default:
                return "OP_UNKNOWN(" + RcspUtil.formatInt(op) + ")";
        }
    }


    /**
     * 操作设备
     */
    private final BluetoothDevice device;
    /**
     * 流媒体传输实现
     */
    private final StreamingTransferImpl streamingTransfer;
    /**
     * 流媒体数据事件监听器
     */
    private OnStreamingDataListener dataListener;

    /**
     * 会议ID
     */
    private volatile int sessionId = 0;
    @SuppressLint("StaticFieldLeak")
    private MediaStreamView mediaStreamView;

    /**
     * 初始化状态
     */
    private final MutableLiveData<Boolean> initMLD = new MutableLiveData<>();
    /**
     * 外设信息
     */
    private final MutableLiveData<List<PeripheralInfo>> peripheralInfoMLD = new MutableLiveData<>();
    /**
     * 流媒体传输状态
     */
    private final MutableLiveData<StateResult<Object>> streamingStateMLD = new MutableLiveData<>();

    public StreamingCtrlViewModel() {
        super();
        device = getConnectedDevice();

        streamingTransfer = StreamingTransferImpl.instance(mWatchManager, new IStreamingDataProxy() {
            @Override
            public BluetoothDevice getDevice() {
                return device;
            }

            @Override
            public void setOnStreamingDataListener(OnStreamingDataListener listener) {
                dataListener = listener;
            }

            @Override
            public void writeStreamingData(BluetoothDevice device, byte[] data, OnOperationCallback<Boolean> callback) {
                //流媒体SPP通道已连接时优先走SPP，否则回退BLE
                if (isStreamingSppConnected(device)) {
                    boolean ret = mBluetoothHelper.getBluetoothOp()
                            .writeDataToSppDevice(device, WatchApplication.UUID_SPP_STREAMING, data);
                    if (null != callback) callback.onSuccess(ret);
                    return;
                }
                //writeDataByBleAsync内部已按BLE MTU分片
                mBluetoothHelper.getBluetoothOp().writeDataByBleAsync(new BleSendParam(device, BluetoothConstant.UUID_SERVICE,
                        WatchApplication.UUID_DATA_WRITE, data,
                        (device1, serviceUUID, characteristicUUID, result, data1) -> {
                            if (null != callback) callback.onSuccess(result);
                        }));
            }
        });
        mBluetoothHelper.getBluetoothOp().registerBluetoothCallback(btEventCallback);
        streamingTransfer.addOnStreamingStateCallback(streamingStateCallback);

        initMLD.postValue(isSupportStreamingTransfer());
    }

    @Override
    public void destroy() {
        mBluetoothHelper.getBluetoothOp().unregisterBluetoothCallback(btEventCallback);
        streamingTransfer.removeOnStreamingStateCallback(streamingStateCallback);
        streamingTransfer.destroy();
        setMediaStreamView(null);
        super.destroy();
    }

    public LiveData<Boolean> getInitMLD() {
        return initMLD;
    }

    public LiveData<List<PeripheralInfo>> getPeripheralInfoMLD() {
        return peripheralInfoMLD;
    }

    public LiveData<StateResult<Object>> getStreamingStateMLD() {
        return streamingStateMLD;
    }

    public void setMediaStreamView(MediaStreamView mediaStreamView) {
        this.mediaStreamView = mediaStreamView;
    }

    public boolean isSupportStreamingTransfer() {
        return streamingTransfer.isSupportStreamTransfer();
    }

    public boolean isTransferring() {
        return streamingTransfer.isTransferring();
    }

    public PeripheralInfo findPeripheralInfo(int index) {
        return streamingTransfer.findPeripheralInfo(index);
    }

    public void readPeripheralInfos() {
        streamingTransfer.readPeripheralInfos(new OnOperationCallback<List<PeripheralInfo>>() {
            @Override
            public void onSuccess(List<PeripheralInfo> result) {
                opResultMLD.postValue(new OpResult<>(OP_READ_PERIPHERAL_INFO, OpResult.ERR_NONE)
                        .setResult(result));
            }

            @Override
            public void onFailed(BaseError error) {
                if (null == error) return;
                opResultMLD.postValue(new OpResult<>(OP_READ_PERIPHERAL_INFO, error.getSubCode())
                        .setMessage(error.getMessage()));
            }
        });
    }

    public void startStreamingTransfer(@NonNull PeripheralState state) {
        PeripheralInfo info = state.getInfo();
        int sessionId = obtainSessionId();
        PeripheralParam param = null;
        switch (info.getType()) {
            case RcspConstant.DEVICE_TYPE_MIC: {
                MicState micState = (MicState) state;
                param = new MicParam(sessionId, info.getNumber(), micState.getAudioType(),
                        micState.getSampleRate());
                break;
            }
            case RcspConstant.DEVICE_TYPE_CAMERA: {
                CameraState cameraState = (CameraState) state;
                CameraInfo cameraInfo = (CameraInfo) info;
                param = new CameraParam(sessionId, info.getNumber(), cameraState.getCodec(), cameraState.getFps(),
                        cameraInfo.getWidth(), cameraInfo.getHeight());
                break;
            }
        }
        if (null == param) { // 参数出错
            opResultMLD.postValue(new OpResult<>(OP_START_STREAMING_TRANSFER, WatchError.ERR_INVALID_PARAMETER));
            return;
        }
        state.setIndex(sessionId);
        List<PeripheralParam> params = new ArrayList<>();
        params.add(param);
        streamingTransfer.startStreamingTransfer(params, new OnOperationCallback<List<PeripheralResult>>() {
            @Override
            public void onSuccess(List<PeripheralResult> result) {
                if (!result.isEmpty()) {
                    PeripheralResult r = result.get(0); //因为入参只有一个, 所以这样处理
                    int code = StreamingCtrlCmd.code2Error(r.getCode()); //转换为通用错误码
                    opResultMLD.postValue(new OpResult<>(OP_START_STREAMING_TRANSFER, code)
                            .setResult((code == WatchError.ERR_NONE ? result : null)));
                    return;
                }
                opResultMLD.postValue(new OpResult<>(OP_START_STREAMING_TRANSFER, WatchError.ERR_OP_FAILED));
            }

            @Override
            public void onFailed(BaseError error) {
                if (null == error) return;
                opResultMLD.postValue(new OpResult<>(OP_START_STREAMING_TRANSFER, error.getSubCode(), error.getMessage()));
            }
        });
    }

    public void stopStreamingTransfer(@NonNull PeripheralState state) {
        List<PeripheralParam> params = streamingTransfer.getPeripheralParams(state.getInfo());
        if (null == params || params.isEmpty()) {
            opResultMLD.postValue(new OpResult<>(OP_STOP_STREAMING_TRANSFER, WatchError.ERR_INVALID_PARAMETER));
            return;
        }
        streamingTransfer.stopStreamingTransfer(params, new OnOperationCallback<Boolean>() {
            @Override
            public void onSuccess(Boolean result) {
                if (mediaStreamView != null && mediaStreamView.isRecording()) {
                    mediaStreamView.stopRecording();
                }
                opResultMLD.postValue(new OpResult<>(OP_STOP_STREAMING_TRANSFER, WatchError.ERR_NONE)
                        .setResult(result));
            }

            @Override
            public void onFailed(BaseError error) {
                if (null == error) return;
                opResultMLD.postValue(new OpResult<>(OP_STOP_STREAMING_TRANSFER, error.getSubCode(), error.getMessage()));
            }
        });
    }

    private int obtainSessionId() {
        int index = sessionId + 1;
        sessionId = Math.min(index, 255);
        return sessionId;
    }

    /**
     * 流媒体 SPP 通道断开处理
     * <p>
     * BLE 与 SPP 默认不共存，流媒体通道断开后没有可用的数据链路；先尝试让 SDK 结束传输，
     * 让停止结果按正常 onStopTransfer 路径回到界面；请求失败时本地兜底上报结束状态，
     * 避免界面一直停在接收中。
     * </p>
     */
    private void handleStreamingSppDisconnected() {
        if (null != mediaStreamView && mediaStreamView.isRecording()) {
            mediaStreamView.stopRecording();
        }
        final List<PeripheralParam> params = streamingTransfer.getPeripheralParams(null);
        if (null == params || params.isEmpty()) {
            postStreamingStopped(null, null);
            return;
        }
        streamingTransfer.stopStreamingTransfer(params, new OnOperationCallback<Boolean>() {
            @Override
            public void onSuccess(Boolean result) {
                // 停止结果统一由 onStopTransfer 回调，这里不重复更新状态
            }

            @Override
            public void onFailed(BaseError error) {
                postStreamingStopped(params, error);
            }
        });
    }

    /**
     * 兜底上报接收已停止
     *
     * @param params 结束传输的外设参数，为空时界面不更新外设列表
     * @param error  停止失败的原因，为空时按操作失败处理
     */
    private void postStreamingStopped(@Nullable List<PeripheralParam> params, @Nullable BaseError error) {
        final int code = null == error ? WatchError.ERR_OP_FAILED : error.getSubCode();
        final List<PeripheralResult> results = new ArrayList<>();
        if (null != params) {
            for (PeripheralParam param : params) {
                results.add(new PeripheralResult(param.getType(), param.getIndex(), code, param.getPayload()));
            }
        }
        streamingStateMLD.postValue(new StateResult<>(OP_START_STREAMING_TRANSFER, code)
                .setState(STATE_TRANSMISSION_STOP)
                .setResult(results)
                .setMessage(null == error ? "Streaming SPP disconnected." : error.getMessage()));
    }

    private final OnStreamingStateCallback streamingStateCallback = new OnStreamingStateCallback() {
        @Override
        public void onPeripheralInfoChange(List<PeripheralInfo> peripheralInfos) {
            peripheralInfoMLD.postValue(peripheralInfos);
        }

        @Override
        public void onStartTransfer(int reason, List<PeripheralParam> params) {
            streamingStateMLD.setValue(new StateResult<>(OP_START_STREAMING_TRANSFER, reason)
                    .setState(STATE_TRANSMISSION_START)
                    .setResult(params));
        }

        @Override
        public void onReceiveFrame(FrameData frameData) {
            // 为了快速显示，数据回调处于子线程
            if (null != mediaStreamView) {
                mediaStreamView.onFrameReceived(frameData);
            }

            streamingStateMLD.postValue(new StateResult<>(OP_START_STREAMING_TRANSFER, WatchError.ERR_NONE)
                    .setState(STATE_RECEIVE_FRAME)
                    .setResult(frameData));
        }

        @Override
        public void onFrameLost(int reason, FrameError frameError) {
            streamingStateMLD.setValue(new StateResult<>(OP_START_STREAMING_TRANSFER, reason)
                    .setState(STATE_FRAME_LOST)
                    .setResult(frameError));
        }

        @Override
        public void onStopTransfer(int reason, boolean isFinish, List<PeripheralResult> results) {
            streamingStateMLD.setValue(new StateResult<>(OP_START_STREAMING_TRANSFER, reason)
                    .setState(STATE_TRANSMISSION_STOP)
                    .setResult(results)
                    .setProgress(isFinish ? 1.0f : 0.0f));
        }
    };

    /**
     * 流媒体SPP通道是否已连接
     */
    private boolean isStreamingSppConnected(BluetoothDevice device) {
        return null != device && mBluetoothHelper.getBluetoothOp()
                .isConnectedSppDevice(device, WatchApplication.UUID_SPP_STREAMING);
    }

    private final BluetoothEventCallback btEventCallback = new BluetoothEventCallback() {
        @Override
        public void onBleDataNotification(BluetoothDevice device, UUID serviceUuid, UUID characteristicsUuid, byte[] data) {
            if (!BluetoothUtil.deviceEquals(StreamingCtrlViewModel.this.device, device)) return;
            if (!UuidUtil.equalUUID(BluetoothConstant.UUID_SERVICE, serviceUuid) ||
                    !UuidUtil.equalUUID(WatchApplication.UUID_DATA_NOTIFICATION, characteristicsUuid))
                return;
            //流媒体SPP通道已连接时以SPP数据为准，避免两个通道的数据混杂解析
            if (isStreamingSppConnected(device)) return;
            if (null != dataListener) {
                dataListener.onStreamingData(device, data);
            }
        }

        @Override
        public void onSppDataNotification(BluetoothDevice device, UUID sppUUID, byte[] data) {
            if (null == data || data.length == 0) return;
            if (!BluetoothUtil.deviceEquals(StreamingCtrlViewModel.this.device, device)) return;
            if (!UuidUtil.equalUUID(WatchApplication.UUID_SPP_STREAMING, sppUUID)) return;
            if (null != dataListener) {
                dataListener.onStreamingData(device, data);
            }
        }

        @Override
        public void onSppChannelStatus(BluetoothDevice device, UUID sppUUID, int status) {
            if (!BluetoothUtil.deviceEquals(StreamingCtrlViewModel.this.device, device)) return;
            if (!UuidUtil.equalUUID(WatchApplication.UUID_SPP_STREAMING, sppUUID)) return;
            JL_Log.i(tag, "onSppChannelStatus", "streaming spp status : "
                    + BluetoothUtil.printConnectionState(status));
            if (status == BluetoothConstant.CONNECT_STATE_DISCONNECT && streamingTransfer.isTransferring()) {
                // 流媒体 SPP 是独立通道，BLE 与 SPP 默认不共存：通道断开后收不到画面；
                // 设备级连接回调也可能因 SDK 先移除设备记录而丢失，必须在这里主动收口
                JL_Log.w(tag, "onSppChannelStatus", "streaming spp disconnected, stop receiving.");
                handleStreamingSppDisconnected();
            }
        }
    };
}