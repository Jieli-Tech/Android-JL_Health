package com.jieli.watchtesttool.ui.test;

import android.view.View;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.chad.library.adapter.base.BaseQuickAdapter;
import com.chad.library.adapter.base.viewholder.BaseViewHolder;
import com.jieli.watchtesttool.R;
import com.jieli.watchtesttool.tool.stress.StressCaseResult;
import com.jieli.watchtesttool.tool.stress.StressCaseStatus;

import org.jetbrains.annotations.NotNull;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 压测结果列表适配器
 * @since 2026/10/21
 */
public class StressCaseResultAdapter extends BaseQuickAdapter<StressCaseResult, BaseViewHolder> {

    public StressCaseResultAdapter() {
        super(R.layout.item_stress_case_result);
    }

    @Override
    protected void convert(@NotNull BaseViewHolder holder, StressCaseResult item) {
        if (null == item) return;
        holder.setText(R.id.tv_case_name, item.getSpec().getName());
        holder.setText(R.id.tv_case_progress, getContext().getString(R.string.stress_test_case_progress,
                item.getCompletedCount(), item.getTargetCount()));
        TextView statusView = holder.getView(R.id.tv_case_status);
        statusView.setText(getStatusText(item.getStatus()));
        statusView.setTextColor(getStatusColor(item.getStatus()));
        TextView messageView = holder.getView(R.id.tv_case_message);
        String message = item.getMessage();
        if (null == message || message.isEmpty() || item.getStatus() == StressCaseStatus.SUCCESS) {
            messageView.setVisibility(View.GONE);
        } else {
            messageView.setVisibility(View.VISIBLE);
            messageView.setText(message);
        }
    }

    private String getStatusText(StressCaseStatus status) {
        switch (status) {
            case SUCCESS:
                return getContext().getString(R.string.stress_test_case_status_success);
            case FAILED:
                return getContext().getString(R.string.stress_test_case_status_failed);
            case CANCELED:
                return getContext().getString(R.string.stress_test_case_status_canceled);
            case SKIPPED:
                return getContext().getString(R.string.stress_test_case_status_skipped);
            case RUNNING:
                return getContext().getString(R.string.stress_test_case_status_running);
            default:
                return getContext().getString(R.string.stress_test_case_status_pending);
        }
    }

    private int getStatusColor(StressCaseStatus status) {
        switch (status) {
            case SUCCESS:
                return ContextCompat.getColor(getContext(), R.color.auxiliary_success);
            case FAILED:
                return ContextCompat.getColor(getContext(), R.color.auxiliary_error);
            case CANCELED:
                return ContextCompat.getColor(getContext(), R.color.auxiliary_warn);
            case RUNNING:
                return ContextCompat.getColor(getContext(), R.color.blue_398BFF);
            default:
                return ContextCompat.getColor(getContext(), R.color.gray_9A9A9A);
        }
    }
}
