package com.jieli.healthaide.ui.device.market.customdial;

import android.text.TextUtils;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.jieli.healthaide.data.constant.Shape;
import com.jieli.healthaide.tool.aiui.model.OpResult;
import com.jieli.healthaide.tool.aiui.model.StateResult;
import com.jieli.healthaide.ui.device.watch.bean.ResourceFile;
import com.jieli.healthaide.util.CustomDialUtil;
import com.jieli.healthaide.util.FileUtil;
import com.jieli.healthaide.util.image.GifUtil;
import com.jieli.healthaide.util.image.ImageCropper;
import com.jieli.jl_rcsp.interfaces.rcsp.OnActionCallback;
import com.jieli.jl_rcsp.model.base.BaseError;
import com.jieli.jl_rcsp.util.JL_Log;
import com.jieli.jl_rcsp.util.WatchFileUtil;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * MaterialsViewModel
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/2/28
 * note: 素材界面逻辑实现
 */
public class ResourceViewModel extends ViewModel {

    private final String tag = getClass().getSimpleName();

    private final ExecutorService threadPool = Executors.newSingleThreadExecutor();

    private final MutableLiveData<List<ResourceFile>> resourcesMLD = new MutableLiveData<>();
    private final MutableLiveData<StateResult<String>> gifProcessStateMLD = new MutableLiveData<>();

    public LiveData<List<ResourceFile>> getResourceListMLD() {
        return resourcesMLD;
    }

    public LiveData<StateResult<String>> getGifProcessStateMLD() {
        return gifProcessStateMLD;
    }

    @Override
    protected void onCleared() {
        super.onCleared();
        if (!threadPool.isShutdown()) {
            threadPool.shutdownNow();
        }
    }

    public void readResources(String filePath) {
        if (null == filePath) return;
        File dirFile = new File(filePath);
        if (!dirFile.exists()) {
            resourcesMLD.postValue(new ArrayList<>());
            return;
        }
        if (!dirFile.isDirectory()) {
            List<ResourceFile> files = new ArrayList<>();
            files.add(new ResourceFile(filePath));
            resourcesMLD.postValue(files);
            return;
        }
        File[] files = dirFile.listFiles();
        if (null == files || files.length == 0) {
            resourcesMLD.postValue(new ArrayList<>());
            return;
        }
        List<ResourceFile> resourceFiles = new ArrayList<>();
        for (File file : files) {
            resourceFiles.add(new ResourceFile(file.getPath()));
        }
        resourcesMLD.postValue(resourceFiles);
    }

    public void deleteResources(List<ResourceFile> resourceFiles) {
        if (null == resourceFiles || resourceFiles.isEmpty()) return;
        for (ResourceFile resourceFile : resourceFiles) {
            String filePath = resourceFile.getFilePath();
            String cropFilePath = CustomDialUtil.getCropFilePath(filePath);
            File file = new File(cropFilePath);
            FileUtil.deleteFile(file);
            file = new File(filePath);
            FileUtil.deleteFile(file);
        }
    }


    public void processGif(String filePath, float duration, int frameRate,
                           int width, int height, boolean isCircle, int radius) {
        if (gifProcessStateMLD.getValue() != null && gifProcessStateMLD.getValue().getState() >= StateResult.STATE_START) {
            JL_Log.d(tag, "processGif", "It is working.");
            return;
        }
        gifProcessStateMLD.setValue(new StateResult<String>(0, OpResult.ERR_NONE)
                .setState(StateResult.STATE_START));
        asyncRun(() -> {
            Shape shapeMode;
            if (isCircle) {
                shapeMode = Shape.CIRCLE;
            } else if (radius > 0) {
                shapeMode = Shape.ROUNDED_RECT;
            } else {
                shapeMode = Shape.SQUARE;
            }
            String inputPath = getGifInputPath(filePath, width, height, isCircle, radius);
            String outputPath = getGifOutputPath(filePath);
            JL_Log.d(tag, "processGif", "inputPath : " + inputPath + ", \noutputPath : " + outputPath);
            GifUtil.processGif(inputPath, outputPath, width, height, duration, frameRate,
                    shapeMode, radius, new OnActionCallback<String>() {
                        @Override
                        public void onSuccess(String result) {
                            gifProcessStateMLD.postValue(new StateResult<String>()
                                    .setState(StateResult.STATE_IDLE)
                                    .setCode(OpResult.ERR_NONE)
                                    .setResult(result));
                        }

                        @Override
                        public void onFail(BaseError error) {
                            if (null == error) return;
                            gifProcessStateMLD.postValue(new StateResult<String>()
                                    .setState(StateResult.STATE_IDLE)
                                    .setCode(error.getSubCode())
                                    .setMessage(error.getMessage()));
                        }
                    });
        });
    }

    private void asyncRun(Runnable runnable) {
        if (null == runnable || threadPool.isShutdown()) return;
        threadPool.submit(runnable);
    }

    private String getGifInputPath(String filePath, int width, int height, boolean isCircle, int radius) {
        File file = new File(filePath);
        if (!file.exists()) return filePath;
        if (!file.isDirectory()) return filePath;
        String dirName = file.getName();
        if (CustomDialUtil.DIR_SRC.equalsIgnoreCase(dirName)) {
            File[] files = file.listFiles();
            if (null == files || files.length == 0) return filePath;
            Shape shapeMode;
            if (isCircle) {
                shapeMode = Shape.CIRCLE;
            } else if (radius > 0) {
                shapeMode = Shape.ROUNDED_RECT;
            } else {
                shapeMode = Shape.SQUARE;
            }
            String cropPath = "";
            for (File srcFile : files) {
                String inputFilePath = srcFile.getPath();
                String cropFilePath = CustomDialUtil.getCropFilePath(inputFilePath);
                File cropFile = new File(cropFilePath);
                if (TextUtils.isEmpty(cropPath)) {
                    cropPath = WatchFileUtil.getDirPath(cropFilePath);
                }
                if (!cropFile.exists()) {
                    ImageCropper.cropAndSaveImage(inputFilePath, cropFilePath,
                            width, height, shapeMode, radius);
                }
            }
            return cropPath;
        }
        return filePath;
    }

    private String getGifOutputPath(String filePath) {
        File file = new File(filePath);
        if (!file.exists()) return filePath;
        File parentFile = file.getParentFile();
        if (null == parentFile) return filePath;
        String dirPath = parentFile.getPath();
        if (file.isFile() && filePath.toLowerCase().endsWith(".gif")) {
            String parentName = parentFile.getName();
            if (CustomDialUtil.DIR_SRC.equalsIgnoreCase(parentName) || CustomDialUtil.DIR_CROP.equalsIgnoreCase(parentName)) {
                parentFile = parentFile.getParentFile();
                if (null != parentFile) {
                    dirPath = parentFile.getPath();
                }
            }
        }
        return dirPath + File.separator + CustomDialUtil.GIF_FILE_PREFIX + System.currentTimeMillis() + CustomDialUtil.GIF_FORMAT;
    }
}
