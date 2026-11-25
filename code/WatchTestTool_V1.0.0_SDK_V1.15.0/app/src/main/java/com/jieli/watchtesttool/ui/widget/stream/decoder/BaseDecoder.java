package com.jieli.watchtesttool.ui.widget.stream.decoder;

import android.graphics.Bitmap;

import com.jieli.jl_rcsp.constant.RcspConstant;
import com.jieli.jl_rcsp.constant.WatchError;
import com.jieli.jl_rcsp.model.command.streaming.data.FrameData;
import com.jieli.jl_rcsp.util.JL_Log;
import com.jieli.jl_rcsp.util.RcspUtil;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * BaseDecoder
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/4/29
 * note: 解码器基类
 */
public abstract class BaseDecoder implements IStreamingDecoder {

    protected final String tag = getClass().getSimpleName();

    protected OnDecoderListener listener;

    protected AtomicBoolean isDecoding = new AtomicBoolean(false);

    protected int viewWidth;
    protected int viewHeight;


    public BaseDecoder() {
        JL_Log.i(tag, "init", "codec : " + getCodec() + ", clazz : " + this);
    }

    public abstract int getCodec();

    @Override
    public void setViewSize(int width, int height){
        this.viewWidth = width;
        this.viewHeight = height;
    }

    @Override
    public boolean isDecoding() {
        return isDecoding.get();
    }

    @Override
    public void start(OnDecoderListener listener) {
        this.listener = listener;
    }

    @Override
    public void release() {
        stop();
        listener = null;
        JL_Log.i(tag, "release", "codec : " + getCodec() + ", clazz : " + this);
    }

    protected void onDecoderStart() {
        if (!isDecoding()) {
            isDecoding.set(true);
        }
        JL_Log.d(tag, "onDecoderStart", "codec : " + RcspConstant.printVideoType(getCodec()));
        if (null != listener) {
            listener.onDecoderStart(getCodec());
        }
    }

    protected boolean onFrameDecoded(FrameData frameData, Bitmap bitmap) {
        if (!isDecoding()) return false;
        if (null != listener) {
            return listener.onFrameDecoded(frameData, bitmap);
        }
        return false;
    }

    protected void onDecodeError(String method, FrameData frameData, int code, String message) {
        if (!isDecoding()) return;
        JL_Log.e(tag, "onDecodeError", RcspUtil.formatString("(%s) ---> Decoding frame(%d) failed. code : %s, %s",
                method, (null == frameData ? -1 : frameData.getSeq()), RcspUtil.formatInt(code), message));
        if (null != listener) {
            listener.onDecodeError(frameData, code, message);
        }
    }

    protected void onDecoderStop(int code) {
        onDecoderStop(code, WatchError.getErrorDesc(code));
    }

    protected void onDecoderStop(int code, String message) {
        isDecoding.set(false);
        String log = RcspUtil.formatString("code : %s, %s", RcspUtil.formatInt(code), message);
        if (code == WatchError.ERR_NONE) {
            JL_Log.i(tag, "onDecoderStop", log);
        } else {
            JL_Log.w(tag, "onDecoderStop", log);
        }
        if (null != listener) {
            listener.onDecoderStop(getCodec(), code, message);
            listener = null;
        }
    }
}

