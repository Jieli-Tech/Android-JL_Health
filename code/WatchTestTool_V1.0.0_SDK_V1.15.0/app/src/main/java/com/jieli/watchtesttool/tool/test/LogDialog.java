package com.jieli.watchtesttool.tool.test;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.jieli.component.utils.ToastUtil;
import com.jieli.watchtesttool.R;
import com.jieli.watchtesttool.ui.widget.dialog.CommonDialog;

import java.util.Locale;

/**
 * @author : chensenhua
 * @e-mail : chensenhua@zh-jieli.com
 * @date : 4/29/21
 * @desc :
 */
public class LogDialog extends CommonDialog implements OnTaskChangeCallback, OnTestLogCallback, INextTask {

    private TextView tvTaskName;
    private TextView tvTaskCount;
    private Button btnTaskCancel;

    private ITestTask task;
    private int taskIndex = 1;
    private int size = 1;

    private INextTask nextTask;
    private boolean isTaskFinished;

    private final View.OnClickListener mCancelClickListener;
    private final Handler uiHandler = new Handler(Looper.getMainLooper());

    public LogDialog() {
        this(new Builder(null, null));
    }

    public LogDialog(@NonNull ITestTask task, View.OnClickListener cancelClickListener) {
        this(new Builder(task, cancelClickListener));
    }

    private LogDialog(Builder builder) {
        super(builder);
        this.task = builder.task;
        this.mCancelClickListener = builder.cancelClickListener;
        if (null != task) {
            task.setOnTestLogCallback(this);
            task.setINextTask(this);
            if (task instanceof TestTaskQueue) {
                TestTaskQueue queue = (TestTaskQueue) task;
                setSize(queue.size());
                queue.setOnTaskChangeCallback(this);
            }
        }
    }

    /**
     * 设置任务结束后的回调。
     * 对话框自身需要通过 {@link ITestTask#setINextTask(INextTask)} 感知任务结束，
     * 所以调用方不能再直接调用该方法，否则会覆盖掉对话框的回调，导致对话框无法关闭。
     *
     * @param nextTask 任务结束后的回调，可为null
     */
    public void setNextTask(INextTask nextTask) {
        this.nextTask = nextTask;
    }

    @Override
    public View createView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.dialog_log, container, false);
        tvTaskName = view.findViewById(R.id.tv_log_task);
        tvTaskCount = view.findViewById(R.id.tv_log_task_pos);
        btnTaskCancel = view.findViewById(R.id.btn_cancel_test);
        btnTaskCancel.setOnClickListener(v -> {
            if (isTaskFinished) {
                //任务已结束，按钮变成关闭对话框
                dismiss();
            } else if (mCancelClickListener != null) {
                mCancelClickListener.onClick(v);
            }
        });
        return view;
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        if (getDialog() == null || getDialog().getWindow() == null) return;
        getDialog().getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (null == task) {
            //进程恢复后没有可展示的任务
            dismiss();
            return;
        }
        if (isTaskFinished) {
            //任务在对话框显示之前就已经结束了，直接按结束状态刷新
            showTaskFinished();
        } else {
            btnTaskCancel.setVisibility(View.VISIBLE);
        }
        updateTask(task);
    }

    @Override
    public void onDestroyView() {
        if (getDialog() != null && getDialog().getWindow() != null) {
            getDialog().getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
        super.onDestroyView();
        if (!isTaskFinished && null != task) {
            //对话框被销毁时任务还没结束，此时不能再恢复任务的回调，否则会覆盖调用方已有的回调
            this.task.setINextTask(null);
            this.task.setOnTestLogCallback(null);
        }
        uiHandler.removeCallbacksAndMessages(null);
    }

    @Override
    public void onTaskChange(ITestTask task, int index) {
        this.task = task;
        this.taskIndex = index + 1;
        uiHandler.post(() -> updateTask(this.task));
    }

    @Override
    public void onLog(String log) {
        uiHandler.post(() -> {
            if (isDetached() || !isAdded() || getView() == null) return;
            TextView textView = getView().findViewById(R.id.tv_log_msg);
            textView.setText(log);
        });
    }

    @Override
    public void next(TestError error) {
        uiHandler.post(() -> {
            isTaskFinished = true;
            //对话框可能还没显示或者已经被销毁，此时只记录结束状态，等onViewCreated刷新UI
            if (isAdded() && !isDetached() && getView() != null) {
                showTaskFinished();
            }
            ToastUtil.showToastShort(error.msg);
            if (nextTask != null) {
                nextTask.next(error);
            }
        });
    }

    /**
     * 任务已结束，按钮变成关闭对话框，并允许返回键/点击外部关闭
     */
    private void showTaskFinished() {
        if (btnTaskCancel != null) {
            btnTaskCancel.setText(R.string.close);
            btnTaskCancel.setVisibility(View.VISIBLE);
        }
        setCancelable(true);
        if (getDialog() != null) {
            getDialog().setCanceledOnTouchOutside(true);
        }
    }

    private void setSize(int size) {
        this.size = size;
    }

    private void updateTask(ITestTask task) {
        if (null == task || isDetached() || !isAdded()) return;
        tvTaskName.setText(task.getName());
        String text = String.format(Locale.getDefault(), "(%d/%d)", taskIndex, size);
        tvTaskCount.setText(text);
    }

    public static class Builder extends CommonDialog.Builder {
        private final ITestTask task;
        private final View.OnClickListener cancelClickListener;

        public Builder(ITestTask task, View.OnClickListener cancelClickListener) {
            this.task = task;
            this.cancelClickListener = cancelClickListener;
            setWidthRate(0.9f);
            setCancelable(false);
        }

        @Override
        public LogDialog build() {
            return new LogDialog(this);
        }
    }
}
