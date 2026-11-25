package com.jieli.watchtesttool.ui.test;

import java.util.ArrayList;
import java.util.List;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 压测功能列表项
 * @since 2026/10/21
 */
public class StressTestItem {

    public static final int DEFAULT_COUNT = 50;

    private final int functionId;
    private final String name;
    private int count = DEFAULT_COUNT;
    private boolean selected;
    private boolean available = true;
    private final ArrayList<String> otaFilePaths = new ArrayList<>();
    private final ArrayList<String> filePaths = new ArrayList<>();
    private int storageIndex = -1;
    private String storageName = "";
    private int selectedOrder;

    public StressTestItem(int functionId, String name) {
        this.functionId = functionId;
        this.name = name;
    }

    public int getFunctionId() {
        return functionId;
    }

    public String getName() {
        return name;
    }

    public int getCount() {
        return count;
    }

    public void setCount(int count) {
        this.count = Math.max(1, Math.min(999, count));
    }

    public boolean isSelected() {
        return selected;
    }

    public void setSelected(boolean selected) {
        this.selected = selected;
    }

    public boolean isAvailable() {
        return available;
    }

    public void setAvailable(boolean available) {
        this.available = available;
        if (!available) {
            selected = false;
        }
    }

    public List<String> getOtaFilePaths() {
        return new ArrayList<>(otaFilePaths);
    }

    public void setOtaFilePaths(List<String> filePaths) {
        otaFilePaths.clear();
        if (null != filePaths) {
            otaFilePaths.addAll(filePaths);
        }
    }

    public int getOtaFileCount() {
        return otaFilePaths.size();
    }

    /**
     * @return 文件传输压测选中的本地文件
     */
    public List<String> getFilePaths() {
        return new ArrayList<>(filePaths);
    }

    public void setFilePaths(List<String> paths) {
        filePaths.clear();
        if (null != paths) {
            filePaths.addAll(paths);
        }
    }

    public int getFileCount() {
        return filePaths.size();
    }

    /**
     * @return 文件传输目标存储器的索引（SDCardBean#getIndex），未选择时为 -1
     */
    public int getStorageIndex() {
        return storageIndex;
    }

    public void setStorageIndex(int storageIndex) {
        this.storageIndex = storageIndex;
    }

    public String getStorageName() {
        return storageName;
    }

    public void setStorageName(String storageName) {
        this.storageName = null == storageName ? "" : storageName;
    }

    /**
     * @return 选中顺序（从 1 开始），未选中为 0
     */
    public int getSelectedOrder() {
        return selectedOrder;
    }

    public void setSelectedOrder(int selectedOrder) {
        this.selectedOrder = Math.max(0, selectedOrder);
    }
}
