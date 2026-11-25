package com.jieli.watchtesttool.tool.config;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.provider.Settings;
import android.text.TextUtils;

import androidx.annotation.IntRange;
import androidx.annotation.NonNull;

import com.jieli.bluetooth_connect.constant.BluetoothConstant;
import com.jieli.component.utils.SystemUtil;
import com.jieli.watchtesttool.WatchApplication;
import com.jieli.watchtesttool.tool.watch.WatchManager;
import com.jieli.watchtesttool.util.WatchTestConstant;

import java.util.UUID;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 功能配置辅助类
 * @since 2022/5/20
 */
public class ConfigHelper {
    private static volatile ConfigHelper instance;
    private final SharedPreferences preferences;

    private static final String KEY_SPP_CONNECT_WAY = "key_spp_connect_way";
    private static final String KEY_USE_DEVICE_AUTH = "key_use_device_auth";
    /**
     * 旧配置项：是否禁止自动化测试
     */
    private static final String KEY_BAN_AUTO_TEST = "key_ban_auto_test";
    private static final String KEY_STRESS_TEST_MODE = "key_stress_test_mode";
    private static final String KEY_FILTER_DEVICE = "key_filter_device";
    private static final String KEY_TEMP_CONNECT_WAY = "key_temp_connect_way";
    private static final String KEY_ADJUST_BLE_MTU = "key_adjust_ble_mtu";

    private static final String KEY_ADV_FILTER_PREFIX = "key_adv_filter_prefix";

    private static final String KEY_FILE_NAME_ENCODE = "key_file_name_encode";

    private static final String KEY_TEST_RECORD = "key_test_record";
    private static final String KEY_DECODE_AUDIO_DATA = "key_decode_audio_data";
    private static final String KEY_SAVE_RAW_AUDIO_FILE = "key_save_raw_audio_file";

    private static final String KEY_WORKING_MODE = "key_working_mode";

    private static final String KEY_PRIVACY_AGREED = "privacy_agreed";

    private static final String KEY_DEVICE_ID = "device_id";
    /**
     * 更新资源版本号
     */
    private static final String KEY_UPDATE_RESOURCE_VERSION = "update_resource_version";
    /**
     * 强制更新资源版本号
     */
    private static final int FORCE_UPDATE_RESOURCE_VERSION = 908;

    private ConfigHelper(@NonNull Context context) {
        this.preferences = context.getSharedPreferences("watch_config_data", Context.MODE_PRIVATE);
    }

    public static ConfigHelper getInstance() {
        if (null == instance) {
            synchronized (ConfigHelper.class) {
                if (null == instance) {
                    instance = new ConfigHelper(WatchApplication.getWatchApplication());
                }
            }
        }
        return instance;
    }

    public SharedPreferences getPreferences() {
        return preferences;
    }

    public boolean isSPPConnectWay() {
        return preferences.getBoolean(KEY_SPP_CONNECT_WAY, WatchTestConstant.DEFAULT_CONNECT_WAY == BluetoothConstant.PROTOCOL_TYPE_SPP);
    }

    public void setSppConnectWay(boolean isSppConnectWay) {
        preferences.edit().putBoolean(KEY_SPP_CONNECT_WAY, isSppConnectWay).apply();
    }

    public boolean isUseDeviceAuth() {
        return preferences.getBoolean(KEY_USE_DEVICE_AUTH, WatchTestConstant.USE_DEVICE_AUTH);
    }

    public void setUseDeviceAuth(boolean isUseDeviceAuth) {
        preferences.edit().putBoolean(KEY_USE_DEVICE_AUTH, isUseDeviceAuth).apply();
    }

    public boolean isStressTestMode() {
        if (!preferences.contains(KEY_STRESS_TEST_MODE) && preferences.contains(KEY_BAN_AUTO_TEST)) {
            //兼容旧配置：禁止自动化测试 = 不进入压测模式
            boolean banAutoTest = preferences.getBoolean(KEY_BAN_AUTO_TEST, true);
            preferences.edit().putBoolean(KEY_STRESS_TEST_MODE, !banAutoTest).apply();
        }
        return preferences.getBoolean(KEY_STRESS_TEST_MODE, WatchTestConstant.STRESS_TEST_MODE);
    }

    public void setStressTestMode(boolean isStressTestMode) {
        preferences.edit().putBoolean(KEY_STRESS_TEST_MODE, isStressTestMode).apply();
    }

    public boolean isFilterDevice() {
        return preferences.getBoolean(KEY_FILTER_DEVICE, WatchTestConstant.FILTER_DEVICE);
    }

