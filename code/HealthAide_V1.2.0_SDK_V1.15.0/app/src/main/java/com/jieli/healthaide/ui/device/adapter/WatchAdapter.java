package com.jieli.healthaide.ui.device.adapter;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import com.chad.library.adapter.base.BaseQuickAdapter;
import com.chad.library.adapter.base.module.LoadMoreModule;
import com.chad.library.adapter.base.viewholder.BaseViewHolder;
import com.jieli.component.utils.ValueUtil;
import com.jieli.healthaide.R;
import com.jieli.healthaide.ui.device.bean.WatchInfo;
import com.jieli.healthaide.util.CalendarUtil;
import com.jieli.healthaide.util.HealthUtil;
import com.jieli.jl_rcsp.model.device.settings.v0.DialExpandInfo;
import com.jieli.jl_rcsp.util.JL_Log;

import org.jetbrains.annotations.NotNull;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 表盘适配器
 * @since 2021/3/11
 */
public class WatchAdapter extends BaseQuickAdapter<WatchInfo, BaseViewHolder> implements LoadMoreModule {
    private boolean isEditMode;
    private boolean isBanUpdate;
    private boolean isBanEditCustomBg;
    private boolean isGoneDeleteIcon = false;//直接gone删除按钮避免占位置

    private DialExpandInfo dialExpandInfo;

    public WatchAdapter() {
        super(R.layout.item_watch);
        addChildClickViewIds(R.id.iv_item_watch_delete, R.id.tv_item_watch_btn, R.id.tv_item_watch_edit);
    }

    @Override
    protected void convert(@NotNull BaseViewHolder viewHolder, WatchInfo watchInfo) {
        if (watchInfo == null) return;
        ImageView ivWatch = viewHolder.getView(R.id.iv_item_watch_img);
        updateDialUI(ivWatch, watchInfo);
        viewHolder.setText(R.id.tv_item_watch_name, watchInfo.getName());
        TextView tvWatchStatus = viewHolder.getView(R.id.tv_item_watch_btn);
        updateWatchStatus(getContext(), tvWatchStatus, watchInfo);
        tvWatchStatus.setEnabled(!isEditMode);
        boolean isShowDelete = isEditMode && watchInfo.getStatus() != WatchInfo.WATCH_STATUS_NONE_EXIST
                && watchInfo.getStatus() != WatchInfo.WATCH_STATUS_USING;
        ImageView ivDelete = viewHolder.getView(R.id.iv_item_watch_delete);
        ivDelete.setVisibility(isShowDelete ? View.VISIBLE : isGoneDeleteIcon ? View.GONE : View.INVISIBLE);
        TextView tvWatchBgEdit = viewHolder.getView(R.id.tv_item_watch_bg);
        TextView tvWatchEdit = viewHolder.getView(R.id.tv_item_watch_edit);

        boolean isShowEditUI = !isBanEditCustomBg && !isEditMode && watchInfo.getStatus() == WatchInfo.WATCH_STATUS_USING;
        tvWatchBgEdit.setVisibility(isShowEditUI ? View.VISIBLE : View.GONE);
        tvWatchEdit.setVisibility(isShowEditUI ? View.VISIBLE : View.GONE);
        if (isShowEditUI) {
            updateEditBgUI(tvWatchBgEdit, ivWatch);
        }
    }

    public boolean isEditMode() {
        return isEditMode;
    }

    public void setGoneDeleteIcon(boolean goneDeleteIcon) {
        isGoneDeleteIcon = goneDeleteIcon;
    }

    @SuppressLint("NotifyDataSetChanged")
    public void setEditMode(boolean editMode) {
        if (isEditMode != editMode) {
            isEditMode = editMode;
            notifyDataSetChanged();
        }
    }

    public boolean isBanUpdate() {
        return isBanUpdate;
    }

    @SuppressLint("NotifyDataSetChanged")
    public void setBanUpdate(boolean banUpdate) {
        if (isBanUpdate != banUpdate) {
            isBanUpdate = banUpdate;
            notifyDataSetChanged();
        }
    }

    public boolean isBanEditCustomBg() {
        return isBanEditCustomBg;
    }

