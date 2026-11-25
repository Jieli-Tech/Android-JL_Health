package com.jieli.watchtesttool.ui.function.streaming;

import android.annotation.SuppressLint;

import androidx.annotation.NonNull;

import com.chad.library.adapter.base.BaseQuickAdapter;
import com.chad.library.adapter.base.viewholder.BaseViewHolder;
import com.jieli.jl_rcsp.util.RcspUtil;
import com.jieli.watchtesttool.R;
import com.jieli.watchtesttool.util.FileUtil;

import java.io.File;

/**
 * SelectFileAdapter
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/5/28 14:14
 * note: 选择文件适配器
 */
public class SelectFileAdapter extends BaseQuickAdapter<File, BaseViewHolder> {

    /**
     * 已选择的文件
     */
    private File selectedItem;

    public SelectFileAdapter() {
        super(R.layout.item_choose_file);
    }

    @Override
    protected void convert(@NonNull BaseViewHolder viewHolder, File file) {
        if (null == file) return;
        viewHolder.setText(R.id.tv_file_name, RcspUtil.formatString("%s\t\t%s", file.getName(), FileUtil.formatFileSize(file.length())));
        viewHolder.setText(R.id.tv_file_path, FileUtil.formatFilePath(file.getPath()));

        viewHolder.setImageResource(R.id.iv_choose_status, isSelected(file) ? R.drawable.ic_choose_sel : R.drawable.ic_choose_nol);
    }


    public boolean isSelected(File file) {
        return null != selectedItem && selectedItem.equals(file);
    }

    public File getSelectedItem() {
        return selectedItem;
    }

    @SuppressLint("NotifyDataSetChanged")
    public void updateSelectedItem(File file) {
        if (selectedItem != file) {
            selectedItem = file;
            notifyDataSetChanged();
        }
    }

}
