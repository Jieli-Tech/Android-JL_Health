package com.jieli.watchtesttool.ui.test;

import android.widget.ImageView;

import com.chad.library.adapter.base.BaseMultiItemQuickAdapter;
import com.chad.library.adapter.base.viewholder.BaseViewHolder;
import com.jieli.watchtesttool.R;

import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 正常模式功能列表适配器：按功能分组，支持折叠
 * @since 2026/10/20
 */
public class DeviceFunctionAdapter extends BaseMultiItemQuickAdapter<DeviceFunctionListItem, BaseViewHolder> {

    private static final GroupSpec[] GROUP_SPECS = new GroupSpec[]{
            new GroupSpec(R.string.group_big_file_transfer,
                    DeviceFunction.FUNC_FILE_TRANSFER,
                    DeviceFunction.FUNC_MUSIC_TRANSFER,
                    DeviceFunction.FUNC_CONTACTS),
            new GroupSpec(R.string.group_file_operation,
                    DeviceFunction.FUNC_FILE_BROWSE),
            new GroupSpec(R.string.group_watch_operation,
                    DeviceFunction.FUNC_WATCH_BROWSE),
            new GroupSpec(R.string.group_small_file_transfer,
                    DeviceFunction.FUNC_SMALL_FILE_TRANSFER),
            new GroupSpec(R.string.group_upgrade,
                    DeviceFunction.FUNC_UPGRADE,
                    DeviceFunction.FUNC_NETWORK_UPDATE),
            new GroupSpec(R.string.group_record,
                    DeviceFunction.FUNC_RECORD_TEST),
            new GroupSpec(R.string.group_info_sync,
                    DeviceFunction.FUNC_WEATHER_SYNC,
                    DeviceFunction.FUNC_MESSAGE_SYNC),
            new GroupSpec(R.string.group_streaming,
                    DeviceFunction.FUNC_STREAMING_CTRL,
                    DeviceFunction.FUNC_PUSH_STREAMING,
                    DeviceFunction.FUNC_NAVIGATION_AMAP,
                    DeviceFunction.FUNC_NAVIGATION_BAIDU)
    };

    private final List<DeviceFunctionGroup> mGroups = new ArrayList<>();

    public DeviceFunctionAdapter() {
        super(new ArrayList<>());
        addItemType(DeviceFunctionListItem.TYPE_GROUP, R.layout.item_device_function_group);
        addItemType(DeviceFunctionListItem.TYPE_FUNCTION, R.layout.item_device_function_child);
    }

    /**
     * 根据可用功能重新生成分组列表，保留已有分组的展开/折叠状态。
     */
    public void setFunctions(List<DeviceFunction> functions) {
        Map<Integer, Boolean> expandedStates = new HashMap<>();
        for (DeviceFunctionGroup group : mGroups) {
            expandedStates.put(group.getTitleRes(), group.isExpanded());
        }
        List<DeviceFunction> source = null == functions ? new ArrayList<>() : functions;
        List<DeviceFunctionGroup> groups = new ArrayList<>();
        Set<Integer> usedFunctionIds = new HashSet<>();
        for (GroupSpec spec : GROUP_SPECS) {
            List<DeviceFunction> matched = new ArrayList<>();
            for (DeviceFunction function : source) {
                if (null != function && spec.contains(function.getId())) {
                    matched.add(function);
                    usedFunctionIds.add(function.getId());
                }
            }
            if (matched.isEmpty()) continue;
            Boolean expanded = expandedStates.get(spec.titleRes);
            groups.add(new DeviceFunctionGroup(spec.titleRes, matched, null == expanded || expanded));
        }
        List<DeviceFunction> others = new ArrayList<>();
        for (DeviceFunction function : source) {
            if (null != function && !usedFunctionIds.contains(function.getId())) {
                others.add(function);
            }
        }
        if (!others.isEmpty()) {
            Boolean expanded = expandedStates.get(R.string.group_other);
            groups.add(new DeviceFunctionGroup(R.string.group_other, others, null == expanded || expanded));
        }
        mGroups.clear();
        mGroups.addAll(groups);
        rebuildItems();
    }

    public void toggleGroup(DeviceFunctionGroup group) {
        if (null == group) return;
        group.setExpanded(!group.isExpanded());
        rebuildItems();
    }

    private void rebuildItems() {
        List<DeviceFunctionListItem> items = new ArrayList<>();
        for (DeviceFunctionGroup group : mGroups) {
            items.add(group);
            if (group.isExpanded()) {
                for (DeviceFunction function : group.getFunctions()) {
                    items.add(new DeviceFunctionEntry(function));
                }
            }
        }
        setNewInstance(items);
    }

    @Override
    protected void convert(@NotNull BaseViewHolder holder, DeviceFunctionListItem item) {
        if (null == item) return;
        if (item.getItemType() == DeviceFunctionListItem.TYPE_GROUP) {
            DeviceFunctionGroup group = (DeviceFunctionGroup) item;
            holder.setText(R.id.tv_device_function_group_name, group.getTitleRes());
            ImageView arrowView = holder.getView(R.id.iv_device_function_group_arrow);
            arrowView.setRotation(group.isExpanded() ? 90f : 0f);
        } else if (item.getItemType() == DeviceFunctionListItem.TYPE_FUNCTION) {
            DeviceFunction function = ((DeviceFunctionEntry) item).getFunction();
            if (null != function) {
                holder.setText(R.id.tv_test_function_name, function.getName());
            }
        }
    }

    private static class GroupSpec {
        private final int titleRes;
        private final int[] functionIds;

        private GroupSpec(int titleRes, int... functionIds) {
            this.titleRes = titleRes;
            this.functionIds = functionIds;
        }

        private boolean contains(int functionId) {
            for (int id : functionIds) {
                if (id == functionId) return true;
            }
            return false;
        }
    }
}
