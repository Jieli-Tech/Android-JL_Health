package com.jieli.watchtesttool.ui.function.navigation.model;

/**
 * NaviInfoData
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/10/08
 * note: 厂商无关的导航信息
 * <p>
 * 各单位已由各厂商引擎归一：速度 km/h，距离 m，时间 s。
 * </p>
 */
public class NaviInfoData {

    /**
     * 当前速度（km/h）
     */
    private float speed;
    /**
     * 剩余距离（m）
     * <p>
     * 高德为「当前分段剩余距离」，百度为「剩余全程距离」，语义差异见各引擎实现说明。
     * </p>
     */
    private int curStepRetainDistance;
    /**
     * 剩余时间（s）
     */
    private int pathRetainTime;

    public float getSpeed() {
        return speed;
    }

    public NaviInfoData setSpeed(float speed) {
        this.speed = speed;
        return this;
    }

    public int getCurStepRetainDistance() {
        return curStepRetainDistance;
    }

    public NaviInfoData setCurStepRetainDistance(int curStepRetainDistance) {
        this.curStepRetainDistance = curStepRetainDistance;
        return this;
    }

    public int getPathRetainTime() {
        return pathRetainTime;
    }

    public NaviInfoData setPathRetainTime(int pathRetainTime) {
        this.pathRetainTime = pathRetainTime;
        return this;
    }

    @Override
    public String toString() {
        return "NaviInfoData{" +
                "speed=" + speed +
                ", curStepRetainDistance=" + curStepRetainDistance +
                ", pathRetainTime=" + pathRetainTime +
                '}';
    }
}
