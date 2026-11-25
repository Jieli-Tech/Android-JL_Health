package com.jieli.healthaide.ui.device.market.bean;

import com.chad.library.adapter.base.entity.MultiItemEntity;

/**
 * 多项数据
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/2/24
 * note: MultiItem
 */
public class MultiItem<T> implements MultiItemEntity {
    private final int itemType;

    private int dataType;
    private T data;

    private boolean isSelected;

    public MultiItem() {
        this(0);
    }

    public MultiItem(int itemType) {
        this.itemType = itemType;
    }

    @Override
    public int getItemType() {
        return itemType;
    }

    public int getDataType() {
        return dataType;
    }

    public MultiItem<T> setDataType(int dataType) {
        this.dataType = dataType;
        return this;
    }

    public T getData() {
        return data;
    }

    public MultiItem<T> setData(T data) {
        this.data = data;
        return this;
    }

    public boolean isSelected() {
        return isSelected;
    }

    public MultiItem<T> setSelected(boolean selected) {
        isSelected = selected;
        return this;
    }

    @Override
    public String toString() {
        return "MultiItem{" +
                "itemType=" + itemType +
                ", dataType=" + dataType +
                ", data=" + data +
                ", isSelected=" + isSelected +
                '}';
    }
}
