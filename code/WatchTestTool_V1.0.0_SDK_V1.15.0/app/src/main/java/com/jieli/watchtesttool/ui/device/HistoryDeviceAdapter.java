package com.jieli.watchtesttool.ui.device;

import android.annotation.SuppressLint;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.chad.library.adapter.base.BaseQuickAdapter;
import com.chad.library.adapter.base.viewholder.BaseViewHolder;
import com.jieli.jl_rcsp.constant.StateCode;
import com.jieli.watchtesttool.R;
import com.jieli.watchtesttool.data.bean.HistoryDevice;

import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 历史设备适配器
 * @since 2026/10/20
 */
public class HistoryDeviceAdapter extends BaseQuickAdapter<HistoryDevice, BaseViewHolder> {

    public HistoryDeviceAdapter() {
        super(R.layout.item_history_device);
        addChildClickViewIds(R.id.iv_history_delete);
    }

    @SuppressLint("NotifyDataSetChanged")
    @Override
    protected void convert(@NotNull BaseViewHolder holder, HistoryDevice item) {
        if (null == item) return;
        holder.setText(R.id.tv_history_name, item.getDisplayName());
        holder.setText(R.id.tv_history_address, item.getAddress());

        TextView tvStatus = holder.getView(R.id.tv_history_status);
        int status = item.getConnection();
        if (status == StateCode.CONNECTION_OK) {
            tvStatus.setText(R.string.bt_status_connected);
            tvStatus.setTextColor(ContextCompat.getColor(getContext(), R.color.blue_398BFF));
        } else if (status == StateCode.CONNECTION_CONNECTING) {
            tvStatus.setText(R.string.bt_status_connecting);
            tvStatus.setTextColor(ContextCompat.getColor(getContext(), R.color.auxiliary_warn));
        } else {
            boolean nearby = item.isNearby();
            tvStatus.setText(nearby ? R.string.bt_status_disconnected_nearby
                    : R.string.bt_status_disconnected_not_nearby);
            tvStatus.setTextColor(ContextCompat.getColor(getContext(),
                    nearby ? R.color.auxiliary_warn : R.color.gray_9A9A9A));
        }

        View line = holder.getView(R.id.view_history_line);
        line.setVisibility(getItemPosition(item) == getData().size() - 1 ? View.INVISIBLE : View.VISIBLE);
    }

    public HistoryDevice getItemByAddress(String address) {
        if (null == address) return null;
        List<HistoryDevice> list = getData();
        for (HistoryDevice item : list) {
            if (item.isMatchAddress(address)) {
                return item;
            }
        }
        return null;
    }

    public void updateConnection(String address, int status) {
        HistoryDevice item = getItemByAddress(address);
        if (null == item) return;
        item.setConnection(status);
        notifyItemChanged(getItemPosition(item));
    }
}
