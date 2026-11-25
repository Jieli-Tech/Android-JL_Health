package com.jieli.watchtesttool.tool.stress;

import android.content.Context;

import androidx.annotation.Nullable;

import com.jieli.jl_filebrowse.bean.SDCardBean;
import com.jieli.watchtesttool.tool.upgrade.OTAManager;
import com.jieli.watchtesttool.tool.watch.WatchManager;

import java.util.ArrayList;
import java.util.List;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 压测任务构建上下文
 * @since 2026/10/21
 */
public class TaskBuildContext {

    private final Context appContext;
    private final WatchManager watchManager;
    private final OTAManager otaManager;
    private final String deviceAddress;
    private final List<SDCardBean> sdCardList;

    public TaskBuildContext(Context appContext, WatchManager watchManager, @Nullable OTAManager otaManager,
                            String deviceAddress, List<SDCardBean> sdCardList) {
        this.appContext = appContext;
        this.watchManager = watchManager;
        this.otaManager = otaManager;
        this.deviceAddress = deviceAddress;
        this.sdCardList = null == sdCardList ? new ArrayList<>() : new ArrayList<>(sdCardList);
    }

    public Context getAppContext() {
        return appContext;
    }

    public WatchManager getWatchManager() {
        return watchManager;
    }

    @Nullable
    public OTAManager getOtaManager() {
        return otaManager;
    }

    public String getDeviceAddress() {
        return deviceAddress;
    }

    public List<SDCardBean> getSdCardList() {
        return new ArrayList<>(sdCardList);
    }

    @Nullable
    public SDCardBean getSdCard(int index) {
        if (index < 0 || index >= sdCardList.size()) return null;
        return sdCardList.get(index);
    }

    /**
     * 按存储器自身的索引（SDCardBean#getIndex）查找在线存储器。
     *
     * @param storageIndex 存储器索引
     * @return 存储器，不在线时返回 null
     */
    @Nullable
    public SDCardBean findSdCardByIndex(int storageIndex) {
        for (SDCardBean sdCardBean : sdCardList) {
            if (null != sdCardBean && sdCardBean.getIndex() == storageIndex) {
                return sdCardBean;
            }
        }
        return null;
    }
}
