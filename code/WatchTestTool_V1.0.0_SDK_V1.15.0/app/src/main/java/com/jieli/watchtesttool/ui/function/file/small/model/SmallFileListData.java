package com.jieli.watchtesttool.ui.function.file.small.model;

import java.util.List;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 小文件列表数据
 * @since 2026/10/26
 */
public class SmallFileListData {
    private final byte type;
    private final List<SmallFileItem> items;

    public SmallFileListData(byte type, List<SmallFileItem> items) {
        this.type = type;
        this.items = items;
    }

    public byte getType() {
        return type;
    }

    public List<SmallFileItem> getItems() {
        return items;
    }
}
