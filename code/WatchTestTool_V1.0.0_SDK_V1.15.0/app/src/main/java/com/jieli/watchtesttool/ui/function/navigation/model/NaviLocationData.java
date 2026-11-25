package com.jieli.watchtesttool.ui.function.navigation.model;

/**
 * NaviLocationData
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/10/08
 * note: 厂商无关的导航定位信息
 * <p>
 * 速度已由各厂商引擎归一为 km/h。
 * </p>
 */
public class NaviLocationData {

    /**
     * 当前速度（km/h）
     */
    private final float speed;
    /**
     * 当前坐标
     */
    private final NaviPoint point;
    /**
     * 航向角（度）
     */
    private final float bearing;

    public NaviLocationData(float speed, NaviPoint point, float bearing) {
        this.speed = speed;
        this.point = point;
        this.bearing = bearing;
    }

    public float getSpeed() {
        return speed;
    }

    public NaviPoint getPoint() {
        return point;
    }

    public float getBearing() {
        return bearing;
    }

    @Override
    public String toString() {
        return "NaviLocationData{" +
                "speed=" + speed +
                ", point=" + point +
                ", bearing=" + bearing +
                '}';
    }
}
