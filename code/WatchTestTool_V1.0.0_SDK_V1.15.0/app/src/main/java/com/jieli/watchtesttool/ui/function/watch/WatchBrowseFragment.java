package com.jieli.watchtesttool.ui.function.watch;

import android.app.AlertDialog;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.GridLayoutManager;

import com.google.android.material.tabs.TabLayout;
import com.jieli.jl_fatfs.model.FatFile;
import com.jieli.jl_rcsp.interfaces.watch.OnWatchOpCallback;
import com.jieli.jl_rcsp.model.base.BaseError;
import com.jieli.watchtesttool.R;
import com.jieli.watchtesttool.data.bean.device.WatchInfo;
import com.jieli.watchtesttool.databinding.FragmentWatchBrowseBinding;
import com.jieli.watchtesttool.tool.test.ITestTask;
import com.jieli.watchtesttool.tool.test.LogDialog;
import com.jieli.watchtesttool.tool.test.fattask.FatDeleteWatchTask;
import com.jieli.watchtesttool.tool.test.fattask.FatInsertBgTask;
import com.jieli.watchtesttool.tool.test.fattask.FatInsertWatchTask;
import com.jieli.watchtesttool.tool.watch.WatchManager;
import com.jieli.watchtesttool.ui.base.BaseFragment;
import com.jieli.watchtesttool.ui.function.watch.adapter.WatchBrowseAdapter;
import com.jieli.watchtesttool.ui.function.watch.model.WatchBrowseData;
import com.jieli.watchtesttool.ui.function.watch.model.WatchBrowseItem;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * @author : chensenhua
 * @e-mail : chensenhua@zh-jieli.com
 * @date : 6/9/21
 * @desc : 表盘浏览
 */
public class WatchBrowseFragment extends BaseFragment {
    private static final int SPAN_COUNT = 3;

    private final WatchManager mWatchManager = WatchManager.getInstance();

    private FragmentWatchBrowseBinding mBinding;
    private WatchBrowseViewModel mViewModel;
    private WatchBrowseAdapter mAdapter;

