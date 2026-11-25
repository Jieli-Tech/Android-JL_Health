package com.jieli.watchtesttool.ui.home;

import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.lifecycle.ViewModelProvider;
import androidx.viewpager2.adapter.FragmentStateAdapter;
import androidx.viewpager2.widget.ViewPager2;

import com.jieli.component.utils.SystemUtil;
import com.jieli.jl_rcsp.util.JL_Log;
import com.jieli.watchtesttool.R;
import com.jieli.watchtesttool.databinding.ActivityMainBinding;
import com.jieli.watchtesttool.tool.config.ConfigHelper;
import com.jieli.watchtesttool.ui.base.BaseActivity;
import com.jieli.watchtesttool.ui.device.DeviceFragment;
import com.jieli.watchtesttool.ui.settings.SettingsFragment;
import com.jieli.watchtesttool.ui.widget.dialog.LoadingDialog;

/**
 * 主界面：设备 / 设置
 *
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 */
public class MainActivity extends BaseActivity {

    /**
     * 退出确认间隔(毫秒)
     */
    private static final long EXIT_CONFIRM_INTERVAL = 2000L;

    private ActivityMainBinding mBinding;
    private MainViewModel mViewModel;
    private LoadingDialog mLoadingDialog;
    /**
     * 上一次按返回键的时间
     */
    private long mLastBackTime = 0L;

    private final ViewPager2.OnPageChangeCallback mPageChangeCallback = new ViewPager2.OnPageChangeCallback() {
        @Override
        public void onPageSelected(int position) {
            mBinding.bnvBottom.setSelectedItemId(position == 1 ? R.id.tab_settings : R.id.tab_device);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        SystemUtil.setImmersiveStateBar(getWindow(), true);
        mBinding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(mBinding.getRoot());
        mViewModel = new ViewModelProvider(this).get(MainViewModel.class);
        initUI();
        addObserver();
        if (ConfigHelper.getInstance().isNeedUpdateResource()) {
            mViewModel.syncTestResources();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        // 从后台回来时重置计时，避免第一次返回就直接退出
        mLastBackTime = 0L;
    }

    @Override
    protected void onDestroy() {
        mBinding.vp2Container.unregisterOnPageChangeCallback(mPageChangeCallback);
        super.onDestroy();
        // 退出应用时会在 handleBackPressed 里直接结束进程，这里不再销毁全局单例：
        // BluetoothCore/WatchManager 的释放会阻塞主线程，导致下次启动白屏数秒。
    }

    @Override
    public void onBackPressed() {
        handleBackPressed();
    }

    /**
     * 返回键处理
     * <p>
     * 设置页先回到设备页；设备页连续两次返回才退出。
     * 注意不能走 {@code super.onBackPressed()}：华为等机型在根 Activity 上会把返回变成
     * 「回到桌面」动画，Activity 只是 STOPPED（finishing=false），看起来就是退到后台没退出。
     * 这里主动调用 {@link #finishAndRemoveTask()} 移除任务。
     * </p>
     */
    private void handleBackPressed() {
        JL_Log.i(tag, "handleBackPressed", "currentItem : " + mBinding.vp2Container.getCurrentItem());
        // 保留 BaseActivity 的拦截器语义：页面设置了拦截器时，返回完全交给它处理，
        // 不进入切 Tab / 双击退出流程。MainActivity 没有重写 super 调用，这里必须自己判断。
        if (mOnBackPressIntercept != null && mOnBackPressIntercept.intercept()) {
            return;
        }
        if (mBinding.vp2Container.getCurrentItem() != 0) {
            mBinding.bnvBottom.setSelectedItemId(R.id.tab_device);
            mLastBackTime = 0L;
            return;
        }
        final long now = System.currentTimeMillis();
        if (now - mLastBackTime > EXIT_CONFIRM_INTERVAL) {
            mLastBackTime = now;
            showTips(getString(R.string.tips_press_again_to_exit));
            return;
        }
        mLastBackTime = 0L;
        finishAndRemoveTask();
        // 主动结束进程：只 finishAndRemoveTask 时进程会被系统缓存，下次启动要等旧进程
        // 释放蓝牙/RCSP 资源，实测白屏 3~4 秒；直接结束进程后下次启动走正常冷启动。
        android.os.Process.killProcess(android.os.Process.myPid());
    }

    private void initUI() {
        mBinding.vp2Container.setAdapter(new ViewPagerAdapter(this, getLifecycle()));
        mBinding.vp2Container.setUserInputEnabled(false);
        mBinding.vp2Container.setOffscreenPageLimit(2);
        mBinding.vp2Container.registerOnPageChangeCallback(mPageChangeCallback);

        mBinding.bnvBottom.setOnItemSelectedListener(item -> {
            mBinding.vp2Container.setCurrentItem(item.getItemId() == R.id.tab_settings ? 1 : 0, false);
            return true;
        });
        mBinding.bnvBottom.setSelectedItemId(R.id.tab_device);
    }

    private void addObserver() {
        mViewModel.getResourceSyncStateMLD().observe(this, state -> {
            if (state == MainViewModel.SYNC_STATE_START) {
                showLoadingDialog();
            } else if (state == MainViewModel.SYNC_STATE_FINISH) {
                dismissLoadingDialog();
                showTips(getString(R.string.resource_sync_done));
            }
        });
    }

    private void showLoadingDialog() {
        if (isFinishing() || isDestroyed()) return;
        if (null == mLoadingDialog) {
            mLoadingDialog = new LoadingDialog.Builder()
                    .text(getString(R.string.syncing_resources))
                    .build();
        }
        if (!mLoadingDialog.isShow()) {
            mLoadingDialog.show(getSupportFragmentManager(), LoadingDialog.class.getSimpleName());
        }
    }

    private void dismissLoadingDialog() {
        if (null != mLoadingDialog) {
            if (mLoadingDialog.isShow()) mLoadingDialog.dismiss();
            mLoadingDialog = null;
        }
    }

    private static class ViewPagerAdapter extends FragmentStateAdapter {

        public ViewPagerAdapter(@NonNull FragmentActivity activity, @NonNull androidx.lifecycle.Lifecycle lifecycle) {
            super(activity.getSupportFragmentManager(), lifecycle);
        }

        @NonNull
        @Override
        public Fragment createFragment(int position) {
            return position == 1 ? SettingsFragment.newInstance() : DeviceFragment.newInstance();
        }

        @Override
        public int getItemCount() {
            return 2;
        }
    }
}
