package com.jieli.watchtesttool.ui.function.streaming;

import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.Message;
import android.os.SystemClock;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.jieli.jl_rcsp.constant.RcspConstant;
import com.jieli.jl_rcsp.constant.StateCode;
import com.jieli.jl_rcsp.constant.WatchError;
import com.jieli.jl_rcsp.model.command.streaming.StreamingCtrlCmd;
import com.jieli.jl_rcsp.model.command.streaming.data.FrameData;
import com.jieli.jl_rcsp.model.command.streaming.data.FrameError;
import com.jieli.jl_rcsp.model.command.streaming.peripheral.PeripheralInfo;
import com.jieli.jl_rcsp.model.command.streaming.transfer.PeripheralParam;
import com.jieli.jl_rcsp.model.command.streaming.transfer.PeripheralResult;
import com.jieli.jl_rcsp.util.RcspUtil;
import com.jieli.watchtesttool.R;
import com.jieli.watchtesttool.data.bean.streaming.CameraState;
import com.jieli.watchtesttool.data.bean.streaming.MicState;
import com.jieli.watchtesttool.data.bean.streaming.PeripheralState;
import com.jieli.watchtesttool.databinding.FragmentStreamingCtrlBinding;
import com.jieli.watchtesttool.ui.base.BaseActivity;
import com.jieli.watchtesttool.ui.base.BaseFragment;
import com.jieli.watchtesttool.ui.widget.stream.MediaStreamView;
import com.jieli.watchtesttool.ui.widget.stream.recorder.OnRecordListener;
import com.jieli.watchtesttool.ui.widget.stream.tool.FrameRateInfo;
import com.jieli.watchtesttool.util.FileUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;


/**
 * StreamingCtrlFragment
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/4/20
 * note: 媒体流操作界面
 */
public class StreamingCtrlFragment extends BaseFragment {

    /**
     * 是否支持多路摄像头播放/预览
     */
    private static final boolean IS_SUPPORT_MULTI_CAMERA_PLAYING = false;

    private static final int UPDATE_INTERVAL = 500;

    private static final int MSG_UPDATE_RECORD_STATE = 0x1000;

    private FragmentStreamingCtrlBinding binding;

    private StreamingCtrlViewModel viewModel;

    private PeripheralStateAdapter adapter;

