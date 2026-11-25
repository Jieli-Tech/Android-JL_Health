package com.jieli.watchtesttool.ui.function.navigation.model;

import android.text.TextUtils;

/**
 * NaviSuggestion
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/10/08
 * note: 厂商无关的输入联想结果
 */
public class NaviSuggestion {

    /**
     * 名称
     */
    private final String name;
    /**
     * 所属区域（省市区），可能为空
     */
    private final String district;
    /**
     * 坐标，可能为空（为空时需回退到地名解析）
     */
    private final NaviPoint point;

    public NaviSuggestion(String name, String district, NaviPoint point) {
        this.name = name;
        this.district = district;
        this.point = point;
    }

    public String getName() {
        return name;
    }

    public String getDistrict() {
        return district;
    }

    public NaviPoint getPoint() {
        return point;
    }

    /**
     * 用于下拉列表展示的文本：名称（所属区域）
     */
    public String getDisplayName() {
        return TextUtils.isEmpty(district) ? name : name + "（" + district + "）";
    }

    @Override
    public String toString() {
        return "NaviSuggestion{" +
                "name='" + name + '\'' +
                ", district='" + district + '\'' +
                ", point=" + point +
                '}';
    }
}
