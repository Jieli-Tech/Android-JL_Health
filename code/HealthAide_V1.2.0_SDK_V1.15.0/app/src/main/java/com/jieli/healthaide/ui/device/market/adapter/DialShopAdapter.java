package com.jieli.healthaide.ui.device.market.adapter;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import com.chad.library.adapter.base.BaseSectionQuickAdapter;
import com.chad.library.adapter.base.viewholder.BaseViewHolder;
import com.jieli.component.utils.ValueUtil;
import com.jieli.healthaide.R;
import com.jieli.healthaide.ui.device.bean.WatchInfo;
import com.jieli.healthaide.ui.device.market.bean.DialShopItem;
import com.jieli.healthaide.ui.device.market.bean.HeadEntity;
import com.jieli.healthaide.util.CalendarUtil;
import com.jieli.healthaide.util.HealthUtil;
import com.jieli.jl_health_http.model.WatchFileMsg;
import com.jieli.jl_rcsp.model.device.settings.v0.DialExpandInfo;
import com.jieli.jl_rcsp.util.JL_Log;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 表盘商城适配器
 * @since 2022/6/16
 */
public class DialShopAdapter extends BaseSectionQuickAdapter<DialShopItem, BaseViewHolder> {
    private final String tag = DialShopAdapter.class.getSimpleName();

    private DialExpandInfo dialExpandInfo;

    public DialShopAdapter() {
        super(R.layout.item_dial_shop_head);
        setNormalLayout(R.layout.item_watch_market);

        addChildClickViewIds(R.id.tv_head_value, R.id.iv_item_watch_delete, R.id.tv_item_watch_btn);
    }

    @Override
    protected void convert(@NonNull BaseViewHolder viewHolder, DialShopItem dialShopItem) {
        if (dialShopItem.isHeader()) return;
        if (!(dialShopItem.getObject() instanceof WatchInfo)) return;
        WatchInfo item = (WatchInfo) dialShopItem.getObject();
        //update image
        ImageView ivWatch = viewHolder.getView(R.id.iv_item_watch_img);
        updateDialUI(ivWatch, item);

        //update name
        viewHolder.setText(R.id.tv_item_watch_name, getWatchName(item));

        //update status
        TextView tvWatchStatus = viewHolder.getView(R.id.tv_item_watch_btn);
        updateWatchStatus(getContext(), tvWatchStatus, item.getStatus(), item);

        viewHolder.setGone(R.id.iv_item_watch_delete, true);
        viewHolder.setGone(R.id.tv_item_watch_edit, true);
        /*if (false) {
            TextView tvWatchBgEdit = viewHolder.getView(R.id.tv_item_watch_bg);
            updateEditBgUI(tvWatchBgEdit, ivWatch);
        }*/
    }

