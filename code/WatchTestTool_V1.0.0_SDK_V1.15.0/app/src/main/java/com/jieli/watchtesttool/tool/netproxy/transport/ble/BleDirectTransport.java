package com.jieli.watchtesttool.tool.netproxy.transport.ble;

import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCharacteristic;
import com.jieli.bluetooth_connect.bean.ble.BleCharacteristic;
import com.jieli.bluetooth_connect.bean.ble.BleSendParam;
import com.jieli.bluetooth_connect.constant.BluetoothConstant;
import com.jieli.bluetooth_connect.impl.BluetoothManager;
import com.jieli.bluetooth_connect.util.BluetoothUtil;
import com.jieli.watchtesttool.tool.netproxy.config.NetProxyConfig;
import com.jieli.watchtesttool.tool.netproxy.transport.NetProxyTransport;
import com.jieli.watchtesttool.util.WLog;
import java.util.List;
import java.util.UUID;

/**
 * BLE 直连承载（Phase 1）。
 *
 * <p>使用专属 GATT Service/Characteristic 直接收发协议帧。</p>
 *
 * @author zqjasonZhong
 * @since 2026/10/28
 */
public class BleDirectTransport implements NetProxyTransport {
    /* ==================== ① 常量 ==================== */

    private static final int WRITE_RETRY_LIMIT = 3;

    /* ==================== ③ 变量 ==================== */

    private final BluetoothManager mBluetoothManager;
    private final Object mSendLock = new Object();

    private BluetoothDevice mDevice;
    private BluetoothGatt mGatt;
    private OnDataListener mListener;
    private volatile boolean mStarted;

    /* ==================== ④ 函数 ==================== */

    public BleDirectTransport(BluetoothManager bluetoothManager) {
        mBluetoothManager = bluetoothManager;
    }

    @Override
    public String getName() {
        return "BLE-Direct";
    }

    @Override
    public boolean start(BluetoothDevice device) {
        if (mStarted) {
            stop();
        }
        if (device == null) return false;
        BluetoothGatt gatt = mBluetoothManager.getDeviceGatt(device);
        if (gatt == null) {
            WLog.w(NetProxyConfig.TAG, "start", "gatt is null. device = " + device.getAddress());
            notifyError(ERROR_NOT_CONNECTED, "GATT is not available.");
            return false;
        }
        NetProxyCapability capability = NetProxyCapabilityChecker.check(gatt);
        if (!capability.isSupported()) {
            WLog.w(NetProxyConfig.TAG, "start", "device not support net proxy. device = " + device.getAddress());
            notifyError(ERROR_NOT_SUPPORTED, "Device not support net proxy.");
            return false;
        }
        int mtu = mBluetoothManager.getBleMtu(device);
        if (mtu < NetProxyConfig.REQUIRED_MTU) {
            WLog.w(NetProxyConfig.TAG, "start", "mtu is not ready. current = " + mtu
                    + ", required = " + NetProxyConfig.REQUIRED_MTU
                    + ". MTU negotiation is managed by the connection layer.");
            notifyError(ERROR_MTU_INVALID, "MTU is not ready.");
            return false;
        }
        mDevice = device;
        mGatt = gatt;
        mBluetoothManager.addOnBtBleListener(mBleListener);
        int notifyProperty = BluetoothGattCharacteristic.PROPERTY_NOTIFY;
        BluetoothGattCharacteristic notifyCharacteristic = gatt.getService(capability.getServiceUuid())
                .getCharacteristic(capability.getNotifyUuid());
        if (notifyCharacteristic != null
                && (notifyCharacteristic.getProperties() & BluetoothGattCharacteristic.PROPERTY_NOTIFY) == 0) {
            notifyProperty = BluetoothGattCharacteristic.PROPERTY_INDICATE;
        }
        BleCharacteristic characteristic = new BleCharacteristic(capability.getServiceUuid(),
                capability.getNotifyUuid(), notifyProperty);
        boolean enableRet = mBluetoothManager.switchBleCharacteristic(gatt, characteristic);
        if (!enableRet) {
            WLog.w(NetProxyConfig.TAG, "start", "enable notify failed. uuid = " + capability.getNotifyUuid());
            mBluetoothManager.removeOnBtBleListener(mBleListener);
            mDevice = null;
            mGatt = null;
            notifyError(ERROR_NOTIFY_FAILED, "Enable notify failed.");
            return false;
        }
        mStarted = true;
        WLog.i(NetProxyConfig.TAG, "start", "start success. device = " + device.getAddress()
                + ", mtu = " + mtu);
        return true;
    }

    @Override
    public void stop() {
        if (mBluetoothManager != null) {
            mBluetoothManager.removeOnBtBleListener(mBleListener);
        }
        mStarted = false;
        mDevice = null;
        mGatt = null;
    }

    @Override
    public boolean isStarted() {
        return mStarted;
    }

