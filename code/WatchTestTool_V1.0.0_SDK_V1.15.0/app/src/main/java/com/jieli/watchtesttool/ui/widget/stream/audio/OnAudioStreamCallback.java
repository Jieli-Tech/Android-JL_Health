package com.jieli.watchtesttool.ui.widget.stream.audio;

import com.jieli.jl_rcsp.model.command.streaming.data.FrameData;

/**
 * OnAudioStreamCallback
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/5/6
 * note: 音频流事件回调
 */
public interface OnAudioStreamCallback {

    /**
     * 回调开始播放音频流
     */
    void onStart();

    /**
     * 接收到音频数据(子线程)
     *
     * @param frameData 音频帧数据
     */
    void onReceivedAudioStreaming(FrameData frameData);

    /**
     * 回调结束播放音频流
     *
     * @param code    错误码
     * @param message 描述信息
     */
    void onStop(int code, String message);
}
