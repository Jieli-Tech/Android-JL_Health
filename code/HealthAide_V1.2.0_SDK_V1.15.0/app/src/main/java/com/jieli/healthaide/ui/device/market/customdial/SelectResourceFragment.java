package com.jieli.healthaide.ui.device.market.customdial;

import android.Manifest;
import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.text.TextUtils;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;

import com.jieli.healthaide.HealthApplication;
import com.jieli.healthaide.R;
import com.jieli.healthaide.tool.customdial.model.CustomDialInfo;
import com.jieli.healthaide.ui.base.DeviceCtrlFragment;
import com.jieli.healthaide.ui.widget.ResultDialog;
import com.jieli.healthaide.ui.dialog.SelectResourceWayDialog;
import com.jieli.healthaide.ui.widget.upgrade_dialog.UpdateResourceDialog;
import com.jieli.healthaide.util.AppUtil;
import com.jieli.healthaide.util.CustomDialUtil;
import com.jieli.healthaide.util.FileUtil;
import com.jieli.healthaide.util.FormatUtil;
import com.jieli.jl_rcsp.constant.WatchError;
import com.jieli.jl_rcsp.interfaces.rcsp.OnActionCallback;
import com.jieli.jl_rcsp.model.base.BaseError;
import com.jieli.jl_rcsp.util.JL_Log;
import com.jieli.jl_rcsp.util.WatchFileUtil;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import permissions.dispatcher.NeedsPermission;
import permissions.dispatcher.OnNeverAskAgain;
import permissions.dispatcher.OnPermissionDenied;
import permissions.dispatcher.OnShowRationale;
import permissions.dispatcher.PermissionRequest;
import permissions.dispatcher.PermissionUtils;
import permissions.dispatcher.RuntimePermissions;

/**
 * SelectResourceFragment
 *
 * <p>
 * 自定义表盘资源存储结构图<br/>
 *
 * </p>
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/2/5
 * note: 选择资源界面
 */
@RuntimePermissions
public abstract class SelectResourceFragment extends DeviceCtrlFragment {

    public static final int MAX_RESOURCE_SIZE = 10;

    private final ExecutorService service = Executors.newSingleThreadExecutor();

    private final Handler uiHandler = new Handler(Looper.getMainLooper());

    /**
     * 参数封装
     */
    private Wrapper wrapper;

    private UpdateResourceDialog updateResourceDialog;
    private ResultDialog resultDialog;

