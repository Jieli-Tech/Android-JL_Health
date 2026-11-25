package com.jieli.watchtesttool.ui.function.navigation;

import static com.jieli.watchtesttool.ui.function.streaming.PeripheralStateAdapter.videoCodecToString;

import android.Manifest;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.ListPopupWindow;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.ViewModelProvider;

import com.jieli.jl_rcsp.constant.RcspConstant;
import com.jieli.jl_rcsp.constant.StateCode;
import com.jieli.jl_rcsp.constant.WatchError;
import com.jieli.jl_rcsp.model.command.streaming.peripheral.LocalDeviceInfo;
import com.jieli.jl_rcsp.util.JL_Log;
import com.jieli.watchtesttool.R;
import com.jieli.watchtesttool.data.bean.result.StateResult;
import com.jieli.watchtesttool.databinding.FragmentNavigationBinding;
import com.jieli.watchtesttool.ui.base.BaseActivity;
import com.jieli.watchtesttool.ui.base.BaseFragment;
import com.jieli.watchtesttool.ui.function.navigation.engine.INaviEngine;
import com.jieli.watchtesttool.ui.function.navigation.engine.INaviProvider;
import com.jieli.watchtesttool.ui.function.navigation.engine.INaviSearch;
import com.jieli.watchtesttool.ui.function.navigation.engine.NaviProviders;
import com.jieli.watchtesttool.ui.function.navigation.model.MapProvider;
import com.jieli.watchtesttool.ui.function.navigation.model.NaviPoint;
import com.jieli.watchtesttool.ui.function.navigation.model.NaviError;
import com.jieli.watchtesttool.ui.function.navigation.model.NaviSuggestion;
import com.jieli.watchtesttool.ui.function.streaming.PeripheralStateAdapter;
import com.jieli.watchtesttool.ui.widget.dialog.TipsDialog;
import com.jieli.watchtesttool.ui.function.streaming.StreamingCtrlViewModel;
import com.jieli.watchtesttool.util.AppUtil;

import java.util.ArrayList;
import java.util.List;

/**
 * NavigationFragment
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/8/27
 * note: 导航投屏界面（与地图厂商无关，厂商由启动参数 {@link #ARG_PROVIDER} 决定）
 */
public class NavigationFragment extends BaseFragment {

    /**
     * 地图厂商参数名（{@link MapProvider#name()}）
     */
    public static final String ARG_PROVIDER = "arg_provider";

    /**
     * 默认起点（GCJ-02）
     * <p>
     * 取自百度骑行导航 demo 的<b>多实例</b>示例 {@code BackgroundNaviService.routePlan4BikeNavi()}
     * 里的测试起终点（北京中关村 → 北京大学一带，全程约 2.4 km，是真实可解析的地点）。
     * </p>
     * <p>
     * ⚠️ demo 里 {@code setCoordType(CoordType.BD09LL)}，所以那两个字面量是 <b>BD09LL</b>；
     * 而本工程统一用 GCJ-02（见 {@code BaiduNaviProvider.initSdk}，为的是同一串经纬度在
     * 高德与百度下指向同一地点）。直接照抄会让路线整体偏移约 880 m，
     * 故这里按标准 BD09→GCJ02 变换换算过：
     * demo 的 {@code 40.056508,116.307252} → 下面这组。
     * </p>
     */
    private static final double DEFAULT_START_LAT = 40.050352;
    private static final double DEFAULT_START_LNG = 116.300827;
    /**
     * 默认终点（GCJ-02），换算自 demo 的 {@code 40.049742,116.280516}
     */
    private static final double DEFAULT_END_LAT = 40.043416;
    private static final double DEFAULT_END_LNG = 116.274148;

    /**
     * 终点为空时，起点离默认终点超过该距离（米）就改用起点附近的兜底终点
     * <p>
     * 默认终点是 demo 的北京中关村点。起点若在别处（典型：用户点了「定位」，起点变成当前位置、
     * 终点被清空），直接用默认终点会得到一条<b>跨半个中国</b>的路线（实测约 2000 km）——
     * 导航引擎会去框整条路线，投屏层级掉到 <b>4</b>（大陆级），屏幕上什么也看不到
     * （2026-10-12 用户反馈「定位后地图没有显示，视图还是 level 4」）。
     * </p>
     */
    private static final double FALLBACK_END_MAX_DISTANCE_M = 50_000d;

    /**
     * 兜底终点相对起点的纬度偏移（度，约 1.5 km 向北）
     */
    private static final double FALLBACK_END_OFFSET_LAT = 0.0135;

    /**
     * 输入联想查询延迟（毫秒）
     */
    private static final long SUGGEST_DELAY_MS = 300L;

    /**
     * 质量输入结束判断延迟（毫秒）：输入停顿该时长后校验并规范化
     */
    private static final long QUALITY_CHECK_DELAY_MS = 2000L;

    public static NavigationFragment newInstance(MapProvider provider) {
        NavigationFragment fragment = new NavigationFragment();
        Bundle args = new Bundle();
        args.putString(ARG_PROVIDER, provider.name());
        fragment.setArguments(args);
        return fragment;
    }

    private FragmentNavigationBinding mBinding;
    private NavigationViewModel mViewModel;

    /**
     * 当前地图厂商
     */
    private MapProvider mMapProvider;
    /**
     * 当前地图厂商实现
     */
    private INaviProvider mNaviProvider;
    /**
     * 当前导航引擎
     */
    private INaviEngine mNaviEngine;
    /**
     * 当前搜索/定位能力
     */
    private INaviSearch mNaviSearch;

    /**
     * 输入联想下拉框
     */
    private ListPopupWindow mSuggestionPopup;
    /**
     * 当前正在输入联想的输入框
     */
    private EditText mSuggestionEditText;
    /**
     * 输入联想防抖任务
     */
    private final Runnable mSuggestionRunnable = this::performSuggestionQuery;
    /**
     * 程序填充文本时置位，避免触发联想
     */
    private boolean mSuppressSuggestion;
    /**
     * 当前定位城市（用于地名解析与输入联想）
     */
    private String mLocationCity;

