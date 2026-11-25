package com.jieli.watchtesttool.ui.function.file.small;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.google.android.material.tabs.TabLayout;
import com.jieli.watchtesttool.R;
import com.jieli.watchtesttool.databinding.FragmentSmallFileBinding;
import com.jieli.watchtesttool.ui.base.BaseFragment;
import com.jieli.watchtesttool.ui.function.file.small.adapter.SmallFileAdapter;
import com.jieli.watchtesttool.ui.function.file.small.model.SmallFileItem;
import com.jieli.watchtesttool.ui.function.file.small.model.SmallFileType;

/**
 * @author : chensenhua
 * @e-mail : chensenhua@zh-jieli.com
 * @date : 2021/10/14
 * @desc : 小文件传输
 */
public class SmallFileFragment extends BaseFragment {
    private static final String KEY_CURRENT_TYPE = "KEY_CURRENT_TYPE";

    private FragmentSmallFileBinding mBinding;
    private SmallFileViewModel mViewModel;
    private SmallFileAdapter mAdapter;

    private SmallFileType mCurrentType = SmallFileType.CONTACTS;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        mBinding = FragmentSmallFileBinding.inflate(inflater, container, false);
        return mBinding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        restoreState(savedInstanceState);
        mViewModel = new ViewModelProvider(this).get(SmallFileViewModel.class);
        initUI();
        addObservers();
        mViewModel.queryFiles(mCurrentType.getType());
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(KEY_CURRENT_TYPE, mCurrentType.ordinal());
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        mBinding = null;
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == SmallFileDetailFragment.REQUEST_EDIT && resultCode == Activity.RESULT_OK) {
            mViewModel.queryFiles(mCurrentType.getType(), true);
        }
    }

    private void restoreState(@Nullable Bundle savedInstanceState) {
        if (null == savedInstanceState) return;
        int ordinal = savedInstanceState.getInt(KEY_CURRENT_TYPE, -1);
        SmallFileType[] fileTypes = SmallFileType.values();
        if (ordinal >= 0 && ordinal < fileTypes.length) {
            mCurrentType = fileTypes[ordinal];
        }
    }

    private void initUI() {
        mBinding.viewTopBar.tvTitle.setText(R.string.func_small_file_transfer);
        mBinding.viewTopBar.tvLeft.setOnClickListener(v -> requireActivity().finish());
        mBinding.viewTopBar.tvRight.setText(R.string.refresh);
        mBinding.viewTopBar.tvRight.setOnClickListener(v -> mViewModel.queryFiles(mCurrentType.getType(), true));

        SmallFileType[] fileTypes = SmallFileType.values();
        for (SmallFileType fileType : fileTypes) {
            mBinding.tlSmallFile.addTab(mBinding.tlSmallFile.newTab().setText(fileType.getNameRes()),
                    fileType == mCurrentType);
        }
        mBinding.tlSmallFile.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override
            public void onTabSelected(TabLayout.Tab tab) {
                int position = tab.getPosition();
                if (position < 0 || position >= fileTypes.length) return;
                mCurrentType = fileTypes[position];
                mViewModel.queryFiles(mCurrentType.getType());
            }

            @Override
            public void onTabUnselected(TabLayout.Tab tab) {

            }

            @Override
            public void onTabReselected(TabLayout.Tab tab) {
                mViewModel.queryFiles(mCurrentType.getType(), true);
            }
        });

        mAdapter = new SmallFileAdapter();
        mAdapter.setOnItemClickListener((adapter, view, position) -> {
            SmallFileItem item = mAdapter.getItem(position);
            if (null == item) return;
            if (item.getItemType() == SmallFileItem.TYPE_ADD) {
                mViewModel.addFile(item.getFileType());
            } else {
                handleFileAction(item);
            }
        });
        mAdapter.setOnItemChildClickListener((adapter, view, position) -> {
            if (view.getId() != R.id.tv_small_file_read) return;
            SmallFileItem item = mAdapter.getItem(position);
            if (null == item || item.getItemType() == SmallFileItem.TYPE_ADD) return;
            if (item.isDownloaded()) {
                openDetail(item);
            } else {
                mViewModel.downloadFile(item);
            }
        });
        mAdapter.setOnItemLongClickListener((adapter, view, position) -> {
            SmallFileItem item = mAdapter.getItem(position);
            if (null == item || item.getItemType() == SmallFileItem.TYPE_ADD) return false;
            showDeleteDialog(item);
            return true;
        });
        mBinding.rvSmallFile.setLayoutManager(new LinearLayoutManager(requireContext()));
        mBinding.rvSmallFile.setAdapter(mAdapter);
    }

    private void addObservers() {
        mViewModel.getFilesMLD().observe(getViewLifecycleOwner(), data -> {
            if (null == data || data.getType() != mCurrentType.getType()) return;
            mAdapter.setList(data.getItems());
            mBinding.pbSmallFileList.setVisibility(View.GONE);
        });
        mViewModel.getMessageMLD().observe(getViewLifecycleOwner(), resId -> {
            if (null == resId || resId == 0) return;
            showTips(resId);
            mViewModel.consumeMessage();
        });
        mViewModel.getLoadingMLD().observe(getViewLifecycleOwner(), loading ->
                mBinding.pbSmallFileList.setVisibility(Boolean.TRUE.equals(loading)
                        ? View.VISIBLE : View.GONE));
        mViewModel.getDownloadingMLD().observe(getViewLifecycleOwner(), downloading -> {
            if (Boolean.TRUE.equals(downloading)) {
                showLoading(getString(R.string.small_file_downloading), false);
            } else {
                dismissLoading();
            }
        });
    }

    private void handleFileAction(@NonNull SmallFileItem item) {
        if (item.isDownloaded()) {
            openDetail(item);
        } else {
            showNeedDownloadDialog(item);
        }
    }

    private void showNeedDownloadDialog(@NonNull SmallFileItem item) {
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.tips)
                .setMessage(R.string.small_file_need_download)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.small_file_download,
                        (dialog, which) -> mViewModel.downloadFile(item))
                .show();
    }

    private void openDetail(@NonNull SmallFileItem item) {
        SmallFileDetailFragment.startForResult(this, item.getFileType(), item.getId(), item.getSize());
    }

    private void showDeleteDialog(@NonNull SmallFileItem item) {
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.tips)
                .setMessage(getString(R.string.small_file_delete_confirm, item.getId()))
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.sure, (dialog, which) -> mViewModel.deleteFile(item))
                .show();
    }
}
