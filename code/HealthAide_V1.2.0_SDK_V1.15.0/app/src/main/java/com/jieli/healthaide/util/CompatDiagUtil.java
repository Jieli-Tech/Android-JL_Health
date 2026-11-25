package com.jieli.healthaide.util;

import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.content.Context;
import android.os.Build;
import android.os.StrictMode;

import com.jieli.jl_rcsp.util.JL_Log;

import java.util.List;

/**
 * Android 新平台兼容性诊断工具
 * <p>
 * Android 17(API 37) 的加固措施普遍是"静默失败"：不抛异常、不打系统日志、没有错误码，
 * 只表现为"没效果"。本工具用于把这些静默失败变成可观测的信息：
 * <ul>
 *     <li>应用内存限制导致的进程被杀 —— 通过历史退出原因定位</li>
 *     <li>隐式 URI 授权限制(分享/拍照) —— 通过 StrictMode 告警暴露</li>
 * </ul>
 * 仅建议在 debug 包或开启日志的版本中调用，避免 release 包产生额外开销。
 *
 * @author zqjasonZhong
 * @since 2026/9/22
 */
public final class CompatDiagUtil {
    private static final String TAG = CompatDiagUtil.class.getSimpleName();
    /**
     * 最多回溯的进程退出记录条数
     */
    private static final int MAX_EXIT_INFO_COUNT = 10;
    /**
     * Android 17 应用内存限制器在退出描述里的特征串
     */
    private static final String MEMORY_LIMITER_FLAG = "MemoryLimiter";

    private CompatDiagUtil() {
    }

    /**
     * 初始化诊断埋点
     *
     * @param context 上下文
     */
    public static void init(Context context) {
        if (null == context) return;
        enableStrictModeDetectors();
        logExitReasons(context);
    }

    /**
     * 打开 StrictMode 检测，把违规行为输出到 logcat
     * <p>
     * 注意：只启用 Android 17 相关的 VmPolicy 检测，不要启用 ThreadPolicy 的
     * detectDiskReads/detectDiskWrites/detectNetwork。ThreadPolicy 作用于进程内所有线程，
     * 本应用日志落盘(SaveLogFileThread)、BLE 音频/文件传输、数据库读写、网络请求都会命中，
     * 会产生大量 "StrictMode policy violation" 堆栈，淹没正常日志。
     */
    private static void enableStrictModeDetectors() {
        StrictMode.VmPolicy.Builder vmPolicy = new StrictMode.VmPolicy.Builder()
                .detectLeakedClosableObjects()
                .detectActivityLeaks()
                .penaltyLog();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN) { //Android 17 新增
            vmPolicy.detectImplicitUriPermissionGrant();
        }
        StrictMode.setVmPolicy(vmPolicy.build());
    }

    /**
     * 打印历史进程退出原因。
     * <p>
     * 重点用于定位 Android 17 的应用内存限制：被杀时 reason 为 {@link ApplicationExitInfo#REASON_OTHER}，
     * 且描述中包含 {@code MemoryLimiter:AnonSwap} 之类的特征串。
     *
     * @param context 上下文
     */
    private static void logExitReasons(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return; //API 30 起才支持
        try {
            ActivityManager activityManager = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
            if (null == activityManager) return;
            List<ApplicationExitInfo> exitInfoList = activityManager.getHistoricalProcessExitReasons(
                    context.getPackageName(), 0, MAX_EXIT_INFO_COUNT);
            if (null == exitInfoList || exitInfoList.isEmpty()) return;
            for (ApplicationExitInfo exitInfo : exitInfoList) {
                String description = exitInfo.getDescription();
                JL_Log.i(TAG, "logExitReasons", "reason : " + exitInfo.getReason()
                        + ", description : " + description
                        + ", importance : " + exitInfo.getImportance()
                        + ", pss : " + exitInfo.getPss() + "KB"
                        + ", timestamp : " + exitInfo.getTimestamp());
                if (exitInfo.getReason() == ApplicationExitInfo.REASON_OTHER
                        && null != description && description.contains(MEMORY_LIMITER_FLAG)) {
                    JL_Log.w(TAG, "logExitReasons", "Process was killed by memory limiter"
                            + "(Android 17 应用内存限制). description : " + description);
                }
            }
        } catch (Exception e) {
            JL_Log.w(TAG, "logExitReasons", "Failed to read exit info : " + e.getMessage());
        }
    }
}
