package com.jieli.healthaide.ui.widget.time_line;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.jieli.healthaide.R;
import com.jieli.jl_rcsp.util.JL_Log;

/**
 * TrimMaskView
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/3/5
 * note: 截取蒙版
 */
public class TrimMaskView extends View {
    private final Paint maskPaint = new Paint();
    private float leftHole = 0;
    private float rightHole = 0;

    public TrimMaskView(Context context) {
        this(context, null);
    }

    public TrimMaskView(Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public TrimMaskView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        int width = getWidth();
        int height = getHeight();
        if (width == 0 || height == 0) return;
        // 绘制左侧蒙版
        canvas.drawRect(0, 0, leftHole, height, maskPaint);
        // 绘制右侧蒙版
        canvas.drawRect(rightHole, 0, width, height, maskPaint);
    }

    /**
     * 设置镂空区域（相对于本 View 的坐标）
     * @param left 左边界 x 坐标
     * @param right 右边界 x 坐标
     */
    public void setHole(float left, float right) {
        leftHole = left;
        rightHole = right;
        JL_Log.d(getClass().getSimpleName(), "setHole", "left : " + left + ", right : " + right);
        invalidate();
    }

    private void init() {
        maskPaint.setColor(ContextCompat.getColor(getContext(), R.color.black_B2000000));
        maskPaint.setStyle(Paint.Style.FILL);
    }

}
