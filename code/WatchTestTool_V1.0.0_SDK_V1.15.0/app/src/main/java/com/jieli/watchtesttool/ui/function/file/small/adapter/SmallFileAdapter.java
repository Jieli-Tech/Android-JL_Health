package com.jieli.watchtesttool.ui.function.file.small.adapter;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import com.chad.library.adapter.base.BaseMultiItemQuickAdapter;
import com.chad.library.adapter.base.viewholder.BaseViewHolder;
import com.jieli.watchtesttool.R;
import com.jieli.watchtesttool.ui.function.file.small.model.SmallFileItem;
import com.jieli.watchtesttool.util.FileUtil;

import java.util.ArrayList;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 小文件列表适配器
 * @since 2026/10/26
 */
public class SmallFileAdapter extends BaseMultiItemQuickAdapter<SmallFileItem, BaseViewHolder> {

    public SmallFileAdapter() {
        super(new ArrayList<>());
        addItemType(SmallFileItem.TYPE_FILE, R.layout.item_small_file);
        addItemType(SmallFileItem.TYPE_ADD, R.layout.item_small_file_add);
        addChildClickViewIds(R.id.tv_small_file_read);
    }

    @Override
    protected void convert(@NonNull BaseViewHolder holder, SmallFileItem item) {
        if (null == item) return;
        if (item.getItemType() == SmallFileItem.TYPE_ADD) {
            holder.setText(R.id.tv_small_file_add, R.string.add_small_file);
            return;
        }
        holder.setText(R.id.tv_small_file_id,
                getContext().getString(R.string.small_file_id_format, item.getId()));
        holder.setText(R.id.tv_small_file_size,
                getContext().getString(R.string.small_file_size_format, FileUtil.formatFileSize(item.getSize())));
        holder.setText(R.id.tv_small_file_status, item.isDownloaded()
                ? R.string.small_file_downloaded : R.string.small_file_not_downloaded);
        holder.setTextColor(R.id.tv_small_file_status, ContextCompat.getColor(getContext(),
                item.isDownloaded() ? R.color.blue_398BFF : R.color.gray_7D000000));
        holder.setText(R.id.tv_small_file_read, item.isDownloaded()
                ? R.string.small_file_view : R.string.small_file_download);
    }
}
