package com.jieli.watchtesttool.base;

import android.bluetooth.BluetoothDevice;

import com.jieli.bluetooth_connect.impl.BluetoothCore;
import com.jieli.jl_rcsp.constant.StateCode;
import com.jieli.jl_rcsp.constant.WatchError;
import com.jieli.jl_rcsp.interfaces.rcsp.RcspCommandCallback;
import com.jieli.jl_rcsp.model.base.BaseError;
import com.jieli.jl_rcsp.model.base.CommandBase;
import com.jieli.jl_rcsp.model.command.status.GetTargetInfoCmd;
import com.jieli.jl_rcsp.model.device.DeviceInfo;
import com.jieli.jl_rcsp.model.response.TargetInfoResponse;
import com.jieli.jl_rcsp.util.CommandBuilder;
import com.jieli.watchtesttool.tool.watch.WatchManager;

/**
 * BaseFuncDemo
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/10/19 11:39
 * note:
 */
public class BaseFuncDemo {


    private void readDeviceInfo() {
        // 获取手表管理对象
        final WatchManager watchManager = WatchManager.getInstance();
        //需要保证设备已初始化完成RCSP协议 和 蓝牙管理器已初始化
        if (!watchManager.isRcspInit() || !BluetoothCore.isInit()) return;
        //构建请求设备信息命令
        CommandBase command = CommandBuilder.buildGetDeviceInfoCmdForAll();
        //执行查询设备信息命令
        watchManager.sendRcspCommand(watchManager.getConnectedDevice(), command, new RcspCommandCallback<CommandBase>() {
            @Override
            public void onCommandResponse(BluetoothDevice device, CommandBase cmd) {
                if (cmd.getStatus() != StateCode.STATUS_SUCCESS) {
                    // 请求失败
                    onErrCode(device, new BaseError(WatchError.ERR_RESPONSE_BAD_STATUS)
                            .setCode(cmd.getStatus()));
                    return;
                }
                if (cmd instanceof GetTargetInfoCmd) {
                    GetTargetInfoCmd getTargetInfoCmd = (GetTargetInfoCmd) cmd;
                    TargetInfoResponse deviceInfo = getTargetInfoCmd.getResponse();
                    if (deviceInfo != null) {
                        //设备信息
                        return;
                    }
                }
                onErrCode(device, new BaseError(WatchError.ERR_PARSE_DATA));
            }

            @Override
            public void onErrCode(BluetoothDevice device, BaseError error) {
                //回调命令异常情况
            }
        });
    }

    private void getCacheDeviceInfo(){
        // 获取手表管理对象
        final WatchManager watchManager = WatchManager.getInstance();
        //需要保证设备已初始化完成RCSP协议 和 蓝牙管理器已初始化
        if (!watchManager.isRcspInit() || !BluetoothCore.isInit()) return;
        // 获取缓存的设备信息
        DeviceInfo deviceInfo = watchManager.getDeviceInfo(watchManager.getConnectedDevice());
    }
}
