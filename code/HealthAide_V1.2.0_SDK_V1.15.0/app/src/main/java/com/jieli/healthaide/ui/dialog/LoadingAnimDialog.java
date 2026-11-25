package com.jieli.healthaide.ui.dialog;

import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.bumptech.glide.Glide;
import com.jieli.healthaide.R;
import com.jieli.healthaide.databinding.DialogLoadingAnimBinding;

/**
 * LoadingAnimDialog
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/3/10
 * note: 加载动画弹窗
 */
public class LoadingAnimDialog extends CommonDialog {

    private DialogLoadingAnimBinding binding;

    private LoadingAnimDialog(@NonNull Builder builder) {
        super(builder);
    }

    @Override
    public View createView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = DialogLoadingAnimBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        initUI();
    }

    private void initUI() {
        Glide.with(requireActivity())
                .load(R.drawable.anim_loading)
                .into(binding.ivAnim);

        if (!(mBuilder instanceof Builder)) return;
        Builder builder = (Builder) mBuilder;
        String content = builder.getContentStyle().text;
        updateUI(content);
    }

    public void updateUI(String content) {
        if (TextUtils.isEmpty(content)) {
            content = getString(R.string.tips_waiting);
        }
        binding.tvContent.setText(content);
    }

    public static class Builder extends CommonDialog.Builder {

        /**
         * 内容样式
         */
        @NonNull
        private TextStyle contentStyle;

        public Builder() {
            setCancelable(false).setWidthRate(0);
            contentStyle = new TextStyle();
        }

        public Builder setContentStyle(@NonNull TextStyle style) {
            this.contentStyle = style;
            return this;
        }

        public Builder setContent(String text) {
            return setContent(text, 0, false);
        }

        public Builder setContent(String text, int color, boolean isBold) {
            contentStyle.setText(text)
                    .setColor(color)
                    .setBold(isBold);
            return this;
        }

        @NonNull
        public TextStyle getContentStyle() {
            return contentStyle;
        }

        @Override
        public LoadingAnimDialog build() {
            return new LoadingAnimDialog(this);
        }
    }
}
