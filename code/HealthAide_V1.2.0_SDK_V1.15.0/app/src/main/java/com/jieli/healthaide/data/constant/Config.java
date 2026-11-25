package com.jieli.healthaide.data.constant;

import com.jieli.bluetooth_connect.constant.BluetoothConstant;

/**
 * Config
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/3/6
 * note: 配置文件
 */
public class Config {
    /// 蓝牙功能配置
    // 默认通讯方式
    public final static int DEFAULT_CONNECT_WAY = BluetoothConstant.PROTOCOL_TYPE_BLE;
    // 是否仅连接BLE
    public final static boolean ONLY_CONNECT_BLE = false;

    /// Watch configure
    // 最多表盘数
    public final static int WATCH_MAX_COUNT = 99;

    public final static int MIN_DURATION_SECOND = 1;

    // 是否仅一个自定义表盘背景
    public final static boolean IS_SINGLE_CUSTOM_DIAL_BG = true;
    // 是否使用测试服务器
    public final static boolean USE_TEST_SERVER = false;
    // 测试功能
    public final static boolean TEST_DEVICE_FUNCTION = false;
    // 同步设备电量
    public final static boolean SYNC_DEV_POWER = true;
    // 测试NFC功能
    public final static boolean TEST_NFC_FUNCTION = false;
    // 是否打开删除表盘支付记录
    public final static boolean DELETE_DIAL_RECORD = false;
    // 测试AI表盘功能
    public final static boolean TEST_AI_DIAL_FUNCTION = false;
}
