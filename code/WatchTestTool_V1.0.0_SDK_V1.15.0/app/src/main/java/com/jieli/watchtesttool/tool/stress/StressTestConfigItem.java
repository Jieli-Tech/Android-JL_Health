package com.jieli.watchtesttool.tool.stress;

import java.util.ArrayList;
import java.util.List;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 压测用例配置项
 * @since 2026/10/21
 */
public class StressTestConfigItem {

    private int functionId;
    private String name = "";
    private int count = 50;
    private boolean selected;
    private List<String> otaFilePaths = new ArrayList<>();
    private List<String> filePaths = new ArrayList<>();
    private int storageIndex = -1;
    private String storageName = "";
    private int selectedOrder;

    public StressTestConfigItem() {
    }

    public int getFunctionId() {
        return functionId;
    }

    public void setFunctionId(int functionId) {
        this.functionId = functionId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = null == name ? "" : name;
    }

    public int getCount() {
        return Math.max(1, Math.min(999, count));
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

    public List<String> getOtaFilePaths() {
        return null == otaFilePaths ? new ArrayList<>() : new ArrayList<>(otaFilePaths);
    }

    public void setOtaFilePaths(List<String> otaFilePaths) {
        this.otaFilePaths = null == otaFilePaths ? new ArrayList<>() : new ArrayList<>(otaFilePaths);
    }

    public List<String> getFilePaths() {
        return null == filePaths ? new ArrayList<>() : new ArrayList<>(filePaths);
    }

    public void setFilePaths(List<String> filePaths) {
        this.filePaths = null == filePaths ? new ArrayList<>() : new ArrayList<>(filePaths);
    }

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

    public int getSelectedOrder() {
        return Math.max(0, selectedOrder);
    }

    public void setSelectedOrder(int selectedOrder) {
        this.selectedOrder = Math.max(0, selectedOrder);
    }
}