    @Override
    public int getMtu() {
        if (mBluetoothManager == null || mDevice == null) return 0;
        return mBluetoothManager.getBleMtu(mDevice);
    }

    @Override
    public boolean sendData(List<byte[]> frames) {
        if (!mStarted || mDevice == null || frames == null || frames.isEmpty()) return false;
        int mtu = getMtu();
        if (mtu <= 0) {
            WLog.w(NetProxyConfig.TAG, "sendData", "mtu is invalid. mtu = " + mtu);
            return false;
        }
        for (byte[] frame : frames) {
            if (frame == null || frame.length == 0 || frame.length > mtu
                    || frame.length > NetProxyConfig.MAX_FRAME_SIZE) {
                WLog.w(NetProxyConfig.TAG, "sendData", "invalid frame. len = "
                        + (frame == null ? 0 : frame.length) + ", mtu = " + mtu);
                return false;
            }
        }
        // 一条消息的所有帧必须连续入队，避免与其他消息的分片交叉。
        synchronized (mSendLock) {
            for (byte[] frame : frames) {
                if (!writeFrame(frame)) return false;
            }
        }
        return true;
    }

    @Override
    public void setListener(OnDataListener listener) {
        mListener = listener;
    }

    private void notifyError(int code, String message) {
        if (mListener != null) {
            mListener.onTransportError(code, message);
        }
    }

    private boolean writeFrame(byte[] frame) {
        try {
            BleSendParam param = new BleSendParam(mDevice,
                    NetProxyConfig.UUID_SERVICE, NetProxyConfig.UUID_WRITE,
                    BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT, frame, WRITE_RETRY_LIMIT,
                    (device, serviceUuid, characteristicUuid, result, data) -> {
                        if (!result) {
                            WLog.w(NetProxyConfig.TAG, "writeFrame", "write failed. len = "
                                    + (data == null ? 0 : data.length));
                        }
                    });
            mBluetoothManager.writeDataByBleAsync(param);
            return true;
        } catch (Exception e) {
            WLog.e(NetProxyConfig.TAG, "writeFrame", "write exception : " + e.getMessage());
            return false;
        }
    }

    /* ==================== ⑤ 回调 ==================== */

    private final SimpleBtBleListener mBleListener = new SimpleBtBleListener() {

        @Override
        public void onBleDataNotify(BluetoothDevice device, UUID serviceUuid, UUID characteristicsUuid, byte[] data) {
            if (!mStarted || !BluetoothUtil.deviceEquals(device, mDevice)) return;
            if (!NetProxyConfig.UUID_SERVICE.equals(serviceUuid)
                    || !NetProxyConfig.UUID_NOTIFY.equals(characteristicsUuid)) {
                return;
            }
            if (data == null || data.length == 0) return;
            if (mListener != null) {
                mListener.onData(data.clone());
            }
        }

        @Override
        public void onBleNotificationStatus(BluetoothDevice device, UUID serviceUuid,
                                            UUID characteristicUuid, boolean bEnabled) {
            if (!NetProxyConfig.UUID_SERVICE.equals(serviceUuid)
                    || !NetProxyConfig.UUID_NOTIFY.equals(characteristicUuid)) {
                return;
            }
            WLog.i(NetProxyConfig.TAG, "onBleNotificationStatus", "enabled = " + bEnabled);
            if (!bEnabled) {
                mStarted = false;
                notifyError(ERROR_NOTIFY_FAILED, "Notify was disabled.");
            }
        }

        @Override
        public void onBleConnection(BluetoothDevice device, int status) {
            if (!BluetoothUtil.deviceEquals(device, mDevice)) return;
            if (status != BluetoothConstant.CONNECT_STATE_CONNECTED) {
                mStarted = false;
                notifyError(ERROR_DISCONNECTED, "Ble disconnected.");
            }
        }

        @Override
        public void onBleMtuChanged(BluetoothDevice device, int block, int status) {
            if (!BluetoothUtil.deviceEquals(device, mDevice)) return;
            int usableMtu = getMtu();
            WLog.i(NetProxyConfig.TAG, "onBleMtuChanged", "reported = " + block
                    + ", usable = " + usableMtu + ", status = " + status);
            if (usableMtu < NetProxyConfig.REQUIRED_MTU) {
                WLog.w(NetProxyConfig.TAG, "onBleMtuChanged", "usable mtu is less than protocol requirement. "
                        + "required = " + NetProxyConfig.REQUIRED_MTU + ", current = " + usableMtu);
            }
        }

        @Override
        public void onBleWriteStatus(BluetoothDevice device, UUID serviceUuid,
                                     UUID characteristicUuid, byte[] data, int status) {
            if (!BluetoothUtil.deviceEquals(device, mDevice)) return;
            if (status != BluetoothGatt.GATT_SUCCESS) {
                WLog.w(NetProxyConfig.TAG, "onBleWriteStatus", "write status = " + status
                        + ", len = " + (data == null ? 0 : data.length));
            }
        }
    };
}
