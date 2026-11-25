package com.jieli.healthaide.ui.dialog;

import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.jieli.healthaide.R;
import com.jieli.healthaide.databinding.DialogChoosePhotoBinding;
import com.jieli.healthaide.tool.customdial.model.CustomDialInfo;

/**
 * SelectResourceWayDialog
 *
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 选择资源方式弹窗
 * @since 2021/4/13
 */
public class SelectResourceWayDialog extends CommonDialog {

    public static final int WAY_CAMERA = 1;
    public static final int WAY_ALBUM = 2;

    private DialogChoosePhotoBinding binding;

    private SelectResourceWayDialog(@NonNull CommonDialog.Builder builder) {
        super(builder);
    }

    @Override
    public View createView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = DialogChoosePhotoBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        initUI();
    }

    private void initUI() {
        if(!(mBuilder instanceof Builder)) return;
        final Builder builder = (Builder) mBuilder;
        final OnResultCallback<Integer> callback = builder.getCallback();
        binding.tvCancel.setOnClickListener(v -> dismiss());
        binding.tvSelectResourceByCamera.setOnClickListener(v -> selectResourceWay(callback, WAY_CAMERA));
        binding.tvSelectResourceFromAlbum.setOnClickListener(v -> selectResourceWay(callback, WAY_ALBUM));

        boolean isVideoType = builder.getResourceType() == CustomDialInfo.RESOURCE_TYPE_GIF_VIDEO
                || builder.getResourceType() == CustomDialInfo.RESOURCE_TYPE_VIDEO;
        binding.tvSelectResourceByCamera.setText(getString(isVideoType ? R.string.shooting_video : R.string.take_photo));
        binding.tvSelectResourceFromAlbum.setText(getString(isVideoType ? R.string.select_video_from_album : R.string.get_photo_from_album));
    }

    private void selectResourceWay(OnResultCallback<Integer> callback, int way) {
        if (null != callback) {
            callback.onResult(way);
        }
        dismiss();
    }

    public static class Builder extends CommonDialog.Builder {

        private final int resourceType;
        private final OnResultCallback<Integer> callback;

        public Builder(int resourceType, OnResultCallback<Integer> callback) {
            this.resourceType = resourceType;
            this.callback = callback;
            setGravity(Gravity.BOTTOM).setCancelable(false);
        }

        public int getResourceType() {
            return resourceType;
        }

        public OnResultCallback<Integer> getCallback() {
            return callback;
        }

        @Override
        public SelectResourceWayDialog build() {
            return new SelectResourceWayDialog(this);
        }
    }
}
