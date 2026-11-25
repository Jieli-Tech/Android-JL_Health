package com.jieli.watchtesttool.ui.widget.dialog;

import android.graphics.Typeface;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.jieli.watchtesttool.R;
import com.jieli.watchtesttool.databinding.DialogTipsBinding;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 通用提示弹窗
 * @since 2026/10/20
 */
public class TipsDialog extends CommonDialog {
    private DialogTipsBinding mBinding;

    public TipsDialog() {
        this(new Builder());
    }

    private TipsDialog(Builder builder) {
        super(builder);
    }

    @Override
    public View createView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        mBinding = DialogTipsBinding.inflate(inflater, container, false);
        return mBinding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        Builder builder = getBuilder();
        if (null == builder.titleStyle && null == builder.contentStyle
                && null == builder.cancelBtnStyle && null == builder.sureBtnStyle) {
            //进程恢复后没有可展示的内容
            dismiss();
            return;
        }
        refreshUI();
    }

    public void refreshUI() {
        Builder builder = getBuilder();
        boolean hasTitle = null != builder.titleStyle;
        mBinding.tvTitle.setVisibility(hasTitle ? View.VISIBLE : View.GONE);
        if (hasTitle) {
            applyTextStyle(mBinding.tvTitle, builder.titleStyle, R.color.text_important_color, 18);
        }

        boolean hasContent = null != builder.contentStyle;
        mBinding.tvContent.setVisibility(hasContent ? View.VISIBLE : View.GONE);
        if (hasContent) {
            applyTextStyle(mBinding.tvContent, builder.contentStyle, R.color.black_99000000, 16);
        }

        boolean hasCancel = null != builder.cancelBtnStyle;
        boolean hasSure = null != builder.sureBtnStyle;
        mBinding.btnCancel.setVisibility(hasCancel ? View.VISIBLE : View.GONE);
        mBinding.btnSure.setVisibility(hasSure ? View.VISIBLE : View.GONE);
        if (hasCancel) {
            applyButtonStyle(mBinding.btnCancel, builder.cancelBtnStyle, getString(R.string.cancel), R.color.black_66000000, builder.data);
        }
        if (hasSure) {
            applyButtonStyle(mBinding.btnSure, builder.sureBtnStyle, getString(R.string.sure), R.color.blue_398BFF, builder.data);
        }

        if (hasCancel && hasSure) {
            mBinding.viewHorizontalLine.setVisibility(View.VISIBLE);
            mBinding.viewLine.setVisibility(View.VISIBLE);
        } else if (!hasCancel && !hasSure) {
            mBinding.viewHorizontalLine.setVisibility(View.GONE);
            mBinding.viewLine.setVisibility(View.GONE);
        } else {
            mBinding.viewHorizontalLine.setVisibility(View.VISIBLE);
            mBinding.viewLine.setVisibility(View.GONE);
        }
    }

    @Override
    public Builder getBuilder() {
        return (Builder) super.getBuilder();
    }

    private void applyTextStyle(TextView textView, TextStyle style, int defaultColor, float defaultSize) {
        if (null == style) return;
        textView.setText(style.text);
        textView.setTextColor(ContextCompat.getColor(requireContext(), style.color == 0 ? defaultColor : style.color));
        textView.setTextSize(style.size == 0 ? defaultSize : style.size);
        textView.setTypeface(style.isBold ? Typeface.DEFAULT_BOLD : Typeface.defaultFromStyle(Typeface.NORMAL));
        textView.setGravity(style.gravity);
        textView.setCompoundDrawablesRelativeWithIntrinsicBounds(0, style.topDrawableRes, 0, 0);
        if (null != style.onClick) {
            textView.setOnClickListener(v -> style.onClick.onClick(TipsDialog.this, v, getBuilder().data));
        }
    }

    private void applyButtonStyle(TextView textView, ButtonStyle style, String defaultText, int defaultColor, Object data) {
        if (null == style) return;
        applyTextStyle(textView, style, defaultColor, 18);
        if (style.text == null || style.text.isEmpty()) {
            textView.setText(defaultText);
        }
        if (null != style.onClick) {
            textView.setOnClickListener(v -> style.onClick.onClick(TipsDialog.this, v, data));
        }
    }

    public static class Builder extends CommonDialog.Builder {
        public TextStyle titleStyle;
        public TextStyle contentStyle;
        public ButtonStyle cancelBtnStyle;
        public ButtonStyle sureBtnStyle;
        public Object data;

        public Builder() {
            setWidthRate(0.9f);
        }

        public Builder title(String text) {
            if (null == titleStyle) {
                titleStyle = new TextStyle();
            }
            titleStyle.text = text;
            titleStyle.isBold = true;
            return this;
        }

        public Builder content(String text) {
            return content(text, true, 0);
        }

        public Builder content(String text, boolean isBold) {
            return content(text, isBold, 0);
        }

        public Builder content(String text, boolean isBold, int topDrawableRes) {
            if (null == contentStyle) {
                contentStyle = new TextStyle();
            }
            contentStyle.text = text;
            contentStyle.isBold = isBold;
            contentStyle.topDrawableRes = topDrawableRes;
            return this;
        }

        public Builder cancelBtn(String text, OnViewClick listener) {
            if (null == cancelBtnStyle) {
                cancelBtnStyle = new ButtonStyle();
            }
            cancelBtnStyle.text = text;
            cancelBtnStyle.isBold = true;
            cancelBtnStyle.onClick = listener;
            return this;
        }

        public Builder cancelBtn(OnViewClick listener) {
            return cancelBtn("", listener);
        }

        public Builder confirmBtn(String text, OnViewClick listener) {
            if (null == sureBtnStyle) {
                sureBtnStyle = new ButtonStyle();
            }
            sureBtnStyle.text = text;
            sureBtnStyle.isBold = true;
            sureBtnStyle.onClick = listener;
            return this;
        }

        public Builder confirmBtn(OnViewClick listener) {
            return confirmBtn("", listener);
        }

        public Builder extraData(Object data) {
            this.data = data;
            return this;
        }

        @Override
        public TipsDialog build() {
            return new TipsDialog(this);
        }
    }
}
