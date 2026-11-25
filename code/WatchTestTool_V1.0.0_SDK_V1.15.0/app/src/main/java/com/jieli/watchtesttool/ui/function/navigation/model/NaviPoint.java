package com.jieli.watchtesttool.ui.function.navigation.model;

import java.util.Locale;

/**
 * NaviPoint
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/10/08
 * note: 厂商无关的导航坐标点（纬度/经度）
 */
public class NaviPoint {

    /**
     * 纬度
     */
    private final double latitude;
    /**
     * 经度
     */
    private final double longitude;

    public NaviPoint(double latitude, double longitude) {
        this.latitude = latitude;
        this.longitude = longitude;
    }

    public double getLatitude() {
        return latitude;
    }

    public double getLongitude() {
        return longitude;
    }

    /**
     * 坐标是否有效（排除 0,0 与超范围值）
     */
    public boolean isValid() {
        return latitude >= -90.0 && latitude <= 90.0
                && longitude >= -180.0 && longitude <= 180.0
                && !(Math.abs(latitude) < 1e-9 && Math.abs(longitude) < 1e-9);
    }

    /**
     * 判断是否与指定坐标相同（容忍浮点误差）
     *
     * @param other 待比较坐标
     */
    public boolean equalsPoint(NaviPoint other) {
        if (null == other) return false;
        return Math.abs(latitude - other.latitude) < 1e-6
                && Math.abs(longitude - other.longitude) < 1e-6;
    }

    @Override
    public String toString() {
        return String.format(Locale.ENGLISH, "%.6f,%.6f", latitude, longitude);
    }
}