    public void setFilterDevice(boolean isFilterDevice) {
        preferences.edit().putBoolean(KEY_FILTER_DEVICE, isFilterDevice).apply();
    }

    public int getTempConnectWay() {
        return preferences.getInt(KEY_TEMP_CONNECT_WAY, -1);
    }

    public void setTempConnectWay(int tempConnectWay) {
        SharedPreferences.Editor editor = preferences.edit();
        if (tempConnectWay < 0) {
            editor.remove(KEY_TEMP_CONNECT_WAY).apply();
        } else {
            editor.putInt(KEY_TEMP_CONNECT_WAY, tempConnectWay);
        }
        editor.apply();
    }

    public int getBleMtu() {
        return preferences.getInt(KEY_ADJUST_BLE_MTU, WatchTestConstant.DEFAULT_BLE_MTU);
    }

    public void setBleMtu(@IntRange(from = 20, to = 514) int mtu) {
        preferences.edit().putInt(KEY_ADJUST_BLE_MTU, mtu).apply();
    }

    public String getAdvFilterPrefix() {
        return preferences.getString(KEY_ADV_FILTER_PREFIX, "");
    }

    public void setAdvFilterPrefix(String prefix) {
        preferences.edit().putString(KEY_ADV_FILTER_PREFIX, prefix).apply();
    }

    public String getEncodeName() {
        return preferences.getString(KEY_FILE_NAME_ENCODE, "");
    }

    public void setFileNameEncode(String encode) {
        preferences.edit().putString(KEY_FILE_NAME_ENCODE, encode).apply();
    }

    public boolean isUseOtherEncode() {
        return !TextUtils.isEmpty(getEncodeName());
    }

    public boolean isTestRecord() {
        return preferences.getBoolean(KEY_TEST_RECORD, WatchTestConstant.TEST_RECORD);
    }

    public void setTestRecord(boolean testRecord) {
        preferences.edit().putBoolean(KEY_TEST_RECORD, testRecord).apply();
    }

    public boolean isDecodeAudioData() {
        return preferences.getBoolean(KEY_DECODE_AUDIO_DATA, false);
    }

    public void setDecodeAudioData(boolean isDecode) {
        preferences.edit().putBoolean(KEY_DECODE_AUDIO_DATA, isDecode).apply();
    }

    public boolean isSaveRawAudioFile() {
        return preferences.getBoolean(KEY_SAVE_RAW_AUDIO_FILE, false);
    }

    public void setSaveRawAudioFile(boolean isSaveFile) {
        preferences.edit().putBoolean(KEY_SAVE_RAW_AUDIO_FILE, isSaveFile).apply();
    }

    public int getWorkingMode() {
        return preferences.getInt(KEY_WORKING_MODE, WatchManager.FUNC_WATCH);
    }

    public void setWorkingMode(int mode) {
        preferences.edit().putInt(KEY_WORKING_MODE, mode).apply();
    }

    public boolean isWatchMode() {
        return getWorkingMode() == WatchManager.FUNC_WATCH;
    }

    public boolean isPrivacyAgreed() {
        return preferences.getBoolean(KEY_PRIVACY_AGREED, false);
    }

    public void setPrivacyAgreed(boolean agreed) {
        preferences.edit().putBoolean(KEY_PRIVACY_AGREED, agreed).apply();
    }

    public String getDeviceId() {
        return preferences.getString(KEY_DEVICE_ID, null);
    }

    public void setDeviceId(String deviceId) {
        preferences.edit().putString(KEY_DEVICE_ID, deviceId).apply();
    }

    public boolean isNeedUpdateResource() {
        int cacheVersion = preferences.getInt(KEY_UPDATE_RESOURCE_VERSION, 0);
        return cacheVersion < FORCE_UPDATE_RESOURCE_VERSION;
    }

    public void updateUpdateResourceVersion(@NonNull Context context) {
        int version = SystemUtil.getVersion(context);
        preferences.edit().putInt(KEY_UPDATE_RESOURCE_VERSION, version).apply();
    }

    @SuppressLint("HardwareIds")
    public String obtainPhoneId(@NonNull Context context) {
        String id = Settings.Secure.getString(context.getContentResolver(), Settings.Secure.ANDROID_ID);
        if (!TextUtils.isEmpty(id) && !"9774d56d682e549c".equals(id)) {
            return id;
        }
        String uuid = getDeviceId();
        if (null == uuid || uuid.isEmpty()) {
            uuid = UUID.randomUUID().toString();
            setDeviceId(uuid);
        }
        return uuid;
    }

}
