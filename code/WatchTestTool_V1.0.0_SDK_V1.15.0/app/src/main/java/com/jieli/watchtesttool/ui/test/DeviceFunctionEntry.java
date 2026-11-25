package com.jieli.watchtesttool.ui.test;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 正常模式功能列表中的具体功能项
 * @since 2026/10/22
 */
public class DeviceFunctionEntry implements DeviceFunctionListItem {

    private final DeviceFunction function;

    public DeviceFunctionEntry(DeviceFunction function) {
        this.function = function;
    }

    public DeviceFunction getFunction() {
        return function;
    }

    @Override
    public int getItemType() {
        return TYPE_FUNCTION;
    }
}
