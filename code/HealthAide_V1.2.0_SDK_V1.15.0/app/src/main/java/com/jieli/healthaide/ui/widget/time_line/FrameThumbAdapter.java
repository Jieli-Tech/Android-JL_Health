package com.jieli.healthaide.ui.widget.time_line;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.ColorDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.chad.library.adapter.base.BaseQuickAdapter;
import com.chad.library.adapter.base.viewholder.BaseViewHolder;
import com.jieli.component.utils.ValueUtil;
import com.jieli.healthaide.HealthApplication;
import com.jieli.healthaide.R;
import com.jieli.healthaide.util.video.model.FrameInfo;

import java.util.List;


/**
 * FrameThumbAdapter
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/1/15
 * note: 帧适配器
 */
public class FrameThumbAdapter extends BaseQuickAdapter<FrameInfo, BaseViewHolder> {
    /**
     * Item宽度
     * <p>
     * 用于动态铺满控件
     * </p>
     */
    private int itemWidth;

    public FrameThumbAdapter() {
        super(R.layout.item_thumb);
        //初始化默认值
        itemWidth = ValueUtil.dp2px(HealthApplication.getAppViewModel().getApplication(), 36);
    }

    @Override
    protected void convert(@NonNull BaseViewHolder viewHolder, FrameInfo frameInfo) {
        if (null == frameInfo) return;
        View root = viewHolder.getView(R.id.cl_root);
        ViewGroup.LayoutParams lp = root.getLayoutParams();
        if (lp.width != itemWidth) {
            lp.width = itemWidth;
            root.setLayoutParams(lp);
        }
        ImageView ivThumb = viewHolder.getView(R.id.iv_thumb);
        updateThumb(getContext(), ivThumb, frameInfo);
    }

    public int getItemWidth() {
        return itemWidth;
    }

    @SuppressLint("NotifyDataSetChanged")
    public void setItemWidth(int px) {
        this.itemWidth = px;
        notifyDataSetChanged();
    }

    public FrameInfo findFrameInfo(long timestamp) {
        List<FrameInfo> data = getData();
        if (data.isEmpty()) return null;
        for (FrameInfo frameInfo : data) {
            long startTime = frameInfo.getTimestamp();
            long endTime = startTime + frameInfo.getInterval();
            if (startTime <= timestamp && timestamp < endTime) {
                return frameInfo;
            }
        }
        return null;
    }


    public static void updateThumb(@NonNull Context context, @NonNull ImageView imageView, @NonNull FrameInfo frameInfo) {
        ColorDrawable grayDrawable = new ColorDrawable(ContextCompat.getColor(context, R.color.gray_E6E6E6));
        Bitmap bitmap = frameInfo.getBitmap();
        if (null != bitmap) {
            Glide.with(context)
                    .load(bitmap)
                    .diskCacheStrategy(DiskCacheStrategy.RESOURCE)
                    .error(grayDrawable)
                    .into(imageView);
            return;
        }
        String filePath = frameInfo.getFilePath();
        Glide.with(context)
                .load(filePath)
                .diskCacheStrategy(DiskCacheStrategy.RESOURCE)
                .error(grayDrawable)
                .into(imageView);
    }
}
