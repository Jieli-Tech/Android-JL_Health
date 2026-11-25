package com.jieli.healthaide.ui.login;

import androidx.annotation.NonNull;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.jieli.healthaide.util.HttpErrorUtil;
import com.jieli.jl_health_http.HttpClient;
import com.jieli.jl_health_http.model.response.BooleanResponse;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class ResetEmailPasswordViewModel extends ViewModel {

    public static final int STATE_INPUT_SMS_CODE = 0;
    public static final int STATE_CHECK_SMS_CODE = 1;
    public static final int STATE_INPUT_PASSWORD = 2;
    public static final int STATE_RESET_PASSWORD = 3;
    public static final int STATE_RESET_PASSWORD_FINISH = 4;

    public MutableLiveData<Integer> stateLiveData = new MutableLiveData<>(STATE_INPUT_SMS_CODE);

    public void checkIdentifyCode(String emailAddress, String code) {
        stateLiveData.postValue(STATE_CHECK_SMS_CODE);
        HttpClient.createUserApi().checkEmailCode(emailAddress, code).enqueue(new Callback<BooleanResponse>() {
            @Override
            public void onResponse(@NonNull Call<BooleanResponse> call, @NonNull Response<BooleanResponse> response) {
                if (response.code() != 200) {
                    onFailure(call, new RuntimeException(HttpErrorUtil.getHttpErrorTips(response.code())));
                } else if (response.body() == null) {
                    onFailure(call, new RuntimeException(HttpErrorUtil.getUnknownErrorTips()));
                } else if (response.body().getCode() != 0) {
                    onFailure(call, new RuntimeException(response.body().getMsg()));
                } else {
                    stateLiveData.postValue(STATE_INPUT_PASSWORD);
                }
            }

            @Override
            public void onFailure(@NonNull Call<BooleanResponse> call, Throwable t) {
                HttpErrorUtil.showErrorToast(t);
                stateLiveData.postValue(STATE_INPUT_SMS_CODE);
            }
        });

    }

    public void resetPassword(String email, String password, String code) {
        stateLiveData.postValue(STATE_RESET_PASSWORD);
        HttpClient.createUserApi().resetPasswordByEmail(email, password, code).enqueue(new Callback<BooleanResponse>() {
            @Override
            public void onResponse(@NonNull Call<BooleanResponse> call, @NonNull Response<BooleanResponse> response) {
                if (response.code() != 200) {
                    onFailure(call, new RuntimeException(HttpErrorUtil.getHttpErrorTips(response.code())));
                } else if (response.body() == null) {
                    onFailure(call, new RuntimeException(HttpErrorUtil.getUnknownErrorTips()));
                } else if (response.body().getCode() != 0) {
                    onFailure(call, new RuntimeException(response.body().getMsg()));
                } else {
                    stateLiveData.postValue(STATE_RESET_PASSWORD_FINISH);
                }
            }

            @Override
            public void onFailure(@NonNull Call<BooleanResponse> call, Throwable t) {
                HttpErrorUtil.showErrorToast(t);
                stateLiveData.postValue(STATE_INPUT_PASSWORD);
            }
        });

    }

    public void resetPassword(String oldPassword, String newPassword) {
        HttpClient.createUserApi().updatePassword(oldPassword, newPassword).enqueue(new Callback<BooleanResponse>() {
            @Override
            public void onResponse(@NonNull Call<BooleanResponse> call, @NonNull Response<BooleanResponse> response) {
                if (response.code() != 200) {
                    onFailure(call, new RuntimeException(HttpErrorUtil.getHttpErrorTips(response.code())));
                } else if (response.body() == null) {
                    onFailure(call, new RuntimeException(HttpErrorUtil.getUnknownErrorTips()));
                } else if (response.body().getCode() != 0) {
                    onFailure(call, new RuntimeException(response.body().getMsg()));
                } else {
                    stateLiveData.postValue(STATE_RESET_PASSWORD_FINISH);
                }
            }

            @Override
            public void onFailure(@NonNull Call<BooleanResponse> call, Throwable t) {
                HttpErrorUtil.showErrorToast(t);
                stateLiveData.postValue(STATE_INPUT_PASSWORD);
            }
        });
    }
}