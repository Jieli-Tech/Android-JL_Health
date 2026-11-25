package com.jieli.watchtesttool.ui.function.file.small.adapter;

import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.widget.EditText;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import com.chad.library.adapter.base.BaseQuickAdapter;
import com.chad.library.adapter.base.viewholder.BaseViewHolder;
import com.jieli.watchtesttool.R;
import com.jieli.watchtesttool.ui.function.file.small.model.SmallFileField;

import java.util.List;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 小文件内容字段适配器
 * @since 2026/10/26
 */
public class SmallFileFieldAdapter extends BaseQuickAdapter<SmallFileField, BaseViewHolder> {

    public SmallFileFieldAdapter(List<SmallFileField> fields) {
        super(R.layout.item_small_file_field, fields);
    }

    @Override
    protected void convert(@NonNull BaseViewHolder holder, SmallFileField item) {
        if (null == item) return;
        holder.setText(R.id.tv_small_file_field_name, item.getLabel());
        EditText editText = holder.getView(R.id.et_small_file_field_value);
        Object tag = editText.getTag();
        if (tag instanceof TextWatcher) {
            editText.removeTextChangedListener((TextWatcher) tag);
        }
        editText.setEnabled(item.isEditable());
        editText.setFocusable(item.isEditable());
        editText.setInputType(item.isNumeric() ? InputType.TYPE_CLASS_NUMBER : InputType.TYPE_CLASS_TEXT);
        editText.setTextColor(ContextCompat.getColor(getContext(),
                item.isEditable() ? R.color.text_important_color : R.color.text_secondary_disable_color));
        editText.setText(item.getValue());
        TextWatcher watcher = new SimpleTextWatcher() {
            @Override
            public void afterTextChanged(Editable editable) {
                item.setValue(editable.toString());
            }
        };
        editText.addTextChangedListener(watcher);
        editText.setTag(watcher);
    }

    private abstract static class SimpleTextWatcher implements TextWatcher {

        @Override
        public void beforeTextChanged(CharSequence s, int start, int count, int after) {

        }

        @Override
        public void onTextChanged(CharSequence s, int start, int before, int count) {

        }
    }
}
