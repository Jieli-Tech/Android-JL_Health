package com.jieli.watchtesttool.ui.function.streaming;

import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.Spinner;

import androidx.annotation.NonNull;

import com.chad.library.adapter.base.BaseQuickAdapter;
import com.chad.library.adapter.base.viewholder.BaseViewHolder;
import com.jieli.jl_rcsp.constant.RcspConstant;
import com.jieli.jl_rcsp.model.command.streaming.peripheral.CameraInfo;
import com.jieli.jl_rcsp.model.command.streaming.peripheral.MicInfo;
import com.jieli.jl_rcsp.model.command.streaming.peripheral.PeripheralInfo;
import com.jieli.watchtesttool.R;
import com.jieli.watchtesttool.data.bean.streaming.CameraState;
import com.jieli.watchtesttool.data.bean.streaming.MicState;
import com.jieli.watchtesttool.data.bean.streaming.PeripheralState;

import java.util.ArrayList;
import java.util.List;

/**
 * PeripheralStateAdapter
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/4/20
 * note: 外设状态适配器
 */
public class PeripheralStateAdapter extends BaseQuickAdapter<PeripheralState, BaseViewHolder> {

    /**
     * 打印音频格式
     *
     * @param audioType 音频格式
     * @return 打印信息
     */
    public static String audioType2String(int audioType) {
        switch (audioType) {
            case RcspConstant.AUDIO_TYPE_PCM:
                return "PCM";
            case RcspConstant.AUDIO_TYPE_SPEEX:
                return "SPEEX";
            case RcspConstant.AUDIO_TYPE_OPUS:
                return "OPUS";
            case RcspConstant.AUDIO_TYPE_M_SBC:
                return "M-SBC";
            case RcspConstant.AUDIO_TYPE_JLA_V2:
                return "JLA-V2";
            default:
                return "UNKNOWN(" + audioType + ")";
        }
    }

    /**
     * 字符串转换音频格式
     *
     * @param audioType 字符串
     * @return 音频格式
     */
    public static int string2AudioType(String audioType) {
        if (null == audioType) return -1;
        switch (audioType) {
            case "PCM":
                return RcspConstant.AUDIO_TYPE_PCM;
            case "SPEEX":
                return RcspConstant.AUDIO_TYPE_SPEEX;
            case "OPUS":
                return RcspConstant.AUDIO_TYPE_OPUS;
            case "M-SBC":
                return RcspConstant.AUDIO_TYPE_M_SBC;
            case "JLA-V2":
                return RcspConstant.AUDIO_TYPE_JLA_V2;
            default:
                return -1;
        }
    }

    /**
     * 打印视频格式
     *
     * @param codec 视频格式
     * @return 打印信息
     */
    public static String videoCodecToString(int codec) {
        switch (codec) {
            case RcspConstant.VIDEO_TYPE_JPEG:
                return "JPEG";
            case RcspConstant.VIDEO_TYPE_H264:
                return "H264";
            default:
                return "UNKNOWN(" + codec + ")";
        }
    }

    /**
     * 字符串转换视频格式
     *
     * @param string 字符串
     * @return 视频格式
     */
    public static int string2VideoCodec(String string) {
        if (null == string) return -1;
        switch (string) {
            case "JPEG":
                return RcspConstant.VIDEO_TYPE_JPEG;
            case "H264":
                return RcspConstant.VIDEO_TYPE_H264;
            default:
                return -1;
        }
    }

    public PeripheralStateAdapter() {
        super(R.layout.item_peripheral_param);

        addChildClickViewIds(R.id.btn_state, R.id.btn_record);
    }

    @Override
    protected void convert(@NonNull BaseViewHolder viewHolder, PeripheralState peripheralState) {
        if (null == peripheralState) return;
        PeripheralInfo info = peripheralState.getInfo();
        switch (info.getType()) {
            case RcspConstant.DEVICE_TYPE_MIC: {
                initMicStateUI(viewHolder, (MicState) peripheralState);
                break;
            }
            case RcspConstant.DEVICE_TYPE_CAMERA: {
                initCameraStateUI(viewHolder, (CameraState) peripheralState);
                break;
            }
            default:
                viewHolder.setImageResource(R.id.iv_icon, R.drawable.ic_peripheral);
                String name = getContext().getString(R.string.peripheral_unknown) + info.getNumber();
                viewHolder.setText(R.id.tv_name, name);
                viewHolder.setGone(R.id.group_codec, true);
                viewHolder.setGone(R.id.group_fps, true);
                viewHolder.setGone(R.id.btn_state, true);
                break;
        }
        updatePlayState(viewHolder.getView(R.id.btn_state), peripheralState.getState());
        updateRecordState(viewHolder.getView(R.id.btn_record), peripheralState);
    }

