package com.jieli.watchtesttool.ui.test;

import java.util.ArrayList;
import java.util.List;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 正常模式功能分组
 * @since 2026/10/22
 */
public class DeviceFunctionGroup implements DeviceFunctionListItem {

    private final int titleRes;
    private final List<DeviceFunction> functions;
    private boolean expanded;

    public DeviceFunctionGroup(int titleRes, List<DeviceFunction> functions, boolean expanded) {
        this.titleRes = titleRes;
        this.functions = null == functions ? new ArrayList<>() : new ArrayList<>(functions);
        this.expanded = expanded;
    }

    public int getTitleRes() {
        return titleRes;
    }

    public List<DeviceFunction> getFunctions() {
        return new ArrayList<>(functions);
    }

    public boolean isExpanded() {
        return expanded;
    }

    public void setExpanded(boolean expanded) {
        this.expanded = expanded;
    }

    @Override
    public int getItemType() {
        return TYPE_GROUP;
    }
}
