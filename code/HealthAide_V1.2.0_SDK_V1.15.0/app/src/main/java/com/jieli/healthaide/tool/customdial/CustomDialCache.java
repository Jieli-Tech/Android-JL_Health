package com.jieli.healthaide.tool.customdial;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import androidx.annotation.NonNull;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonSyntaxException;
import com.google.gson.Strictness;
import com.google.gson.reflect.TypeToken;
import com.jieli.healthaide.HealthApplication;
import com.jieli.healthaide.tool.customdial.model.CustomDialInfo;
import com.jieli.healthaide.util.CustomDialUtil;
import com.jieli.healthaide.util.FileUtil;
import com.jieli.healthaide.util.HealthConstant;
import com.jieli.healthaide.util.HealthUtil;
import com.jieli.jl_rcsp.tool.callback.BaseCallbackManager;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * CustomDialCache
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/1/26
 * note: 自定义表盘资源缓存器
 */
public class CustomDialCache {

    public static final int OP_ADD_DATA = 1;
    public static final int OP_DELETE_DATA = 2;

    public static final int OP_MODIFY_DATA = 3;

    private static final String PREFIX_CUSTOM_DIAL = "custom_dial";

    private static volatile CustomDialCache instance;

    private final String tag = getClass().getSimpleName();

    private final SharedPreferences sp;
    private final Gson gson;
    private final ListenerHelper listenerHelper;


    private CustomDialCache(@NonNull Context context) {
        sp = context.getSharedPreferences("custom_dial_table", Context.MODE_PRIVATE);
        gson = new GsonBuilder().setStrictness(Strictness.LENIENT).create();
        listenerHelper = new ListenerHelper();
    }

    public static CustomDialCache getInstance() {
        if (null == instance) {
            synchronized (CustomDialCache.class) {
                if (null == instance) {
                    instance = new CustomDialCache(HealthApplication.getAppViewModel().getApplication());
                }
            }
        }
        return instance;
    }

    @Override
    protected void finalize() throws Throwable {
        super.finalize();
        listenerHelper.release();
    }

    public void addListener(OnDataChangeListener listener) {
        listenerHelper.registerCallback(listener);
    }

    public void removeListener(OnDataChangeListener listener) {
        listenerHelper.unregisterCallback(listener);
    }

    /**
     * 获取指定设备缓存的自定义表盘资源列表
     *
     * @param uid String 用户ID
     * @param mac String 设备地址
     * @return List<CustomDialInfo> 资源列表
     */
    public List<CustomDialInfo> getCustomDialInfos(String uid, String mac) {
        String json = sp.getString(getKey(uid, mac), "");
        if (TextUtils.isEmpty(json)) return new ArrayList<>();
        try {
            List<CustomDialInfo> list = gson.fromJson(json, new TypeToken<List<CustomDialInfo>>() {
            }.getType());
            if (null != list) {
                Collections.sort(list, (o1, o2) ->
                        Long.compare(o2.getUpdateTime(), o1.getUpdateTime()));
                return list;
            }
        } catch (JsonSyntaxException ignore) {

        }
        return new ArrayList<>();
    }

    /**
     * 增加自定义表盘信息
     *
     * @param info CustomDialInfo 自定义表盘信息
     */
    public void addCustomDialInfo(CustomDialInfo info) {
        if (null == info) return;
        String uid = info.getUid();
        String mac = info.getMac();
        info.setUpdateTime(HealthUtil.getCurrentTime());
        List<CustomDialInfo> infos = getCustomDialInfos(uid, mac);
        if (null != infos && infos.contains(info)) {
            //存在自定义表盘资源
            modifyCustomDialInfo(info);
            return;
        }
        if (null == infos) {
            infos = new ArrayList<>();
        }
        infos.add(info);
        saveCustomDialInfos(uid, mac, infos);
        listenerHelper.onDataChange(OP_ADD_DATA, info);
    }

    /**
     * 删除自定义表盘信息
     *
     * @param info CustomDialInfo 自定义表盘信息
     */
    public void removeCustomDialInfo(CustomDialInfo info) {
        if (null == info) return;
        String uid = info.getUid();
        String mac = info.getMac();
        List<CustomDialInfo> dialInfos = getCustomDialInfos(uid, mac);
        if (dialInfos.isEmpty()) return;
        boolean isChange = dialInfos.remove(info);
        if (isChange) {
            CustomDialUtil.releaseCustomDialInfo(info);
            saveCustomDialInfos(uid, mac, dialInfos);
            listenerHelper.onDataChange(OP_DELETE_DATA, info);
        }
    }

    /**
     * 修改自定义表盘信息
     *
     * @param info CustomDialInfo 自定义表盘信息
     */
    public void modifyCustomDialInfo(CustomDialInfo info) {
        if (null == info) return;
        String uid = info.getUid();
        String mac = info.getMac();
        List<CustomDialInfo> infos = getCustomDialInfos(uid, mac);
        if (infos.isEmpty()) return;
        int index = infos.indexOf(info);
        if (index == -1) return;
        infos.remove(index);
        infos.add(index, info);
        saveCustomDialInfos(uid, mac, infos);
        listenerHelper.onDataChange(OP_MODIFY_DATA, info);
    }


    public void removeDeviceCustomDials(@NonNull Context context, String uid, String mac) {
        List<CustomDialInfo> dialInfos = getCustomDialInfos(uid, mac);
        if (dialInfos.isEmpty()) return;
        for (CustomDialInfo dialInfo : dialInfos) {
            CustomDialUtil.releaseCustomDialInfo(dialInfo);
        }
        String userDirName = "" + Objects.hash(uid, mac);
        String outputDirPath = FileUtil.createFilePath(context, HealthConstant.DIR_CUSTOM_DIAL, userDirName);
        com.jieli.component.utils.FileUtil.deleteFile(new File(outputDirPath));
        sp.edit().remove(getKey(uid, mac)).apply();
    }

    private String getKey(String uid, String mac) {
        return PREFIX_CUSTOM_DIAL + "_" + uid + "_" + mac;
    }

    private void saveCustomDialInfos(String uid, String mac, List<CustomDialInfo> list) {
        if (null == uid || null == mac || null == list) return;
        sp.edit().putString(getKey(uid, mac), gson.toJson(list)).apply();
    }

    public interface OnDataChangeListener {

        void onDataChange(int op, CustomDialInfo info);
    }

    private static class ListenerHelper extends BaseCallbackManager<OnDataChangeListener> implements OnDataChangeListener {

        @Override
        public void onDataChange(int op, CustomDialInfo info) {
            callbackEvent(callback -> callback.onDataChange(op, info));
        }
    }
}
