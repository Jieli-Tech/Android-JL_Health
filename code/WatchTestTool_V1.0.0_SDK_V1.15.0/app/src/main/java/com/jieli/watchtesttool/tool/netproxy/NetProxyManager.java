package com.jieli.watchtesttool.tool.netproxy;

import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import com.jieli.bluetooth_connect.impl.BluetoothManager;
import com.jieli.bluetooth_connect.util.BluetoothUtil;
import com.jieli.watchtesttool.tool.netproxy.command.CmdDispatcher;
import com.jieli.watchtesttool.tool.netproxy.config.NetProxyConfig;
import com.jieli.watchtesttool.tool.netproxy.transport.ble.BleDirectTransport;
import com.jieli.watchtesttool.tool.netproxy.transport.ble.SimpleBtBleListener;
import com.jieli.watchtesttool.util.WLog;

/**
 * 网络代理生命周期管理。
 *
 * <p>连接后探测专属 UUID，确认支持后才初始化代理服务。</p>
 *
 * @author zqjasonZhong
 * @since 2026/10/28
 */
public class NetProxyManager {
    /* ==================== ① 常量 ==================== */

    private static final long START_DELAY_MS = 800L;
    private static final long RETRY_INTERVAL_MS = 2000L;

    /* ==================== ③ 变量 ==================== */

    private static volatile NetProxyManager sInstance;

    private final Handler mMainHandler = new Handler(Looper.getMainLooper());

    private BluetoothManager mBluetoothManager;
    private BleDirectTransport mTransport;
    private CmdDispatcher mDispatcher;
    private BluetoothDevice mCurrentDevice;
    private BluetoothDevice mLastAttemptDevice;
    private long mLastAttemptTime;
    private boolean mInitialized;
    private volatile boolean mStarted;

    /* ==================== ⑤ 回调 ==================== */

    private final SimpleBtBleListener mBtBleListener = new SimpleBtBleListener() {

        @Override
        public void onBleConnection(BluetoothDevice device, int status) {
            handleBleConnection(device, status);
        }

        @Override
        public void onServicesDiscovered(BluetoothGatt gatt, int status) {
            if (status != BluetoothGatt.GATT_SUCCESS || gatt == null) return;
            BluetoothDevice device = gatt.getDevice();
            if (!BluetoothUtil.deviceEquals(device, getConnectedDevice())) return;
            mMainHandler.removeCallbacks(mStartRunnable);
            mMainHandler.postDelayed(mStartRunnable, START_DELAY_MS);
        }

        @Override
        public void onBleMtuChanged(BluetoothDevice device, int block, int status) {
            if (mBluetoothManager == null || mStarted) return;
            if (!BluetoothUtil.deviceEquals(device, getConnectedDevice())) return;
            if (mBluetoothManager.getBleMtu(device) < NetProxyConfig.REQUIRED_MTU) return;
            mLastAttemptTime = 0;
            mMainHandler.removeCallbacks(mStartRunnable);
            mMainHandler.post(mStartRunnable);
        }
    };

    private final Runnable mStartRunnable = this::tryStartConnectedDevice;

    /* ==================== ④ 函数 ==================== */

    private NetProxyManager() {
    }

    public static NetProxyManager getInstance() {
        if (sInstance == null) {
            synchronized (NetProxyManager.class) {
                if (sInstance == null) {
                    sInstance = new NetProxyManager();
                }
            }
        }
        return sInstance;
    }

    /**
     * 初始化管理器，注册 BLE 监听。
     *
     * @param context 上下文
     */
    public void init(Context context) {
        if (mInitialized) return;
        mBluetoothManager = BluetoothManager.getInstance();
        if (mBluetoothManager != null) {
            mBluetoothManager.addOnBtBleListener(mBtBleListener);
        }
        mInitialized = true;
        WLog.i(NetProxyConfig.TAG, "init", "NetProxyManager initialized.");
    }

    /**
     * 是否已启动。
     *
     * @return true 表示代理已启动
     */
    public boolean isStarted() {
        return mStarted;
    }

    /**
     * 停止代理并释放所有 socket。
     */
    public void stop() {
        mMainHandler.removeCallbacks(mStartRunnable);
        stopInternal();
    }

    /**
     * 为指定设备启动代理。
     *
     * @param device 蓝牙设备
     * @return true 表示启动成功
     */
    public boolean startForDevice(BluetoothDevice device) {
        if (device == null || mBluetoothManager == null) return false;
        if (mStarted && BluetoothUtil.deviceEquals(device, mCurrentDevice)) {
            return true;
        }
        long now = System.currentTimeMillis();
        if (BluetoothUtil.deviceEquals(device, mLastAttemptDevice)
                && now - mLastAttemptTime < RETRY_INTERVAL_MS) {
            return false;
        }
        mLastAttemptDevice = device;
        mLastAttemptTime = now;
        stopInternal();
        BleDirectTransport transport = new BleDirectTransport(mBluetoothManager);
        CmdDispatcher dispatcher = new CmdDispatcher(transport);
        if (!transport.start(device)) {
            dispatcher.stop();
            WLog.w(NetProxyConfig.TAG, "startForDevice", "transport start failed.");
            return false;
        }
        mTransport = transport;
        mDispatcher = dispatcher;
        mCurrentDevice = device;
        mStarted = true;
        WLog.i(NetProxyConfig.TAG, "startForDevice", "net proxy started. device = "
                + device.getAddress() + ", mtu = " + transport.getMtu());
        return true;
    }

    private void handleBleConnection(BluetoothDevice device, int status) {
        if (status == com.jieli.bluetooth_connect.constant.BluetoothConstant.CONNECT_STATE_CONNECTED) {
            if (!BluetoothUtil.deviceEquals(device, getConnectedDevice())) return;
            mMainHandler.removeCallbacks(mStartRunnable);
            mMainHandler.postDelayed(mStartRunnable, START_DELAY_MS);
        } else {
            if (BluetoothUtil.deviceEquals(device, mCurrentDevice)) {
                stop();
            }
            mLastAttemptTime = 0;
        }
    }

    private void tryStartConnectedDevice() {
        BluetoothDevice device = getConnectedDevice();
        if (device == null) return;
        startForDevice(device);
    }

    private BluetoothDevice getConnectedDevice() {
        return mBluetoothManager == null ? null : mBluetoothManager.getConnectedDevice();
    }

    private void stopInternal() {
        if (mDispatcher != null) {
            mDispatcher.stop();
            mDispatcher = null;
        }
        if (mTransport != null) {
            mTransport.stop();
            mTransport = null;
        }
        mCurrentDevice = null;
        mStarted = false;
    }
}