    public PeripheralState getSteamingPeripheralState() {
        List<PeripheralState> items = getData();
        if (items.isEmpty()) return null;
        for (PeripheralState peripheralState : items) {
            if (peripheralState.getState() != StreamingCtrlViewModel.STATE_TRANSMISSION_STOP) {
                return peripheralState;
            }
        }
        return null;
    }

    public void updatePeripheralState(PeripheralInfo info, int state) {
        if (null == info) return;
        PeripheralState peripheralState = findItemByInfo(info);
        if (null == peripheralState) return;
        if (peripheralState.getState() != state) {
            peripheralState.setState(state);
            notifyItemChanged(getItemPosition(peripheralState));
        }
    }

    public void updatePeripheralRecord(PeripheralInfo info, boolean isRecording) {
        if (null == info) return;
        PeripheralState peripheralState = findItemByInfo(info);
        if (null == peripheralState) return;
        if (peripheralState.isRecording() != isRecording) {
            peripheralState.setRecording(isRecording);
            notifyItemChanged(getItemPosition(peripheralState));
        }
    }

    private PeripheralState findItemByInfo(@NonNull PeripheralInfo info) {
        for (PeripheralState peripheralState : getData()) {
            if (peripheralState.getInfo().equals(info)) {
                return peripheralState;
            }
        }
        return null;
    }

    private void initMicStateUI(@NonNull BaseViewHolder viewHolder, @NonNull MicState micState) {
        PeripheralInfo info = micState.getInfo();
        if (info.getType() != RcspConstant.DEVICE_TYPE_MIC) return;
        MicInfo micInfo = (MicInfo) info;
        viewHolder.setImageResource(R.id.iv_icon, R.drawable.ic_mic);
        String name = getContext().getString(R.string.peripheral_mic) + micInfo.getNumber();
        viewHolder.setText(R.id.tv_name, name);
        viewHolder.setVisible(R.id.group_codec, true);
        viewHolder.setVisible(R.id.group_fps, true);
        viewHolder.setText(R.id.tv_codec, getContext().getString(R.string.audio_type));
        viewHolder.setText(R.id.tv_fps, getContext().getString(R.string.sample_rate));

        int itemPosition = getItemPosition(micState);
        Spinner spCodec = viewHolder.getView(R.id.spinner_codec);
        List<String> codecList = new ArrayList<>();
        int[] audioTypes = micInfo.getAudioTypes();
        int selectAudioType = micState.getAudioType();
        String selectCodec = selectAudioType < 0 ? null : audioType2String(selectAudioType);
        if (null != audioTypes) {
            for (int audioType : audioTypes) {
                String string = audioType2String(audioType);
                if (null == selectCodec && (audioType == RcspConstant.AUDIO_TYPE_OPUS || audioType == RcspConstant.AUDIO_TYPE_JLA_V2
                        || audioType == RcspConstant.AUDIO_TYPE_SPEEX)) {
                    selectCodec = string;
                }
                codecList.add(string);
            }
        }
        int selectIndex = null == selectCodec ? 0 : codecList.indexOf(selectCodec);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(getContext(), android.R.layout.simple_spinner_item, codecList);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spCodec.setAdapter(adapter);
        spCodec.setSelection(selectIndex);
        spCodec.setTag(itemPosition);
        spCodec.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (parent.getTag() instanceof Integer) {
                    int pos = (int) parent.getTag();
                    PeripheralState peripheralState = getItem(pos);
                    if (peripheralState instanceof MicState) {
                        MicState micState1 = (MicState) peripheralState;
                        if (parent.getAdapter() instanceof ArrayAdapter) {
                            ArrayAdapter<String> arrayAdapter = (ArrayAdapter<String>) parent.getAdapter();
                            String codec = arrayAdapter.getItem(position);
                            int audioType = string2AudioType(codec);
                            if (audioType != -1) {
                                micState1.setAudioType(audioType);
                            }
                        }
                    }
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {

            }
        });

        int sampleRate = micState.getSampleRate();
        if (sampleRate == 0) {
            sampleRate = 16000;
        }
        final EditText etSampleRate = viewHolder.getView(R.id.et_fps);
        etSampleRate.setTag(itemPosition);
        etSampleRate.addTextChangedListener(new TextWatcher() {
            @Override
            public void afterTextChanged(Editable s) {
                if (etSampleRate.getTag() instanceof Integer) {
                    int pos = (int) etSampleRate.getTag();
                    PeripheralState peripheralState = getItem(pos);
                    if (peripheralState instanceof MicState) {
                        MicState micState1 = (MicState) peripheralState;
                        int sampleRate = 0;
                        try {
                            sampleRate = Integer.parseInt(s.toString());
                        } catch (Exception ignore) {

                        }
                        if (sampleRate > 0) {
                            micState1.setSampleRate(sampleRate);
                        }
                    }
                }
            }

            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {

            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {

            }
        });
        etSampleRate.setText(String.valueOf(sampleRate));
    }

