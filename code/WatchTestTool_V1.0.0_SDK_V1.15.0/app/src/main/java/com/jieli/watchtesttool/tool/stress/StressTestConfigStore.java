package com.jieli.watchtesttool.tool.stress;

import android.content.SharedPreferences;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.jieli.watchtesttool.tool.config.ConfigHelper;
import com.jieli.watchtesttool.util.WLog;

import java.util.ArrayList;
import java.util.List;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 压测用例配置存储：按设备地址只保留最新一个方案
 * @since 2026/10/21
 */
public class StressTestConfigStore {

    private static final String tag = "StressTestConfigStore";
    private static final String KEY_STRESS_CONFIG_PREFIX = "key_stress_test_config_";

    private final Gson gson = new GsonBuilder().setPrettyPrinting().create();

    public String toJson(StressTestConfig config) {
        if (null == config) return null;
        return gson.toJson(config);
    }

    @Nullable
    public StressTestConfig fromJson(String json) {
        if (TextUtils.isEmpty(json)) return null;
        try {
            StressTestConfig config = gson.fromJson(json, StressTestConfig.class);
            if (null == config) return null;
            List<StressTestConfigItem> validItems = new ArrayList<>();
            for (StressTestConfigItem item : config.getItems()) {
                if (null != item && item.getFunctionId() > 0) {
                    validItems.add(item);
                }
            }
            if (validItems.isEmpty()) return null;
            config.setItems(validItems);
            return config;
        } catch (Exception e) {
            WLog.e(tag, "fromJson", "parse config failed : " + e.getMessage());
            return null;
        }
    }

    public void save(@NonNull StressTestConfig config) {
        String address = config.getDeviceAddress();
        if (TextUtils.isEmpty(address)) return;
        SharedPreferences preferences = ConfigHelper.getInstance().getPreferences();
        preferences.edit().putString(KEY_STRESS_CONFIG_PREFIX + address, toJson(config)).apply();
        WLog.d(tag, "save", "address : " + address + ", items : " + config.getItems().size());
    }

    @Nullable
    public StressTestConfig load(String address) {
        if (TextUtils.isEmpty(address)) return null;
        SharedPreferences preferences = ConfigHelper.getInstance().getPreferences();
        String json = preferences.getString(KEY_STRESS_CONFIG_PREFIX + address, null);
        return fromJson(json);
    }
}
