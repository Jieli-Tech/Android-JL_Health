package com.jieli.healthaide.tool.watch.cache;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;

import com.jieli.healthaide.HealthApplication;
import com.jieli.jl_bt_ota.util.CommonUtil;

/**
 * SyncWatermarkCacher
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/9/17
 * note: 同步水位缓存器。记录各类数据"已同步到"的时间戳，
 * 避免服务器无数据时每次都从注册时间全量重扫。
 */
public class SyncWatermarkCacher {

    private static final String SP_NAME = "sync_watermark.sp";

    private static final String PREFIX_SYNC_WATERMARK = "sync_watermark_";

    private static volatile SyncWatermarkCacher instance;

    private final SharedPreferences sp;

    public static SyncWatermarkCacher getInstance() {
        if (null == instance) {
            synchronized (SyncWatermarkCacher.class) {
                if (null == instance) {
                    instance = new SyncWatermarkCacher(HealthApplication.getAppViewModel().getApplication());
                }
            }
        }
        return instance;
    }

    private SyncWatermarkCacher(Context context) {
        CommonUtil.checkNotNull(context, "Context can not be null.");
        sp = context.getSharedPreferences(SP_NAME, Context.MODE_PRIVATE);
    }

    /**
     * 获取指定用户的同步水位
     *
     * @param uid  String 用户ID
     * @param type int 任务类型
     * @return long 已同步到的时间戳，未记录时返回0
     */
    public long getWatermark(String uid, int type) {
        if (null == uid || uid.isEmpty()) return 0L;
        return sp.getLong(getKey(uid, type), 0L);
    }

    /**
     * 保存指定用户的同步水位
     *
     * @param uid  String 用户ID
     * @param type int 任务类型
     * @param time long 已同步到的时间戳
     */
    public void saveWatermark(String uid, int type, long time) {
        if (null == uid || uid.isEmpty() || time <= 0) return;
        long cache = getWatermark(uid, type);
        if (time <= cache) return; //水位只增不减
        sp.edit().putLong(getKey(uid, type), time).apply();
    }

    /**
     * 清除指定用户的同步水位
     *
     * @param uid String 用户ID
     */
    public void removeWatermark(String uid) {
        if (null == uid || uid.isEmpty()) return;
        SharedPreferences.Editor editor = sp.edit();
        for (String key : sp.getAll().keySet()) {
            if (key.startsWith(PREFIX_SYNC_WATERMARK + uid + "_")) {
                editor.remove(key);
            }
        }
        editor.apply();
    }

    private String getKey(@NonNull String uid, int type) {
        return PREFIX_SYNC_WATERMARK + uid + "_" + type;
    }

}