    /**
     * 起点输入框文本对应的坐标（来自输入联想选中或定位结果，文本被手动修改后失效）
     */
    private NaviPoint mStartInputPoint;
    /**
     * 终点输入框文本对应的坐标（来自输入联想选中结果，文本被手动修改后失效）
     */
    private NaviPoint mEndInputPoint;
    /**
     * 待解析的地名数量（全部完成后开始导航）
     */
    private int mPendingGeocodeCount;
    private NaviPoint mPendingStart;
    private NaviPoint mPendingEnd;
    private int mPendingCodec;
    /**
     * 待开始导航的质量调节值
     */
    private int mPendingQuality;

    /**
     * 当前质量调节范围下限（JPEG：10，H264：200）
     */
    private int mQualityMin;
    /**
     * 当前质量调节范围上限（JPEG：100，H264：1600）
     */
    private int mQualityMax;
    /**
     * 当前质量调节默认值（JPEG：50，H264：400）
     */
    private int mQualityDefault;
    /**
     * 当前质量调节是否为码率(kbps)，true 表示 H264 码率，false 表示 JPEG 质量百分比
     */
    private boolean mIsKbps;
    /**
     * 质量输入结束判断任务（输入停顿后校验规范化）
     */
    private final Runnable mQualityCheckRunnable = this::normalizeQualityInput;

    /**
     * 帧率/丢帧统计刷新任务（每 1 秒刷新一次）
     */
    private final Runnable mFrameStatsRunnable = new Runnable() {
        @Override
        public void run() {
            updateFrameStatsUI();
            uiHandler.postDelayed(this, 1000L);
        }
    };
    /**
     * 上次统计的已推送帧数
     */
    private long mLastFrameCount;
    /**
     * 上次统计时间戳
     */
    private long mLastStatsTime;

