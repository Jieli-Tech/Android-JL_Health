package com.jieli.watchtesttool.ui.function.file.adapter;

import androidx.annotation.NonNull;

import com.chad.library.adapter.base.BaseQuickAdapter;
import com.chad.library.adapter.base.viewholder.BaseViewHolder;
import com.jieli.watchtesttool.R;
import com.jieli.watchtesttool.util.FileUtil;

import java.io.File;

/**
 * @author : zqjasonZhong
 * @email : zhongzhuocheng@zh-jieli.com
 * @desc : 下载文件列表适配器
 * @since : 2026/10/26
 */
public class CacheFileAdapter extends BaseQuickAdapter<File, BaseViewHolder> {

    public CacheFileAdapter() {
        super(R.layout.item_cache_file);
    }

    @Override
    protected void convert(@NonNull BaseViewHolder holder, File item) {
        if (null == item) return;
        holder.setText(R.id.tv_file_name, item.getName());
        holder.setText(R.id.tv_file_size, FileUtil.formatFileSize(item.length()));
    }
}
