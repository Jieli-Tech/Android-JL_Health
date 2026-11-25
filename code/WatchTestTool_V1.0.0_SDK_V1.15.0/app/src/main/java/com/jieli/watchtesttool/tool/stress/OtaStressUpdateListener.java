package com.jieli.watchtesttool.tool.stress;

import com.jieli.bluetooth_connect.constant.BluetoothConstant;
import com.jieli.jl_bt_ota.model.response.TargetInfoResponse;
import com.jieli.watchtesttool.tool.config.ConfigHelper;
import com.jieli.watchtesttool.tool.upgrade.OTAManager;
import com.jieli.watchtesttool.tool.upgrade.auto.OnUpdateListener;
import com.jieli.watchtesttool.util.FileUtil;
import com.jieli.watchtesttool.util.WLog;

import java.io.File;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 压测 OTA 事件监听器：处理日志、单备份升级的通讯方式切换
 * @since 2026/10/21
 */
class OtaStressUpdateListener implements OnUpdateListener {

    private static final String tag = "OtaStressUpdateListener";

    private final OTAManager otaManager;
    private final ConfigHelper configHelper = ConfigHelper.getInstance();

    private boolean isSingleOTAWay;
    private boolean isNewReconnectWay;

    OtaStressUpdateListener(OTAManager otaManager) {
        this.otaManager = otaManager;
    }

    @Override
    public void onStart(int otaType, String filePath, int total) {
        WLog.d(tag, "onStart", "otaType : " + otaType + ", filePath : " + filePath + ", total : " + total);
        if (otaType != OTA_TYPE_RESOURCE) {
            TargetInfoResponse deviceInfo = otaManager.getDeviceInfo();
            if (null != deviceInfo) {
                isSingleOTAWay = !deviceInfo.isSupportDoubleBackup();
            }
        }
    }

    @Override
    public void onProgress(int otaType, int flag, String filePath, float progress) {
        WLog.d(tag, "onProgress", "otaType : " + otaType + ", flag : " + flag
                + ", filePath : " + filePath + ", progress : " + progress);
    }

    @Override
    public void onNeedReconnect(int otaType, String mac, boolean isNewWay) {
        WLog.i(tag, "onNeedReconnect", "otaType : " + otaType + ", mac : " + mac + ", isNewWay : " + isNewWay
                + ", isSingleOTAWay : " + isSingleOTAWay + ", isSPPConnectWay : " + configHelper.isSPPConnectWay());
        isNewReconnectWay = isNewWay;
        if (isSingleOTAWay && isNewWay && configHelper.isSPPConnectWay()) {
            configHelper.setTempConnectWay(BluetoothConstant.PROTOCOL_TYPE_SPP);
            configHelper.setSppConnectWay(!configHelper.isSPPConnectWay());
        }
    }

    @Override
    public void onStop(int otaType, String otaFilePath) {
        WLog.d(tag, "onStop", "otaType : " + otaType + ", otaFilePath : " + otaFilePath
                + ", isNewReconnectWay : " + isNewReconnectWay);
        if (isNewReconnectWay) {
            isNewReconnectWay = false;
        }
        if (otaFilePath != null && isZipFile(otaFilePath)) {
            FileUtil.deleteFile(new File(otaFilePath));
        }
        if (isSingleOTAWay && configHelper.getTempConnectWay() != -1) {
            configHelper.setSppConnectWay(configHelper.getTempConnectWay() == BluetoothConstant.PROTOCOL_TYPE_SPP);
            configHelper.setTempConnectWay(-1);
        }
    }

    @Override
    public void onCancel(int otaType, String filePath) {
        WLog.w(tag, "onCancel", "otaType : " + otaType + ", filePath : " + filePath);
        if (filePath != null && isZipFile(filePath)) {
            FileUtil.deleteFile(new File(filePath));
        }
    }

    @Override
    public void onError(int otaType, String filePath, int code, String message) {
        WLog.e(tag, "onError", "otaType : " + otaType + ", filePath : " + filePath
                + ", code : " + code + ", message : " + message);
        if (filePath != null && isZipFile(filePath)) {
            FileUtil.deleteFile(new File(filePath));
        }
    }

    private boolean isZipFile(String filePath) {
        return filePath.endsWith(".zip") || filePath.endsWith(".ZIP");
    }
}
