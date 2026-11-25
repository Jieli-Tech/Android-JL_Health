package com.jieli.healthaide.ui;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.jieli.component.utils.FileUtil;
import com.jieli.healthaide.tool.aiui.model.OpResult;
import com.jieli.healthaide.tool.aiui.model.StateResult;
import com.jieli.healthaide.ui.device.watch.WatchViewModel;
import com.jieli.healthaide.util.CustomDialUtil;
import com.jieli.healthaide.util.video.VideoKit;
import com.jieli.healthaide.util.video.model.ConvertGifConfig;
import com.jieli.healthaide.util.video.model.FrameInfo;
import com.jieli.healthaide.util.video.model.VideoTrimConfig;
import com.jieli.jl_rcsp.interfaces.rcsp.OnActionCallback;
import com.jieli.jl_rcsp.model.base.BaseError;
import com.jieli.jl_rcsp.util.JL_Log;

import java.io.File;
import java.util.List;

/**
 * CropVideoViewModel
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/3/4
 * note: 视频裁剪逻辑实现
 */
public class TrimVideoViewModel extends WatchViewModel {

    private final MutableLiveData<StateResult<List<FrameInfo>>> readFramesMLD = new MutableLiveData<>();
    private final MutableLiveData<StateResult<String>> trimVideoMLD = new MutableLiveData<>();


    public LiveData<StateResult<List<FrameInfo>>> getReadFramesMLD() {
        return readFramesMLD;
    }

    public LiveData<StateResult<String>> getTrimVideoMLD() {
        return trimVideoMLD;
    }

    public void extractFrames(String videoPath) {
        if (null != readFramesMLD.getValue() && readFramesMLD.getValue().getState() != StateResult.STATE_IDLE) {
            JL_Log.d(tag, "extractFrames", "It is working.");
            return;
        }
        readFramesMLD.setValue(new StateResult<List<FrameInfo>>()
                .setState(StateResult.STATE_START)
                .setCode(OpResult.ERR_NONE));
        VideoKit.extractSecondFrames(videoPath, null, 1000, result ->
                readFramesMLD.postValue(new StateResult<List<FrameInfo>>()
                        .setState(StateResult.STATE_IDLE)
                        .setResult(result.getResult())
                        .setCode(result.getCode())
                        .setMessage(result.getMessage())));
    }

    public void trimVideo(String videoPath, String outputPath, boolean isOutputGif, int width, int height,
                          double startTime, double endTime, int frameRate) {
        if (null != readFramesMLD.getValue() && readFramesMLD.getValue().getState() != StateResult.STATE_IDLE) {
            JL_Log.d(tag, "trimVideo", "It is working.");
            return;
        }
        trimVideoMLD.setValue(new StateResult<String>()
                .setState(StateResult.STATE_START)
                .setCode(OpResult.ERR_NONE));
        VideoTrimConfig config = new VideoTrimConfig(videoPath, outputPath)
                .setTargetWidth(width).setTargetHeight(height)
                .setStartTime(startTime).setEndTime(endTime).setFrameRate(frameRate);
        JL_Log.d(tag, "trimVideo", "isOutputGif : " + isOutputGif + ", " + config);
        VideoKit.trimVideo(config, new OnActionCallback<String>() {
            @Override
            public void onSuccess(String videoPath) {
                if (!isOutputGif) {
                    trimVideoMLD.postValue(new StateResult<String>()
                            .setState(StateResult.STATE_IDLE)
                            .setCode(OpResult.ERR_NONE)
                            .setResult(videoPath));
                    return;
                }
                float duration = (float) (endTime - startTime);
                String gifPath = videoPath.substring(0, videoPath.lastIndexOf(".")) + CustomDialUtil.GIF_FORMAT;
                ConvertGifConfig convertCfg = new ConvertGifConfig(videoPath, gifPath)
                        .setTargetWidth(width).setTargetHeight(height)
                        .setFrameRate(frameRate).setDuration(duration);
                JL_Log.d(tag, "trimVideo", "convertCfg : " + convertCfg);
                VideoKit.videoToGif(convertCfg, new OnActionCallback<String>() {
                    @Override
                    public void onSuccess(String output) {
                        FileUtil.deleteFile(new File(videoPath));
                        trimVideoMLD.postValue(new StateResult<String>()
                                .setState(StateResult.STATE_IDLE)
                                .setCode(OpResult.ERR_NONE)
                                .setResult(output));
                    }

                    @Override
                    public void onFail(BaseError error) {
                        if (null == error) return;
                        FileUtil.deleteFile(new File(videoPath));
                        trimVideoMLD.postValue(new StateResult<String>()
                                .setState(StateResult.STATE_IDLE)
                                .setCode(error.getSubCode())
                                .setMessage(error.getMessage()));
                    }
                });
            }

            @Override
            public void onFail(BaseError error) {
                if (null == error) return;
                trimVideoMLD.postValue(new StateResult<String>()
                        .setState(StateResult.STATE_IDLE)
                        .setCode(error.getSubCode())
                        .setMessage(error.getMessage()));
            }
        });
    }
}
