package com.jieli.watchtesttool.ui.widget.stream.decoder;

import android.graphics.Bitmap;

import com.jieli.jl_rcsp.model.command.streaming.data.FrameData;

/**
 * OnDecoderListener
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/4/29
 * note: 解码器监听器
 */
public interface OnDecoderListener {
    /**
     * 解码开始
     *
     * @param codec int 编码格式
     */
    void onDecoderStart(int codec);

    /**
     * 回调解码的图片
     * <p>
     * 1. 如果返回true，则使用Bitmap数据，自行处理Bitmap回收问题<br/>
     * 2. 如果返回false，则控件自行处理Bitmap回收问题
     * </p>
     *
     * @param frame  FrameData 帧数据
     * @param bitmap Bitmap 解码后的图片
     * @return 是否使用Bitmap数据
     */
    boolean onFrameDecoded(FrameData frame, Bitmap bitmap);

    /**
     * 回调解码错误
     *
     * @param frame   FrameData 帧数据
     * @param code    int 错误码
     * @param message String 错误信息
     */
    void onDecodeError(FrameData frame, int code, String message);

    /**
     * 解码结束
     *
     * @param codec   int 编码格式
     * @param code    int 结束码
     * @param message String 结束信息
     */
    void onDecoderStop(int codec, int code, String message);

}
