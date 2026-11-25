package com.jieli.healthaide.tool.customdial.callback;

/**
 * OnTranscodingResourceCallback
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/1/27
 * note: 转码资源回调
 */
public interface OnTranscodingResourceCallback {

    /**
     * 回调转码资源开始
     *
     * @param type int 资源类型
     * @param path String 资源文件路径
     */
    void onStart(int type, String path);

    /**
     * 回调转码进度
     *
     * @param type int 资源类型
     * @param progress int 进度
     */
    void onProgress(int type, int progress);

    /**
     * 回调转码结束
     *
     * @param type int 资源类型
     * @param output String 输出文件路径
     */
    void onFinish(int type, String output);

    /**
     * 回调转码资源失败
     *
     * @param type int 资源类型
     * @param error int 错误码
     * @param message String 错误信息
     */
    void onError(int type, int error, String message);
}
