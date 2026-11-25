package com.jieli.watchtesttool.ui.function.file;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.jieli.watchtesttool.R;
import com.jieli.watchtesttool.databinding.FragmentCacheFileBinding;
import com.jieli.watchtesttool.tool.test.filetask.ReadFileByClusterTask;
import com.jieli.watchtesttool.ui.base.BaseFragment;
import com.jieli.watchtesttool.ui.function.file.adapter.CacheFileAdapter;
import com.jieli.watchtesttool.ui.widget.dialog.TipsDialog;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * @author : chensenhua
 * @e-mail : chensenhua@zh-jieli.com
 * @date : 6/9/21
 * @desc : 下载文件列表
 */
public class CacheFileFragment extends BaseFragment {

    private FragmentCacheFileBinding mBinding;
    private CacheFileAdapter mAdapter;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        mBinding = FragmentCacheFileBinding.inflate(inflater, container, false);
        return mBinding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        initUI();
        loadCacheFiles();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        mBinding = null;
    }

    private void initUI() {
        mBinding.viewTopBar.tvTitle.setText(R.string.download_file_list);
        mBinding.viewTopBar.tvLeft.setOnClickListener(v -> requireActivity().finish());

        mAdapter = new CacheFileAdapter();
        mAdapter.setEmptyView(R.layout.view_file_empty);
        mAdapter.setOnItemClickListener((adapter, view, position) -> {
            File file = mAdapter.getItem(position);
            if (null != file) {
                showDeleteFileDialog(file);
            }
        });
        mBinding.rvCacheFile.setAdapter(mAdapter);
    }

    private void loadCacheFiles() {
        if (null == mBinding) return;
        List<File> files = new ArrayList<>();
        File dir = new File(ReadFileByClusterTask.READ_FILE_DIR);
        File[] fileArray = dir.listFiles();
        if (null != fileArray) {
            for (File file : fileArray) {
                if (file.isFile()) {
                    files.add(file);
                }
            }
        }
        files.sort((first, second) -> Long.compare(second.lastModified(), first.lastModified()));
        mAdapter.setList(files);
    }

    private void showDeleteFileDialog(File file) {
        if (!isFragmentValid()) return;
        TipsDialog.Builder builder = new TipsDialog.Builder();
        builder.setCancelable(false);
        builder.title(getString(R.string.tips))
                .content(String.format(Locale.getDefault(), "%s: %s",
                        getString(R.string.whether_delete_file), file.getName()))
                .cancelBtn(getString(R.string.cancel), (dialog, view, data) -> dialog.dismiss())
                .confirmBtn(getString(R.string.sure), (dialog, view, data) -> {
                    dialog.dismiss();
                    deleteFile(file);
                })
                .build()
                .show(getChildFragmentManager(), "Delete_Cache_File_Confirm");
    }

    private void deleteFile(File file) {
        if (!file.exists()) {
            showTips(R.string.file_not_found);
            loadCacheFiles();
            return;
        }
        if (file.delete()) {
            showTips(R.string.delete_file_success);
            loadCacheFiles();
        } else {
            showTips(R.string.delete_file_failure);
        }
    }
}