    @Override
    protected void convertHeader(@NonNull BaseViewHolder viewHolder, @NonNull DialShopItem dialShopItem) {
        if (!dialShopItem.isHeader()) return;
        if (!(dialShopItem.getObject() instanceof HeadEntity)) return;
        HeadEntity entity = (HeadEntity) dialShopItem.getObject();
        viewHolder.setText(R.id.tv_head_title, entity.getTitle());
        viewHolder.setVisible(R.id.tv_head_value, entity.isHasValue());
        if (entity.isHasValue()) {
            TextView tvValue = viewHolder.getView(R.id.tv_head_value);
            tvValue.setText(entity.getValue());
            if (entity.getValueIcon() > 0) {
                tvValue.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, entity.getValueIcon(), 0);
            }
        }
    }

    public boolean hasItem(WatchInfo info) {
        if (null == info || getData().isEmpty()) return false;
        for (DialShopItem item : getData()) {
            if (item.isHeader() || !(item.getObject() instanceof WatchInfo)) continue;
            WatchInfo data = (WatchInfo) item.getObject();
            if (info.equals(data)) {
                return true;
            }
        }
        return false;
    }

    @SuppressLint("NotifyDataSetChanged")
    public void setDialExpandInfo(DialExpandInfo dialExpandInfo) {
        this.dialExpandInfo = dialExpandInfo;
        notifyDataSetChanged();
    }

    private String getWatchName(WatchInfo info) {
        return info.getName();
    }

    @SuppressLint({"ResourceType", "UseCompatLoadingForColorStateLists"})
    private void updateWatchStatus(Context context, TextView textView, int status, WatchInfo watchInfo) {
        if (textView == null) return;
        String text = context.getString(R.string.download_watch);
        int colorId = R.color.btn_blue_2_gray_selector;
        int bgId = R.drawable.bg_watch_white_2_gray_selector;
        boolean hasUpdate = watchInfo.hasUpdate();
        switch (status) {
            case WatchInfo.WATCH_STATUS_NOT_PAYMENT:
                final WatchFileMsg watchFileMsg = watchInfo.getServerFile();
                if (watchFileMsg != null && watchFileMsg.getPrice() > 0) {
                    text = CalendarUtil.formatString("¥ %s", HealthUtil.getPriceFormat(watchFileMsg.getPrice()));
                }
                break;
            case WatchInfo.WATCH_STATUS_EXIST:
                text = context.getString(hasUpdate ? R.string.update_watch : R.string.use_watch);
                if (hasUpdate) {
                    colorId = R.color.white;
                    bgId = R.drawable.bg_watch_green_2_gray_selecter;
                }
                break;
            case WatchInfo.WATCH_STATUS_USING:
                text = context.getString(hasUpdate ? R.string.update_watch : R.string.using_watch);
                if (hasUpdate) {
                    colorId = R.color.white;
                    bgId = R.drawable.bg_watch_green_2_gray_selecter;
                }
                break;
        }
        textView.setText(text);
        textView.setTextColor(context.getResources().getColorStateList(colorId));
        textView.setBackgroundResource(bgId);
    }

    public void updateWatchInfo(WatchInfo watchInfo) {
        if (null == watchInfo) return;
        int index = -1;
        for (int i = 0; i < getData().size(); i++) {
            DialShopItem item = getData().get(i);
            if (item.isHeader() || !(item.getObject() instanceof WatchInfo)) continue;
            WatchInfo cacheInfo = (WatchInfo) item.getObject();
            boolean isMatch = HealthUtil.isMatchInfo(cacheInfo, watchInfo);
            JL_Log.i(tag, "updateWatchInfo", "isMatch = " + isMatch + ", i = " + i);
            if (isMatch) {
                index = i;
                JL_Log.i(tag, "updateWatchInfo", "index = " + index + ", cacheInfo = " + cacheInfo + ", watchInfo = " + watchInfo);
                cacheInfo.setStatus(watchInfo.getStatus())
                        .setVersion(watchInfo.getVersion())
                        .setCustomBgFatPath(watchInfo.getCustomBgFatPath())
                        .setWatchFile(watchInfo.getWatchFile())
                        .setServerFile(watchInfo.getServerFile())
                        .setUpdateUUID(watchInfo.getUpdateUUID())
                        .setUpdateFile(watchInfo.getUpdateFile())
                        .setCircleDial(watchInfo.isCircleDial());
                break;
            }
        }
        JL_Log.i(tag, "updateWatchInfo", "index = " + index);
        if (index != -1) {
            notifyItemChanged(index);
        }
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
            JL_Log.d("DialShopAdapter", "updateEditBgUI", "radius : " + radius + ", screenWidth : " + screenWidth + ", ivWidth : " + ivWidth);
            if (ivWidth > 0 && screenWidth > 0) {
                radius = (int) (radius * ((float) ivWidth / screenWidth));
            } else {
                radius = Math.max(radius, ValueUtil.dp2px(getContext(), 16));
            }
            JL_Log.d("DialShopAdapter", "updateEditBgUI", "radius : " + radius);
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