    public static StreamingCtrlFragment newInstance() {
        return new StreamingCtrlFragment();
    }

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentStreamingCtrlBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }


    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        viewModel = new ViewModelProvider(this).get(StreamingCtrlViewModel.class);
        initUI();
        addObserver();
    }

    @Override
    public void onDestroyView() {
        viewModel.setMediaStreamView(null);
        binding.viewMediaStream.release();
        super.onDestroyView();
    }

    @Override
    protected boolean handleUIMessage(@NonNull Message message) {
        if (message.what == MSG_UPDATE_RECORD_STATE) {
            processRecordStateUI(message);
        }
        return true;
    }

    private void processRecordStateUI(@NonNull Message message) {
        if (!(message.obj instanceof Long)) return;
        long durationMs = (Long) message.obj;
        int frameCount = binding.viewMediaStream.getFrameCount();
        int viewState = binding.viewRecordState.tvRecordState.getVisibility();
        if (viewState == View.INVISIBLE) {
            viewState = View.VISIBLE;
        } else {
            viewState = View.INVISIBLE;
        }
        //实现闪烁效果
        binding.viewRecordState.tvRecordState.setVisibility(viewState);
        binding.viewRecordState.tvFrameValue.setText(String.valueOf(frameCount));
        binding.viewRecordState.tvDurationValue.setText(formatDuration(durationMs));
        if (binding.viewMediaStream.isRecording()) {
            long newDuration = durationMs + UPDATE_INTERVAL;
            uiHandler.sendMessageDelayed(uiHandler.obtainMessage(MSG_UPDATE_RECORD_STATE, newDuration), UPDATE_INTERVAL);
        }
    }

    private String formatDuration(long durationMs) {
        int duration = (int) (durationMs / 1000);
        int hour = duration / 3600;
        int minute = (duration % 3600) / 60;
        int second = duration % 60;
        return String.format(Locale.ENGLISH,"%02d:%02d:%02d", hour, minute, second);
    }

    private void initUI() {
        if (requireActivity() instanceof BaseActivity) {
            ((BaseActivity) requireActivity()).setOnBackPressIntercept(() -> {
                tryToExit();
                return true;
            });
        }

        binding.viewTopBar.tvTitle.setText(getString(R.string.streaming_transmission));
        binding.viewTopBar.tvLeft.setOnClickListener(v -> tryToExit());
        initMediaStreamView();

        adapter = new PeripheralStateAdapter();
        adapter.setOnItemChildClickListener((baseAdapter, view, position) -> {
            PeripheralState state = this.adapter.getItem(position);
            if (null == state) return;
            final int viewId = view.getId();
            if (viewId == R.id.btn_state) {
                if (state.getState() == StreamingCtrlViewModel.STATE_TRANSMISSION_STOP) {
                    if (!IS_SUPPORT_MULTI_CAMERA_PLAYING) { //默认不支持多路摄像头同时播放
                        PeripheralState playingPeripheral = this.adapter.getSteamingPeripheralState();
                        if (null != playingPeripheral) {
                            viewModel.stopStreamingTransfer(playingPeripheral);
                            SystemClock.sleep(300);
                        }
                    }
                    viewModel.startStreamingTransfer(state);
                } else {
                    viewModel.stopStreamingTransfer(state);
                }
            } else if (viewId == R.id.btn_record) {
                if (binding.viewMediaStream.isRecording()) {
                    binding.viewMediaStream.stopRecording();
                } else {
                    binding.viewMediaStream.startRecording(new OnRecordListener() {
                        @Override
                        public void onRecordStart() {
                            adapter.updatePeripheralRecord(state.getInfo(), true);
                            binding.viewRecordState.getRoot().setVisibility(View.VISIBLE);
                            uiHandler.removeMessages(MSG_UPDATE_RECORD_STATE);
                            uiHandler.sendMessage(uiHandler.obtainMessage(MSG_UPDATE_RECORD_STATE, 0L));
                        }

                        @Override
                        public void onRecordProgress(int frameCount, long duration) {

                        }

                        @Override
                        public void onRecordStop(int code, String message, String filePath) {
                            uiHandler.removeMessages(MSG_UPDATE_RECORD_STATE);
                            binding.viewRecordState.getRoot().setVisibility(View.GONE);
                            adapter.updatePeripheralRecord(state.getInfo(), false);
                            if (code == WatchError.ERR_NONE) {
                                showTipsDialog(getString(R.string.record_successful), RcspUtil.formatString("%s : %s",
                                        getString(R.string.record_file_path), FileUtil.formatFilePath(filePath)));
                            } else {
                                showTipsDialog(getString(R.string.record_failed), RcspUtil.formatString("%s : %s\n%s : %s",
                                        getString(R.string.error_code), RcspUtil.formatInt(code),
                                        getString(R.string.desc), message));
                            }
                        }
                    });
                }
            }
        });
        binding.rvPeripheral.setLayoutManager(new LinearLayoutManager(requireActivity()));
        binding.rvPeripheral.setAdapter(adapter);
    }

    private void addObserver() {
        viewModel.mConnectionDataMLD.observe(getViewLifecycleOwner(), connection -> {
            if (connection.getStatus() != StateCode.CONNECTION_OK) {
                finish();
            }
        });
        viewModel.getOpResultMLD().observe(getViewLifecycleOwner(), opResult -> {
            if (null == opResult) return;
            if (!opResult.isSuccess()) {
                showTips(RcspUtil.formatString("%s\n%s : %s, %s : %s",
                        getString(R.string.op_failed, getString(R.string.op_streaming_ctrl)),
                        getString(R.string.error_code), StreamingCtrlViewModel.printStreamingOp(opResult.getCode()),
                        getString(R.string.desc), opResult.getMessage()));
            }
        });
        viewModel.getInitMLD().observe(getViewLifecycleOwner(), init -> {
            if (!init) {
                finish(300, () -> showTips(getString(R.string.tips_unsupported_function)));
                return;
            }
            viewModel.readPeripheralInfos();
        });
        viewModel.getPeripheralInfoMLD().observe(getViewLifecycleOwner(), peripheralInfos -> {
            if (!isFragmentValid()) return;
            List<PeripheralState> stateList = new ArrayList<>();
            for (PeripheralInfo info : peripheralInfos) {
                PeripheralState state = null;
                switch (info.getType()) {
                    case RcspConstant.DEVICE_TYPE_MIC: {
                        state = new MicState(info);
                        break;
                    }
                    case RcspConstant.DEVICE_TYPE_CAMERA: {
                        state = new CameraState(info);
                        break;
                    }
                }
                if (null == state) continue;
                state.setState(StreamingCtrlViewModel.STATE_TRANSMISSION_STOP);
                stateList.add(state);
            }
            adapter.setNewInstance(stateList);
        });
        viewModel.getStreamingStateMLD().observe(getViewLifecycleOwner(), stateResult -> {
            if (null == stateResult) return;
            switch (stateResult.getState()) {
                case StreamingCtrlViewModel.STATE_TRANSMISSION_STOP: {
                    requireActivity().getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                    binding.viewMediaStream.resetSync();
                    @SuppressWarnings("unchecked")
                    List<PeripheralResult> results = (List<PeripheralResult>) stateResult.getResult();
                    if (null == results || results.isEmpty()) return;
                    for (PeripheralResult result : results) {
                        PeripheralInfo info = viewModel.findPeripheralInfo(result.getIndex());
                        if (null == info) continue;
                        adapter.updatePeripheralState(info, StreamingCtrlViewModel.STATE_TRANSMISSION_STOP);
                    }
                    break;
                }
                case StreamingCtrlViewModel.STATE_TRANSMISSION_START: {
                    requireActivity().getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                    @SuppressWarnings("unchecked")
                    List<PeripheralParam> paramList = (List<PeripheralParam>) stateResult.getResult();
                    if (null == paramList || paramList.isEmpty()) return;
                    for (PeripheralParam param : paramList) {
                        PeripheralInfo info = viewModel.findPeripheralInfo(param.getIndex());
                        if (null == info) continue;
                        adapter.updatePeripheralState(info, StreamingCtrlViewModel.STATE_TRANSMISSION_START);
                    }
                    break;
                }
                case StreamingCtrlViewModel.STATE_RECEIVE_FRAME: {
                    // ViewModel已处理，外部不处理
                    break;
                }
                case StreamingCtrlViewModel.STATE_FRAME_LOST: {
                    if (stateResult.getResult() instanceof FrameError) {
                        FrameError error = (FrameError) stateResult.getResult();
                        FrameData frameData = error.getFrameData();
                        if (null == frameData) return;
                        PeripheralInfo info = viewModel.findPeripheralInfo(frameData.getIndex());
                        if (null == info) return;
                        showTips(RcspUtil.formatString("%s\t%s: %s", getString(R.string.tips_lost_frame, PeripheralInfo.printPeripheralName(info),
                                frameData.getSeq()), getString(R.string.reason), StreamingCtrlCmd.printReason(error.getReason())));
                    }
                    break;
                }
            }
        });
    }

    private void initMediaStreamView() {
        binding.viewMediaStream.setOnFrameCallback(new MediaStreamView.OnFrameCallback() {
            @Override
            public boolean onFrameDecoded(FrameData frame, Bitmap bitmap) {
                //回调处于子线程，更新UI需要进行线程调度
                return false; //表示不使用Bitmap数据
            }

            @Override
            public void onDecodeError(FrameData frame, int code, String message) {

            }

            @Override
            public void onFrameSync(long videoTimestamp, long audioTimestamp) {

            }

            @Override
            public void onFrameRateInfo(FrameRateInfo info) {

            }

            @Override
            public void onPlaybackModeChanged(MediaStreamView.PlaybackMode mode) {

            }

            @Override
            public void onStateChanged(MediaStreamView.PlaybackState state) {
                if (Objects.requireNonNull(state) == MediaStreamView.PlaybackState.PREPARING) {
                    binding.avLoading.setVisibility(View.VISIBLE);
                    binding.avLoading.show();
                } else {
                    binding.avLoading.hide();
                    binding.avLoading.setVisibility(View.GONE);
                }
            }
        });
        binding.viewMediaStream.setShowFrameRateInfo(true); //打开帧率统计信息回调
        viewModel.setMediaStreamView(binding.viewMediaStream);
    }


    private void tryToExit() {
       /* if(viewModel.isTransferring()){
            showTips("正在传输流媒体，请先停止");
            return;
        }*/
        finish();
    }

}