    private List<WatchBrowseItem> mWatchItems = new ArrayList<>();
    private List<WatchBrowseItem> mBackgroundItems = new ArrayList<>();

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        mBinding = FragmentWatchBrowseBinding.inflate(inflater, container, false);
        return mBinding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        mViewModel = new ViewModelProvider(this).get(WatchBrowseViewModel.class);
        initUI();
        addObservers();
        mViewModel.loadWatchFiles();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        mBinding = null;
    }

    private void initUI() {
        mBinding.viewTopBar.tvTitle.setText(R.string.func_watch_browse);
        mBinding.viewTopBar.tvLeft.setOnClickListener(v -> requireActivity().finish());

        mBinding.tlWatch.addTab(mBinding.tlWatch.newTab().setText(R.string.watch_face), true);
        mBinding.tlWatch.addTab(mBinding.tlWatch.newTab().setText(R.string.watch_background));
        mBinding.tlWatch.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override
            public void onTabSelected(TabLayout.Tab tab) {
                showWatchList(tab.getPosition());
            }

            @Override
            public void onTabUnselected(TabLayout.Tab tab) {

            }

            @Override
            public void onTabReselected(TabLayout.Tab tab) {

            }
        });

        mAdapter = new WatchBrowseAdapter();
        mAdapter.setEmptyView(R.layout.view_file_empty);
        mAdapter.setOnItemClickListener((adapter, view, position) -> handleItemClick(mAdapter.getItem(position)));
        mAdapter.setOnItemLongClickListener((adapter, view, position) -> {
            WatchBrowseItem item = mAdapter.getItem(position);
            if (null == item || item.getType() == WatchBrowseItem.TYPE_ADD) return false;
            showDeleteDialog(item);
            return true;
        });
        mBinding.rvWatch.setLayoutManager(new GridLayoutManager(requireContext(), SPAN_COUNT));
        mBinding.rvWatch.setAdapter(mAdapter);
        showWatchList(0);
    }

    private void addObservers() {
        mViewModel.getDataMLD().observe(getViewLifecycleOwner(), data -> {
            if (null == mBinding || null == data) return;
            mWatchItems = data.getWatchItems();
            mBackgroundItems = data.getBackgroundItems();
            showWatchList(mBinding.tlWatch.getSelectedTabPosition());
        });
        mViewModel.getErrorMLD().observe(getViewLifecycleOwner(), message -> {
            if (null != message && !message.isEmpty()) {
                showTips(message);
            }
        });
    }

    private void showWatchList(int position) {
        if (null == mBinding || null == mAdapter) return;
        List<WatchBrowseItem> list = position == 1 ? mBackgroundItems : mWatchItems;
        mAdapter.setList(list);
    }

    private void handleItemClick(@Nullable WatchBrowseItem item) {
        if (null == item) return;
        switch (item.getType()) {
            case WatchBrowseItem.TYPE_ADD:
                showAddFileDialog(mBinding.tlWatch.getSelectedTabPosition() == 1);
                break;
            case WatchBrowseItem.TYPE_WATCH:
                if (item.isCurrent()) {
                    showTips(R.string.already_current_watch_face);
                } else {
                    setCurrentWatch(item.getWatchInfo());
                }
                break;
            case WatchBrowseItem.TYPE_BACKGROUND:
                if (item.isCurrent()) {
                    showTips(R.string.already_current_watch_background);
                } else {
                    enableWatchBackground(item.getBackgroundFile());
                }
                break;
        }
    }

    private void showAddFileDialog(boolean isBackground) {
        if (null == mViewModel) return;
        List<File> files = mViewModel.getLocalWatchFiles(isBackground);
        if (files.isEmpty()) {
            showTips(R.string.folder_none_file);
            return;
        }
        String[] names = new String[files.size()];
        for (int i = 0; i < files.size(); i++) {
            names[i] = files.get(i).getName();
        }
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.file_selector)
                .setItems(names, (dialog, which) -> insertWatchFile(files.get(which), isBackground))
                .show();
    }

    private void insertWatchFile(File file, boolean isBackground) {
        ITestTask task = isBackground
                ? new FatInsertBgTask(mWatchManager, file.getPath())
                : new FatInsertWatchTask(mWatchManager, file.getPath());
        startTask(task, R.string.insert_watch_success, R.string.insert_watch_failed, mViewModel::loadWatchFiles);
    }

    private void setCurrentWatch(@Nullable WatchInfo watchInfo) {
        if (null == watchInfo || null == watchInfo.getFatFile()) return;
        mWatchManager.setCurrentWatchInfo(watchInfo.getFatFile().getPath(), new OnWatchOpCallback<FatFile>() {
            @Override
            public void onSuccess(FatFile result) {
                if (!isFragmentValid()) return;
                showTips(R.string.set_watch_face_success);
                mViewModel.loadWatchFiles();
            }

            @Override
            public void onFailed(BaseError error) {
                if (!isFragmentValid()) return;
                showTips(R.string.set_watch_face_failed);
            }
        });
    }

    private void enableWatchBackground(@Nullable FatFile backgroundFile) {
        if (null == backgroundFile) return;
        mWatchManager.enableCustomWatchBg(backgroundFile.getPath(), new OnWatchOpCallback<FatFile>() {
            @Override
            public void onSuccess(FatFile result) {
                if (!isFragmentValid()) return;
                showTips(R.string.set_watch_background_success);
                mViewModel.loadWatchFiles();
            }

            @Override
            public void onFailed(BaseError error) {
                if (!isFragmentValid()) return;
                showTips(R.string.set_watch_background_failed);
            }
        });
    }

    private void showDeleteDialog(@NonNull WatchBrowseItem item) {
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.tips)
                .setMessage(String.format(Locale.getDefault(), "%s: %s",
                        getString(R.string.whether_delete_file), item.getName()))
                .setPositiveButton(R.string.sure, (dialog, which) -> deleteItem(item))
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void deleteItem(@NonNull WatchBrowseItem item) {
        ITestTask task;
        if (item.getType() == WatchBrowseItem.TYPE_WATCH) {
            WatchInfo watchInfo = item.getWatchInfo();
            if (null == watchInfo || null == watchInfo.getFatFile()) return;
            task = new FatDeleteWatchTask(mWatchManager, watchInfo);
        } else {
            FatFile backgroundFile = item.getBackgroundFile();
            if (null == backgroundFile) return;
            task = new FatDeleteWatchTask(mWatchManager, backgroundFile);
        }
        startTask(task, R.string.delete_file_success, R.string.delete_file_failure, mViewModel::refreshAfterDelete);
    }

    private void startTask(@NonNull ITestTask task, int successTips, int failedTips, @Nullable Runnable onSuccess) {
        LogDialog logDialog = new LogDialog(task, v -> task.stopTest());
        logDialog.setNextTask(error -> {
            if (!isFragmentValid()) return;
            if (error.code == 0) {
                showTips(successTips);
                if (null != onSuccess) {
                    onSuccess.run();
                }
            } else {
                showTips(failedTips);
            }
        });
        logDialog.show(getChildFragmentManager(), LogDialog.class.getSimpleName());
        task.startTest();
    }
}