    /**
     * 选择多个资源
     */
    private final ActivityResultLauncher<Intent> albumLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (null == result || result.getResultCode() != Activity.RESULT_OK || null == wrapper) {
                    callbackFailed(new BaseError(WatchError.ERR_CANCEL_OP));
                    return;
                }
                final Intent data = result.getData();
                if (null == data) {
                    callbackFailed(new BaseError(WatchError.ERR_OP_FAILED, "No Photo"));
                    return;
                }
                List<Uri> filePathList = new ArrayList<>();
                final ClipData clipData = data.getClipData();
                if (null != clipData) {
                    for (int i = 0; i < clipData.getItemCount(); i++) {
                        filePathList.add(clipData.getItemAt(i).getUri());
                    }
                } else if (data.getData() != null) {
                    // 单选情况（部分设备即使多选也可能走这里）
                    filePathList.add(data.getData());
                }
                final int resourceType = wrapper.getResourceType();
                //复制资源到内部空间
                copyResource(resourceType, filePathList);
            });

    private final ActivityResultLauncher<Intent> cameraLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (null == result || result.getResultCode() != Activity.RESULT_OK || null == wrapper) {
                    callbackFailed(new BaseError(WatchError.ERR_CANCEL_OP));
                    return;
                }
                final Intent data = result.getData();
                Uri uri = null == data ? null : data.getData();
                if (null == uri) {
                    uri = wrapper.getCameraUri();
                }
                //拍照 或者 录像完成
                List<Uri> list = new ArrayList<>();
                list.add(uri);
                final int resourceType = wrapper.getResourceType();
                //复制资源到内部空间
                copyResource(resourceType, list);
            });


    public SelectResourceFragment(boolean isFinishWhenDisconnect, boolean isForeverObserverConnection) {
        super(isFinishWhenDisconnect, isForeverObserverConnection);
    }

    public SelectResourceFragment() {
        super();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        SelectResourceFragmentPermissionsDispatcher.onRequestPermissionsResult(this, requestCode, grantResults);
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        service.shutdown();
        uiHandler.removeCallbacksAndMessages(null);
        dismissUpdateResourceDialog();
        dismissResultDialog();
    }

    @NeedsPermission({Manifest.permission.CAMERA,})
    public void requestCameraPermission() {
        disPermissionTipsDialog();
        tryToSelectResourceByCamera();
    }

    @OnShowRationale({Manifest.permission.CAMERA,})
    public void onCameraPermissionShowRelation(PermissionRequest request) {
        if (null != request) {
            request.proceed();
        }
    }

    @OnPermissionDenied({Manifest.permission.CAMERA,})
    public void onCameraPermissionDenied() {
        disPermissionTipsDialog();
        callbackFailed(new BaseError(WatchError.ERR_OP_FAILED, "Lack of camera permission."));
    }

    @OnNeverAskAgain({Manifest.permission.CAMERA,})
    public void onCameraPermissionNeverAskAgain() {
        onCameraPermissionDenied();
    }

    protected abstract String getOutputDirPath(@CustomDialInfo.ResourceType int resourceType);

    public void selectResourceByCamera(int resourceType, OnActionCallback<List<Uri>> callback) {
        this.wrapper = new Wrapper(resourceType, callback);
        if (!PermissionUtils.hasSelfPermissions(requireContext(), Manifest.permission.CAMERA)) {
            showPermissionTipsDialog(getString(R.string.permissions_camera_explain));
            SelectResourceFragmentPermissionsDispatcher.requestCameraPermissionWithPermissionCheck(this);
            return;
        }
        tryToSelectResourceByCamera();
    }


    public void selectResourceFromAlbum(@CustomDialInfo.ResourceType int resourceType, OnActionCallback<List<Uri>> callback) {
        this.wrapper = new Wrapper(resourceType, callback);
        JL_Log.d(tag, "selectResourceFromAlbum", "resourceType : " + resourceType);
        boolean isSelectVideo = resourceType == CustomDialInfo.RESOURCE_TYPE_GIF_VIDEO || resourceType == CustomDialInfo.RESOURCE_TYPE_VIDEO;
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT)
                .setType(isSelectVideo ? "video/*" : "image/*")
                .addCategory(Intent.CATEGORY_OPENABLE);
        String[] mimeTypes = isSelectVideo ? new String[]{"video/mp4", "video/avi"} : new String[]{"image/jpeg", "image/png"};
        intent.putExtra(Intent.EXTRA_MIME_TYPES, mimeTypes);
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, resourceType == CustomDialInfo.RESOURCE_TYPE_GIF);
        albumLauncher.launch(intent);
    }

    protected void asyncRun(Runnable runnable) {
        if (null == runnable || service.isShutdown()) return;
        service.submit(runnable);
    }

    protected void runInMainThread(Runnable runnable) {
        if (null == runnable) return;
        boolean isInMainThread = Thread.currentThread().equals(Looper.getMainLooper().getThread());
        if (isInMainThread) {
            runnable.run();
            return;
        }
        uiHandler.post(runnable);
    }

    protected String getUID() {
        return HealthApplication.getAppViewModel().getUid();
    }

    protected void showSelectResourceWayDialog(@CustomDialInfo.ResourceType int resType, OnActionCallback<List<Uri>> callback) {
        if (!isFragmentValid()) return;
        new SelectResourceWayDialog.Builder(resType, way -> {
            if (way == SelectResourceWayDialog.WAY_CAMERA) {
                selectResourceByCamera(resType, callback);
                return;
            }
            selectResourceFromAlbum(resType, callback);
        }).build().show(getChildFragmentManager(), SelectResourceWayDialog.class.getSimpleName());
    }

    protected void showUpdateResourceDialog(String name, int progress) {
        if (!isFragmentValid()) return;
        if (null == updateResourceDialog) {
            updateResourceDialog = new UpdateResourceDialog.Builder()
                    .setTitle(getString(R.string.update_resource_tips, 1, 1))
                    .setName(name)
                    .setProgress(progress)
                    .create();
        } else {
            updateResourceDialog.updateView(updateResourceDialog.getBuilder().setName(name).setProgress(progress));
        }
        if (!updateResourceDialog.isShow()) {
            updateResourceDialog.show(getChildFragmentManager(), UpdateResourceDialog.class.getSimpleName());
        }
    }

    protected void dismissUpdateResourceDialog() {
        if (!isFragmentValid()) return;
        if (updateResourceDialog != null) {
            if (updateResourceDialog.isShow()) {
                updateResourceDialog.dismiss();
            }
            updateResourceDialog = null;
        }
    }

    protected void showResultDialog(boolean isOk, int resId, String text) {
        if (isDetached() || !isAdded()) return;
        if (null == resultDialog) {
            resultDialog = new ResultDialog.Builder()
                    .setCancel(false)
                    .setResultCode(isOk ? 1 : 0)
                    .setImgId(resId)
                    .setResult(text)
                    .setBtnText(getString(R.string.sure))
                    .create();
            resultDialog.setOnResultListener(isOk1 -> {
                dismissResultDialog();
                if (isOk1 == 0) {
                    finish();
                }
            });
        }
        if (!resultDialog.isShow()) {
            resultDialog.show(getChildFragmentManager(), ResultDialog.class.getSimpleName());
        }
    }

    protected void dismissResultDialog() {
        if (isDetached() || !isAdded()) return;
        if (resultDialog != null) {
            if (resultDialog.isShow()) {
                resultDialog.dismiss();
            }
            resultDialog = null;
        }
    }

    private String getFileSuffix(String fileName) {
        if (null == fileName) return null;
        int index = fileName.lastIndexOf(".");
        if (index != -1) {
            return fileName.substring(fileName.lastIndexOf("."));
        }
        return fileName;
    }

    private String getOutputFileName(@CustomDialInfo.ResourceType int resourceType, int index, Uri uri) {
        String fileName = FileUtil.getFileNameByUri(requireContext(), uri);
        String suffix = getFileSuffix(fileName);
        if (resourceType == CustomDialInfo.RESOURCE_TYPE_GIF) { //动态相册
            if (CustomDialUtil.GIF_FORMAT.equalsIgnoreCase(suffix)) { //Gif文件
                return CustomDialUtil.GIF_FILE_PREFIX + FormatUtil.formatTime() + CustomDialUtil.GIF_FORMAT;
            }
            if (suffix == null) { //默认图片格式
                suffix = CustomDialUtil.IMAGE_SUFFIX;
            }
            return CustomDialUtil.IMAGE_FILE_PREFIX + index + suffix;
        }
        if (resourceType == CustomDialInfo.RESOURCE_TYPE_GIF_VIDEO || resourceType == CustomDialInfo.RESOURCE_TYPE_VIDEO) { //视频资源
            if (suffix == null) { //默认是MP4格式
                suffix = CustomDialUtil.MP4_FORMAT;
            }
            return CustomDialUtil.VIDEO_FILE_PREFIX + FormatUtil.formatTime() + suffix;
        }
        if (suffix == null) {
            suffix = CustomDialUtil.IMAGE_SUFFIX;
        }
        return CustomDialUtil.BITMAP_FILE_PREFIX + FormatUtil.formatTime() + suffix;
    }

    private void tryToSelectResourceByCamera() {
        if (null == wrapper) return;
        int resourceType = wrapper.getResourceType();
        JL_Log.d(tag, "tryToSelectResourceByCamera", "resourceType : " + resourceType);
        boolean isSelectVideo = resourceType == CustomDialInfo.RESOURCE_TYPE_GIF_VIDEO || resourceType == CustomDialInfo.RESOURCE_TYPE_VIDEO;
        Intent intent = new Intent(isSelectVideo ? MediaStore.ACTION_VIDEO_CAPTURE : MediaStore.ACTION_IMAGE_CAPTURE);
        if (isSelectVideo) {
            intent.putExtra(MediaStore.EXTRA_DURATION_LIMIT, 20);
            intent.putExtra(MediaStore.EXTRA_VIDEO_QUALITY, 1);
        }
        String outputPath = getOutputDirPath(resourceType) + File.separator + getOutputFileName(resourceType, 0, null);
        Uri uri = FileUtil.getUriByFile(requireContext(), new File(outputPath));
        wrapper.setCameraUri(uri);
        intent.putExtra(MediaStore.EXTRA_OUTPUT, uri);
        cameraLauncher.launch(intent);
    }

    private void copyResource(@CustomDialInfo.ResourceType int resourceType, List<Uri> files) {
        if (null == files || files.isEmpty()) {
            callbackFailed(new BaseError(WatchError.ERR_MISSING_FILE_DATA));
            return;
        }
        final List<Uri> targetFiles = new ArrayList<>();
        //数量判断
        if (resourceType == CustomDialInfo.RESOURCE_TYPE_GIF) {
            for (Uri uri : files) {
                String fileName = FileUtil.getFileNameByUri(requireContext(), uri);
                if (FileUtil.isGif(fileName)) {
                    targetFiles.clear();
                    targetFiles.add(uri);
                    break;
                }
                if (targetFiles.size() >= MAX_RESOURCE_SIZE) {
                    showTips(getString(R.string.select_photo_limit));
                    break;
                }
                if (!targetFiles.contains(uri)) {
                    targetFiles.add(uri);
                }
            }
        } else {
            targetFiles.addAll(files);
        }
        if (targetFiles.isEmpty()) {
            callbackFailed(new BaseError(WatchError.ERR_MISSING_FILE_DATA));
            return;
        }

        asyncRun(() -> {
            List<Uri> list = new ArrayList<>();
            String outputDirPath = getOutputDirPath(resourceType);
            int seq = 0;
            if (resourceType == CustomDialInfo.RESOURCE_TYPE_GIF) { //生成原图文件夹
                File file = new File(outputDirPath);
                File srcDir = new File(file, CustomDialUtil.DIR_SRC);
                if (srcDir.exists()) {
                    outputDirPath = srcDir.getAbsolutePath();
                } else if (srcDir.mkdir()) {
                    outputDirPath = srcDir.getAbsolutePath();
                }
                seq = getMaxSeqByFilePath(outputDirPath) + 1;
            }
            JL_Log.d(tag, "copyResource", "resourceType : " + resourceType + ", seq : " + seq + ",\n outputDirPath : " + outputDirPath);
            for (int i = 0; i < targetFiles.size(); i++) {
                Uri uri = targetFiles.get(i);
                int index = seq + i;
                String outputPath = outputDirPath + File.separator + getOutputFileName(resourceType, index, uri);
                File outputFile = new File(outputPath);
                JL_Log.d(tag, "copyResource", "uri : " + uri + "\n outputPath : " + outputPath);
                if (!outputFile.exists() && !AppUtil.copyFile(requireContext(), uri, outputPath)) {
                    showTips("Failed to save file.\n Output file path : " + outputPath);
                    continue;
                }
                list.add(Uri.fromFile(outputFile));
            }
            callbackSuccess(list);
        });
    }

    private int getMaxSeqByFilePath(String dirPath) {
        File dirFile = new File(dirPath);
        if (!dirFile.exists()) return 0;
        if (!dirFile.isDirectory()) return 0;
        File[] files = dirFile.listFiles();
        if (null == files || files.length == 0) {
            return 0;
        }
        int seq = 0;
        for (File file : files) {
            String fileName = WatchFileUtil.getNameNoSuffix(file.getName());
            JL_Log.d(tag, "getMaxSeqByFilePath", "fileName : " + fileName);
            fileName = fileName.replaceAll(CustomDialUtil.IMAGE_FILE_PREFIX, "");
            try {
                if (TextUtils.isDigitsOnly(fileName)) {
                    int number = Integer.parseInt(fileName);
                    if (seq < number) {
                        seq = number;
                    }
                }
            } catch (Exception ignore) {

            }
        }
        return seq;
    }

    private void callbackSuccess(List<Uri> files) {
        JL_Log.w(tag, "callbackSuccess", "file size : " + (null == files ? 0 : files.size()));
        if (null == wrapper) return;
        final OnActionCallback<List<Uri>> callback = wrapper.getCallback();
        wrapper = null;
        if (null != callback) {
            runInMainThread(() -> callback.onSuccess(files));
        }
    }

    private void callbackFailed(BaseError error) {
        JL_Log.w(tag, "callbackFailed", "" + error);
        if (null == wrapper) return;
        final OnActionCallback<List<Uri>> callback = wrapper.getCallback();
        wrapper = null;
        if (null != callback && null != error) {
            runInMainThread(() -> callback.onFail(error));
        }
    }

    private static class Wrapper {
        /**
         * 资源类型
         */
        @CustomDialInfo.ResourceType
        private final int resourceType;
        /**
         * 结果回调
         */
        private final OnActionCallback<List<Uri>> callback;

        /**
         * 摄像头资源链接
         */
        private Uri cameraUri;

        public Wrapper(int resourceType, OnActionCallback<List<Uri>> callback) {
            this.resourceType = resourceType;
            this.callback = callback;
        }

        public int getResourceType() {
            return resourceType;
        }

        public OnActionCallback<List<Uri>> getCallback() {
            return callback;
        }

        public Uri getCameraUri() {
            return cameraUri;
        }

        public Wrapper setCameraUri(Uri cameraUri) {
            this.cameraUri = cameraUri;
            return this;
        }
    }
}
