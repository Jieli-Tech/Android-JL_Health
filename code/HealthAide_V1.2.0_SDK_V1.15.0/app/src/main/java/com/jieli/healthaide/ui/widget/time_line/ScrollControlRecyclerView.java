package com.jieli.healthaide.ui.widget.time_line;

import android.content.Context;
import android.util.AttributeSet;
import android.view.MotionEvent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

/**
 * ScrollControlRecyclerView
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/3/7
 * note: 滑动控制RecyclerView
 */
public class ScrollControlRecyclerView extends RecyclerView {
    private boolean isScrollable = true; // 默认允许滑动

    public ScrollControlRecyclerView(@NonNull Context context) {
        this(context, null);
    }

    public ScrollControlRecyclerView(@NonNull Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public ScrollControlRecyclerView(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        setNestedScrollingEnabled(false);
    }

    @Override
    public boolean canScrollHorizontally(int direction) {
        return isScrollable && super.canScrollHorizontally(direction);
    }

    @Override
    public boolean canScrollVertically(int direction) {
        return isScrollable && super.canScrollVertically(direction);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if(!isScrollable) return false;
        return super.onTouchEvent(e);
    }

    public boolean isScrollable() {
        return isScrollable;
    }

    public void setScrollable(boolean scrollable) {
        isScrollable = scrollable;
        setNestedScrollingEnabled(isScrollable);
        if (!scrollable) {
            stopScroll(); // 立即停止当前的任何滚动动画
        }
    }
}
