package com.jieli.watchtesttool.ui.widget.dialog;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.jieli.component.utils.ToastUtil;
import com.jieli.watchtesttool.R;
import com.jieli.watchtesttool.databinding.DialogInputBinding;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 输入对话框
 * @since 2023/10/12
 */
public class InputDialog extends CommonDialog {
    private DialogInputBinding mBinding;
    /**
     * 防止在 TextWatcher 中 setText 触发递归调用
     */
    private boolean isUpdatingText;

    private InputDialog(Builder builder) {
        super(builder);
    }

    public InputDialog() {
        this(new Builder());
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        Builder builder = (Builder) mBuilder;
        if (null == builder.getTitle()) {
            //进程恢复后没有可展示的内容
            dismiss();
            return;
        }
        if (builder.getInputType() != 0) {
            mBinding.etContent.setInputType(builder.getInputType());
        }
        mBinding.etContent.setHint(null == builder.getHint() ? "" : builder.getHint());
        mBinding.etContent.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {

            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (isUpdatingText) return;
                String text = s.toString();
                int limitSize = getBuilder().limitSize;
                if (limitSize <= 0) {
                    mBinding.tvDesc.setText("");
                    return;
                }
                final int textSize = text.getBytes(StandardCharsets.UTF_8).length;
                if (textSize > limitSize) {
                    String limitedText = limitText(text, limitSize);
                    isUpdatingText = true;
                    try {
                        mBinding.etContent.setText(limitedText);
                        mBinding.etContent.setSelection(limitedText.length());
                    } finally {
                        isUpdatingText = false;
                    }
                    mBinding.tvDesc.setText(String.format(Locale.ENGLISH, "%s[%d]",
                            getString(R.string.input_over_limit), limitSize));
                } else {
                    mBinding.tvDesc.setText(String.format(Locale.ENGLISH, "%s[%d]",
                            getString(R.string.left_input_count), (limitSize - textSize)));
                }
            }

            @Override
            public void afterTextChanged(Editable s) {

            }
        });
        if (!TextUtils.isEmpty(builder.getText())) {
            mBinding.etContent.setText(builder.getText());
            mBinding.etContent.setSelection(0, mBinding.etContent.getText().length());
        }
        updateUI();
    }

    @Override
    public View createView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        mBinding = DialogInputBinding.inflate(inflater, container, false);
        return mBinding.getRoot();
    }

    /**
     * 按 UTF-8 字节数截断文本，避免直接使用字符下标导致多字节字符被截断。
     */
    private String limitText(String text, int limitBytes) {
        StringBuilder builder = new StringBuilder();
        int bytes = 0;
        for (int i = 0; i < text.length(); ) {
            int codePoint = text.codePointAt(i);
            String charText = new String(Character.toChars(codePoint));
            int charBytes = charText.getBytes(StandardCharsets.UTF_8).length;
            if (bytes + charBytes > limitBytes) break;
            builder.append(charText);
            bytes += charBytes;
            i += Character.charCount(codePoint);
        }
        return builder.toString();
    }

    public void updateUI() {
        final Builder builder = getBuilder();
        mBinding.tvTitle.setText(builder.title);
        mBinding.btnCancel.setOnClickListener(v -> {
            if (builder.cancelClick != null) {
                builder.cancelClick.onClick(InputDialog.this, v, null);
            }
            dismiss();
        });
        if (null != builder.confirmClick) {
            mBinding.btnConfirm.setOnClickListener(v -> {
                final String content = mBinding.etContent.getText().toString();
                if (TextUtils.isEmpty(content)) {
                    ToastUtil.showToastShort(getString(R.string.input_content));
                    return;
                }
                builder.confirmClick.onClick(InputDialog.this, v, content);
                dismiss();
            });
        }
    }

    @Override
    public Builder getBuilder() {
        return (Builder) super.getBuilder();
    }

    public static class Builder extends CommonDialog.Builder {
        private String title;
        private String hint;
        private String text;
        private int inputType;
        private int limitSize;
        private OnViewClick cancelClick;
        private OnViewClick confirmClick;

        public String getTitle() {
            return title;
        }

        public Builder setTitle(String title) {
            this.title = title;
            return this;
        }

        public String getHint() {
            return hint;
        }

        public Builder setHint(String hint) {
            this.hint = hint;
            return this;
        }

        public String getText() {
            return text;
        }

        public Builder setText(String text) {
            this.text = text;
            return this;
        }

        public int getInputType() {
            return inputType;
        }

        public Builder setInputType(int inputType) {
            this.inputType = inputType;
            return this;
        }

        public int getLimitSize() {
            return limitSize;
        }

        public Builder setLimitSize(int limitSize) {
            this.limitSize = limitSize;
            return this;
        }

        public OnViewClick getCancelClick() {
            return cancelClick;
        }

        public Builder setCancelClick(OnViewClick cancelClick) {
            this.cancelClick = cancelClick;
            return this;
        }

        public OnViewClick getConfirmClick() {
            return confirmClick;
        }

        public Builder setConfirmClick(OnViewClick confirmClick) {
            this.confirmClick = confirmClick;
            return this;
        }

        @Override
        public InputDialog build() {
            return new InputDialog(this);
        }
    }
}
