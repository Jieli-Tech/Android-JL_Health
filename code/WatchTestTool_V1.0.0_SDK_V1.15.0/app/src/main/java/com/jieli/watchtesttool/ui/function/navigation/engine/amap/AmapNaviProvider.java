package com.jieli.watchtesttool.ui.function.navigation.engine.amap;

import android.content.Context;

import androidx.annotation.NonNull;

import com.amap.api.location.AMapLocationClient;
import com.amap.api.navi.NaviSetting;
import com.amap.api.services.core.ServiceSettings;
import com.amap.apis.utils.core.license.LicenseManager;
import com.jieli.jl_rcsp.util.JL_Log;
import com.jieli.watchtesttool.ui.function.navigation.engine.INaviEngine;
import com.jieli.watchtesttool.ui.function.navigation.engine.INaviProvider;
import com.jieli.watchtesttool.ui.function.navigation.engine.INaviSearch;
import com.jieli.watchtesttool.ui.function.navigation.model.MapProvider;

/**
 * AmapNaviProvider
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/10/08
 * note: 高德地图厂商实现
 */
public class AmapNaviProvider implements INaviProvider {

    /**
     * 两轮车license鉴权key与secret
     * <p>
     * TODO: 替换为真实的两轮车license鉴权key与secret（占位符，鉴权通过前无法算路）
     * </p>
     */
    public static final String LICENSE_KEY = "高德地图认证公钥";
    public static final String LICENSE_SECRET = "高德地图认证密码";
    /**
     * 高德 License 鉴权成功码
     */
    public static final int LICENSE_AUTH_SUCCESS = 1;

    /**
     * 日志标签
     */
    private final String tag = getClass().getSimpleName();

    @NonNull
    @Override
    public MapProvider getType() {
        return MapProvider.AMAP;
    }

    @Override
    public void applyPrivacy(@NonNull Context context, boolean agreed) {
        NaviSetting.updatePrivacyShow(context, true, true);
        NaviSetting.updatePrivacyAgree(context, agreed);
        // 搜索/定位SDK的隐私授权必须在创建实例前完成，否则请求会被拒绝且难以定位
        ServiceSettings.updatePrivacyShow(context, true, true);
        ServiceSettings.updatePrivacyAgree(context, agreed);
        AMapLocationClient.updatePrivacyShow(context, true, true);
        AMapLocationClient.updatePrivacyAgree(context, agreed);
        JL_Log.d(tag, "applyPrivacy", "agreed : " + agreed);
    }

    @Override
    public boolean isLicenseRequired() {
        return true;
    }

    @Override
    public void setupLicense(@NonNull Context context, String phoneId, @NonNull OnAuthCallback callback) {
        try {
            LicenseManager.getInstance(context).setupLicense(LICENSE_KEY, LICENSE_SECRET, phoneId,
                    (code, message) -> {
                        JL_Log.d(tag, "setupLicense", "code : " + code + ", message : " + message);
                        // 高德成功码为 1，统一转换为 INaviProvider.AUTH_SUCCESS
                        callback.onAuthResult(code == LICENSE_AUTH_SUCCESS ? AUTH_SUCCESS : code, message);
                    });
        } catch (Exception e) {
            JL_Log.e(tag, "setupLicense", "license setup failed. " + e);
            callback.onAuthResult(-1, e.getMessage());
        }
    }

    @NonNull
    @Override
    public INaviEngine createEngine() {
        return new AmapNaviEngine();
    }

    @NonNull
    @Override
    public INaviSearch createSearch() {
        return new AmapNaviSearch();
    }
}
