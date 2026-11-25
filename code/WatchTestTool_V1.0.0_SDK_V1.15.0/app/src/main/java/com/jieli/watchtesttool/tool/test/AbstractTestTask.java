package com.jieli.watchtesttool.tool.test;

import com.jieli.jl_rcsp.util.JL_Log;

/**
 * @author : chensenhua
 * @e-mail : chensenhua@zh-jieli.com
 * @date : 4/23/21
 * @desc 通用task处理抽象类：责任链实现和log处理
 */
public abstract class AbstractTestTask implements ITestTask {
    protected String tag = getClass().getSimpleName();

    private INextTask nextTask;
    private OnTestLogCallback mLogCallback;
    private String testCase;

    @Override
    public void onTestLog(String msg) {
        JL_Log.d(tag,"onTestLog", "thread : " + Thread.currentThread().getName() + " " + msg);
        if (mLogCallback != null) {
            mLogCallback.onLog(msg);
        }
    }

    @Override
    public void setOnTestLogCallback(OnTestLogCallback callback) {
        mLogCallback = callback;
    }

    /**
     * 设置测试用例描述，用于测试报告。
     *
     * @param testCase 测试用例描述
     */
    public void setTestCase(String testCase) {
        this.testCase = testCase;
    }

    @Override
    public String getTestCase() {
        return null == testCase || testCase.isEmpty() ? getName() : testCase;
    }


    @Override
    public void next(TestError error) {
        onTestLog(error.msg);
        if (nextTask != null) nextTask.next(error);
    }

    @Override
    public void setINextTask(INextTask nextTask) {
        this.nextTask = nextTask;
    }
}
