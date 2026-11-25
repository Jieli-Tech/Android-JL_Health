package com.jieli.watchtesttool.tool.stress;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 压测用例状态
 * @since 2026/10/21
 */
public enum StressCaseStatus {
    /**
     * 未开始
     */
    PENDING,
    /**
     * 测试中
     */
    RUNNING,
    /**
     * 测试成功
     */
    SUCCESS,
    /**
     * 测试失败
     */
    FAILED,
    /**
     * 用户取消
     */
    CANCELED,
    /**
     * 未执行（前面的用例失败导致）
     */
    SKIPPED
}
