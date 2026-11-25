package com.jieli.watchtesttool.ui.widget.dialog;

import android.annotation.SuppressLint;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.jieli.watchtesttool.R;
import com.jieli.watchtesttool.databinding.DialogResultBinding;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 结果弹窗
 * @since 2021/3/17
 */
public class ResultDialog extends CommonDialog {
    private DialogResultBinding mBinding;
    private OnResultListener<Boolean> mOnResultListener;

    public ResultDialog() {
        this(new Builder());
    }

    private ResultDialog(Builder builder) {
        super(builder);
    }

    @Override
    public View createView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        mBinding = DialogResultBinding.inflate(inflater, container, false);
        mBinding.tvResultBtn.setOnClickListener(v -> {
            if (mOnResultListener != null) mOnResultListener.onResult(this, getBuilder().isOk());
        });
        return mBinding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        Builder builder = getBuilder();
        if (builder.getImgId() == 0 && (null == builder.getResult() || builder.getResult().isEmpty())) {
            //进程恢复后没有可展示的内容
            dismiss();
            return;
        }
        updateView(builder);
    }

    @Override
    public Builder getBuilder() {
        return (Builder) super.getBuilder();
    }

    @SuppressLint("UseCompatLoadingForColorStateLists")
    public void updateView(Builder builder) {
        if (null == builder || isDetached() || !isAdded()) return;
        if (builder.getImgId() != 0) {
            mBinding.ivResultImg.setImageResource(builder.getImgId());
        }
        mBinding.tvResult.setText(builder.getResult());
        if (builder.getResultColor() != 0) {
            mBinding.tvResult.setTextColor(getResources().getColor(builder.getResultColor()));
        }
        mBinding.tvResultBtn.setText(builder.getBtnText());
        if (builder.getBtnTextColor() != 0) {
            mBinding.tvResultBtn.setTextColor(getResources().getColorStateList(builder.getBtnTextColor()));
        }
    }

    public void setOnResultListener(OnResultListener<Boolean> listener) {
        this.mOnResultListener = listener;
    }

    public static class Builder extends CommonDialog.Builder {
        private boolean cancel;

        private boolean isOk;
        private int imgId;
        private String result;
        private int resultColor;
        private String btnText;
        private int btnTextColor;

        public Builder() {
            setGravity(Gravity.BOTTOM);
            setWidthRate(1f);
            setCancelable(false);
        }

        public ResultDialog create() {
            return build();
        }

        public boolean isCancel() {
            return cancel;
        }

        public Builder setCancel(boolean cancel) {
            this.cancel = cancel;
            setCancelable(cancel);
            return this;
        }

        public boolean isOk() {
            return isOk;
        }

        public Builder setOk(boolean ok) {
            isOk = ok;
            return this;
        }

        public int getImgId() {
            return imgId;
        }

        public Builder setImgId(int imgId) {
            this.imgId = imgId;
            return this;
        }

        public String getResult() {
            return result;
        }

        public Builder setResult(String result) {
            this.result = result;
            return this;
        }

        public int getResultColor() {
            return resultColor;
        }

        public Builder setResultColor(int resultColor) {
            this.resultColor = resultColor;
            return this;
        }

        public String getBtnText() {
            return btnText;
        }

        public Builder setBtnText(String btnText) {
            this.btnText = btnText;
            return this;
        }

        public int getBtnTextColor() {
            return btnTextColor;
        }

        public Builder setBtnTextColor(int btnTextColor) {
            this.btnTextColor = btnTextColor;
            return this;
        }

        @Override
        public ResultDialog build() {
            return new ResultDialog(this);
        }
    }
}
