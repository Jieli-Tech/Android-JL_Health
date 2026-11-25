package com.jieli.watchtesttool.ui.base;

import android.annotation.SuppressLint;
import android.os.Build;
import android.os.Bundle;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentTransaction;

import com.jieli.component.utils.ToastUtil;
import com.jieli.jl_rcsp.util.JL_Log;

/**
 * Des:
 * Author: Bob
 * Date:21-3-2
 * UpdateRemark:
 */
public abstract class BaseActivity extends AppCompatActivity {
    protected final String tag = getClass().getSimpleName();

    protected OnBackPressIntercept mOnBackPressIntercept;

    private boolean isFromBackCallback = false;

    /**
     * 系统返回回调。
     * Android 13+开启预测性返回后，系统返回走 OnBackPressedDispatcher，不再调用 Activity#onBackPressed，
     * 导致子类覆写的 onBackPressed(自定义返回拦截、双击退出)全部失效。
     */
    private final OnBackPressedCallback mBackPressedCallback = new OnBackPressedCallback(true) {
        @Override
        public void handleOnBackPressed() {
            // 标记来源：onBackPressed 里据此判断能否再走 super。
            // 从dispatcher回调进入时调 super 会重新分发并再次命中本回调，形成死循环。
            isFromBackCallback = true;
            try {
                onBackPressed();
            } finally {
                isFromBackCallback = false;
            }
        }
    };

    public BaseActivity(){
        // 构造阶段注册，早于 FragmentManager、DialogFragment、NavController 注册的回调，
        // 保证返回时它们(弹回退栈、关闭对话框、导航回退)优先消费，最后才落到本类的返回流程。
        // 低版本系统仍直接调用 onBackPressed()，无需注册。
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            getOnBackPressedDispatcher().addCallback(this, mBackPressedCallback);
        }
    }

    public void replaceFragment(int containerId, String fragmentName) {
        replaceFragment(containerId, fragmentName, null);
    }

    public void replaceFragment(int containerId, String fragmentName, Bundle bundle) {
        Fragment fragment = getSupportFragmentManager().findFragmentByTag(fragmentName);
        if (fragment == null && fragmentName != null) {
            try {
                fragment = (Fragment) Class.forName(fragmentName).newInstance();
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
        if (fragment != null) {
            fragment.setArguments(getIntent().getExtras());
            FragmentTransaction fragmentTransaction = getSupportFragmentManager().beginTransaction();

            for (Fragment f : getSupportFragmentManager().getFragments()) {
                fragmentTransaction.hide(f);
            }

            if (!fragment.isAdded()) {
                fragmentTransaction.add(containerId, fragment, fragmentName);
            }
            if (null != bundle) {
                fragment.setArguments(bundle);
            }

            fragmentTransaction.show(fragment);
            fragmentTransaction.commitAllowingStateLoss();
        }
    }

    public void showTips(String tips) {
        if (null == tips || tips.isEmpty()) return;
        ToastUtil.showToastLong(tips);
        JL_Log.d(tag, tips);
    }

    @SuppressLint("GestureBackNavigation")
    @Override
    public void onBackPressed() {
        if (mOnBackPressIntercept != null && mOnBackPressIntercept.intercept()) return;
        if (isFromBackCallback) {
            // 已由dispatcher回调进入：回退栈、对话框、NavController等比本回调注册更晚的回调
            // 都已优先消费过，此处再走super会重新分发并再次命中本回调，直接结束页面。
            finish();
            return;
        }
        // 系统legacy返回(API<33或预测性返回未开启)或页面内部调用：仍走AndroidX标准分发，
        // 让FragmentManager、对话框等回调有机会消费；都不消费时最终回到本方法(见isFromBackCallback分支)。
        super.onBackPressed();
    }

    public void setOnBackPressIntercept(OnBackPressIntercept onBackPressIntercept) {
        this.mOnBackPressIntercept = onBackPressIntercept;
    }

    public interface OnBackPressIntercept {

        boolean intercept();
    }

}
