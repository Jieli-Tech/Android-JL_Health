package com.jieli.watchtesttool.ui.function.watch.adapter;

import android.view.View;

import androidx.annotation.NonNull;

import com.chad.library.adapter.base.BaseMultiItemQuickAdapter;
import com.chad.library.adapter.base.viewholder.BaseViewHolder;
import com.jieli.watchtesttool.R;
import com.jieli.watchtesttool.ui.function.watch.model.WatchBrowseItem;

import java.util.ArrayList;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 表盘浏览适配器
 * @since 2026/10/26
 */
public class WatchBrowseAdapter extends BaseMultiItemQuickAdapter<WatchBrowseItem, BaseViewHolder> {

    public WatchBrowseAdapter() {
        super(new ArrayList<>());
        addItemType(WatchBrowseItem.TYPE_WATCH, R.layout.item_watch_grid);
        addItemType(WatchBrowseItem.TYPE_BACKGROUND, R.layout.item_watch_grid);
        addItemType(WatchBrowseItem.TYPE_ADD, R.layout.item_watch_add);
    }

    @Override
    protected void convert(@NonNull BaseViewHolder holder, WatchBrowseItem item) {
        if (null == item) return;
        switch (item.getType()) {
            case WatchBrowseItem.TYPE_ADD:
                holder.setText(R.id.tv_watch_add_name, item.getName());
                break;
            case WatchBrowseItem.TYPE_WATCH:
                bindWatchItem(holder, item, R.drawable.ic_watch_face, R.string.current_watch_face);
                break;
            case WatchBrowseItem.TYPE_BACKGROUND:
                bindWatchItem(holder, item, R.drawable.ic_watch_background, R.string.current_watch_background);
                break;
        }
    }

    private void bindWatchItem(@NonNull BaseViewHolder holder, WatchBrowseItem item, int iconRes, int badgeRes) {
        holder.setText(R.id.tv_watch_name, item.getName());
        holder.setImageResource(R.id.iv_watch_icon, iconRes);
        holder.setText(R.id.tv_watch_badge, badgeRes);
        holder.getView(R.id.tv_watch_badge).setVisibility(item.isCurrent() ? View.VISIBLE : View.INVISIBLE);
        holder.getView(R.id.root).setSelected(item.isCurrent());
    }
}
