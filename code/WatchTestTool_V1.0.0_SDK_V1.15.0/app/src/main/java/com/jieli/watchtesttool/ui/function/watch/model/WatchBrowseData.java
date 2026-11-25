package com.jieli.watchtesttool.ui.function.watch.model;

import java.util.List;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 表盘浏览数据
 * @since 2026/10/26
 */
public class WatchBrowseData {
    private final List<WatchBrowseItem> watchItems;
    private final List<WatchBrowseItem> backgroundItems;

    public WatchBrowseData(List<WatchBrowseItem> watchItems, List<WatchBrowseItem> backgroundItems) {
        this.watchItems = watchItems;
        this.backgroundItems = backgroundItems;
    }

    public List<WatchBrowseItem> getWatchItems() {
        return watchItems;
    }

    public List<WatchBrowseItem> getBackgroundItems() {
        return backgroundItems;
    }
}
