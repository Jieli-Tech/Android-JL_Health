package com.jieli.watchtesttool.ui.settings.log;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.ContentValues;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.RecyclerView;

import com.jieli.jl_rcsp.util.JL_Log;
import com.jieli.watchtesttool.R;
import com.jieli.watchtesttool.databinding.FragmentLogFileBinding;
import com.jieli.watchtesttool.ui.base.BaseFragment;
import com.jieli.watchtesttool.ui.widget.dialog.TipsDialog;
import com.jieli.watchtesttool.util.FileUtil;
import com.mcxtzhang.swipemenulib.SwipeMenuLayout;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Locale;

import permissions.dispatcher.NeedsPermission;
import permissions.dispatcher.OnPermissionDenied;
import permissions.dispatcher.OnShowRationale;
import permissions.dispatcher.PermissionRequest;
import permissions.dispatcher.PermissionUtils;
import permissions.dispatcher.RuntimePermissions;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 日志文件管理界面
 * @since 2026/10/20
 */
@RuntimePermissions
public class LogFileFragment extends BaseFragment {

    private FragmentLogFileBinding mBinding;
    private LogFileViewModel mViewModel;
    private LogFileAdapter mAdapter;

    public static LogFileFragment newInstance() {
        return new LogFileFragment();
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        mBinding = FragmentLogFileBinding.inflate(inflater, container, false);
        return mBinding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        mViewModel = new ViewModelProvider(this).get(LogFileViewModel.class);
        initUI();
        addObserver();
        mViewModel.readLogFiles();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        mBinding = null;
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        LogFileFragmentPermissionsDispatcher.onRequestPermissionsResult(this, requestCode, grantResults);
    }

    @NeedsPermission({Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE})
    public void readStoragePermissionAllow(String filePath) {
        dismissPermissionTipsDialog();
        copyFileToDownloadFolder(filePath);
    }

    @OnShowRationale({Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE})
    public void showRelationFromStoragePermission(PermissionRequest request) {
        request.proceed();
    }

    @OnPermissionDenied({Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE})
    public void onDeniedFromStoragePermission() {
        dismissPermissionTipsDialog();
        showTips(getString(R.string.missing_permission_desc));
    }

    private void initUI() {
        mBinding.viewToolBar.tvTitle.setText(R.string.log_file);
        mBinding.viewToolBar.tvLeft.setOnClickListener(v -> requireActivity().finish());
        mBinding.viewToolBar.tvRight.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, R.drawable.ic_delete_red, 0);
        mBinding.viewToolBar.tvRight.setOnClickListener(v -> confirmClearLog());
        mBinding.viewToolBar.tvRight.setVisibility(View.GONE);

