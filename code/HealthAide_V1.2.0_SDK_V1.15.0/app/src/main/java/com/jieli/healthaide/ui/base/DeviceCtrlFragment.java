package com.jieli.healthaide.ui.base;

import androidx.lifecycle.Observer;

import com.jieli.healthaide.ui.device.bean.DeviceConnection;
import com.jieli.healthaide.ui.device.watch.WatchViewModel;

/**
 * DeviceCtrlFragment
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/2/27
 * note: 设备控制界面基类
 */
public abstract class DeviceCtrlFragment extends BaseFragment {

    /**
     * 是否设备断开退出界面
     */
    private final boolean isFinishWhenDisconnect;
    /**
     * 是否永久监听连接状态
     */
    private final boolean isForeverObserverConnection;


    private final Observer<DeviceConnection> connectionObserver = new Observer<DeviceConnection>() {
        @Override
        public void onChanged(DeviceConnection deviceConnection) {
            if (null == deviceConnection) return;
            handleDeviceConnection(deviceConnection);
            if (!deviceConnection.isConnected() && isFinishWhenDisconnect) {
                finish();
            }
        }
    };


    public DeviceCtrlFragment() {
        this(true, false);
    }

    public DeviceCtrlFragment(boolean isFinishWhenDisconnect, boolean isForeverObserverConnection) {
        this.isFinishWhenDisconnect = isFinishWhenDisconnect;
        this.isForeverObserverConnection = isForeverObserverConnection;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        removeObserver();
    }

    public abstract WatchViewModel getWatchViewModel();

    protected void addObserver() {
        final WatchViewModel viewModel = getWatchViewModel();
        if (null == viewModel) return;
        if (isForeverObserverConnection) {
            viewModel.mConnectionDataMLD.observeForever(connectionObserver);
        } else {
            viewModel.mConnectionDataMLD.observe(getViewLifecycleOwner(), connectionObserver);
        }
    }

    protected void removeObserver() {
        final WatchViewModel viewModel = getWatchViewModel();
        if (null == viewModel) return;
        if (isForeverObserverConnection) {
            viewModel.mConnectionDataMLD.removeObserver(connectionObserver);
        }
    }

    protected void handleDeviceConnection(DeviceConnection connection) {

    }
}
