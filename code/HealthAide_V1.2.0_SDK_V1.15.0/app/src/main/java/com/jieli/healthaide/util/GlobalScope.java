package com.jieli.healthaide.util;

import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * GlobalScope
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/6/18 10:16
 * note: 全局协程
 */
public class GlobalScope {

    public enum Dispatch {
        /**
         * 运行在主线程
         */
        MAIN,
        /**
         * 运行在异步线程
         */
        IO
    }

    /**
     * 异步处理
     */
    private static ExecutorService executor;
    /**
     * UI处理
     */
    private static final Handler uiHandler = new Handler(Looper.getMainLooper());


    public static void run(@NonNull Dispatch dispatch, @NonNull Runnable runnable) {
        switch (dispatch) {
            case MAIN:
                runOnUiThread(runnable);
                break;
            case IO:
                runAsync(runnable);
                break;
        }
    }

    public static void cancel() {
        if (null != executor) {
            if (!executor.isShutdown()) {
                executor.shutdown();
            }
            executor = null;
        }
        uiHandler.removeCallbacksAndMessages(null);
    }

    public static void runAsync(@NonNull Runnable runnable) {
        if (executor == null || executor.isShutdown()) {
            executor = Executors.newSingleThreadExecutor();
        }
        executor.execute(runnable);
    }

    public static void runOnUiThread(@NonNull Runnable runnable) {
        boolean isInMainThread = Thread.currentThread().equals(Looper.getMainLooper().getThread());
        if (isInMainThread) {
            runnable.run();
            return;
        }
        uiHandler.post(runnable);
    }
}