    private void initCameraStateUI(@NonNull BaseViewHolder viewHolder, @NonNull CameraState cameraState) {
        PeripheralInfo info = cameraState.getInfo();
        if (info.getType() != RcspConstant.DEVICE_TYPE_CAMERA) return;
        CameraInfo cameraInfo = (CameraInfo) info;
        viewHolder.setImageResource(R.id.iv_icon, R.drawable.ic_camera);
        String name = getContext().getString(R.string.peripheral_camera) + info.getNumber();
        name += "(" + cameraInfo.getWidth() + "x" + cameraInfo.getHeight() + ")";
        viewHolder.setText(R.id.tv_name, name);
        viewHolder.setVisible(R.id.group_codec, true);
        viewHolder.setVisible(R.id.group_fps, true);
        viewHolder.setText(R.id.tv_codec, getContext().getString(R.string.codec));
        viewHolder.setText(R.id.tv_fps, getContext().getString(R.string.fps));

        int itemPosition = getItemPosition(cameraState);
        Spinner spCodec = viewHolder.getView(R.id.spinner_codec);
        List<String> codecList = new ArrayList<>();
        int[] videoCodecs = cameraInfo.getCodecs();
        int selectCodec = cameraState.getCodec();
        String selectedCodec = selectCodec <= 0 ? null : videoCodecToString(selectCodec);
        if (null != videoCodecs) {
            for (int codec : videoCodecs) {
                String string = videoCodecToString(codec);
                if (selectedCodec == null && (codec == RcspConstant.VIDEO_TYPE_JPEG || codec == RcspConstant.VIDEO_TYPE_H264)) {
                    selectedCodec = string;
                }
                codecList.add(string);
            }
        }
        int selectIndex = null == selectedCodec ? 0 : codecList.indexOf(selectedCodec);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(getContext(), android.R.layout.simple_spinner_item, codecList);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spCodec.setAdapter(adapter);
        spCodec.setSelection(selectIndex);
        spCodec.setTag(itemPosition);
        spCodec.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (parent.getTag() instanceof Integer) {
                    int pos = (int) parent.getTag();
                    PeripheralState peripheralState = getItem(pos);
                    if (peripheralState instanceof CameraState) {
                        CameraState cameraState1 = (CameraState) peripheralState;
                        if (parent.getAdapter() instanceof ArrayAdapter) {
                            ArrayAdapter<String> arrayAdapter = (ArrayAdapter<String>) parent.getAdapter();
                            String codec = arrayAdapter.getItem(position);
                            int videoCodec = string2VideoCodec(codec);
                            if (videoCodec != -1) {
                                cameraState1.setCodec(videoCodec);
                            }
                        }
                    }
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {

            }
        });

        int fps = cameraState.getFps();
        if (fps == 0) {
            fps = cameraInfo.getMaxFps();
        }
        EditText etFps = viewHolder.getView(R.id.et_fps);
        etFps.setTag(itemPosition);
        etFps.addTextChangedListener(new TextWatcher() {
            @Override
            public void afterTextChanged(Editable s) {
                if (etFps.getTag() instanceof Integer) {
                    int pos = (int) etFps.getTag();
                    PeripheralState peripheralState = getItem(pos);
                    if (peripheralState instanceof CameraState) {
                        CameraState cameraState1 = (CameraState) peripheralState;
                        int fps = 0;
                        try {
                            fps = Integer.parseInt(s.toString());
                        } catch (Exception ignore) {

                        }
                        if (fps > 0) {
                            cameraState1.setFps(fps);
                        }
                    }
                }
            }

            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {

            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {

            }
        });
        etFps.setText(String.valueOf(fps));
    }

    private void updatePlayState(@NonNull ImageButton btnPlay, int state) {
        switch (state) {
            case StreamingCtrlViewModel.STATE_TRANSMISSION_STOP:
                btnPlay.setImageResource(R.drawable.ic_play);
                break;
            case StreamingCtrlViewModel.STATE_TRANSMISSION_START:
                btnPlay.setImageResource(R.drawable.ic_pause);
                break;
            default:
                break;
        }
    }

    private void updateRecordState(@NonNull ImageButton btnRecord, @NonNull PeripheralState state) {
        boolean isShowRecord = false;
        if (state.getState() >= StreamingCtrlViewModel.STATE_TRANSMISSION_START && state instanceof CameraState) {
            CameraState cameraState = (CameraState) state;
            if (cameraState.getCodec() == RcspConstant.VIDEO_TYPE_JPEG) {
                isShowRecord = true;
            }
        }
        btnRecord.setVisibility(isShowRecord ? View.VISIBLE : View.GONE);
        if (isShowRecord) {
            btnRecord.setImageResource(state.isRecording() ? R.drawable.ic_recording_red : R.drawable.ic_record_blue);
        }
    }
}