        mAdapter = new LogFileAdapter();
        mAdapter.setOnItemClickListener((adapter, view, position) -> {
            File file = mAdapter.getItem(position);
            if (null != file) {
                tryToOpenFile(file.getPath());
            }
        });
        mAdapter.setOnItemChildClickListener((adapter, view, position) -> {
            File file = mAdapter.getItem(position);
            if (null == file) return;
            int id = view.getId();
            if (id == R.id.btn_download) {
                if (FileUtil.isFileInDownload(requireContext(), file.getName())) {
                    return;
                }
                tryToDownloadFile(file.getPath());
            } else if (id == R.id.btn_share) {
                tryToShareFile(file.getPath());
            } else if (id == R.id.btn_remove) {
                mViewModel.deleteFile(file.getPath());
                closeSwipeMenu(position);
            }
        });
        mBinding.rvLogFile.setAdapter(mAdapter);
        mAdapter.setEmptyView(R.layout.view_no_file);
    }

    private void addObserver() {
        mViewModel.mLogFilesMLD.observe(getViewLifecycleOwner(), files -> {
            if (null == mBinding) return;
            mAdapter.setList(null == files ? new ArrayList<>() : new ArrayList<>(files));
            boolean isEmpty = null == files || files.isEmpty();
            mBinding.viewToolBar.tvRight.setVisibility(isEmpty ? View.GONE : View.VISIBLE);
        });
        mViewModel.mOpResMLD.observe(getViewLifecycleOwner(), result -> {
            if (null == result || result.isSuccess()) return;
            String op = result.getOp() == LogFileViewModel.OP_DELETE_FILE ? getString(R.string.op_delete_file)
                    : result.getOp() == LogFileViewModel.OP_DELETE_FOLDER ? getString(R.string.op_delete_folder)
                    : String.valueOf(result.getOp());
            showTips(String.format(Locale.getDefault(), "%s%s.\n%s: %d, %s: %s",
                    op, getString(R.string.op_failed), getString(R.string.err_code), result.getCode(),
                    getString(R.string.err_msg), result.getMessage()));
        });
    }

    private void closeSwipeMenu(int position) {
        if (null == mBinding) return;
        RecyclerView.ViewHolder holder = mBinding.rvLogFile.findViewHolderForAdapterPosition(position);
        if (null != holder && holder.itemView instanceof SwipeMenuLayout) {
            ((SwipeMenuLayout) holder.itemView).quickClose();
        }
    }

    @SuppressLint("QueryPermissionsNeeded")
    private void tryToOpenFile(String filePath) {
        File file = new File(filePath);
        if (!file.exists()) {
            showTips(getString(R.string.file_not_found));
            return;
        }
        try {
            Uri uri = FileUtil.getUriByFile(requireContext(), file);
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(uri, "text/plain");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            if (null == intent.resolveActivity(requireContext().getPackageManager())) {
                showTips(getString(R.string.open_file_failed_by_other_app));
                return;
            }
            startActivity(intent);
        } catch (Exception e) {
            JL_Log.e(tag, "tryToOpenFile", "exception : " + e.getMessage());
            showTips(getString(R.string.open_file_exception));
        }
    }

    private void tryToDownloadFile(String filePath) {
        boolean hasPermission = PermissionUtils.hasSelfPermissions(requireContext(),
                Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE);
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q && !hasPermission) {
            showPermissionTipsDialog(getString(R.string.download_file_permission_tips));
            LogFileFragmentPermissionsDispatcher.readStoragePermissionAllowWithPermissionCheck(this, filePath);
            return;
        }
        copyFileToDownloadFolder(filePath);
    }

    private void copyFileToDownloadFolder(String filePath) {
        File file = new File(filePath);
        if (!file.exists()) {
            showTips(getString(R.string.file_not_found));
            return;
        }
        boolean success = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                ? copyToMediaStore(file) : copyToLegacyDownload(file);
        if (!success) {
            showTips(getString(R.string.download_file_exception));
            return;
        }
        String downloadPath = FileUtil.getDownloadFilePath(file.getName()).replace("/storage/emulated/0", "");
        showDownloadResultDialog(downloadPath);
        mAdapter.updateItemByFilePath(filePath);
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private boolean copyToMediaStore(File file) {
        ContentValues values = new ContentValues();
        values.put(MediaStore.Downloads.DISPLAY_NAME, file.getName());
        values.put(MediaStore.Downloads.MIME_TYPE, "text/plain");
        values.put(MediaStore.Downloads.RELATIVE_PATH,
                Environment.DIRECTORY_DOWNLOADS + "/" + FileUtil.DIR_JL_WATCH);
        Uri uri = requireContext().getContentResolver()
                .insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
        if (null == uri) return false;
        try (InputStream input = new FileInputStream(file);
             OutputStream output = requireContext().getContentResolver().openOutputStream(uri)) {
            if (null == output) return false;
            copyStream(input, output);
            return true;
        } catch (Exception e) {
            JL_Log.e(tag, "copyToMediaStore", "exception : " + e.getMessage());
            return false;
        }
    }

    private boolean copyToLegacyDownload(File file) {
        File target = new File(FileUtil.getDownloadFilePath(file.getName()));
        File parent = target.getParentFile();
        if (null != parent && !parent.exists() && !parent.mkdirs()) {
            return false;
        }
        try (InputStream input = new FileInputStream(file);
             OutputStream output = new FileOutputStream(target)) {
            copyStream(input, output);
            return true;
        } catch (Exception e) {
            JL_Log.e(tag, "copyToLegacyDownload", "exception : " + e.getMessage());
            return false;
        }
    }

    private void copyStream(InputStream input, OutputStream output) throws IOException {
        byte[] buffer = new byte[1024];
        int readSize;
        while ((readSize = input.read(buffer)) != -1) {
            output.write(buffer, 0, readSize);
        }
        output.flush();
    }

    private void tryToShareFile(String filePath) {
        File file = new File(filePath);
        if (!file.exists()) {
            showTips(getString(R.string.file_not_found));
            return;
        }
        try {
            Uri uri = FileUtil.getUriByFile(requireContext(), file);
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType("text/plain");
            intent.putExtra(Intent.EXTRA_STREAM, uri);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(intent, getString(R.string.share_log_file)));
        } catch (Exception e) {
            JL_Log.e(tag, "tryToShareFile", "exception : " + e.getMessage());
            showTips(getString(R.string.share_file_exception));
        }
    }

    private void showDownloadResultDialog(String filePath) {
        if (!isFragmentValid()) return;
        TipsDialog.Builder builder = new TipsDialog.Builder();
        builder.setCancelable(false);
        builder.title(getString(R.string.download_file_successful))
                .content(filePath)
                .confirmBtn(getString(R.string.sure), (dialog, view, data) -> dialog.dismiss())
                .build()
                .show(getChildFragmentManager(), "Download_Result");
    }

    private void confirmClearLog() {
        if (!isFragmentValid()) return;
        TipsDialog.Builder builder = new TipsDialog.Builder();
        builder.setCancelable(false);
        builder.title(getString(R.string.log_file))
                .content(getString(R.string.clear_log_confirm))
                .cancelBtn(getString(R.string.cancel), (dialog, view, data) -> dialog.dismiss())
                .confirmBtn(getString(R.string.sure), (dialog, view, data) -> {
                    dialog.dismiss();
                    mViewModel.clearLog();
                })
                .build()
                .show(getChildFragmentManager(), "Clear_Log_Confirm");
    }
}