    @SuppressLint("NotifyDataSetChanged")
    public void setBanEditCustomBg(boolean banEditCustomBg) {
        if (isBanEditCustomBg != banEditCustomBg) {
            isBanEditCustomBg = banEditCustomBg;
            notifyDataSetChanged();
        }
    }

    @SuppressLint("NotifyDataSetChanged")
    public void setDialExpandInfo(DialExpandInfo dialExpandInfo) {
        this.dialExpandInfo = dialExpandInfo;
        notifyDataSetChanged();
    }

    @SuppressLint({"ResourceType", "UseCompatLoadingForColorStateLists"})
    private void updateWatchStatus(Context context, TextView textView, WatchInfo watchInfo) {
        if (context == null || textView == null) return;
        String text = context.getString(R.string.download_watch);
        int colorId = R.color.btn_blue_2_gray_selector;
        int bgId = R.drawable.bg_watch_white_2_gray_selector;
        switch (watchInfo.getStatus()) {
            case WatchInfo.WATCH_STATUS_NOT_PAYMENT:
                if (watchInfo.getServerFile() != null && watchInfo.getServerFile().getPrice() != null
                        && watchInfo.getServerFile().getPrice() > 0) {
                    text = CalendarUtil.formatString("¥ %s", HealthUtil.getPriceFormat(watchInfo.getServerFile().getPrice()));
                }
                break;
            case WatchInfo.WATCH_STATUS_EXIST:
                text = context.getString(R.string.use_watch);
                if (!isBanUpdate && watchInfo.hasUpdate()) {
                    text = context.getString(R.string.update_watch);
                    colorId = R.color.white;
                    bgId = R.drawable.bg_watch_green_2_gray_selecter;
                }
                break;
            case WatchInfo.WATCH_STATUS_USING:
                text = context.getString(R.string.using_watch);
                break;
        }
        textView.setText(text);
        textView.setTextColor(context.getResources().getColorStateList(colorId));
        textView.setBackgroundResource(bgId);
    }

    private void updateDialUI(@NonNull ImageView ivDial, WatchInfo watchInfo) {
        boolean isCircular = null == dialExpandInfo || dialExpandInfo.isCircular();
        ViewGroup.LayoutParams lp = ivDial.getLayoutParams();
        lp.height = ValueUtil.dp2px(getContext(), isCircular ? 88 : 107);
        ivDial.setLayoutParams(lp);
        HealthUtil.updateWatchImg(getContext(), ivDial, watchInfo.getBitmapUri(), dialExpandInfo, watchInfo.getBitmapVersion());
    }

    private void updateEditBgUI(@NonNull TextView tvEdit, @NonNull ImageView ivDial) {
        boolean isCircular = null == dialExpandInfo || dialExpandInfo.isCircular();
        int radius = null == dialExpandInfo ? 0 : dialExpandInfo.getRadius();
        if (isCircular) {
            tvEdit.setBackgroundResource(R.drawable.ic_watch_bg);
        } else if (radius > 0) {
            int ivWidth = ivDial.getMeasuredWidth();
            if (ivWidth == 0) {
                ivWidth = ivDial.getLayoutParams().width;
            }
            int screenWidth = dialExpandInfo.getScreeWidth();
            JL_Log.d("WatchAdapter", "updateEditBgUI", "radius : " + radius + ", screenWidth : " + screenWidth + ", ivWidth : " + ivWidth);
            if (ivWidth > 0 && screenWidth > 0) {
                radius = (int) (radius * ((float) ivWidth / screenWidth));
            } else {
                radius = Math.max(radius, ValueUtil.dp2px(getContext(), 16));
            }
            JL_Log.d("WatchAdapter", "updateEditBgUI", "radius : " + radius);
            GradientDrawable drawable = new GradientDrawable();
            drawable.setColor(ContextCompat.getColor(getContext(), R.color.black_66000000));
            drawable.setShape(GradientDrawable.RECTANGLE);
            float[] radii = {
                    0, 0, // 左上
                    0, 0,     // 右上
                    radius, radius,     // 右下
                    radius, radius  // 左下
            };
            drawable.setCornerRadii(radii);
            tvEdit.setBackground(drawable);
        } else {
            tvEdit.setBackgroundResource(R.drawable.ic_watch_bg_rect);
        }
    }
}
