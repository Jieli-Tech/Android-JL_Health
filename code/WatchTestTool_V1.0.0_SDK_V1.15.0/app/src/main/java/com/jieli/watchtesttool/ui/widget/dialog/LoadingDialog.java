package com.jieli.watchtesttool.ui.widget.dialog;

import android.graphics.Typeface;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.jieli.watchtesttool.R;
import com.jieli.watchtesttool.databinding.DialogLoadingBinding;

/**
 * LoadingDialog
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/5/29 11:13
 * note: 等待框
 */
public class LoadingDialog extends CommonDialog {

    private DialogLoadingBinding binding;

    private LoadingDialog(Builder builder) {
        super(builder);
    }

    public LoadingDialog() {
        this(new Builder());
    }

    @Override
    public View createView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = DialogLoadingBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        updateUI();
    }

    public void updateUI() {
        if (!isAdded() || isDetached()) return;
        if (!(mBuilder instanceof Builder)) return;
        Builder builder = (Builder) mBuilder;
        if (builder.loadingColor != 0) {
            binding.aivLoading.setIndicatorColor(ContextCompat.getColor(requireContext(), builder.loadingColor));
        }
        binding.aivLoading.show();
        TextStyle textStyle = builder.textStyle;
        if (null == textStyle) {
            binding.tvText.setVisibility(View.GONE);
        } else {
            binding.tvText.setVisibility(View.VISIBLE);
            binding.tvText.setText(textStyle.text);
            binding.tvText.setTextColor(ContextCompat.getColor(requireContext(), textStyle.color == 0 ? R.color.white_FFFFFFFF : textStyle.color));
            binding.tvText.setTextSize(textStyle.size == 0 ? 14 : textStyle.size);
            binding.tvText.setTypeface(textStyle.isBold ? Typeface.DEFAULT_BOLD : Typeface.defaultFromStyle(Typeface.NORMAL));
            binding.tvText.setGravity(textStyle.gravity);
            final OnViewClick onClick = textStyle.onClick;
            if (null != onClick) {
                binding.tvText.setOnClickListener(v -> onClick.onClick(LoadingDialog.this, v, null));
            }
        }
    }

    public static class Builder extends CommonDialog.Builder {
        public int loadingColor = 0;

        public CommonDialog.TextStyle textStyle;


        public Builder() {
            super();
            setWidthRate(0f);
        }

        public Builder text(String text) {
            if (null == textStyle) {
                textStyle = new CommonDialog.TextStyle();
            }
            textStyle.text = text;
            return this;
        }


        @Override
        public LoadingDialog build() {
            return new LoadingDialog(this);
        }
    }
}
