package com.jieli.healthaide.ui.device.adapter;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothDevice;
import android.text.TextUtils;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.constraintlayout.widget.ConstraintLayout;

import com.chad.library.adapter.base.BaseQuickAdapter;
import com.chad.library.adapter.base.viewholder.BaseViewHolder;
import com.jieli.bluetooth_connect.bean.history.HistoryRecord;
import com.jieli.component.utils.ValueUtil;
import com.jieli.healthaide.R;
import com.jieli.healthaide.ui.device.bean.DeviceHistoryRecord;
import com.jieli.healthaide.util.HealthUtil;
import com.jieli.jl_rcsp.constant.StateCode;
import com.jieli.jl_rcsp.model.device.settings.v0.DialExpandInfo;
import com.jieli.jl_rcsp.util.JL_Log;

import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 连接历史记录适配器
 * @since 2021/3/10
 */
public class DeviceHistoryAdapter extends BaseQuickAdapter<DeviceHistoryRecord, BaseViewHolder> {

    private final static String TAG = DeviceHistoryAdapter.class.getSimpleName();

    public DeviceHistoryAdapter() {
        super(R.layout.item_history_device);
    }

    @Override
    protected void convert(@NotNull BaseViewHolder viewHolder, DeviceHistoryRecord deviceHistoryRecord) {
        if (deviceHistoryRecord == null) return;
        viewHolder.setText(R.id.tv_item_history_device_name, deviceHistoryRecord.getHistoryRecord().getName());
        updateProductUI(viewHolder.getView(R.id.iv_item_history_device_img), viewHolder.getView(R.id.iv_display_dial), deviceHistoryRecord);
        TextView tvStatus = viewHolder.getView(R.id.tv_item_history_device_status);
        int status = deviceHistoryRecord.getStatus();
        int textId;
        int textColorId;
        switch (status) {
            case StateCode.CONNECTION_CONNECTING:
                textId = R.string.status_connecting;
                textColorId = R.color.text_important_color;
                break;
            case StateCode.CONNECTION_OK:
                textId = R.string.status_connected;
//                textColorId = R.color.auxiliary_state;
                textColorId = R.color.text_important_color;
                break;
            default:
                textId = R.string.status_disconnect;
                textColorId = R.color.gray_9E9E9E;
                break;
        }
        tvStatus.setText(textId);
        tvStatus.setTextColor(getContext().getResources().getColor(textColorId));
        TextView tvBattery = viewHolder.getView(R.id.tv_item_history_device_battery);
        TextView tvReconnect = viewHolder.getView(R.id.tv_item_history_device_reconnect);
        boolean isConnected = status == StateCode.CONNECTION_OK;
        tvBattery.setVisibility(isConnected ? View.VISIBLE : View.GONE);
        tvReconnect.setVisibility(status == StateCode.CONNECTION_DISCONNECT || status == StateCode.CONNECTION_FAILED ? View.VISIBLE : View.GONE);
        if (isConnected) {
            String value = getContext().getString(R.string.battery_format, deviceHistoryRecord.getBattery());
            tvBattery.setText(value);
        }
        addChildClickViewIds(R.id.tv_item_history_device_reconnect);
        bindViewClickListener(viewHolder, R.id.tv_item_history_device_reconnect);
    }

    public DeviceHistoryRecord getItemByDevice(BluetoothDevice device) {
        if (null == device) return null;
        List<DeviceHistoryRecord> historyRecordList = getData();
        if (historyRecordList.isEmpty()) return null;
        DeviceHistoryRecord target = null;
        String devAddress = device.getAddress();
        for (DeviceHistoryRecord historyRecord : historyRecordList) {
            JL_Log.i(TAG, "getItemByDevice", "history : " + historyRecord + ",\n" + devAddress);
            if (devAddress.equals(historyRecord.getHistoryRecord().getAddress())
                    || devAddress.equals(historyRecord.getHistoryRecord().getMappedAddress())
                    || devAddress.equals(historyRecord.getHistoryRecord().getUpdateAddress())) {
                target = historyRecord;
                break;
            }
        }
        return target;
    }

    public void updateItemDialUrl(BluetoothDevice device, String url) {
        DeviceHistoryRecord record = getItemByDevice(device);
        if (null == record) return;
        record.setProductUrl(url);
        notifyItemChanged(getItemPosition(record));
    }

    @SuppressLint("NotifyDataSetChanged")
    public void updateItemDialUrl(int uid, int pid, String url) {
        boolean isChange = false;
        for (DeviceHistoryRecord historyRecord : getData()) {
            HistoryRecord record = historyRecord.getHistoryRecord();
            if (uid == record.getUid() && pid == record.getPid()) {
                String cacheUrl = historyRecord.getProductUrl();
                if (!TextUtils.equals(cacheUrl, url)) {
                    historyRecord.setProductUrl(url);
                    isChange = true;
                }
            }
        }
        if (isChange) {
            notifyDataSetChanged();
        }
    }

    @SuppressLint("NotifyDataSetChanged")
    public void updateDialExpandInfo(BluetoothDevice device, DialExpandInfo dialExpandInfo) {
        DeviceHistoryRecord record = getItemByDevice(device);
        if (null == record) return;
        record.setDialExpandInfo(dialExpandInfo);
        notifyItemChanged(getItemPosition(record));
    }

    /**
     * 判断是否有对应的历史记录
     *
     * @param device 映射的蓝牙设备
     * @return 历史记录
     */
    public boolean checkHistoryDataIsChange(BluetoothDevice device, int connectWay) {
        DeviceHistoryRecord record = getItemByDevice(device);
        if (null == record) return false;
        return record.getHistoryRecord().getConnectType() != connectWay;
    }

    private void updateProductUI(@NotNull ImageView ivWatch, @NonNull ImageView ivDial, @NonNull DeviceHistoryRecord record) {
        DialExpandInfo dialExpandInfo = record.getDialExpandInfo();
        JL_Log.d(TAG, "updateProductUI", "record : " + record);
        boolean isCircular = null == dialExpandInfo || dialExpandInfo.isCircular();
        if (record.isConnected()) {
            ivDial.setVisibility(View.VISIBLE);
            ivWatch.setImageResource(isCircular ? R.drawable.bg_watch_round : R.drawable.bg_watch_rectangle);
            ConstraintLayout.LayoutParams lp = (ConstraintLayout.LayoutParams) ivDial.getLayoutParams();
            lp.width = ValueUtil.dp2px(getContext(), isCircular ? 74 : 62);
            lp.setMargins(0, 0, 0, isCircular ? 0 : ValueUtil.dp2px(getContext(), 8));
            ivDial.setLayoutParams(lp);
            HealthUtil.updateWatchImg(getContext(), ivDial, record.getProductUrl(), dialExpandInfo);
        } else {
            ivDial.setVisibility(View.GONE);
            ivWatch.setImageResource(isCircular ? R.drawable.ic_watch_big : R.drawable.ic_product_round_rectangle);
        }

        ivWatch.setAlpha(record.isConnected() ? 1.0f : 0.5f);
        ivDial.setAlpha(record.isConnected() ? 1.0f : 0.5f);
    }
}
