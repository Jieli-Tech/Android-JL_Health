package com.jieli.watchtesttool.util;

/**
 * CoordTransform
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/10/12
 * note: 坐标系转换（WGS-84 → GCJ-02）
 * <p>
 * <b>为什么需要它</b>：本工程全程用 GCJ-02 —— 百度侧显式
 * {@code SDKInitializer.setCoordType(CoordType.GCJ02)}（见 {@code BaiduNaviProvider}），
 * 为的是同一串经纬度在高德与百度下指向同一地点；默认起终点也是按 GCJ-02 写死的。
 * 而<b>系统定位</b>（{@code android.location.LocationManager}）给的是 <b>WGS-84</b>，
 * 直接当 GCJ-02 用会偏约 <b>500~700 m</b>：反查地名会查错位置（时好时坏、最终只能退化成坐标文本），
 * 地图与路线起点也跟着偏。
 * </p>
 * <p>
 * ⚠️ 高德侧不需要转换：{@code AMapLocationClient} 在国内直接返回 GCJ-02。
 * 只有走系统定位的那条路（百度）要过这里。
 * </p>
 * <p>
 * 算法即业界通用的「火星坐标」偏移量算法（国测局加密算法），纯离线、不依赖任何 SDK。
 * 境外坐标不做偏移（GCJ-02 只在中国大陆生效，境外两者相同）。
 * </p>
 */
public class CoordTransform {

    /**
     * 克拉索夫斯基椭球长半轴（米）
     */
    private static final double A = 6378245.0;
    /**
     * 椭球偏心率平方
     */
    private static final double EE = 0.00669342162296594323;
    /**
     * 经度偏移量计算的基准经度（度）
     */
    private static final double BASE_LNG = 105.0;
    /**
     * 纬度偏移量计算的基准纬度（度）
     */
    private static final double BASE_LAT = 35.0;

    /**
     * 把 WGS-84 坐标转成 GCJ-02
     *
     * @param latitude  WGS-84 纬度（度）
     * @param longitude WGS-84 经度（度）
     * @return 长度为 2 的数组：[0] 纬度、[1] 经度，均为 GCJ-02（度）
     */
    public static double[] wgs84ToGcj02(double latitude, double longitude) {
        if (isOutOfChina(latitude, longitude)) {
            // 境外不做偏移
            return new double[]{latitude, longitude};
        }
        double dLat = transformLat(longitude - BASE_LNG, latitude - BASE_LAT);
        double dLng = transformLng(longitude - BASE_LNG, latitude - BASE_LAT);
        double radLat = latitude / 180.0 * Math.PI;
        double magic = Math.sin(radLat);
        magic = 1 - EE * magic * magic;
        double sqrtMagic = Math.sqrt(magic);
        dLat = (dLat * 180.0) / ((A * (1 - EE)) / (magic * sqrtMagic) * Math.PI);
        dLng = (dLng * 180.0) / (A / sqrtMagic * Math.cos(radLat) * Math.PI);
        return new double[]{latitude + dLat, longitude + dLng};
    }

    /**
     * 是否在中国大陆境外（粗略判定，用于决定是否跳过偏移）
     *
     * @param latitude  纬度（度）
     * @param longitude 经度（度）
     * @return true 表示境外
     */
    private static boolean isOutOfChina(double latitude, double longitude) {
        return longitude < 72.004 || longitude > 137.8347
                || latitude < 0.8293 || latitude > 55.8271;
    }

    private static double transformLat(double x, double y) {
        double ret = -100.0 + 2.0 * x + 3.0 * y + 0.2 * y * y + 0.1 * x * y
                + 0.2 * Math.sqrt(Math.abs(x));
        ret += (20.0 * Math.sin(6.0 * x * Math.PI) + 20.0 * Math.sin(2.0 * x * Math.PI)) * 2.0 / 3.0;
        ret += (20.0 * Math.sin(y * Math.PI) + 40.0 * Math.sin(y / 3.0 * Math.PI)) * 2.0 / 3.0;
        ret += (160.0 * Math.sin(y / 12.0 * Math.PI) + 320.0 * Math.sin(y * Math.PI / 30.0)) * 2.0 / 3.0;
        return ret;
    }

    private static double transformLng(double x, double y) {
        double ret = 300.0 + x + 2.0 * y + 0.1 * x * x + 0.1 * x * y
                + 0.1 * Math.sqrt(Math.abs(x));
        ret += (20.0 * Math.sin(6.0 * x * Math.PI) + 20.0 * Math.sin(2.0 * x * Math.PI)) * 2.0 / 3.0;
        ret += (20.0 * Math.sin(x * Math.PI) + 40.0 * Math.sin(x / 3.0 * Math.PI)) * 2.0 / 3.0;
        ret += (150.0 * Math.sin(x / 12.0 * Math.PI) + 300.0 * Math.sin(x / 30.0 * Math.PI)) * 2.0 / 3.0;
        return ret;
    }
}
