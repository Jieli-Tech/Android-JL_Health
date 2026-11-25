package com.jieli.watchtesttool.ui.test;

import android.view.View;
import android.widget.CheckBox;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.chad.library.adapter.base.BaseQuickAdapter;
import com.chad.library.adapter.base.viewholder.BaseViewHolder;
import com.jieli.watchtesttool.R;

import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.util.List;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 压测功能列表适配器
 * @since 2026/10/21
 */
public class StressTestItemAdapter extends BaseQuickAdapter<StressTestItem, BaseViewHolder> {

    public StressTestItemAdapter() {
        super(R.layout.item_stress_function);
        addChildClickViewIds(R.id.cb_stress_select, R.id.tv_stress_function_count,
                R.id.tv_stress_function_storage, R.id.tv_stress_function_action);
    }

    @Override
    protected void convert(@NotNull BaseViewHolder holder, StressTestItem item) {
        if (null == item) return;
        holder.setText(R.id.tv_stress_function_name, item.getName());
        holder.setText(R.id.tv_stress_function_count,
                getContext().getString(R.string.stress_test_count_value, item.getCount()));
        CheckBox checkBox = holder.getView(R.id.cb_stress_select);
        checkBox.setChecked(item.isSelected());
        checkBox.setFocusable(false);
        checkBox.setEnabled(item.isAvailable());

        TextView descView = holder.getView(R.id.tv_stress_function_desc);
        TextView actionView = holder.getView(R.id.tv_stress_function_action);
        TextView storageView = holder.getView(R.id.tv_stress_function_storage);
        TextView orderView = holder.getView(R.id.tv_stress_order);
        int order = item.getSelectedOrder();
        if (item.isSelected() && order > 0) {
            orderView.setText(String.valueOf(order));
            orderView.setVisibility(View.VISIBLE);
        } else {
            orderView.setVisibility(View.GONE);
        }
        boolean isOta = item.getFunctionId() == DeviceFunction.FUNC_UPGRADE;
        boolean isFileTransfer = item.getFunctionId() == DeviceFunction.FUNC_FILE_TRANSFER;
        if (isFileTransfer) {
            storageView.setVisibility(View.VISIBLE);
            storageView.setText(R.string.stress_test_select_storage);
        } else {
            storageView.setVisibility(View.GONE);
        }
        if (isOta || isFileTransfer) {
            actionView.setVisibility(View.VISIBLE);
            descView.setVisibility(View.VISIBLE);
            List<String> filePaths = isOta ? item.getOtaFilePaths() : item.getFilePaths();
            int fileCount = filePaths.size();
            String fileNames = buildFileNames(filePaths);
            StringBuilder desc = new StringBuilder();
            if (fileNames.isEmpty()) {
                desc.append(getContext().getString(R.string.stress_test_no_file_selected));
            } else {
                desc.append(getContext().getString(R.string.stress_test_selected_files_desc, fileNames));
            }
            int minFileCount = isOta && item.getCount() > 1 ? 2 : 1;
            boolean isInvalid = fileCount < minFileCount;
            if (isFileTransfer) {
                String storageName = item.getStorageName();
                if (null == storageName || storageName.isEmpty()) {
                    desc.append(getContext().getString(R.string.stress_test_no_storage_selected));
                    isInvalid = true;
                } else {
                    desc.append(getContext().getString(R.string.stress_test_storage_desc, storageName));
                }
            }
            descView.setText(desc.toString());
            if (isInvalid) {
                descView.setTextColor(ContextCompat.getColor(getContext(), R.color.auxiliary_error));
            } else {
                descView.setTextColor(ContextCompat.getColor(getContext(), R.color.gray_9A9A9A));
            }
        } else {
            actionView.setVisibility(View.GONE);
            descView.setVisibility(View.GONE);
        }
        holder.getView(R.id.tv_stress_function_count).setVisibility(item.isAvailable() ? View.VISIBLE : View.GONE);
        holder.getView(R.id.cl_root).setAlpha(item.isAvailable() ? 1f : 0.5f);
    }

    public void updateItem(StressTestItem item) {
        if (null == item) return;
        int index = getData().indexOf(item);
        if (index >= 0) {
            notifyItemChanged(index);
        }
    }

    public void notifySelectionChanged() {
        notifyDataSetChanged();
    }

    /**
     * 拼接文件名用于描述文本，最多显示 3 个，其余以数量省略。
     */
    private String buildFileNames(List<String> filePaths) {
        StringBuilder builder = new StringBuilder();
        if (null == filePaths) return "";
        int maxShowCount = 3;
        int shown = 0;
        for (String filePath : filePaths) {
            if (null == filePath) continue;
            if (shown >= maxShowCount) {
                builder.append(getContext().getString(R.string.stress_test_more_files,
                        filePaths.size() - maxShowCount));
                break;
            }
            if (builder.length() > 0) {
                builder.append(getContext().getString(R.string.stress_test_file_separator));
            }
            builder.append(new File(filePath).getName());
            shown++;
        }
        return builder.toString();
    }
}
