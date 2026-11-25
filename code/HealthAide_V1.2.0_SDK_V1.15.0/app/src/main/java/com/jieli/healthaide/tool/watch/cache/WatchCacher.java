package com.jieli.healthaide.tool.watch.cache;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import androidx.annotation.NonNull;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonSyntaxException;
import com.jieli.healthaide.HealthApplication;
import com.jieli.jl_bt_ota.util.CommonUtil;
import com.jieli.jl_rcsp.model.device.settings.v0.DialExpandInfo;
import com.jieli.jl_rcsp.util.CHexConver;

/**
 * WatchCacher
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/3/13
 * note: 手表信息缓存器
 */
public class WatchCacher {

    private static final String TAG = "WatchCacher";

    private static final String SP_NAME = "watch_info.sp";

    private static final String PREFIX_WATCH_DIAL_INFO = "watch_dial_info_";

    private static volatile WatchCacher instance;

    private final SharedPreferences sp;
    private final Gson gson;


    public static WatchCacher getInstance() {
        if (null == instance) {
            synchronized (WatchCacher.class) {
                if (null == instance) {
                    instance = new WatchCacher(HealthApplication.getAppViewModel().getApplication());
                }
            }
        }
        return instance;
    }

    private WatchCacher(Context context) {
        CommonUtil.checkNotNull(context, "Context can not be null.");
        sp = context.getSharedPreferences(SP_NAME, Context.MODE_PRIVATE);
        gson = new GsonBuilder().create();
    }

    public DialExpandInfo getDialExpandInfo(String address) {
        if (!CHexConver.checkBluetoothAddress(address)) return null;
        String key = PREFIX_WATCH_DIAL_INFO + formatMac(address);
        String json = sp.getString(key, "");
        if (TextUtils.isEmpty(json)) return null;
        try {
            return gson.fromJson(json, DialExpandInfo.class);
        } catch (JsonSyntaxException ignore) {

        }
        return null;
    }

    public void saveDialExpandInfo(String address, DialExpandInfo dialExpandInfo) {
        if (!CHexConver.checkBluetoothAddress(address) || null == dialExpandInfo) return;
        String key = PREFIX_WATCH_DIAL_INFO + formatMac(address);
        sp.edit().putString(key, gson.toJson(dialExpandInfo)).apply();
    }

    public void removeDialExpandInfo(String address) {
        if (!CHexConver.checkBluetoothAddress(address)) return;
        String key = PREFIX_WATCH_DIAL_INFO + formatMac(address);
        sp.edit().remove(key).apply();
    }

    private String formatMac(@NonNull String address) {
        return address.replaceAll(":", "");
    }

}
