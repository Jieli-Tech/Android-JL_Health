package com.jieli.healthaide.data.constant;

import androidx.annotation.IntDef;

import com.jieli.jl_rcsp.constant.StateCode;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;

/**
 * Annotations
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/2/27
 * note: 
 */
public class Annotations {

    /// 连接状态
    @Retention(RetentionPolicy.SOURCE)
    @IntDef(value = {
            StateCode.CONNECTION_DISCONNECT,
            StateCode.CONNECTION_OK,
            StateCode.CONNECTION_FAILED,
            StateCode.CONNECTION_CONNECTING
    })
    public @interface ConnectionState {
    }

}
