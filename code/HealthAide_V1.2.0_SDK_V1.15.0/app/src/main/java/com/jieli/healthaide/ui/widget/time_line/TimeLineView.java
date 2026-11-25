package com.jieli.healthaide.ui.widget.time_line;

import android.annotation.SuppressLint;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.constraintlayout.widget.ConstraintLayout;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.SnapHelper;

import com.jieli.healthaide.BuildConfig;
import com.jieli.healthaide.databinding.ViewTrimTimelineBinding;
import com.jieli.healthaide.util.UIHelper;
import com.jieli.healthaide.util.video.model.FrameInfo;
import com.jieli.jl_rcsp.util.JL_Log;

import java.util.List;
import java.util.Locale;

/**
 * TimeLineView
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/1/15
 * note:
 */
public class TimeLineView extends FrameLayout {

    private static final String TAG = TimeLineView.class.getSimpleName();

    public static boolean IS_LOG = BuildConfig.DEBUG;

    private static final int SCROLL_LEFT = -1;
    private static final int SCROLL_RIGHT = 1;

    private static final int SCROLL_DELAY_MS = 300;

    public static float dp2px(@NonNull Context context, float dp) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp, context.getResources().getDisplayMetrics());
    }


    /**
     * 布局对象
     */
    private ViewTrimTimelineBinding binding;

    /**
     * 最大时长(单位:毫秒)
     */
    private long maxDuration = 5000;
    /**
     * 最小时长(单位:毫秒)
     */
    private long minDuration = 1000;

    /**
     * 开始时间(单位:毫秒)
     */
    private long startTime = 0L;
    /**
     * 结束时间(单位:毫秒)
     */
    private long endTime = maxDuration;
    /**
     * 参考时间(单位:毫秒)
     */
    private long comparisonTime = startTime;

    /**
     * 每帧(1秒)对应像素
     */
    private float framePx;

    /**
     * 裁剪区域监听器
     */
    private OnTimeRangeChangedListener listener;
    /**
     * 帧缩略图适配器
     */
    private FrameThumbAdapter adapter;

    /// 自动滚动相关
    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private Runnable autoScrollRunnable;
    private Runnable updateUIRunnable;
    private boolean isAutoScrolling = false;
    private int scrollDirection = 0; // -1: left, +1: right

    private boolean isPlayMode;


    public TimeLineView(@NonNull Context context) {
        this(context, null);
    }

    public TimeLineView(@NonNull Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public TimeLineView(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        JL_Log.d(TAG, "onSizeChanged", "size : " + w + "x" + h);
        updateTrimUI(startTime, endTime);
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        if (changed) {
            JL_Log.d(TAG, "onLayout", "left : " + left + ", top : " + top + ", right : " + right + ", bottom : " + bottom);
            updateTrimUI(startTime, endTime);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        stopAutoScroll();
    }

    public void setOnTimeRangeChangedListener(OnTimeRangeChangedListener listener) {
        this.listener = listener;
    }

    public void setVideoInfo(@NonNull List<FrameInfo> frameInfos) {
        adapter.setList(frameInfos);
        int size = frameInfos.size();
        long totalDuration = size > 0 ? size * frameInfos.get(0).getInterval() : 0;
        logMsg("setVideoInfo", "size : " + size + ", totalDuration : " + totalDuration);
        adjustFramePxToFillScreen(totalDuration / 1000f);
        if (totalDuration > 0 && totalDuration < maxDuration) {
            setMaxDuration(totalDuration);
        } else {
            updateTrimUI(startTime, endTime);
        }
    }

    public void setMaxDuration(long maxDuration) {
        this.maxDuration = maxDuration;
        logMsg("setMaxDuration", "maxDuration : " + maxDuration);
        updateTrimBlock(0, maxDuration);
    }

    public void updateTrimBlock(long startTime, long endTime) {
        this.startTime = startTime;
        long duration = endTime - startTime;
        if (duration > maxDuration) {
            this.endTime = startTime + maxDuration;
        } else {
            this.endTime = endTime;
        }
        this.comparisonTime = startTime;
        logMsg("updateTrimBlock", "startTime : " + this.startTime + ", endTime : " + this.endTime + ", maxDuration : " + maxDuration);
        updateTrimUI(this.startTime, this.endTime);
        FrameInfo startFrame = adapter.findFrameInfo(startTime);
        if (null == startFrame) return;
//        FrameInfo endFrame = adapter.findFrameInfo(endTime);
//        if (null == endFrame) return;
        int startPos = adapter.getItemPosition(startFrame);
        binding.rvVideoThumb.scrollToPosition(startPos);

    }

    public long getStartTime() {
        return startTime;
    }

    public long getEndTime() {
        return endTime;
    }

    public FrameInfo getFrameInfoByTime(long time) {
        return adapter.findFrameInfo(time);
    }

    public void setPlayMode(boolean playMode) {
        isPlayMode = playMode;
        boolean enable = !isPlayMode;
        binding.rvVideoThumb.setEnabled(enable);
        binding.rvVideoThumb.setClickable(enable);
        binding.rvVideoThumb.setScrollable(enable);
        binding.ivLeftHandle.setEnabled(enable);
        binding.ivLeftHandle.setClickable(enable);
        binding.ivRightHandle.setEnabled(enable);
        binding.ivRightHandle.setClickable(enable);
        binding.viewSeek.setVisibility(isPlayMode ? View.VISIBLE : View.GONE);
        binding.viewSeek.setEnabled(enable);
        binding.viewSeek.setClickable(enable);
        if (isPlayMode) {
            stopAutoScroll();
        }
    }

    public void updatePlayPosition(long startTime, long progress) {
        if (!isPlayMode) return;
        long seekTime = progress - startTime;
        if (seekTime < 0) return;
        float seekPx = (seekTime / 1000f) * framePx;
        int boxWidth = binding.viewTrimBox.getWidth();
        if (seekPx > boxWidth) {
            seekPx = boxWidth;
        }
        JL_Log.d(TAG, "updatePlayPosition", "startTime : " + startTime + ", progress : " + progress + ", seekPx : " + seekPx);
        // 更新进度指针
        ConstraintLayout.LayoutParams lp = (ConstraintLayout.LayoutParams) binding.viewSeek.getLayoutParams();
        lp.setMarginStart((int) seekPx);
        binding.viewSeek.setLayoutParams(lp);
    }

    private void logMsg(String method, String log) {
        if (!IS_LOG) return;
        JL_Log.d(TAG, method, log);
    }

    private void init() {
        framePx = dp2px(getContext(), 36);
        binding = ViewTrimTimelineBinding.inflate(LayoutInflater.from(getContext()), this, true);

        adapter = new FrameThumbAdapter();
        binding.rvVideoThumb.setLayoutManager(new LinearLayoutManager(getContext(), RecyclerView.HORIZONTAL, false));
        binding.rvVideoThumb.setAdapter(adapter);
        binding.rvVideoThumb.addOnScrollListener(new RecyclerView.OnScrollListener() {

            @Override
            public void onScrollStateChanged(@NonNull RecyclerView recyclerView, int newState) {
                super.onScrollStateChanged(recyclerView, newState);
                logMsg("onScrollStateChanged", "newState : " + newState);
                if (newState == RecyclerView.SCROLL_STATE_IDLE) {
                    handleScrollIdle();
                }
            }

            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                super.onScrolled(recyclerView, dx, dy);
            }
        });

        SnapHelper snapHelper = new StartSnapHelper();
        snapHelper.attachToRecyclerView(binding.rvVideoThumb);

        setupDrag(binding.ivLeftHandle, false);
        setupDrag(binding.ivRightHandle, true);
    }

    private long calcTimeByPx(float px) {
        if (framePx <= 0) return 0;
        return (long) ((px / framePx) * 1000);
    }

    private float calcPxByTime(long time) {
        return (time - comparisonTime) / 1000f * framePx;
    }

    private float getStartTimeX() {
        return binding.ivLeftHandle.getX() + binding.ivLeftHandle.getWidth() - binding.rvVideoThumb.getX();
    }

    private float getStartTimeY() {
        return binding.ivLeftHandle.getY() + (float) binding.ivLeftHandle.getHeight() / 2;
    }

    private float getEndTimeX() {
        return binding.ivRightHandle.getX() - binding.rvVideoThumb.getX();
    }

    private float getEndTimeY() {
        return binding.ivRightHandle.getY() + (float) binding.ivRightHandle.getHeight() / 2;
    }

    private float getLeftMinWidth() {
        return binding.rvVideoThumb.getX();
    }

    private float getRightMaxWidth() {
        //leftPx/rightPx 都是相对 RecyclerView 内容区起点(0)的坐标，不能再叠加 rv 的 X 偏移。
        //否则右边框会越过 rv 右边界一个左边距，右侧手柄被挤出父布局裁剪掉
        return binding.rvVideoThumb.getWidth();
    }

    private long getFistFrameTime() {
        LinearLayoutManager layoutManager = (LinearLayoutManager) binding.rvVideoThumb.getLayoutManager();
        if (null == layoutManager) return 0;
        int position = layoutManager.findFirstVisibleItemPosition();
        if (position == -1) return 0;
        FrameInfo frameInfo = adapter.getItem(position);
        return frameInfo.getTimestamp();
    }

    private long getLastFrameTime() {
        LinearLayoutManager layoutManager = (LinearLayoutManager) binding.rvVideoThumb.getLayoutManager();
        if (null == layoutManager) return startTime + maxDuration;
        int position = layoutManager.findLastVisibleItemPosition();
        if (position == -1) return startTime + maxDuration;
        FrameInfo frameInfo = adapter.getItem(position);
        return frameInfo.getTimestamp() + frameInfo.getInterval();
    }


    /**
     * 根据 RecyclerView 宽度计算 framePx，使所有缩略图铺满屏幕（或至少覆盖首屏）
     *
     * @param totalSeconds 视频总时长（秒）
     */
    private void adjustFramePxToFillScreen(float totalSeconds) {
        if (totalSeconds <= 0) return;
        if (binding.rvVideoThumb.getWidth() <= 0) {
            // 视图尚未布局，延迟计算
            binding.rvVideoThumb.post(() -> doAdjustFramePx(totalSeconds));
        } else {
            doAdjustFramePx(totalSeconds);
        }
    }

    @SuppressLint("NotifyDataSetChanged")
    private void doAdjustFramePx(float totalSeconds) {
        int rvWidth = binding.rvVideoThumb.getWidth(); // 获取 RecyclerView 实际宽度
        if (rvWidth <= 0 || totalSeconds <= 0) return;

        // 计算每个 item 的理想宽度（像素/秒）
        float idealFramePx = rvWidth / totalSeconds;

        // 可选：限制最小宽度（如 24dp），避免缩略图太窄
        float minFramePx = dp2px(getContext(), 36);
        this.framePx = Math.max(idealFramePx, minFramePx);
        logMsg("doAdjustFramePx", "framePx : " + framePx);
        // 通知适配器更新 item 布局（需修改 Adapter 支持动态宽度）
        adapter.setItemWidth((int) framePx);
        adapter.notifyDataSetChanged();

        // 重新计算手柄位置
        updateTrimUI(startTime, endTime);
    }

    private void handleScrollIdle() {
        if (isAutoScrolling || adapter.getData().isEmpty()) return;
        View startView = binding.rvVideoThumb.findChildViewUnder(getStartTimeX(), getStartTimeY());
        View endView = binding.rvVideoThumb.findChildViewUnder(getEndTimeX(), getEndTimeY());
        logMsg("handleScrollIdle", "startView : " + startView + ", endView : " + endView);
        FrameInfo startFrame;
        FrameInfo endFrame;
        if (null == startView) {
            LinearLayoutManager layoutManager = (LinearLayoutManager) binding.rvVideoThumb.getLayoutManager();
            if (null == layoutManager) return;
            startFrame = adapter.getItem(layoutManager.findFirstCompletelyVisibleItemPosition());
            if (endTime - startFrame.getTimestamp() > maxDuration) return;
        } else {
            int startPos = binding.rvVideoThumb.getChildAdapterPosition(startView);
            if (startPos == RecyclerView.NO_POSITION) return;
            logMsg("handleScrollIdle", "startPos : " + startPos);
            startFrame = adapter.getItem(startPos);
        }
        if (null == endView) {
            LinearLayoutManager layoutManager = (LinearLayoutManager) binding.rvVideoThumb.getLayoutManager();
            if (null == layoutManager) return;
            endFrame = adapter.getItem(layoutManager.findLastCompletelyVisibleItemPosition());
            if (endFrame.getTimestamp() - startFrame.getTimestamp() > maxDuration)
                return;
        } else {
            int endPos = binding.rvVideoThumb.getChildAdapterPosition(endView);
            logMsg("handleScrollIdle", "endPos : " + endPos);
            endFrame = adapter.getItem(endPos);
        }

        long duration = Math.min(endTime - startTime, maxDuration);
        long newStartTime = startFrame.getTimestamp();
        long newEndTime = endFrame.getTimestamp() + endFrame.getInterval();
        boolean isRight = newStartTime > startTime && newEndTime > endTime;
        logMsg("handleScrollIdle", "before --> startTime : " + startTime + ", endTime : " + endTime
                + ", comparisonTime : " + comparisonTime + ", newStartTime : " + newStartTime + ", newEndTime : " + newEndTime + ", isRight : " + isRight);
        //更新开始和结束时间戳
        if (isRight) {
            endTime = newEndTime;
            startTime = Math.max(endTime - duration, newStartTime);
        } else {
            startTime = newStartTime;
            endTime = Math.min(startTime + duration, newEndTime);
        }
        //更新参照时间戳
        comparisonTime = Math.max(0, getFistFrameTime());

        logMsg("handleScrollIdle", "after --> startTime : " + startTime + ", endTime : " + endTime
                + ", comparisonTime : " + comparisonTime);
//                    updateTrimUI(startTime, endTime);
        callbackChange(startTime, endTime);
    }

    //  自动滚动核心逻辑
    private void checkAndStartAutoScroll(View handle, boolean isRightHandle) {
        RecyclerView rv = binding.rvVideoThumb;
        if (rv.getWidth() <= 0 || handle.getWidth() <= 0) return;

        // 获取手柄在屏幕上的绝对位置
        int[] rvLocation = new int[2];
        rv.getLocationInWindow(rvLocation);
        int rvLeft = rvLocation[0];
        int rvRight = rvLeft + rv.getWidth();

        int[] handleLocation = new int[2];
        handle.getLocationInWindow(handleLocation);
        int handleLeft = handleLocation[0];
        int handleRight = handleLeft + handle.getWidth();

        int threshold = handle.getWidth() / 2;

        if (isRightHandle && (handleRight >= rvRight + threshold)) {
            startAutoScroll(SCROLL_RIGHT);
        } else if (!isRightHandle && (handleLeft <= rvLeft - threshold)) {
            startAutoScroll(SCROLL_LEFT);
        } else {
            stopAutoScroll();
        }
    }

    private void startAutoScroll(int direction) {
        if (isAutoScrolling && this.scrollDirection == direction) return;
        stopAutoScroll();
        this.scrollDirection = direction;
        this.isAutoScrolling = true;

        autoScrollRunnable = new Runnable() {
            @Override
            public void run() {
                if (!isAutoScrolling) return;
                RecyclerView rv = binding.rvVideoThumb;
                LinearLayoutManager lm = (LinearLayoutManager) rv.getLayoutManager();
                if (lm == null) return;

                int scrollAmount = adapter.getItemWidth();
                boolean isChangeRv = false;
                if (scrollDirection == SCROLL_LEFT) {
                    // 向左滚动（显示更早）
                    int leftItemPosition = lm.findFirstCompletelyVisibleItemPosition();
                    if (leftItemPosition > 0) {
                        rv.scrollBy(-scrollAmount, 0);
                        isChangeRv = true;
                        FrameInfo frameInfo = adapter.getItem(0);
                        if (startTime > frameInfo.getTimestamp()) {
                            startTime -= frameInfo.getInterval();
                            startTime = Math.max(0, startTime);
                            endTime -= frameInfo.getInterval();
                            endTime = Math.max(startTime + minDuration, endTime);
                            comparisonTime = Math.max(0, startTime);
                            logMsg("autoScrollRunnable", "left ---> startTime : " + startTime + ", endTime : " + endTime
                                    + ", comparisonTime : " + comparisonTime);
                        }
                    }
                } else {
                    int endPosition = adapter.getItemCount() - 1;
                    int rightItemPosition = lm.findLastCompletelyVisibleItemPosition();
                    // 向右滚动（显示更晚）
                    if (rightItemPosition < endPosition) {
                        rv.scrollBy(scrollAmount, 0);
                        isChangeRv = true;
                        FrameInfo frameInfo = adapter.getItem(endPosition);
                        long rightLimitTime = frameInfo.getTimestamp() + frameInfo.getInterval();
                        if (endTime < rightLimitTime) {
                            endTime += frameInfo.getInterval();
                            endTime = Math.min(rightLimitTime, endTime);
                            startTime += frameInfo.getInterval();
                            startTime = Math.min(endTime - minDuration, startTime);
                            comparisonTime = Math.max(0, getFistFrameTime());
                            logMsg("autoScrollRunnable", "right ---> startTime : " + startTime + ", endTime : " + endTime
                                    + ", comparisonTime : " + comparisonTime);
                        }
                    }
                }
                if (isChangeRv) {
                    updateTrimUI(startTime, endTime);
                }
                uiHandler.postDelayed(this, SCROLL_DELAY_MS);
            }
        };
        uiHandler.post(autoScrollRunnable);
    }

    private void stopAutoScroll() {
        isAutoScrolling = false;
        scrollDirection = 0;
        if (autoScrollRunnable != null) {
            uiHandler.removeCallbacks(autoScrollRunnable);
            autoScrollRunnable = null;
        }
        if (updateUIRunnable != null) {
            uiHandler.removeCallbacks(updateUIRunnable);
            updateUIRunnable = null;
        }
    }

    private void updateHandles(boolean isRight, float offset) {
        if (offset == 0) return;
        long offsetTime = calcTimeByPx(offset);
        logMsg("updateHandles", "isRight : " + isRight + ", offset : " + offset + ", offsetTime : " + offsetTime);
        if (isRight) {
            long newEndTime = endTime + offsetTime;
            newEndTime = Math.max(startTime + minDuration, Math.min(getLastFrameTime(), newEndTime));
            endTime = newEndTime;
            if (endTime - startTime > maxDuration) {
                startTime = endTime - maxDuration;
            }
        } else {
            long newStartTime = startTime + offsetTime;
            newStartTime = Math.max(getFistFrameTime(), Math.min(endTime - minDuration, newStartTime));
            startTime = newStartTime;
            if (endTime - startTime > maxDuration) {
                endTime = startTime + maxDuration;
            }
        }
        updateTrimUI(startTime, endTime);
        checkAndStartAutoScroll(isRight ? binding.ivRightHandle : binding.ivLeftHandle, isRight);
    }

    private void updateTrimUI(long startTime, long endTime) {
        float leftPx = calcPxByTime(startTime);
        float rightPx = calcPxByTime(endTime);

        final float rightMaxWidth = getRightMaxWidth();
        if (rightMaxWidth > 0 && rightPx > rightMaxWidth) {
            rightPx = rightMaxWidth;
        }

        if (endTime - startTime >= minDuration) {
            UIHelper.show(binding.tvTrimDuration);
        } else {
            UIHelper.gone(binding.tvTrimDuration);
        }

        int boxWidth = (int) Math.ceil((rightPx - leftPx));
        logMsg("updateTrimUI", "startTime : " + startTime + ", leftPx : " + leftPx
                + ", endTime : " + endTime + ", rightPx : " + rightPx + ", boxWidth : " + boxWidth);

        // 更新左边手柄位置
//        binding.ivLeftHandle.setX(leftPx);

        // 更新裁剪条（紫色区域）
        ConstraintLayout.LayoutParams boxParams = (ConstraintLayout.LayoutParams) binding.viewTrimBox.getLayoutParams();
        boxParams.width = boxWidth;
        boxParams.setMarginStart((int) leftPx);
        binding.viewTrimBox.setLayoutParams(boxParams);

        // 更新右边手柄位置
//        binding.ivRightHandle.setX(rightPx);

        // 🔥 计算蒙版镂空区域（相对于 RecyclerView 的坐标）
        float maskLeft = leftPx;
        float maskRight = rightPx;

        // 边界保护，确保不超出蒙版范围
        maskLeft = Math.max(0, Math.min(maskLeft, binding.viewMask.getWidth()));
        maskRight = Math.max(0, Math.min(maskRight, binding.viewMask.getWidth()));

        binding.viewMask.setHole(maskLeft, maskRight);

        callbackChange(startTime, endTime);
    }

    private void setupDrag(View handle, boolean isRightHandle) {
        handle.setOnTouchListener(new OnTouchListener() {
            private float startX;

            @SuppressLint("ClickableViewAccessibility")
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        startX = event.getRawX();
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float dx = event.getRawX() - startX;
                        updateHandles(isRightHandle, dx);
                        startX = event.getRawX();
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        stopAutoScroll();
                        return true;
                    default:
                        return false;
                }
            }
        });
    }

    private void callbackChange(long startTime, long endTime) {
//        adapter.updateTime(Math.round(startTime), Math.round(endTime));
        binding.tvTrimDuration.setText(String.format(Locale.ENGLISH, "%.1fs", (endTime - startTime) / 1000f));
        if (listener != null) {
            listener.onTimeRangeChanged(startTime, endTime);
        }
    }

    public interface OnTimeRangeChangedListener {
        /**
         * 回调时间范围的改变
         *
         * @param startTime float 开始时间戳(单位: 毫秒)
         * @param endTime   float 结束时间戳(单位: 毫秒)
         */
        void onTimeRangeChanged(long startTime, long endTime);
    }
}
