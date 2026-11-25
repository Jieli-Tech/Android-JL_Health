package com.jieli.watchtesttool.ui.function.file.small;

import android.app.Activity;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.jieli.watchtesttool.R;
import com.jieli.watchtesttool.databinding.FragmentSmallFileDetailBinding;
import com.jieli.watchtesttool.ui.ContentActivity;
import com.jieli.watchtesttool.ui.base.BaseFragment;
import com.jieli.watchtesttool.ui.function.file.small.adapter.SmallFileFieldAdapter;
import com.jieli.watchtesttool.ui.function.file.small.cache.SmallFileCache;
import com.jieli.watchtesttool.ui.function.file.small.model.SmallFileContent;
import com.jieli.watchtesttool.ui.function.file.small.model.SmallFileField;
import com.jieli.watchtesttool.ui.function.file.small.model.SmallFileItem;
import com.jieli.watchtesttool.ui.function.file.small.model.SmallFileType;
import com.jieli.watchtesttool.ui.function.file.small.parser.SmallFileParser;
import com.jieli.watchtesttool.util.FileUtil;

import java.util.ArrayList;
import java.util.List;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 小文件内容详情/编辑界面
 * @since 2026/10/26
 */
public class SmallFileDetailFragment extends BaseFragment {
    public static final int REQUEST_EDIT = 0x1001;
    public static final String KEY_TYPE = "KEY_TYPE";
    public static final String KEY_ID = "KEY_ID";
    public static final String KEY_SIZE = "KEY_SIZE";

    private FragmentSmallFileDetailBinding mBinding;
    private SmallFileViewModel mViewModel;
    private SmallFileFieldAdapter mAdapter;
    private SmallFileContent mContent;

    private byte mFileType;
    private short mFileId;
    private int mFileSize;

    public static void startForResult(@NonNull Fragment fragment, byte type, short id, int size) {
        Bundle args = new Bundle();
        args.putByte(KEY_TYPE, type);
        args.putShort(KEY_ID, id);
        args.putInt(KEY_SIZE, size);
        ContentActivity.startContentActivityForResult(fragment,
                SmallFileDetailFragment.class.getCanonicalName(), args, REQUEST_EDIT);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        mBinding = FragmentSmallFileDetailBinding.inflate(inflater, container, false);
        return mBinding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        readArguments();
        mViewModel = new ViewModelProvider(this).get(SmallFileViewModel.class);
        initUI();
        addObservers();
        loadContent();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        mBinding = null;
    }

    private void readArguments() {
        Bundle args = requireArguments();
        mFileType = args.getByte(KEY_TYPE);
        mFileId = args.getShort(KEY_ID);
        mFileSize = args.getInt(KEY_SIZE);
    }

    private void initUI() {
        requireActivity().getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        SmallFileType fileType = SmallFileType.fromType(mFileType);
        mBinding.viewTopBar.tvTitle.setText(fileType.getNameRes());
        mBinding.viewTopBar.tvDesc.setVisibility(View.VISIBLE);
        mBinding.viewTopBar.tvDesc.setText(String.format("%s  %s",
                getString(R.string.small_file_id_format, mFileId),
                getString(R.string.small_file_size_format, FileUtil.formatFileSize(mFileSize))));
        mBinding.viewTopBar.tvLeft.setOnClickListener(v -> requireActivity().finish());

        mAdapter = new SmallFileFieldAdapter(new ArrayList<>());
        mBinding.rvSmallFileDetail.setAdapter(mAdapter);
        mBinding.btnSmallFileSave.setEnabled(false);
        mBinding.btnSmallFileSave.setOnClickListener(v -> saveContent());
        mBinding.btnSmallFileCancel.setOnClickListener(v -> requireActivity().finish());
        mBinding.tvSmallFileDetailRetry.setOnClickListener(v -> loadContent());
    }

    private void addObservers() {
        mViewModel.getContentMLD().observe(getViewLifecycleOwner(), content -> {
            if (null == content) return;
            showPageContent(content);
            mViewModel.consumeContent();
        });
        mViewModel.getMessageMLD().observe(getViewLifecycleOwner(), resId -> {
            if (null == resId || resId == 0) return;
            showTips(resId);
            mViewModel.consumeMessage();
            if (null == mContent) {
                showPageRetry();
            }
        });
        mViewModel.getUpdateResultMLD().observe(getViewLifecycleOwner(), result -> {
            if (null == result) return;
            mViewModel.consumeUpdateResult();
            if (result) {
                requireActivity().setResult(Activity.RESULT_OK);
                requireActivity().finish();
            } else {
                mBinding.btnSmallFileSave.setEnabled(true);
            }
        });
    }

    private void loadContent() {
        mContent = null;
        mAdapter.setList(new ArrayList<>());
        showPageLoading();
        byte[] data = SmallFileCache.read(mFileType, mFileId);
        if (null != data) {
            List<SmallFileField> fields = SmallFileParser.parse(requireContext(), mFileType, data);
            showPageContent(new SmallFileContent(mFileType, mFileId, data.length, data, fields));
            return;
        }
        mViewModel.readFile(SmallFileItem.createFile(mFileType, mFileId, mFileSize));
    }

    private void saveContent() {
        if (null == mContent) return;
        byte[] data = mContent.applyFields();
        if (null == data) {
            showTips(R.string.small_file_invalid_value);
            return;
        }
        mBinding.btnSmallFileSave.setEnabled(false);
        mViewModel.updateFile(mContent, data);
    }

    private void showPageLoading() {
        mBinding.pbSmallFileDetail.setVisibility(View.VISIBLE);
        mBinding.tvSmallFileDetailRetry.setVisibility(View.GONE);
        mBinding.rvSmallFileDetail.setVisibility(View.GONE);
        mBinding.btnSmallFileSave.setEnabled(false);
    }

    private void showPageRetry() {
        mBinding.pbSmallFileDetail.setVisibility(View.GONE);
        mBinding.tvSmallFileDetailRetry.setVisibility(View.VISIBLE);
        mBinding.rvSmallFileDetail.setVisibility(View.GONE);
        mBinding.btnSmallFileSave.setEnabled(false);
    }

    private void showPageContent(@NonNull SmallFileContent content) {
        mContent = content;
        mAdapter.setList(content.getFields());
        mBinding.pbSmallFileDetail.setVisibility(View.GONE);
        mBinding.tvSmallFileDetailRetry.setVisibility(View.GONE);
        mBinding.rvSmallFileDetail.setVisibility(View.VISIBLE);
        mBinding.btnSmallFileSave.setEnabled(true);
    }
}
