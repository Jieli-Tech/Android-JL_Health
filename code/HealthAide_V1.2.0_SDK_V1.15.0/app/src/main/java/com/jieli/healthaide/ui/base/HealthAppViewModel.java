package com.jieli.healthaide.ui.base;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.MutableLiveData;

import com.bumptech.glide.Glide;
import com.jieli.component.thread.Priority;
import com.jieli.component.thread.ThreadManager;
import com.jieli.healthaide.util.CalendarUtil;
import com.jieli.healthaide.util.HttpErrorUtil;
import com.jieli.jl_filebrowse.interfaces.OperatCallback;
import com.jieli.jl_health_http.HttpClient;
import com.jieli.jl_health_http.HttpConstant;
import com.jieli.jl_health_http.model.UserLoginInfo;
import com.jieli.jl_health_http.model.response.UserLoginInfoResponse;
import com.jieli.jl_rcsp.util.JL_Log;

import java.text.ParseException;
import java.util.Date;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * 健康APPViewModel
 *
 * @author zqjasonZhong
 * @since 2021/3/3
 */
public class HealthAppViewModel extends AndroidViewModel {
    private static final String TAG = HealthAppViewModel.class.getSimpleName();
    private UserLoginInfo profile = null;

    public MutableLiveData<UserLoginInfo> userLoginInfoLiveData = new MutableLiveData<>();

    public HealthAppViewModel(@NonNull Application application) {
        super(application);
    }

    public void requestProfile(OperatCallback callback) {
        requestProfile(callback, false);
    }

    /**
     * 请求用户信息
     *
     * @param callback      OperatCallback 结果回调
     * @param showErrorTips boolean 是否展示错误提示
     */
    public void requestProfile(OperatCallback callback, boolean showErrorTips) {
        HttpClient.createUserApi().getUserLoginInfo().enqueue(new Callback<UserLoginInfoResponse>() {
            @Override
            public void onResponse(@NonNull Call<UserLoginInfoResponse> call, @NonNull Response<UserLoginInfoResponse> response) {
                if (!response.isSuccessful()) {
                    if (showErrorTips) HttpErrorUtil.showErrorToast(response.code());
                    if (callback != null) callback.onError(-1);
                    return;
                }
                UserLoginInfoResponse userLoginInfoResponse = response.body();
                if (null == userLoginInfoResponse) {
                    if (showErrorTips) HttpErrorUtil.showErrorToast(HttpErrorUtil.getUnknownErrorTips());
                    if (callback != null) callback.onError(-1);
                    return;
                }
                if (userLoginInfoResponse.getCode() != HttpConstant.HTTP_OK) {
                    if (showErrorTips) HttpErrorUtil.showErrorToast(userLoginInfoResponse.getMsg());
                    if (callback != null) callback.onError(-1);
                    return;
                }
                profile = userLoginInfoResponse.getT();
                userLoginInfoLiveData.postValue(profile);
                JL_Log.e(TAG, "requestProfile", "register = " + getRegisterTime() + "\t" + profile.getRegisterTime());
                if (callback != null) callback.onSuccess();
            }

            @Override
            public void onFailure(@NonNull Call<UserLoginInfoResponse> call, Throwable t) {
                t.printStackTrace();
                if (showErrorTips) HttpErrorUtil.showErrorToast(t);
                if (callback != null) callback.onError(-1);
            }


        });
    }

    public String getUid() {
        return profile == null ? "" : profile.getId();
    }

    public long getRegisterTime() {
        long registerTime = 0L;
        try {
            Date date = CalendarUtil.serverDateFormat().parse(profile.getRegisterTime());
            if (date != null) registerTime = date.getTime();
        } catch (ParseException e) {
            e.printStackTrace();
        }
        return registerTime;
    }

    //数据缓存清理
    public void cleanCache() {
        //todo 清理缓存
        ThreadManager.getInstance().postRunnable(Priority.High, () -> {
            HttpClient.cleanCache();//网络
            Glide.get(getApplication()).clearDiskCache();
            //是否要清理数据库，待商榷
        });
    }
}
