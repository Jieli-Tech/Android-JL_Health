package com.jieli.watchtesttool.data.bean;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 一次性事件包装，避免LiveData重放
 * @since 2026/10/20
 */
public class Event<T> {
    private final T content;
    private boolean handled;

    public Event(T content) {
        this.content = content;
    }

    /**
     * 获取未消费的内容，并标记为已消费
     *
     * @return 内容，已消费过返回null
     */
    public T getContentIfNotHandled() {
        if (handled) return null;
        handled = true;
        return content;
    }

    public T peek() {
        return content;
    }
}
