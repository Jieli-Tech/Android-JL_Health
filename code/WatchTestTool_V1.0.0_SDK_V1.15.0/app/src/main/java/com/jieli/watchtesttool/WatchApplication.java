package com.jieli.watchtesttool;

import android.app.Application;
import android.bluetooth.BluetoothGattCharacteristic;
import android.content.Context;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatDelegate;

import com.jieli.bluetooth_connect.bean.BluetoothOption;
import com.jieli.bluetooth_connect.bean.ble.BleCharacteristic;
import com.jieli.bluetooth_connect.bean.ble.BleConnectParam;
import com.jieli.bluetooth_connect.constant.BluetoothConstant;
import com.jieli.bluetooth_connect.impl.BluetoothCore;
import com.jieli.component.ActivityManager;
import com.jieli.component.utils.ToastUtil;
import com.jieli.jl_rcsp.util.JL_Log;
import com.jieli.watchtesttool.tool.config.ConfigHelper;
import com.jieli.watchtesttool.tool.netproxy.NetProxyManager;
import com.jieli.watchtesttool.util.WLog;

import java.util.List;
import java.util.UUID;


/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 手表自动化测试入口
 * @since 2021/4/20
 */
public class WatchApplication extends Application {
    private static WatchApplication watchApplication;

    /**
     * 用于发送媒体数据到设备
     */
    public static final UUID UUID_DATA_WRITE = UUID.fromString("0000ae03-0000-1000-8000-00805f9b34fb");
    /**
     * 用于接收设备发送的媒体数据
     */
    public static final UUID UUID_DATA_NOTIFICATION = UUID.fromString("0000ae04-0000-1000-8000-00805f9b34fb");
    /**
     * 流媒体数据专用的SPP通道，用于发送/接收流媒体数据
     */
    public static final UUID UUID_SPP_STREAMING = UUID.fromString("fe020001-1234-5678-abcd-00805f9b34fb");

    @Override
    public void onCreate() {
        super.onCreate();
        //UI 仅提供浅色主题，避免夜间模式下 Material 组件颜色异常
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO);
        watchApplication = this;
        ActivityManager.init(this);
        ToastUtil.init(this);
        WLog.configureLog(this, BuildConfig.DEBUG, BuildConfig.DEBUG);
        initBluetoothCore(this);
        NetProxyManager.getInstance().init(this);
    }

    public String getLogFileDir() {
        return JL_Log.getSaveLogPath(this);
    }

    public static WatchApplication getWatchApplication() {
        return watchApplication;
    }

    private void initBluetoothCore(Context context) {
        BluetoothConstant.IS_CALLBACK_IN_MAIN = false; //为了追求更高的性能，将回调放在非主线程中执行
        if (!BluetoothCore.isInit()) {
            BluetoothCore.init(context, createBluetoothOption());
        }
    }

    /**
     * 根据当前配置创建蓝牙配置项
     */
    @NonNull
    public static BluetoothOption createBluetoothOption() {
        final ConfigHelper configHelper = ConfigHelper.getInstance();
        boolean isSppWay = configHelper.isSPPConnectWay();
        JL_Log.d("WatchApplication", "createBluetoothOption", "isSppWay : " + isSppWay);
        BluetoothOption bluetoothOption = BluetoothOption.createDefaultOption()
                .setPriority(isSppWay ? BluetoothConstant.PROTOCOL_TYPE_SPP : BluetoothConstant.PROTOCOL_TYPE_BLE)
                .setScanFilterData("")
                .setMtu(configHelper.getBleMtu())
                .setNeedChangeBleMtu(false)
                .setBleScanStrategy(configHelper.isFilterDevice() ? BluetoothConstant.ALL_FILTER : BluetoothConstant.NONE_FILTER)
                .setUseMultiDevice(false)
                .setUseDeviceAuth(configHelper.isUseDeviceAuth());
        final BleConnectParam bleConnectParam = bluetoothOption.getBleConnectParam();
        // 优先协商 2M PHY（BLE 5.0），提升吞吐；设备不支持时自动回退 1M
        bleConnectParam.setPreferredPhy(BluetoothConstant.PHY_LE_1M_MASK | BluetoothConstant.PHY_LE_2M_MASK);
        List<BleCharacteristic> list = bleConnectParam.getBleCharacteristicList();
        //增加流媒体数据写入和通知的UUID
        list.add(new BleCharacteristic(BluetoothConstant.UUID_SERVICE, UUID_DATA_WRITE, BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE));
        list.add(new BleCharacteristic(BluetoothConstant.UUID_SERVICE, UUID_DATA_NOTIFICATION, BluetoothGattCharacteristic.PROPERTY_NOTIFY));
        //流媒体数据专用SPP通道，SPP连接时与主通道一起连接；接收/发送数据时优先使用该通道
        bluetoothOption.addSppUUID(UUID_SPP_STREAMING);
        return bluetoothOption;
    }
}
