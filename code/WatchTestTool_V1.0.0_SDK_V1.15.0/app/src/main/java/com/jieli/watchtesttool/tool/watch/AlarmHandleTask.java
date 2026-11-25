package com.jieli.watchtesttool.tool.watch;

import android.bluetooth.BluetoothDevice;
import android.os.Handler;
import android.os.Looper;

import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;

import com.jieli.component.ActivityManager;
import com.jieli.jl_rcsp.constant.StateCode;
import com.jieli.jl_rcsp.impl.RTCOpImpl;
import com.jieli.jl_rcsp.interfaces.OnOperationCallback;
import com.jieli.jl_rcsp.interfaces.rcsp.OnRcspEventListener;
import com.jieli.jl_rcsp.interfaces.watch.OnWatchCallback;
import com.jieli.jl_rcsp.model.base.BaseError;
import com.jieli.jl_rcsp.model.device.AlarmBean;
import com.jieli.jl_rcsp.model.device.DeviceInfo;
import com.jieli.jl_rcsp.util.JL_Log;
import com.jieli.watchtesttool.R;
import com.jieli.watchtesttool.ui.widget.dialog.TipsDialog;

public class AlarmHandleTask extends OnWatchCallback {
    private final RTCOpImpl mRTCOp;
    private final WatchManager mWatchManager;

    private final Handler mUIHandler = new Handler(Looper.getMainLooper());


    public AlarmHandleTask(WatchManager manager) {
        mWatchManager = manager;
        mRTCOp = new RTCOpImpl(manager);
        mUIHandler.postDelayed(() -> mWatchManager.registerOnRcspEventListener(new EventListener()), 10);
    }

    @Override
    public void onWatchSystemInit(int code) {
        JL_Log.e("sen", "----------onWatchSystemInit--------" + code);
        if (code == 0) {
            updateSysTime();
        }
    }

    @Override
    public void onConnectStateChange(BluetoothDevice bluetoothDevice, int i) {
        if (i != StateCode.CONNECTION_OK) {
            mUIHandler.removeCallbacksAndMessages(null);
        }
    }

    private void updateSysTime() {
        DeviceInfo deviceInfo = mWatchManager.getDeviceInfo(mWatchManager.getConnectedDevice());
        if (deviceInfo.isRTCEnable()) {
            mRTCOp.syncTime(mWatchManager.getConnectedDevice(), new OnOperationCallback<Boolean>() {
                @Override
                public void onSuccess(Boolean result) {
                    JL_Log.e("sen", "syncTime >>> ----------onSuccess--------" + result);
//                    mUIHandler.postDelayed(() -> mRTCOp.syncTime(mWatchManager.getConnectedDevice(), null), 5000);
                }

                @Override
                public void onFailed(BaseError error) {
                    JL_Log.e("sen", "syncTime >>> ----------onFailed--------" + error);
//                    onSuccess(true);
                }
            });
        }
    }

    private class EventListener extends OnRcspEventListener {
        @Override
        public void onAlarmNotify(BluetoothDevice device, AlarmBean alarmBean) {
            super.onAlarmNotify(device, alarmBean);
            FragmentActivity activity = (FragmentActivity) ActivityManager.getInstance().getCurrentActivity();
            if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
            Fragment fragment = activity.getSupportFragmentManager().findFragmentByTag("alarm_notify");
            if (fragment != null) return;
            TipsDialog.Builder builder = new TipsDialog.Builder();
            builder.setCancelable(false);
            builder.setWidthRate(0.8f);
            TipsDialog dialog = builder
                    .title(activity.getString(R.string.tips))
                    .content(activity.getString(R.string.alarm_running))
                    .confirmBtn(activity.getString(R.string.sure), (d, v, data) -> {
                        mRTCOp.stopAlarmBell(device, null);
                        d.dismiss();
                    })
                    .build();
            dialog.show(activity.getSupportFragmentManager(), "alarm_notify");
        }

        @Override
        public void onAlarmStop(BluetoothDevice device, AlarmBean alarmBean) {
            super.onAlarmStop(device, alarmBean);
            FragmentActivity activity = (FragmentActivity) ActivityManager.getInstance().getCurrentActivity();
            if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
            Fragment fragment = activity.getSupportFragmentManager().findFragmentByTag("alarm_notify");
            if (!(fragment instanceof TipsDialog)) return;
            ((TipsDialog) fragment).dismiss();
        }
    }


}
