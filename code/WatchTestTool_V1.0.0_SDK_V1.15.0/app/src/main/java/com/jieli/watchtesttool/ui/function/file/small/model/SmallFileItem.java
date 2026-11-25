package com.jieli.watchtesttool.ui.function.file.small.model;

import com.chad.library.adapter.base.entity.MultiItemEntity;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 小文件列表条目
 * @since 2026/10/26
 */
public class SmallFileItem implements MultiItemEntity {
    public static final int TYPE_FILE = 0;
    public static final int TYPE_ADD = 1;

    private final int itemType;
    private final byte fileType;
    private final short id;
    private final int size;
    private final boolean downloaded;

    private SmallFileItem(int itemType, byte fileType, short id, int size, boolean downloaded) {
        this.itemType = itemType;
        this.fileType = fileType;
        this.id = id;
        this.size = size;
        this.downloaded = downloaded;
    }

    public static SmallFileItem createFile(byte fileType, short id, int size) {
        return createFile(fileType, id, size, false);
    }

    public static SmallFileItem createFile(byte fileType, short id, int size, boolean downloaded) {
        return new SmallFileItem(TYPE_FILE, fileType, id, size, downloaded);
    }

    public static SmallFileItem createAdd(byte fileType) {
        return new SmallFileItem(TYPE_ADD, fileType, (short) 0, 0, false);
    }

    @Override
    public int getItemType() {
        return itemType;
    }

    public byte getFileType() {
        return fileType;
    }

    public short getId() {
        return id;
    }

    public int getSize() {
        return size;
    }

    public boolean isDownloaded() {
        return downloaded;
    }
}
