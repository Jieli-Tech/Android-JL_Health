package com.jieli.healthaide.tool.watch;

import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Handler;
import android.os.Looper;

import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;

import com.jieli.component.ActivityManager;
import com.jieli.healthaide.HealthApplication;
import com.jieli.healthaide.R;
import com.jieli.jl_dialog.Jl_Dialog;
import com.jieli.jl_rcsp.constant.StateCode;
import com.jieli.jl_rcsp.impl.RTCOpImpl;
import com.jieli.jl_rcsp.interfaces.OnOperationCallback;
import com.jieli.jl_rcsp.interfaces.rcsp.OnRcspEventListener;
import com.jieli.jl_rcsp.interfaces.watch.OnWatchCallback;
import com.jieli.jl_rcsp.model.base.BaseError;
import com.jieli.jl_rcsp.model.device.AlarmBean;
import com.jieli.jl_rcsp.model.device.DeviceInfo;
import com.jieli.jl_rcsp.util.JL_Log;

public class AlarmHandleTask extends OnWatchCallback {
    private static final String TAG = AlarmHandleTask.class.getSimpleName();
    private static final long SYNC_TIME_DELAY = 1000L; //一次时间修改可能收到多个广播，做去抖处理

    private final RTCOpImpl mRTCOp;
    private final WatchManager mWatchManager;
    private final Handler mUIHandler = new Handler(Looper.getMainLooper());

    private final Runnable mSyncTimeTask = this::updateSysTime;
    private final BroadcastReceiver mSystemTimeReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (null == intent) return;
            String action = intent.getAction();
            if (Intent.ACTION_TIME_CHANGED.equals(action) || Intent.ACTION_TIMEZONE_CHANGED.equals(action)) {
                JL_Log.i(TAG, "onReceive", "system time changed, action : " + action);
                mUIHandler.removeCallbacks(mSyncTimeTask);
                mUIHandler.postDelayed(mSyncTimeTask, SYNC_TIME_DELAY);
            }
        }
    };

    public AlarmHandleTask(WatchManager manager) {
        mWatchManager = manager;
        mRTCOp = new RTCOpImpl(manager);
        mUIHandler.postDelayed(() -> mWatchManager.registerOnRcspEventListener(new EventListener()), 10);
        registerSystemTimeReceiver();
    }

    public void release() {
        mUIHandler.removeCallbacksAndMessages(null);
        try {
            HealthApplication.getAppViewModel().getApplication().unregisterReceiver(mSystemTimeReceiver);
        } catch (IllegalArgumentException e) {
            JL_Log.w(TAG, "release", "unregisterReceiver failed : " + e.getMessage());
        }
    }

    @Override
    public void onWatchSystemInit(int code) {
        JL_Log.e(TAG, "onWatchSystemInit", "code : " + code);
        if (code == 0) {
            updateSysTime();
        }
    }

    @Override
    public void onConnectStateChange(BluetoothDevice device, int status) {
        if (status != StateCode.CONNECTION_OK) {
            mUIHandler.removeCallbacksAndMessages(null);
        }
    }

    private void registerSystemTimeReceiver() {
        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_TIME_CHANGED);
        filter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        ContextCompat.registerReceiver(HealthApplication.getAppViewModel().getApplication(),
                mSystemTimeReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED);
    }

    private void updateSysTime() {
        BluetoothDevice device = mWatchManager.getConnectedDevice();
        if (null == device || !mWatchManager.isWatchSystemInit(device)) {
            JL_Log.w(TAG, "updateSysTime", "device is not ready.");
            return;
        }
        DeviceInfo deviceInfo = mWatchManager.getDeviceInfo(device);
        if (null == deviceInfo || !deviceInfo.isRTCEnable()) {
            JL_Log.w(TAG, "updateSysTime", "device does not support RTC.");
            return;
        }
        mRTCOp.syncTime(device, new OnOperationCallback<Boolean>() {
            @Override
            public void onSuccess(Boolean result) {
                JL_Log.e(TAG, "updateSysTime", "onSuccess ---> " + result);
            }

            @Override
            public void onFailed(BaseError error) {
                JL_Log.e(TAG, "updateSysTime", "onFailed ---> " + error);
            }
        });
    }

    private class EventListener extends OnRcspEventListener {
        @Override
        public void onAlarmNotify(BluetoothDevice device, AlarmBean alarmBean) {
            super.onAlarmNotify(device, alarmBean);
            FragmentActivity activity = (FragmentActivity) ActivityManager.getInstance().getCurrentActivity();
            if (activity == null) return;
            Fragment fragment = activity.getSupportFragmentManager().findFragmentByTag("alarm_notify");
            if (fragment != null) return;
            Jl_Dialog jl_dialog = new Jl_Dialog.Builder()
                    .title(activity.getString(R.string.tips))
                    .content(activity.getString(R.string.alarm_running))
                    .right(activity.getString(R.string.sure))
                    .width(0.8f)
                    .cancel(false)
                    .rightClickListener((v, dialogFragment) -> {
                        mRTCOp.stopAlarmBell(device, null);
                        dialogFragment.dismiss();
                    })
                    .build();
            jl_dialog.show(activity.getSupportFragmentManager(), "alarm_notify");
        }

        @Override
        public void onAlarmStop(BluetoothDevice device, AlarmBean alarmBean) {
            super.onAlarmStop(device, alarmBean);
            FragmentActivity activity = (FragmentActivity) ActivityManager.getInstance().getCurrentActivity();
            if (activity == null) return;
            Fragment fragment = activity.getSupportFragmentManager().findFragmentByTag("alarm_notify");
            if (fragment == null) return;
            Jl_Dialog jl_dialog = (Jl_Dialog) fragment;
            jl_dialog.dismiss();
        }
    }


}
