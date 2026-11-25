package com.jieli.watchtesttool.ui.widget.dialog;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.jieli.watchtesttool.databinding.DialogWaitingBinding;

/**
 * 等待框
 *
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 */
public class WaitingDialog extends CommonDialog {

    public WaitingDialog() {
        this(new Builder());
    }

    private WaitingDialog(Builder builder) {
        super(builder);
    }

    @Override
    public View createView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        DialogWaitingBinding binding = DialogWaitingBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    public static class Builder extends CommonDialog.Builder {

        public Builder() {
            setWidthRate(0f);
            setHeightRate(0f);
            setCancelable(false);
        }

        @Override
        public WaitingDialog build() {
            return new WaitingDialog(this);
        }
    }
}
