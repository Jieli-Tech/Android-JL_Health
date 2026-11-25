package com.jieli.watchtesttool.ui.settings.log;

import com.chad.library.adapter.base.BaseQuickAdapter;
import com.chad.library.adapter.base.listener.OnItemClickListener;
import com.chad.library.adapter.base.viewholder.BaseViewHolder;
import com.jieli.watchtesttool.R;
import com.jieli.watchtesttool.util.FileUtil;

import org.jetbrains.annotations.NotNull;

import java.io.File;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 日志文件适配器
 * @since 2026/10/20
 */
public class LogFileAdapter extends BaseQuickAdapter<File, BaseViewHolder> {

    public LogFileAdapter() {
        super(R.layout.item_log_file);
        addChildClickViewIds(R.id.btn_share, R.id.btn_download, R.id.btn_remove);
    }

    @Override
    protected void convert(@NotNull BaseViewHolder holder, File item) {
        if (null == item) return;
        holder.setText(R.id.tv_file_name, item.getName());
        holder.setText(R.id.tv_file_size, FileUtil.formatFileSize(item.length()));
        holder.setImageResource(R.id.btn_download,
                FileUtil.isFileInDownload(getContext(), item.getName())
                        ? R.drawable.ic_downloaded_green : R.drawable.ic_download_blue);
        holder.getView(R.id.cl_content).setOnClickListener(view -> {
            OnItemClickListener listener = getOnItemClickListener();
            if (null != listener) {
                listener.onItemClick(this, view, getItemPosition(item));
            }
        });
    }

    public void updateItemByFilePath(String filePath) {
        File file = getItemByFilePath(filePath);
        if (null == file) return;
        notifyItemChanged(getItemPosition(file));
    }

    private File getItemByFilePath(String filePath) {
        for (File file : getData()) {
            if (null != file && file.getPath().equals(filePath)) {
                return file;
            }
        }
        return null;
    }
}
