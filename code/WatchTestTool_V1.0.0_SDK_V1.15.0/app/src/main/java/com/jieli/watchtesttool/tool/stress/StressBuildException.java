package com.jieli.watchtesttool.tool.stress;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 压测任务构建异常
 * @since 2026/10/21
 */
public class StressBuildException extends Exception {

    private final int caseIndex;

    public StressBuildException(int caseIndex, String message) {
        super(message);
        this.caseIndex = caseIndex;
    }

    public StressBuildException(int caseIndex, String message, Throwable cause) {
        super(message, cause);
        this.caseIndex = caseIndex;
    }

    public int getCaseIndex() {
        return caseIndex;
    }
}
