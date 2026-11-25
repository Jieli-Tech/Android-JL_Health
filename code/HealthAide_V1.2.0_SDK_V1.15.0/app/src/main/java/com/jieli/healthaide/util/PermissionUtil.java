package com.jieli.healthaide.util;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.LocationManager;
import android.os.Build;

import androidx.core.app.ActivityCompat;

/**
 * 权限工具类
 *
 * @author zqjasonZhong
 * @date 2020/4/8
 */
public class PermissionUtil {
    /**
     * 是否具有读取位置权限
     *
     * @param context 上下文
     * @return 结果
     */
    public static boolean isHasLocationPermission(Context context) {
        return isHasPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)
                || isHasPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION);
    }

    /**
     * 是否具有读写存储器权限
     *
     * @param context 上下文
     * @return 结果
     */
    public static boolean isHasStoragePermission(Context context) {
        if (Build.VERSION.SDK_INT >= 28) {
            if (Build.VERSION.SDK_INT >= 33) {
                return isHasPermission(context, Manifest.permission.READ_MEDIA_IMAGES) || isHasPermission(context, Manifest.permission.READ_MEDIA_AUDIO)
                        || isHasPermission(context, Manifest.permission.READ_MEDIA_VIDEO);
            }
            return isHasPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE);
        }
        return isHasPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) && isHasPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE);
    }

    /**
     * 是否具有读写联系人列表的权限
     *
     * @param context 上下文
     * @return 结果
     */
   /* public static boolean isContactPermission(Context context) {
        return isHasPermission(context, Manifest.permission.READ_CONTACTS) && isHasPermission(context, Manifest.permission.READ_CALL_LOG);
    }*/

    /**
     * 是否具有录音的权限
     *
     * @param context 上下文
     * @return 结果
     */
    public static boolean isRecordPermission(Context context) {
        return isHasPermission(context, Manifest.permission.RECORD_AUDIO);
    }

    /**
     * 是否具有指定权限
     *
     * @param context    上下文
     * @param permission 权限
     *                   <p>参考{@link Manifest.permission}</p>
     * @return 结果
     */
    public static boolean isHasPermission(Context context, String permission) {
        return context != null && ActivityCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED;
    }

    /**
     * 蓝牙扫描是否还依赖定位权限/定位服务
     * <p>Android 12+ 已在清单为 BLUETOOTH_SCAN 声明 neverForLocation，
     * 扫描只依赖 BLUETOOTH_SCAN，与定位权限、定位服务无关。</p>
     *
     * @return boolean 结果
     */
    public static boolean isBtScanNeedsLocation() {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.S;
    }

    /**
     * 获取蓝牙扫描需要的运行时权限
     * <p>Android 12+ 为 BLUETOOTH_SCAN + BLUETOOTH_CONNECT；
     * Android 11 及以下扫描依赖定位权限，COARSE 与 FINE 必须成对申请。</p>
     *
     * @return String[] 权限列表
     */
    public static String[] getBtScanPermissions() {
        if (isBtScanNeedsLocation()) {
            return new String[]{
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                    Manifest.permission.ACCESS_FINE_LOCATION,
            };
        }
        return new String[]{
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT,
        };
    }

    /**
     * 是否具有蓝牙扫描所需的全部权限
     *
     * @param context 上下文
     * @return boolean 结果
     */
    public static boolean hasBtScanPermissions(Context context) {
        if (context == null) return false;
        if (isBtScanNeedsLocation()) {
            return isHasLocationPermission(context);
        }
        return isHasPermission(context, Manifest.permission.BLUETOOTH_SCAN)
                && isHasPermission(context, Manifest.permission.BLUETOOTH_CONNECT);
    }

    /**
     * 获取用于权限说明弹窗的权限标识
     *
     * @return String 权限标识
     */
    public static String getBtScanPermissionForDialog() {
        return isBtScanNeedsLocation()
                ? Manifest.permission.ACCESS_COARSE_LOCATION
                : Manifest.permission.BLUETOOTH_CONNECT;
    }

    /**
     * 设备是否支持 GPS 硬件
     * <p>Wi-Fi 平板等设备没有 GPS 模块，此时 GPS provider 并不存在，
     * {@link LocationManager#isProviderEnabled(String)} 查询它会恒返回 false</p>
     *
     * @param context 上下文
     * @return 结果
     */
    public static boolean isSupportGps(Context context) {
        if (context == null) return false;
        return context.getPackageManager().hasSystemFeature(PackageManager.FEATURE_LOCATION_GPS);
    }

    /**
     * 定位服务总开关是否开启
     *
     * @param context 上下文
     * @return 结果
     */
    public static boolean isLocationServiceEnable(Context context) {
        if (context == null) return false;
        LocationManager locManager = (LocationManager) context.getSystemService(Context.LOCATION_SERVICE);
        if (locManager == null) return false;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return locManager.isLocationEnabled();
        }
        // API 28 以下没有 isLocationEnabled()，退化为"任一 provider 可用"
        return locManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
                || locManager.isProviderEnabled(LocationManager.GPS_PROVIDER);
    }

    /**
     * 检查定位功能是否使能
     * <p>无 GPS 硬件的设备只要求定位服务开启即可。蓝牙搜索依赖定位服务，
     * 定位服务未开启会导致搜索不到蓝牙设备</p>
     *
     * @param context 上下文
     * @return 结果
     */
    public static boolean checkGpsProviderEnable(Context context) {
        if (context == null) return false;
        if (!isSupportGps(context)) {
            return isLocationServiceEnable(context);
        }
        LocationManager locManager = (LocationManager) context.getSystemService(Context.LOCATION_SERVICE);
        return locManager != null && locManager.isProviderEnabled(LocationManager.GPS_PROVIDER);
    }

    /**
     * 检查指定权限是否还能弹框提示
     *
     * @param activity   显示界面
     * @param permission 指定权限
     * @return 结果
     */
    public static boolean checkPermissionShouldShowDialog(Activity activity, String permission) {
        return permission != null && ActivityCompat.shouldShowRequestPermissionRationale(activity, permission);
    }
}
