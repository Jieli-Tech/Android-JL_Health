package com.jieli.watchtesttool.ui.base;

import android.content.Context;

import androidx.lifecycle.ViewModel;

import com.jieli.watchtesttool.WatchApplication;

/**
 * BaseViewModel
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/10/20 14:05
 * note: 基础ViewModel
 */
public class BaseViewModel extends ViewModel {
    protected String tag = getClass().getSimpleName();

    public Context getContext() {
        return WatchApplication.getWatchApplication().getApplicationContext();
    }

    @Override
    protected void onCleared() {
        destroy();
        super.onCleared();
    }

    protected void destroy(){

    }
}
