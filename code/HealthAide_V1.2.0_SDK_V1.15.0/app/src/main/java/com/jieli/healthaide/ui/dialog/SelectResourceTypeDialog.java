package com.jieli.healthaide.ui.dialog;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.jieli.healthaide.R;
import com.jieli.healthaide.databinding.DialogSelectResourceTypeBinding;
import com.jieli.healthaide.databinding.ItemResourceTypeBinding;
import com.jieli.healthaide.tool.customdial.model.CustomDialInfo;
import com.jieli.healthaide.util.UIHelper;

/**
 * SelectResourceTypeDialog
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/2/6
 * note: 选择资源类型弹窗
 */
public class SelectResourceTypeDialog extends CommonDialog {

    private DialogSelectResourceTypeBinding binding;

    private SelectResourceTypeDialog(@NonNull Builder builder) {
        super(builder);
    }

    @Override
    public View createView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = DialogSelectResourceTypeBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        initUI();
    }

    private void initUI() {
        if (!(mBuilder instanceof Builder)) return;
        final Builder builder = (Builder) mBuilder;
        final OnResultCallback<Integer> callback = builder.getCallback();

        binding.btnClose.setOnClickListener(v -> dismiss());
        binding.viewTypeImage.getRoot().setOnClickListener(v -> selectResourceType(CustomDialInfo.RESOURCE_TYPE_BITMAP, callback));
        binding.viewTypeVideo.getRoot().setOnClickListener(v -> selectResourceType(builder.isSupportVideo() ? CustomDialInfo.RESOURCE_TYPE_VIDEO
                : CustomDialInfo.RESOURCE_TYPE_GIF_VIDEO, callback));
        binding.viewTypeAlbum.getRoot().setOnClickListener(v -> selectResourceType(CustomDialInfo.RESOURCE_TYPE_GIF, callback));

        updateResourceType(binding.viewTypeImage, R.drawable.ic_type_photo, getString(R.string.static_dial), getString(R.string.static_dial_desc));
        updateResourceType(binding.viewTypeVideo, R.drawable.ic_type_video, getString(R.string.video_dial), getString(R.string.video_dial_desc));
        updateResourceType(binding.viewTypeAlbum, R.drawable.ic_type_album, getString(R.string.dynamic_photo_dial), getString(R.string.dynamic_photo_dial_desc));

        if (!builder.isSupportGif()) {
            UIHelper.gone(binding.viewTypeAlbum.getRoot());
            if (!builder.isSupportVideo()) {
                UIHelper.gone(binding.viewTypeVideo.getRoot());
            }
        }
    }

    private void selectResourceType(int type, OnResultCallback<Integer> callback) {
        if (null != callback) {
            callback.onResult(type);
        }
        dismiss();
    }

    private void updateResourceType(@NonNull ItemResourceTypeBinding binding, int resId, String title, String desc) {
        if (resId != 0) {
            binding.ivIcon.setImageResource(resId);
        }
        if (null != title) {
            binding.tvTitle.setText(title);
        }
        if (null != desc) {
            binding.tvDesc.setText(desc);
        }
    }

    public static class Builder extends CommonDialog.Builder {
        private final boolean isSupportGif;
        private final boolean isSupportVideo;
        private final OnResultCallback<Integer> callback;

        public Builder(boolean isSupportGif, boolean isSupportVideo,
                       OnResultCallback<Integer> callback) {
            this.isSupportGif = isSupportGif;
            this.isSupportVideo = isSupportVideo;
            this.callback = callback;
            setWidthRate(0.9f);
        }

        public boolean isSupportGif() {
            return isSupportGif;
        }

        public boolean isSupportVideo() {
            return isSupportVideo;
        }

        public OnResultCallback<Integer> getCallback() {
            return callback;
        }

        @Override
        public SelectResourceTypeDialog build() {
            return new SelectResourceTypeDialog(this);
        }
    }
}
