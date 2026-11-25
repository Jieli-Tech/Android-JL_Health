package com.jieli.healthaide.ui.device.market.customdial;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.drawable.ColorDrawable;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.core.util.Consumer;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.chad.library.adapter.base.BaseMultiItemQuickAdapter;
import com.chad.library.adapter.base.viewholder.BaseViewHolder;
import com.jieli.healthaide.HealthApplication;
import com.jieli.healthaide.R;
import com.jieli.healthaide.ui.device.market.bean.MultiItem;
import com.jieli.healthaide.ui.device.watch.bean.ResourceFile;

import java.util.ArrayList;
import java.util.List;

/**
 * MaterialsAdapter
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/2/24
 * note: 素材适配器
 */
public class MaterialsAdapter extends BaseMultiItemQuickAdapter<MultiItem<ResourceFile>, BaseViewHolder> {

    /**
     * 添加资源布局
     */
    public static final int ITEM_ADD_RESOURCE = 1;
    /**
     * 资源布局
     */
    public static final int ITEM_RESOURCE = 2;


    /**
     * 空闲状态
     */
    public static final int STATE_IDLE = 0;
    /**
     * 编辑状态
     */
    public static final int STATE_EDIT = 1;
    /**
     * 全选状态
     */
    public static final int STATE_ALL_SELECT = 2;
    /**
     * 全不选状态
     */
    public static final int STATE_NONE_SELECT = 3;


    /**
     * 状态
     */
    private int state = STATE_IDLE;
    /**
     * 状态回调
     */
    private final Consumer<Integer> callback;


    public MaterialsAdapter(Consumer<Integer> callback) {
        addItemType(ITEM_ADD_RESOURCE, R.layout.item_add_resource);
        addItemType(ITEM_RESOURCE, R.layout.item_resource);
        this.callback = callback;
    }

    @Override
    protected void convert(@NonNull BaseViewHolder viewHolder, MultiItem<ResourceFile> item) {
        if (null == item || item.getItemType() == ITEM_ADD_RESOURCE) return;
        ResourceFile resourceFile = item.getData();
        if (null == resourceFile) return;
        final ImageView imageView = viewHolder.getView(R.id.iv_image);
        ColorDrawable colorDrawable = new ColorDrawable(ContextCompat.getColor(getContext(), R.color.gray_E6E6E6));
        if (resourceFile.isGif()) {
            Glide.with(getApplication())
                    .asGif()
                    .load(resourceFile.getFilePath())
                    .diskCacheStrategy(DiskCacheStrategy.RESOURCE)
                    .error(colorDrawable)
                    .into(imageView);
        } else {
            Glide.with(getApplication())
                    .load(resourceFile.getFilePath())
                    .diskCacheStrategy(DiskCacheStrategy.NONE)
                    .skipMemoryCache(true)
                    .error(colorDrawable)
                    .into(imageView);
        }
        boolean isEditMode = isEditMode();
        viewHolder.setVisible(R.id.iv_select_state, isEditMode);
        if (!isEditMode) return;
        viewHolder.setImageResource(R.id.iv_select_state, item.isSelected() ? R.drawable.ic_choose_purple : R.drawable.ic_choose_white);
    }

    public boolean isEditMode() {
        return state != STATE_IDLE;
    }

    public int getState() {
        return state;
    }

    public boolean isSelectedItem(int position) {
        final MultiItem<ResourceFile> item = getResourceItem(position);
        return null != item && item.isSelected();
    }

    public List<ResourceFile> getSelectedItems() {
        if (!isEditMode()) return new ArrayList<>();
        List<ResourceFile> list = new ArrayList<>();
        for (MultiItem<ResourceFile> item : getData()) {
            if (item.getItemType() != ITEM_RESOURCE) continue;
            if (null == item.getData()) continue;
            if (item.isSelected()) {
                list.add(item.getData());
            }
        }
        return list;
    }

    public void updateItemSelectState(int position, boolean isSelected) {
        if (!isEditMode()) return;
        final MultiItem<ResourceFile> item = getResourceItem(position);
        if (null == item) return;
        if (item.isSelected() != isSelected) {
            item.setSelected(isSelected);
            notifyItemChanged(position);
            final List<ResourceFile> list = getSelectedItems();
            if (list.isEmpty()) {
                updateState(STATE_NONE_SELECT);
            } else if (list.size() == getData().size() - 1) {
                updateState(STATE_ALL_SELECT);
            } else {
                updateState(STATE_EDIT);
            }
        }
    }

    @SuppressLint("NotifyDataSetChanged")
    public void updateState(int state) {
        if (this.state == state) return;
        this.state = state;
        switch (state) {
            case STATE_EDIT: {
                break;
            }
            case STATE_ALL_SELECT: {
                updateItemState(true);
                break;
            }
            default:
                updateItemState(false);
                break;
        }
        notifyDataSetChanged();
        if (null != callback) {
            callback.accept(this.state);
        }
    }

    private Context getApplication() {
        return HealthApplication.getAppViewModel().getApplication();
    }

    private MultiItem<ResourceFile> getResourceItem(int position) {
        if (position < 0 || position >= getData().size()) return null;
        final MultiItem<ResourceFile> item = getItemOrNull(position);
        if (null == item || item.getItemType() != ITEM_RESOURCE) return null;
        if (null == item.getData()) return null;
        return item;
    }

    private void updateItemState(boolean isSelected) {
        for (MultiItem<ResourceFile> item : getData()) {
            if (item.getItemType() != ITEM_RESOURCE) continue;
            if (null == item.getData()) continue;
            if (item.isSelected() != isSelected) {
                item.setSelected(isSelected);
            }
        }
    }
}
