package com.jieli.healthaide.ui.device.market.adapter;

import android.annotation.SuppressLint;
import android.view.ViewGroup;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.constraintlayout.widget.ConstraintLayout;
import androidx.core.content.ContextCompat;

import com.chad.library.adapter.base.BaseMultiItemQuickAdapter;
import com.chad.library.adapter.base.viewholder.BaseViewHolder;
import com.jieli.component.utils.ValueUtil;
import com.jieli.healthaide.R;
import com.jieli.healthaide.tool.customdial.model.CustomDialInfo;
import com.jieli.healthaide.ui.device.market.bean.MultiItem;
import com.jieli.healthaide.util.HealthUtil;
import com.jieli.healthaide.util.UIHelper;
import com.jieli.jl_rcsp.model.device.settings.v0.DialExpandInfo;
import com.jieli.jl_rcsp.util.JL_Log;

/**
 * @ClassName: CustomDialAdapter
 * @Description: 自定义表盘适配器
 * @Author: ZhangHuanMing
 * @CreateDate: 2023/10/11 11:22
 */
public class CustomDialAdapter extends BaseMultiItemQuickAdapter<MultiItem<CustomDialInfo>, BaseViewHolder> {

    public static final int ITEM_ADD_DIAL_BG = 1;
    public static final int ITEM_DIAL_BG = 2;

    private final String tag = getClass().getSimpleName();

    private DialExpandInfo dialExpandInfo;

    private boolean isEditMode;

    public CustomDialAdapter() {
        addItemType(ITEM_ADD_DIAL_BG, R.layout.item_add_dial);
        addItemType(ITEM_DIAL_BG, R.layout.item_custom_dial);
        addChildClickViewIds(R.id.btn_op, R.id.iv_image, R.id.btn_delete_dial);
    }

    @Override
    protected void convert(@NonNull BaseViewHolder viewHolder, MultiItem<CustomDialInfo> item) {
        if (null == item) return;
        boolean isCircular = null == dialExpandInfo || dialExpandInfo.isCircular();
        if (item.getItemType() == ITEM_ADD_DIAL_BG) {
            ImageView ivDial = viewHolder.getView(R.id.iv_image);
            ViewGroup.LayoutParams lp = ivDial.getLayoutParams();
            lp.height = ValueUtil.dp2px(getContext(), isCircular ? 88 : 107);
            ivDial.setLayoutParams(lp);
            ivDial.setImageResource(isCircular ? R.drawable.ic_add_custom_dial : R.drawable.ic_add_round_rectangle);
            return;
        }
        CustomDialInfo dialInfo = item.getData();
        if (null == dialInfo) return;
        String imgPath = dialInfo.getDisplayFilePath();
        updateDialUI(viewHolder.getView(R.id.iv_image), imgPath);
        viewHolder.setVisible(R.id.btn_delete_dial, isEditMode());
        int resourceType = dialInfo.getResourceType();
        boolean isShow = resourceType != CustomDialInfo.RESOURCE_TYPE_BITMAP;
        final ImageView ivType = viewHolder.getView(R.id.iv_res_type);
        if (!isShow) {
            UIHelper.gone(ivType);
            return;
        }
        UIHelper.show(ivType);
        ivType.setImageResource(resourceType == CustomDialInfo.RESOURCE_TYPE_VIDEO ? R.drawable.ic_type_video_dial : R.drawable.ic_type_gif_dial);
        ConstraintLayout.LayoutParams lp = (ConstraintLayout.LayoutParams) ivType.getLayoutParams();
        if (isCircular) {
            int margin14 = ValueUtil.dp2px(getContext(), 14);
            lp.setMargins(0, margin14, margin14, 0);
        } else {
            int margin6 = ValueUtil.dp2px(getContext(), 6);
            lp.setMargins(0, margin6, margin6, 0);
        }
        ivType.setLayoutParams(lp);
    }

    public void setDialExpandInfo(DialExpandInfo dialExpandInfo) {
        this.dialExpandInfo = dialExpandInfo;
        JL_Log.d(tag, "setDialExpandInfo", "" + dialExpandInfo);
    }

    public boolean isEditMode() {
        return isEditMode;
    }

    @SuppressLint("NotifyDataSetChanged")
    public void setEditMode(boolean editMode) {
        if (isEditMode != editMode) {
            isEditMode = editMode;
            notifyDataSetChanged();
        }
    }

    private void updateDialUI(@NonNull ImageView ivDial, String uri) {
        boolean isCircle = null == dialExpandInfo || dialExpandInfo.isCircular();
        ViewGroup.LayoutParams lp = ivDial.getLayoutParams();
        lp.height = ValueUtil.dp2px(getContext(), isCircle ? 88 : 107);
        ivDial.setLayoutParams(lp);
        HealthUtil.updateCustomDialUI(getContext(), ivDial, uri, dialExpandInfo);
    }
}
