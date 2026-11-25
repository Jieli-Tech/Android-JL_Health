package com.jieli.healthaide.ui.widget.time_line;

import android.view.View;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.LinearSnapHelper;
import androidx.recyclerview.widget.RecyclerView;

/**
 * StartSnapHelper
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/1/20
 * note: 开始时间戳吸附工具类
 */
public class StartSnapHelper extends LinearSnapHelper {

    @Override
    public int[] calculateDistanceToFinalSnap(@NonNull RecyclerView.LayoutManager layoutManager, @NonNull View targetView) {
        //        return super.calculateDistanceToFinalSnap(layoutManager, targetView);
        // 获取目标 View 的左边缘距离 RecyclerView 左边缘的偏移
        int left = ((RecyclerView.LayoutParams) targetView.getLayoutParams()).leftMargin;
        return new int[]{targetView.getLeft() - left, 0};
    }

    @Override
    public View findSnapView(RecyclerView.LayoutManager layoutManager) {
//        return super.findSnapView(layoutManager);
        if (layoutManager instanceof LinearLayoutManager) {
            LinearLayoutManager lm = (LinearLayoutManager) layoutManager;
            int firstVisible = lm.findFirstVisibleItemPosition();
            if (firstVisible != RecyclerView.NO_POSITION) {
                return layoutManager.findViewByPosition(firstVisible);
            }
        }
        return super.findSnapView(layoutManager);

    }
}
