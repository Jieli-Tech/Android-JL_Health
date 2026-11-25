package com.jieli.watchtesttool.ui.widget.dialog;

import android.annotation.SuppressLint;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.ViewModelProvider;

import com.jieli.jl_rcsp.constant.StateCode;
import com.jieli.jl_rcsp.util.JL_Log;
import com.jieli.watchtesttool.R;
import com.jieli.watchtesttool.data.bean.SettingItem;
import com.jieli.watchtesttool.data.db.message.MessageEntity;
import com.jieli.watchtesttool.databinding.DialogAddMessageBinding;
import com.jieli.watchtesttool.tool.bluetooth.BluetoothViewModel;
import com.jieli.watchtesttool.util.MessageUtil;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 添加信息对话框
 * @since 2023/1/31
 */
public class AddMessageDialog extends CommonDialog {

    private final OnResultListener<MessageEntity> mListener;
    private DialogAddMessageBinding mBinding;
    private BluetoothViewModel mViewModel;

    public AddMessageDialog() {
        this(new Builder());
    }

    private AddMessageDialog(Builder builder) {
        super(builder);
        mListener = builder.listener;
    }

    @Override
    public View createView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        mBinding = DialogAddMessageBinding.inflate(inflater, container, false);
        return mBinding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        if (null == mListener) {
            //进程恢复后没有回调，直接关闭
            dismiss();
            return;
        }
        mViewModel = new ViewModelProvider(this).get(BluetoothViewModel.class);
        if (!mViewModel.isConnected()) {
            dismiss();
            return;
        }
        initUI();
        addObserver();
    }


    private void initUI() {
        List<SettingItem> list = new ArrayList<>();
        for (int i = 1; i < 5; ++i) {
            list.add(new SettingItem(i, MessageUtil.getAppName(requireContext(), i)));
        }
        SettingAdapter adapter = new SettingAdapter(requireContext(), list);
        mBinding.spAppName.setAdapter(adapter);
        mBinding.spAppName.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                SettingAdapter adapter = (SettingAdapter) parent.getAdapter();
                SettingItem item = adapter.getItem(position);
                if (null == item) return;
                adapter.updateSelectedId(item.getId());
                mBinding.spAppName.setSelection(position);
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {

            }
        });
        mBinding.btnCancel.setOnClickListener(v -> dismiss());
        mBinding.btnConfirm.setOnClickListener(v -> confirmResult());

        mBinding.etMessageTime.setHint(String.format(Locale.getDefault(), "%s: 2022-12-15 12:08:36", getString(R.string.hint_time_format)));
    }

    private void addObserver() {
        mViewModel.mConnectionDataMLD.observe(getViewLifecycleOwner(), connection -> {
            if (connection.getStatus() != StateCode.CONNECTION_OK) {
                dismiss();
            }
        });
    }

    private void confirmResult() {
        if (null == mViewModel.getConnectedDevice()) return;
        String title = mBinding.etMessageTitle.getText().toString().trim();
        if (TextUtils.isEmpty(title)) {
            mBinding.etMessageTitle.setError(getString(R.string.input_data_err));
            return;
        }
        long time = convertToTime(mBinding.etMessageTime.getText().toString());
        if (time == 0) {
            mBinding.etMessageTime.setText("");
            mBinding.etMessageTime.setError(getString(R.string.input_correct_format));
            return;
        }
        String content = mBinding.etMessageContent.getText().toString().trim();
        if (TextUtils.isEmpty(content)) {
            mBinding.etMessageContent.setError(getString(R.string.input_data_err));
            return;
        }
        int flag = ((SettingItem) mBinding.spAppName.getSelectedItem()).getId();
        MessageEntity message = new MessageEntity();
        message.setMac(mViewModel.getConnectedDevice().getAddress());
        message.setFlag(flag);
        message.setPackageName(MessageUtil.getPackageName(flag));
        message.setTitle(title);
        message.setContent(content);
        message.setUpdateTime(time);
        if (null != mListener) {
            mListener.onResult(this, message);
        }
    }

    private long convertToTime(String text) {
        JL_Log.d(tag, "convertToTime >> " + text);
        if (TextUtils.isEmpty(text)) return Calendar.getInstance().getTimeInMillis();
        long time = 0;
        @SuppressLint("SimpleDateFormat") final SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
        try {
            Date date = dateFormat.parse(text);
            if (null != date) time = date.getTime();
        } catch (Exception e) {
            e.printStackTrace();
            JL_Log.e(tag, "convertToTime >> " + e.getMessage());
        }
        return time;
    }

    public static class Builder extends CommonDialog.Builder {
        private OnResultListener<MessageEntity> listener;

        public Builder() {
            setCancelable(false);
        }

        public Builder setListener(OnResultListener<MessageEntity> listener) {
            this.listener = listener;
            return this;
        }

        @Override
        public AddMessageDialog build() {
            return new AddMessageDialog(this);
        }
    }
}