    /**
     * 进入本页时生效的取帧方案
     * <p>
     * 下拉里改了方案后，要等用户点「开始投屏」才弹确认；拒绝变更时用它把下拉还原回去。
     * </p>
     */
    private int mAppliedCaptureMode = INaviEngine.CAPTURE_MODE_MULTI_VIEW;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        mBinding = FragmentNavigationBinding.inflate(inflater, container, false);
        return mBinding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        mMapProvider = resolveMapProvider();
        if (!NaviProviders.isEnabled(mMapProvider)) {
            // 该厂商 SDK 未打入本次构建（BuildConfig 开关关闭），直接退出避免加载不存在的类
            JL_Log.e(tag, "onViewCreated", "Map provider is disabled in this build : " + mMapProvider);
            finish();
            return;
        }
        mNaviProvider = NaviProviders.of(mMapProvider);
        // 隐私授权必须在创建任何 SDK 实例前完成，否则请求会被拒绝且难以定位
        mNaviProvider.applyPrivacy(requireContext(), true);
        mNaviEngine = mNaviProvider.createEngine();
        mViewModel = new ViewModelProvider(this).get(NavigationViewModel.class);
        mViewModel.attachNaviEngine(mNaviEngine);
        initUI();
        addObservers();
        mViewModel.init();
        // 地图视图创建：高德同步、百度等引擎就绪后异步回调，创建完成后自动加入容器
        initMapView(savedInstanceState);
    }

    @Override
    public void onResume() {
        super.onResume();
        if (null != mNaviEngine) mNaviEngine.onResume();
    }

    @Override
    public void onPause() {
        super.onPause();
        if (null != mNaviEngine) mNaviEngine.onPause();
    }

    @Override
    public void onDestroyView() {
        uiHandler.removeCallbacks(mSuggestionRunnable);
        uiHandler.removeCallbacks(mFrameStatsRunnable);
        uiHandler.removeCallbacks(mQualityCheckRunnable);
        mSuggestionEditText = null;
        dismissSuggestionPopup();
        if (null != mNaviEngine) mNaviEngine.onDestroyView();
        super.onDestroyView();
    }

    @Override
    public void onDestroy() {
        if (null != mNaviSearch) {
            mNaviSearch.destroy();
            mNaviSearch = null;
        }
        // 销毁导航引擎与流媒体传输，避免下次进入时厂商 SDK 复用已初始化的实例而不再回调初始化成功
        if (null != mViewModel) {
            mViewModel.destroy();
        }
        super.onDestroy();
    }

    /**
     * 解析启动参数中的地图厂商，缺省为本次构建可用的默认厂商
     */
    @NonNull
    private MapProvider resolveMapProvider() {
        Bundle args = getArguments();
        String name = null == args ? null : args.getString(ARG_PROVIDER);
        MapProvider provider = MapProvider.fromName(name, NaviProviders.getDefaultProvider());
        JL_Log.d(tag, "resolveMapProvider", "name : " + name + ", provider : " + provider);
        return provider;
    }

    private void initUI() {
        if (requireActivity() instanceof BaseActivity) {
            ((BaseActivity) requireActivity()).setOnBackPressIntercept(() -> {
                tryToExit();
                return true;
            });
        }
        mBinding.viewTopBar.tvTitle.setText(getString(mMapProvider.getTitleRes()));
        mBinding.viewTopBar.tvLeft.setOnClickListener(v -> tryToExit());

        mBinding.tvFps.setText(getString(R.string.navi_fps, 0f));
        mBinding.tvFrameLost.setText(getString(R.string.navi_frame_lost, 0));
        mBinding.clNaviFps.setVisibility(View.GONE);

        mBinding.viewSpeed.tvTitle.setText(getString(R.string.speed));
        mBinding.viewRemainDistance.tvTitle.setText(getString(R.string.remain_distance));
        mBinding.viewRemainTime.tvTitle.setText(getString(R.string.remain_time));

        mBinding.btnLocate.setOnClickListener(v -> locateAndFillStart());
        setupPointInput(mBinding.etStartPoint);
        setupPointInput(mBinding.etEndPoint);

        setupCodecSpinner();
        setupCaptureModeSpinner();
        setupQualityInput();
        // 初始化质量调节范围为 JPEG 默认值，编码格式确定后由编码格式切换回调刷新
        applyQualityRange(RcspConstant.VIDEO_TYPE_JPEG);

        mBinding.btnScreenMirroring.setOnClickListener(v -> {
            if (mViewModel.isStreamPushing()) {
                mViewModel.stopNavigation();
                return;
            }
            // 取帧方案改过就必须重建视图才生效，先让用户确认是否退出本页
            if (confirmCaptureModeChangeIfNeeded()) return;
            tryToStartNavigation();
        });
    }

    /**
     * 监听编码格式切换，按格式更新质量调节范围与默认值
     */
    private void setupCodecSpinner() {
        mBinding.spCodec.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                Object item = parent.getItemAtPosition(position);
                int codec = PeripheralStateAdapter.string2VideoCodec((String) item);
                applyQualityRange(codec);
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
    }

    /**
     * 取帧方案选择器（仅百度支持多方案；高德只有「截可见视图」一种，选了也不生效）
     * <p>
     * ⚠️ 这里<b>只让下拉记录选择</b>，不写引擎、不弹提示 —— 方案决定的是视图结构
     * （多实例方案要铺满多实例地图、隐藏主视图），只能在重建视图时才生效。
     * 真正的确认时机是用户点「开始投屏」时，见 {@link #confirmCaptureModeChangeIfNeeded()}。
     * </p>
     */
    private void setupCaptureModeSpinner() {
        if (null == mNaviEngine) return;
        final int[] modes = mNaviEngine.getSupportedCaptureModes();
        // 只有一种取帧方式时没有可选项 —— 直接隐藏这一行，别让用户看到无效入口
        if (!mNaviEngine.isCaptureModeSupported() || modes.length <= 1) {
            mBinding.tvCaptureMode.setVisibility(View.GONE);
            mBinding.spCaptureMode.setVisibility(View.GONE);
            return;
        }
        mAppliedCaptureMode = mNaviEngine.getCaptureMode();
        List<String> labels = new ArrayList<>();
        for (int mode : modes) {
            labels.add(captureModeLabel(mode));
        }
        ArrayAdapter<String> adapter = new ArrayAdapter<>(requireContext(),
                android.R.layout.simple_spinner_item, labels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        mBinding.spCaptureMode.setAdapter(adapter);
        restoreCaptureModeSelection();
    }

    /**
     * 取帧方案的可读名（与 {@code capture_mode_*} 字符串资源对应）
     */
    private String captureModeLabel(int mode) {
        switch (mode) {
            case INaviEngine.CAPTURE_MODE_VECTOR:
                return getString(R.string.capture_mode_vector);
            // 高德的「截可见地图」与百度的「真实地图多实例」对用户是同一个选项 —— 都是截真实地图，
            // 故共用同一份文案（各自的实现差异留在引擎里）
            case INaviEngine.CAPTURE_MODE_MULTI_VIEW:
            case INaviEngine.CAPTURE_MODE_VISIBLE_MAP:
            default:
                return getString(R.string.capture_mode_screenshot);
        }
    }

    /**
     * 把下拉还原成当前生效的取帧方案（用户拒绝变更时调用）
     */
    private void restoreCaptureModeSelection() {
        final int[] modes = null == mNaviEngine ? new int[0] : mNaviEngine.getSupportedCaptureModes();
        for (int i = 0; i < modes.length; i++) {
            if (modes[i] == mAppliedCaptureMode) {
                mBinding.spCaptureMode.setSelection(i);
                return;
            }
        }
    }

    /**
     * 下拉当前选中的取帧方案
     */
    private int selectedCaptureMode() {
        final int[] modes = null == mNaviEngine ? new int[0] : mNaviEngine.getSupportedCaptureModes();
        final int position = mBinding.spCaptureMode.getSelectedItemPosition();
        if (position < 0 || position >= modes.length) return mAppliedCaptureMode;
        return modes[position];
    }

    /**
     * 点「开始投屏」时检查取帧方案是否被改过
     * <p>
     * 改了就必须重建视图才生效，所以问用户是否退出本页重新进入；拒绝则把下拉还原回去。
     * </p>
     *
     * @return true 表示已弹确认框，本次点击不再继续投屏
     */
    private boolean confirmCaptureModeChangeIfNeeded() {
        final int selected = selectedCaptureMode();
        if (selected == mAppliedCaptureMode) return false;
        TipsDialog.Builder builder = new TipsDialog.Builder();
        builder.setCancelable(false);
        builder.title(getString(R.string.capture_mode))
                .content(getString(R.string.capture_mode_change_confirm))
                .cancelBtn(getString(R.string.cancel), (dialog, view, data) -> {
                    dialog.dismiss();
                    // 拒绝变更：还原成当前生效的方案
                    restoreCaptureModeSelection();
                })
                .confirmBtn(getString(R.string.sure), (dialog, view, data) -> {
                    dialog.dismiss();
                    // 确认：写入引擎（静态值），退出本页，重新进入后生效
                    mNaviEngine.setCaptureMode(selected);
                    finish();
                })
                .build().show(getChildFragmentManager(), "Capture_Mode_Change_Dialog");
        return true;
    }

    /**
     * 监听质量输入变化，输入停顿（视为输入结束）后校验规范化
     */
    private void setupQualityInput() {
        mBinding.etQuality.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                uiHandler.removeCallbacks(mQualityCheckRunnable);
                uiHandler.postDelayed(mQualityCheckRunnable, QUALITY_CHECK_DELAY_MS);
            }
        });
    }

    /**
     * 根据编码格式更新质量调节范围、默认值与输入提示
     *
     * @param codec 编码格式
     */
    private void applyQualityRange(int codec) {
        int min, max, def;
        if (codec == RcspConstant.VIDEO_TYPE_H264) {
            min = NavigationViewModel.H264_BITRATE_MIN;
            max = NavigationViewModel.H264_BITRATE_MAX;
            def = NavigationViewModel.H264_BITRATE_DEFAULT;
            mIsKbps = true;
        } else {
            min = NavigationViewModel.JPEG_QUALITY_MIN;
            max = NavigationViewModel.JPEG_QUALITY_MAX;
            def = NavigationViewModel.JPEG_QUALITY_DEFAULT;
            mIsKbps = false;
        }
        mQualityMin = min;
        mQualityMax = max;
        mQualityDefault = def;
        mBinding.etQuality.setHint(getString(R.string.quality_hint, min, max));
        mBinding.etQuality.setText(String.valueOf(def));
        mBinding.tvQualityUnit.setText(getString(mIsKbps ? R.string.quality_unit_kbps : R.string.quality_unit_percent));
    }

    /**
     * 获取当前质量调节值（JPEG：质量百分比；H264：码率kbps），并对结果进行范围规范化
     */
    private int getCurrentQuality() {
        int quality = parseQualityInput();
        return quality < 0 ? mQualityDefault : clampQuality(quality);
    }

    /**
     * 解析质量输入框数值，非法或为空返回 -1
     */
    private int parseQualityInput() {
        String text = mBinding.etQuality.getText().toString().trim();
        if (TextUtils.isEmpty(text)) return -1;
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /**
     * 将质量值限制在合法范围内
     */
    private int clampQuality(int value) {
        if (value < mQualityMin) return mQualityMin;
        if (value > mQualityMax) return mQualityMax;
        return value;
    }

    /**
     * 输入结束时判断输入是否规范：非法回填默认值，越界回填边界值并提示
     */
    private void normalizeQualityInput() {
        int quality = parseQualityInput();
        if (quality < 0) {
            // 输入为空或非法，回填默认值并提示范围
            mBinding.etQuality.setText(String.valueOf(mQualityDefault));
            showTips(getString(R.string.quality_hint, mQualityMin, mQualityMax));
            return;
        }
        int clamped = clampQuality(quality);
        if (clamped != quality) {
            String text = String.valueOf(clamped);
            mBinding.etQuality.setText(text);
            mBinding.etQuality.setSelection(text.length());
            showTips(getString(R.string.quality_hint, mQualityMin, mQualityMax));
        }
    }

    /**
     * 初始化搜索/定位能力
     */
    private void initSearch() {
        mNaviSearch = mNaviProvider.createSearch();
        mNaviSearch.init();
    }

    /**
     * 为起点/终点输入框设置输入联想
     */
    private void setupPointInput(EditText editText) {
        editText.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                if (!mSuppressSuggestion) {
                    // 文本被手动修改，之前记录的坐标失效
                    clearInputPoint(editText);
                }
                scheduleSuggestion(editText, s.toString().trim());
            }
        });
        editText.setOnFocusChangeListener((v, hasFocus) -> {
            if (!hasFocus) {
                mSuggestionEditText = null;
                dismissSuggestionPopup();
                return;
            }
            String text = editText.getText().toString().trim();
            if (!TextUtils.isEmpty(text)) {
                scheduleSuggestion(editText, text);
            }
        });
    }

    /**
     * 记录输入框文本对应的坐标（来自输入联想选中或定位结果）
     *
     * @param editText 起点/终点输入框
     * @param point    坐标，null 表示清除
     */
    private void setInputPoint(EditText editText, NaviPoint point) {
        if (editText == mBinding.etStartPoint) {
            mStartInputPoint = point;
        } else if (editText == mBinding.etEndPoint) {
            mEndInputPoint = point;
        } else {
            return;
        }
        JL_Log.d(tag, "setInputPoint", "text : " + editText.getText() + ", point : " + point);
    }

    /**
     * 清除输入框文本对应的坐标（文本被手动修改时调用）
     *
     * @param editText 起点/终点输入框
     */
    private void clearInputPoint(EditText editText) {
        if (editText == mBinding.etStartPoint) {
            mStartInputPoint = null;
        } else if (editText == mBinding.etEndPoint) {
            mEndInputPoint = null;
        }
    }

    /**
     * 创建导航地图视图并加入容器
     * <p>
     * 视图创建是异步的（百度必须等引擎初始化完成后才能创建视图），因此不在调用处直接使用返回值，
     * 而是在回调里加入容器。
     * </p>
     */
    private void initMapView(@Nullable Bundle savedInstanceState) {
        mNaviEngine.onCreateView(requireActivity(), savedInstanceState, mapView -> {
            if (null == mapView) {
                JL_Log.e(tag, "initMapView", "create navi view failed.");
                return;
            }
            if (!isFragmentValid()) {
                JL_Log.w(tag, "initMapView", "fragment is not valid, drop navi view.");
                return;
            }
            // 停止导航后 SDK 会销毁视图，再次算路会重建视图；先清掉旧的避免叠加
            mBinding.mapViewContainer.removeAllViews();
            mBinding.mapViewContainer.addView(mapView, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        });
    }

    private void addObservers() {
        mViewModel.mConnectionDataMLD.observe(getViewLifecycleOwner(), connection -> {
            if (connection.getStatus() != StateCode.CONNECTION_OK) {
                finish();
            }
        });
        mViewModel.getInitMLD().observe(getViewLifecycleOwner(), stateResult -> {
            if (null == stateResult) return;
            int state = stateResult.getState();
            if (state == StateResult.STATE_WORKING) {
                showLoading();
                return;
            }
            dismissLoading();
            if (state == StateResult.STATE_STOP) {
                if (stateResult.isSuccess()) {
                    initSearch();
                    mViewModel.readPeripheralInfos();
                    // 起终点直接写死成 demo 的测试点（百度大厦 → 百度科技园）。
                    // ⚠️ 不用反向地理编码去取这两个名字：百度的逆地理编码实测 90% 失败
                    // （见 BaiduNaviSearch 的说明），那会让进页面时起点先显示地名、随后被坐标文本顶掉。
                    // 名字写死既稳定又省两次请求。
                    fillDefaultPointInputs(getString(R.string.default_start_name),
                            getString(R.string.default_end_name));
                    // 初始化成功后进入待机态：只准备地图视图，不显示路线、不起模拟导航
                    prepareStandby();
                    // 进页面<b>不</b>自动定位：起终点就是 demo 的测试点（北京中关村一带）。
                    // 只有用户点「定位」才把起点换成当前位置（见 locateAndFillStart）。
                    return;
                }
                final int code = stateResult.getCode();
                if (code == WatchError.ERR_FUNC_NOT_SUPPORT) {
                    // 设备不支持流媒体功能，直接退出
                    finish(300, () -> showTips(getString(R.string.tips_unsupported_function)));
                    return;
                }
                // 初始化失败，提示错误并退出
                showTipsDialog(getString(R.string.navigation_init_failed),
                        getString(R.string.error_code) + " : " + code
                                + ",\n" + getString(R.string.desc) + " : " + stateResult.getMessage(),
                        this::finish);
            }
        });
        mViewModel.getPeripheralInfoMLD().observe(getViewLifecycleOwner(), peripheralInfos ->
                updateTransferParamUI(mViewModel.getLocalDeviceInfo()));
        mViewModel.getStreamingStateMLD().observe(getViewLifecycleOwner(), stateResult -> {
            if (null == stateResult) return;
            switch (stateResult.getState()) {
                case StreamingCtrlViewModel.STATE_TRANSMISSION_START: {
                    requireActivity().getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                    dismissLoading();
                    updateMirrorButton(true, true);
                    startFrameStats();
                    break;
                }
                case StreamingCtrlViewModel.STATE_TRANSMISSION_STOP: {
                    requireActivity().getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                    dismissLoading();
                    updateMirrorButton(true, false);
                    stopFrameStats();
                    if (!stateResult.isSuccess()) {
                        showTipsDialog(getString(R.string.navigation_mirror_failed),
                                getString(R.string.error_code) + " : " + stateResult.getCode()
                                        + ",\n" + getString(R.string.desc) + " : " + stateResult.getMessage());
                    }
                    // 回到待机态：百度 stopNavi 会连视图一起销毁，必须重新算路把地图建回来。
                    // 该状态覆盖用户停止、导航被动退出、启动失败所有路径，故在此统一触发。
                    prepareStandby();
                    break;
                }
                case StreamingCtrlViewModel.STATE_PROCESSING_VIDEO: {
                    showLoading(getString(R.string.transcoding), false);
                    updateMirrorButton(false, false);
                    break;
                }
                default:
                    break;
            }
        });
        mViewModel.getLocationInfoUpdateMLD().observe(getViewLifecycleOwner(), location -> {
            // 未投屏时速度栏留空：待机态不应出现任何「导航中」信息
            if (location == null || !isFragmentValid() || !mViewModel.isStreamPushing()) return;
            mBinding.viewSpeed.tvValue.setText(String.format("%.2f KM/h", location.getSpeed()));
        });
        mViewModel.getNaviInfoUpdateMLD().observe(getViewLifecycleOwner(), naviInfo -> {
            // 未投屏时剩余距离/时间留空，理由同上
            if (naviInfo == null || !isFragmentValid() || !mViewModel.isStreamPushing()) return;
            int curStepRetainDistance = naviInfo.getCurStepRetainDistance();
            String retainDis = getString(R.string.now);
            // 当前分段剩余距离（展开）
            if (curStepRetainDistance >= 10) {
                if (curStepRetainDistance > 1000) {
                    retainDis = (curStepRetainDistance / 1000) + getString(R.string.distance_km);
                } else {
                    retainDis = curStepRetainDistance + getString(R.string.distance_m);
                }
            }
            mBinding.viewRemainDistance.tvValue.setText(retainDis);
            int leftTime = naviInfo.getPathRetainTime();
            mBinding.viewRemainTime.tvValue.setText(AppUtil.formatOTATime(leftTime));
        });
    }

    private void updateMirrorButton(boolean isEnabled, boolean isMirroring) {
        mBinding.btnScreenMirroring.setEnabled(isEnabled);
        mBinding.btnScreenMirroring.setClickable(isEnabled);
        mBinding.btnScreenMirroring.setText(isMirroring ? R.string.stop_mirroring : R.string.start_mirroring);
        mBinding.btnScreenMirroring.setBackgroundResource(isMirroring ? R.drawable.bg_btn_c8_red_gray_selector :
                R.drawable.bg_btn_c8_blue_gray_selector);
        boolean enable = isEnabled && !isMirroring;
        mBinding.btnLocate.setEnabled(enable);
        mBinding.btnLocate.setClickable(enable);

        mBinding.etStartPoint.setEnabled(enable);
        mBinding.etStartPoint.setClickable(enable);

        mBinding.etEndPoint.setEnabled(enable);
        mBinding.etEndPoint.setClickable(enable);

        mBinding.etQuality.setEnabled(enable);
        mBinding.etQuality.setClickable(enable);

        mBinding.spCodec.setEnabled(enable);
        mBinding.spCodec.setClickable(enable);

        // 取帧方案同样在投屏期间不可操作：改了要重建视图才生效，投屏中改只会让人误以为已生效
        mBinding.spCaptureMode.setEnabled(enable);
        mBinding.spCaptureMode.setClickable(enable);

        if (!isMirroring) {
            mBinding.viewSpeed.tvValue.setText("");
            mBinding.viewRemainDistance.tvValue.setText("");
            mBinding.viewRemainTime.tvValue.setText("");
        }
    }

    /**
     * 开始帧率/丢帧统计
     */
    private void startFrameStats() {
        mBinding.clNaviFps.setVisibility(View.VISIBLE);
        uiHandler.removeCallbacks(mFrameStatsRunnable);
        mLastFrameCount = null == mViewModel ? 0 : mViewModel.getFrameSentCount();
        mLastStatsTime = System.currentTimeMillis();
        uiHandler.post(mFrameStatsRunnable);
    }

    /**
     * 停止帧率/丢帧统计，并刷新最终统计
     */
    private void stopFrameStats() {
        mBinding.clNaviFps.setVisibility(View.GONE);
        uiHandler.removeCallbacks(mFrameStatsRunnable);
        updateFrameStatsUI();
    }

    /**
     * 刷新帧率与丢帧统计UI
     */
    private void updateFrameStatsUI() {
        if (null == mViewModel || !isFragmentValid()) return;
        long now = System.currentTimeMillis();
        long frameCount = mViewModel.getFrameSentCount();
        long lostCount = mViewModel.getFrameLostCount();
        float fps = 0f;
        if (mLastStatsTime > 0) {
            long interval = now - mLastStatsTime;
            if (interval > 0) {
                fps = (frameCount - mLastFrameCount) * 1000f / interval;
            }
        }
        mBinding.tvFps.setText(getString(R.string.navi_fps, fps));
        mBinding.tvFrameLost.setText(getString(R.string.navi_frame_lost, lostCount));
        mLastFrameCount = frameCount;
        mLastStatsTime = now;
    }

    private void tryToStartNavigation() {
        String codecStr = (String) mBinding.spCodec.getSelectedItem();
        int codec = PeripheralStateAdapter.string2VideoCodec(codecStr);
        if (codec == -1) {
            showTips(getString(R.string.tips_unsupported_codec));
            return;
        }
        int quality = getCurrentQuality();
        String startText = mBinding.etStartPoint.getText().toString().trim();
        String endText = mBinding.etEndPoint.getText().toString().trim();
        NaviPoint start = parseCoordinate(startText, new NaviPoint(DEFAULT_START_LAT, DEFAULT_START_LNG));
        // 终点先不兜底（空文本→null），等起点确定后再兜：起点可能是「定位」后的当前位置
        NaviPoint end = parseCoordinate(endText, null);
        // 形如坐标但格式错误，直接提示
        if ((null == start && looksLikeCoordinate(startText))
                || (null == end && looksLikeCoordinate(endText))) {
            showTips(getString(R.string.tips_input_point));
            return;
        }
        // 输入联想选中或定位得到的坐标优先使用，避免用地名反查坐标失败
        if (null == start) {
            start = mStartInputPoint;
        }
        if (null == end) {
            end = mEndInputPoint;
        }
        // 终点输入框为空：用兜底终点（起点在别处时不会退到写死的默认终点，见 fallbackEndPoint）
        if (null == end && TextUtils.isEmpty(endText)) {
            end = fallbackEndPoint(start);
        }
        JL_Log.d(tag, "tryToStartNavigation", "startText : " + startText
                + ", startInputPoint : " + mStartInputPoint
                + ", endText : " + endText + ", endInputPoint : " + mEndInputPoint
                + ", start : " + start + ", end : " + end + ", codec : " + codec + ", quality : " + quality);
        // 地名需要异步解析
        if (null == start || null == end) {
            resolvePlaceNamesAndStart(startText, endText, start, end, codec, quality);
            return;
        }
        mViewModel.startNavigation(start, end, codec, quality);
    }

    /**
     * 解析地名并开始导航
     *
     * @param startText 起点输入
     * @param endText   终点输入
     * @param start     已解析的起点（可能为 null，表示需地名解析）
     * @param end       已解析的终点（可能为 null，表示需地名解析）
     * @param codec     编码格式
     * @param quality   质量调节值（JPEG：质量百分比；H264：码率kbps）
     */
    private void resolvePlaceNamesAndStart(String startText, String endText,
                                           NaviPoint start, NaviPoint end, int codec, int quality) {
        if (null == mNaviSearch) {
            // 搜索服务不可用，无法解析地名
            JL_Log.e(tag, "resolvePlaceNamesAndStart", "NaviSearch is not available. startText : "
                    + startText + ", endText : " + endText);
            showTips(getString(R.string.tips_geocode_failed));
            return;
        }
        mPendingStart = start;
        mPendingEnd = end;
        mPendingCodec = codec;
        mPendingQuality = quality;
        mPendingGeocodeCount = 0;
        if (null == start) {
            mPendingGeocodeCount++;
            geocodePlaceName(startText, true);
        }
        if (null == end) {
            mPendingGeocodeCount++;
            geocodePlaceName(endText, false);
        }
        JL_Log.d(tag, "resolvePlaceNamesAndStart", "startText : " + startText + ", endText : " + endText
                + ", pendingGeocodeCount : " + mPendingGeocodeCount);
        showLoading(getString(R.string.resolving_address), false);
    }

    /**
     * 解析输入文本为坐标：
     * - 空文本 → 返回默认坐标
     * - "lat,lng" → 返回对应坐标
     * - 其他（地名、格式错误）→ 返回 null
     */
    @Nullable
    private NaviPoint parseCoordinate(String text, NaviPoint defaultValue) {
        if (TextUtils.isEmpty(text)) return defaultValue;
        String[] parts = text.split(",");
        if (parts.length != 2) return null;
        try {
            double lat = Double.parseDouble(parts[0].trim());
            double lng = Double.parseDouble(parts[1].trim());
            return new NaviPoint(lat, lng);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * 文本是否形如坐标（包含逗号），用于区分"格式错误的坐标"与"地名"
     */
    private boolean looksLikeCoordinate(String text) {
        return !TextUtils.isEmpty(text) && text.contains(",");
    }

    /**
     * 异步解析地名
     *
     * @param name    地名
     * @param isStart 是否为起点
     */
    private void geocodePlaceName(String name, boolean isStart) {
        String city = null == mLocationCity ? "" : mLocationCity;
        JL_Log.d(tag, "geocodePlaceName", "name : " + name + ", city : " + city + ", isStart : " + isStart);
        mNaviSearch.geocode(name, city, new INaviSearch.OnGeocodeCallback() {
            @Override
            public void onGeocodeResult(@Nullable NaviPoint point) {
                onGeocodeResolved(isStart, name, point);
            }

            @Override
            public void onError(@NonNull NaviError error) {
                // 本次地名解析已结束（可能是另一请求失败导致的放弃），忽略迟到的回调
                if (mPendingGeocodeCount <= 0) return;
                abortPendingGeocode();
                dismissLoading();
                onSearchError("geocode", error);
            }
        });
    }

    /**
     * 处理地名解析结果
     *
     * @param isStart 是否为起点
     * @param name    地名（仅用于日志）
     * @param point   解析出的坐标，null 表示失败
     */
    private void onGeocodeResolved(boolean isStart, String name, @Nullable NaviPoint point) {
        // 本次地名解析已结束（可能是另一请求失败导致的放弃），忽略迟到的回调
        if (mPendingGeocodeCount <= 0) return;
        if (null == point) {
            JL_Log.e(tag, "onGeocodeResolved", "Geocode failed. isStart : " + isStart
                    + ", name : " + name + ", pendingGeocodeCount : " + mPendingGeocodeCount);
            abortPendingGeocode();
            dismissLoading();
            showTips(getString(R.string.tips_geocode_failed));
            return;
        }
        if (isStart) {
            mPendingStart = point;
        } else {
            mPendingEnd = point;
        }
        mPendingGeocodeCount--;
        JL_Log.d(tag, "onGeocodeResolved", "isStart : " + isStart + ", point : " + point
                + ", pendingGeocodeCount : " + mPendingGeocodeCount);
        if (mPendingGeocodeCount <= 0) {
            dismissLoading();
            NaviPoint start = null == mPendingStart
                    ? new NaviPoint(DEFAULT_START_LAT, DEFAULT_START_LNG) : mPendingStart;
            NaviPoint end = null == mPendingEnd ? fallbackEndPoint(start) : mPendingEnd;
            JL_Log.d(tag, "onGeocodeResolved", "start : " + start + ", end : " + end);
            mViewModel.startNavigation(start, end, mPendingCodec, mPendingQuality);
        }
    }

    /**
     * 终止待解析的地名请求（任一解析失败即放弃本次导航）
     */
    private void abortPendingGeocode() {
        mPendingGeocodeCount = 0;
    }

    /**
     * 回填默认起终点到输入框（初始化时调用一次）
     * <p>
     * 名字是写死的（{@code default_start_name} / {@code default_end_name}），不做反向地理编码
     * ——百度的逆地理编码实测 90% 失败，靠它取名字会让输入框先显示地名、随后被坐标文本顶掉。
     * </p>
     */
    private void fillDefaultPointInputs(String startName, String endName) {
        mSuppressSuggestion = true;
        mBinding.etStartPoint.setText(startName);
        mBinding.etEndPoint.setText(endName);
        mSuppressSuggestion = false;
        // 默认点本身即为已知坐标，直接记录，避免用地名反查坐标
        setInputPoint(mBinding.etStartPoint, new NaviPoint(DEFAULT_START_LAT, DEFAULT_START_LNG));
        setInputPoint(mBinding.etEndPoint, new NaviPoint(DEFAULT_END_LAT, DEFAULT_END_LNG));
    }

    /**
     * 是否已授予定位权限（精确或粗略任一即可）
     */
    private boolean hasLocationPermission() {
        return ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED
                || ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    /**
     * 获取当前位置并填入起点（「定位」按钮）
     */
    private void locateAndFillStart() {
        if (!hasLocationPermission()) {
            showTips(getString(R.string.tips_location_permission));
            return;
        }
        if (null == mNaviSearch) {
            JL_Log.e(tag, "locateAndFillStart", "NaviSearch is not available.");
            showTips(getString(R.string.tips_location_failed));
            return;
        }
        JL_Log.d(tag, "locateAndFillStart", "start location.");
        mNaviSearch.locate(new INaviSearch.OnLocateCallback() {
            @Override
            public void onLocateResult(@NonNull NaviPoint point, @Nullable String name, @Nullable String city) {
                onLocateResolved(point, name, city);
            }

            @Override
            public void onError(@NonNull NaviError error) {
                onSearchError("locate", error);
            }
        });
    }

    /**
     * 处理定位结果：成功后填入起点
     *
     * @param point 定位坐标
     * @param name  可读地名，可能为空
     * @param city  所在城市，可能为空
     */
    private void onLocateResolved(@NonNull NaviPoint point, @Nullable String name,
                                  @Nullable String city) {
        if (!isFragmentValid()) return;
        mLocationCity = city;
        // 反查地名失败时用「当前位置」而不是坐标文本：百度的逆地理编码会长时间大面积失败
        // （2026-10-12 实测两个会话成功率只有 8% / 10%，同一坐标时好时坏），
        // 坐标文本看起来像「功能坏了」；而坐标本身已记录在输入框对应的 point 里，不影响算路
        String displayName = TextUtils.isEmpty(name) ? getString(R.string.point_current_location) : name;
        JL_Log.d(tag, "onLocateResolved", "city : " + mLocationCity + ", name : " + displayName
                + ", point : " + point);
        mSuppressSuggestion = true;
        mBinding.etStartPoint.setText(displayName);
        mBinding.etStartPoint.setSelection(displayName.length());
        // 清空终点：「我在哪 → 再选目的地」，这是「定位」按钮的语义
        mBinding.etEndPoint.setText("");
        mSuppressSuggestion = false;
        // 起点直接使用定位坐标，避免后续用地名反查坐标失败
        setInputPoint(mBinding.etStartPoint, point);
        setInputPoint(mBinding.etEndPoint, null);
        // 地图跟着移到定位点（随后还要重算待机路线，见下面）
        if (null != mNaviEngine) {
            mNaviEngine.moveToLocation(point);
        }
        // ⚠️ 必须重算待机路线：导航引擎会去框「当前路线」的包围盒，只移相机的话
        // 下一次引擎接管相机就把画面拽回旧路线（北京），表现为「定位后地图没有显示」。
        // 重算后待机路线变成「当前位置 → 附近的兜底终点」（见 fallbackEndPoint），
        // 引擎框的是本地范围，地图才停在当前位置。投屏时也能复用这次算路结果。
        prepareStandby();
        showTips(getString(R.string.tips_locate_success));
    }

    /**
     * 进入待机态：按当前起终点准备地图视图，但不启动导航、不推流
     * <p>
     * 百度必须「算路成功 → onCreate」才能建视图（否则 SDK 抛 {@code marker's position can not be null}），
     * 所以待机也要算一次路，只是不 {@code startBikeNavi}，因此画面上没有路线、也没有模拟导航；
     * 高德视图已同步建好，其实现内为空操作。
     * </p>
     */
    private void prepareStandby() {
        if (!isFragmentValid() || null == mViewModel || null == mNaviEngine) return;
        NaviPoint start = null != mStartInputPoint ? mStartInputPoint
                : new NaviPoint(DEFAULT_START_LAT, DEFAULT_START_LNG);
        NaviPoint end = null != mEndInputPoint ? mEndInputPoint : fallbackEndPoint(start);
        mViewModel.prepareStandby(start, end);
    }

    /**
     * 终点未知（输入框为空）时的兜底终点
     * <p>
     * 起点离默认终点够近（就在默认点附近测试）时用默认终点；离得远（起点是「定位」后的当前位置）
     * 就换一个起点附近的短途点——只为「有东西可显示」，用户看不到它：输入框仍是空的，
     * 用户自己填了目的地就走用户的值。阈值见 {@link #FALLBACK_END_MAX_DISTANCE_M}。
     * </p>
     *
     * @param start 起点，null 表示未知（按默认起点算）
     * @return 兜底终点
     */
    private NaviPoint fallbackEndPoint(@Nullable NaviPoint start) {
        NaviPoint from = null != start ? start : new NaviPoint(DEFAULT_START_LAT, DEFAULT_START_LNG);
        NaviPoint defaultEnd = new NaviPoint(DEFAULT_END_LAT, DEFAULT_END_LNG);
        double distance = distanceMeters(from, defaultEnd);
        if (distance <= FALLBACK_END_MAX_DISTANCE_M) {
            return defaultEnd;
        }
        NaviPoint nearby = new NaviPoint(from.getLatitude() + FALLBACK_END_OFFSET_LAT,
                from.getLongitude());
        JL_Log.d(tag, "fallbackEndPoint", "start is " + (long) distance
                + " m away from default end, use nearby end : " + nearby);
        return nearby;
    }

    /**
     * 两点间距离（米）
     * <p>
     * 等距圆柱投影近似，几十公里内误差可忽略，用于「是否太远」这类粗判。
     * </p>
     */
    private static double distanceMeters(@NonNull NaviPoint a, @NonNull NaviPoint b) {
        double meanLat = Math.toRadians((a.getLatitude() + b.getLatitude()) / 2);
        double dx = (b.getLongitude() - a.getLongitude()) * 111_320d * Math.cos(meanLat);
        double dy = (b.getLatitude() - a.getLatitude()) * 110_540d;
        return Math.sqrt(dx * dx + dy * dy);
    }

    /**
     * 输入内容变化后，延迟发起输入联想
     */
    private void scheduleSuggestion(EditText editText, String keyword) {
        uiHandler.removeCallbacks(mSuggestionRunnable);
        if (mSuppressSuggestion || TextUtils.isEmpty(keyword) || looksLikeCoordinate(keyword)) {
            dismissSuggestionPopup();
            return;
        }
        mSuggestionEditText = editText;
        uiHandler.postDelayed(mSuggestionRunnable, SUGGEST_DELAY_MS);
    }

    /**
     * 执行输入联想查询
     */
    private void performSuggestionQuery() {
        EditText editText = mSuggestionEditText;
        if (null == editText || null == mNaviSearch) return;
        String keyword = editText.getText().toString().trim();
        if (TextUtils.isEmpty(keyword) || looksLikeCoordinate(keyword)) {
            dismissSuggestionPopup();
            return;
        }
        mNaviSearch.requestSuggestion(keyword, mLocationCity, new INaviSearch.OnSuggestionCallback() {
            @Override
            public void onSuggestionResult(@NonNull List<NaviSuggestion> suggestions) {
                showSuggestionList(editText, suggestions);
            }

            @Override
            public void onError(@NonNull NaviError error) {
                // 联想属输入辅助，失败静默收起下拉即可，仅记录便于排查
                JL_Log.e(tag, "requestSuggestion", "search failed. " + error.getDisplayText());
                dismissSuggestionPopup();
            }
        });
    }

    /**
     * 统一处理搜索/定位错误：记录平台与错误码，并把错误码透出到提示
     *
     * @param action 动作名（用于日志定位）
     * @param error  平台 + 错误码 + 描述
     */
    private void onSearchError(@NonNull String action, @NonNull NaviError error) {
        JL_Log.e(tag, action, "search failed. " + error.getDisplayText());
        showTips(getString(R.string.tips_search_failed, error.getPlatform().name(), error.getCode(),
                String.valueOf(error.getMessage())));
    }

    /**
     * 展示输入联想下拉列表
     */
    private void showSuggestionList(EditText anchor, List<NaviSuggestion> suggestions) {
        if (null == anchor || !anchor.hasFocus() || !isFragmentValid()) {
            dismissSuggestionPopup();
            return;
        }
        dismissSuggestionPopup();
        JL_Log.d(tag, "showSuggestionList", "size : " + (null == suggestions ? -1 : suggestions.size()));
        if (null == suggestions || suggestions.isEmpty()) {
            return;
        }
        List<String> names = new ArrayList<>();
        for (NaviSuggestion suggestion : suggestions) {
            names.add(suggestion.getDisplayName());
        }
        ArrayAdapter<String> adapter = new ArrayAdapter<>(requireContext(),
                android.R.layout.simple_list_item_1, names);
        mSuggestionPopup = new ListPopupWindow(requireContext());
        mSuggestionPopup.setAnchorView(anchor);
        int width = anchor.getWidth();
        mSuggestionPopup.setWidth(width > 0 ? width : ListPopupWindow.WRAP_CONTENT);
        mSuggestionPopup.setAdapter(adapter);
        mSuggestionPopup.setOnItemClickListener((parent, view, position, id) -> {
            NaviSuggestion suggestion = suggestions.get(position);
            dismissSuggestionPopup();
            onSuggestionSelected(anchor, suggestion);
        });
        mSuggestionPopup.show();
    }

    /**
     * 选中输入联想结果，回填到输入框
     */
    private void onSuggestionSelected(EditText editText, NaviSuggestion suggestion) {
        if (null == suggestion || TextUtils.isEmpty(suggestion.getName())) return;
        JL_Log.d(tag, "onSuggestionSelected", "name : " + suggestion.getName()
                + ", district : " + suggestion.getDistrict() + ", point : " + suggestion.getPoint());
        if (null == suggestion.getPoint()) {
            // 该联想结果没有坐标，只能回退到地名解析
            JL_Log.w(tag, "onSuggestionSelected", "Suggestion has no point, fallback to geocode. name : "
                    + suggestion.getName());
        }
        mSuppressSuggestion = true;
        editText.setText(suggestion.getName());
        editText.setSelection(suggestion.getName().length());
        mSuppressSuggestion = false;
        setInputPoint(editText, suggestion.getPoint());
    }

    private void dismissSuggestionPopup() {
        if (null != mSuggestionPopup) {
            mSuggestionPopup.dismiss();
            mSuggestionPopup = null;
        }
    }

    private void tryToExit() {
        if (mViewModel.isStreamPushing()) {
            showTips(getString(R.string.tips_exit_navigation));
            return;
        }
        finish();
    }

    private void updateTransferParamUI(LocalDeviceInfo localDeviceInfo) {
        if (!isFragmentValid()) return;
        LocalDeviceInfo.VideoConfiguration videoCfg = null == localDeviceInfo ? null : localDeviceInfo.getVideoCfg();
        int[] codecs = null == videoCfg ? new int[]{RcspConstant.VIDEO_TYPE_JPEG} : videoCfg.getCodecs();
        List<String> codecList = new ArrayList<>();
        for (int codec : codecs) {
            String string = videoCodecToString(codec);
            codecList.add(string);
        }
        ArrayAdapter<String> codecAdapter = new ArrayAdapter<>(requireContext(), android.R.layout.simple_spinner_item, codecList);
        codecAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        mBinding.spCodec.setAdapter(codecAdapter);
        mBinding.spCodec.setSelection(0);
    }
}
