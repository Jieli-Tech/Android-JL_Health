package com.jieli.watchtesttool.ui.function.watch.model;

import com.chad.library.adapter.base.entity.MultiItemEntity;
import com.jieli.jl_fatfs.model.FatFile;
import com.jieli.watchtesttool.data.bean.device.WatchInfo;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 表盘浏览条目
 * @since 2026/10/26
 */
public class WatchBrowseItem implements MultiItemEntity {
    public static final int TYPE_WATCH = 0;
    public static final int TYPE_BACKGROUND = 1;
    public static final int TYPE_ADD = 2;

    private final int type;
    private final String name;
    private final boolean current;
    private final WatchInfo watchInfo;
    private final FatFile backgroundFile;

    private WatchBrowseItem(int type, String name, boolean current, WatchInfo watchInfo, FatFile backgroundFile) {
        this.type = type;
        this.name = name;
        this.current = current;
        this.watchInfo = watchInfo;
        this.backgroundFile = backgroundFile;
    }

    public static WatchBrowseItem createWatch(WatchInfo watchInfo, boolean current) {
        String name = null == watchInfo ? null : watchInfo.getName();
        return new WatchBrowseItem(TYPE_WATCH, name, current, watchInfo, null);
    }

    public static WatchBrowseItem createBackground(FatFile file, boolean current) {
        String name = null == file ? null : file.getName();
        return new WatchBrowseItem(TYPE_BACKGROUND, name, current, null, file);
    }

    public static WatchBrowseItem createAdd(String name) {
        return new WatchBrowseItem(TYPE_ADD, name, false, null, null);
    }

    public int getType() {
        return type;
    }

    @Override
    public int getItemType() {
        return type;
    }

    public String getName() {
        return name;
    }

    public boolean isCurrent() {
        return current;
    }

    public WatchInfo getWatchInfo() {
        return watchInfo;
    }

    public FatFile getBackgroundFile() {
        return backgroundFile;
    }
}
