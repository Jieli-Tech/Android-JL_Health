package com.jieli.watchtesttool.ui.widget.stream.decoder;

import androidx.annotation.NonNull;

import com.jieli.jl_rcsp.model.command.streaming.data.FrameData;

/**
 * IStreamingDecoder
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/4/29
 * note: 流媒体解码器
 */
public interface IStreamingDecoder {

    /**
     * 是否正在解码
     *
     * @return boolean 结果
     */
    boolean isDecoding();

    /**
     * 设置视图大小
     *
     * @param width  视图宽度
     * @param height 视图高度
     */
    void setViewSize(int width, int height);

    /**
     * 开始编码
     */
    void start(OnDecoderListener listener);

    /**
     * 写入帧数据
     *
     * @param frameData FrameData 帧数据
     * @return boolean 操作结果
     */
    boolean writeFrame(@NonNull FrameData frameData);

    /**
     * 停止编码
     */
    boolean stop();

    /**
     * 释放资源
     */
    void release();
}
