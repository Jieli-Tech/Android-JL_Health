package com.jieli.healthaide.ui.device.market.customdial;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.GridLayoutManager;

import com.jieli.healthaide.R;
import com.jieli.healthaide.databinding.FragmentMaterialsBinding;
import com.jieli.healthaide.tool.aiui.AIManager;
import com.jieli.healthaide.tool.customdial.model.CustomDialInfo;
import com.jieli.healthaide.ui.CropPhotoActivity;
import com.jieli.healthaide.ui.base.BaseActivity;
import com.jieli.healthaide.ui.device.market.bean.MultiItem;
import com.jieli.healthaide.ui.device.watch.CustomWatchBgViewModel;
import com.jieli.healthaide.ui.device.watch.WatchViewModel;
import com.jieli.healthaide.ui.device.watch.bean.ResourceFile;
import com.jieli.healthaide.util.CustomDialUtil;
import com.jieli.healthaide.util.FileUtil;
import com.jieli.healthaide.util.HealthConstant;
import com.jieli.healthaide.util.UIHelper;
import com.jieli.healthaide.util.UriTool;
import com.jieli.jl_rcsp.interfaces.rcsp.OnActionCallback;
import com.jieli.jl_rcsp.model.base.BaseError;
import com.jieli.jl_rcsp.util.JL_Log;
import com.jieli.jl_rcsp.util.WatchFileUtil;
import com.yalantis.ucrop.UCrop;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * MaterialsFragment
 *
 * @author zhongzhuocheng
 * email: zhongzhuocheng@zh-jieli.com
 * create: 2026/2/7
 * note: 素材管理界面
 */
public class MaterialsFragment extends SelectResourceFragment {

    public static final String KEY_MODIFY_RESOURCE = "modify_resource";

    private FragmentMaterialsBinding binding;

    private CustomWatchBgViewModel viewModel;
    private ResourceViewModel resourceViewModel;
    private MaterialsAdapter adapter;

    private CustomDialInfo customDialInfo;
    private String outputDirPath;

    private boolean isModifyResource;

    private final ActivityResultLauncher<Intent> cropPhotoLauncher = registerForActivityResult(new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() != Activity.RESULT_OK) return;
                handleCropPhoto(result.getData());
            });

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {
        binding = FragmentMaterialsBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        Bundle bundle = getArguments();
        if (null == bundle) {
            finish();
            return;
        }
        customDialInfo = bundle.getParcelable(HealthConstant.KEY_CUSTOM_DIAL_INFO);
        if (null == customDialInfo) {
            finish();
            return;
        }
        viewModel = new ViewModelProvider(this).get(CustomWatchBgViewModel.class);
        resourceViewModel = new ViewModelProvider(this).get(ResourceViewModel.class);
        String srcFilePath = customDialInfo.getSrcFilePath();
        if (!TextUtils.isEmpty(srcFilePath)) {
            outputDirPath = WatchFileUtil.getDirPath(srcFilePath);
        } else {
            outputDirPath = CustomDialUtil.getOutputDirPath(requireContext(), getUID(),
                    viewModel.getMac(viewModel.getConnectedDevice()), customDialInfo.getResourceType());
        }
        initUI();
        addObserver();
        resourceViewModel.readResources(customDialInfo.getSrcFilePath());
    }

    @Override
    protected String getOutputDirPath(int resourceType) {
        return outputDirPath;
    }

    @Override
    public WatchViewModel getWatchViewModel() {
        return viewModel;
    }

    @Override
    protected void addObserver() {
        super.addObserver();
        resourceViewModel.getResourceListMLD().observe(getViewLifecycleOwner(), this::loadResource);
    }

    private boolean isMaterialsFull() { //10张照片 或 1个gif文件
        if (adapter.getData().size() == 11) {
            return true;
        }
        if (adapter.getData().size() >= 2) {
            for (MultiItem<ResourceFile> item : adapter.getData()) {
                if (item.getItemType() != MaterialsAdapter.ITEM_RESOURCE) continue;
                ResourceFile resourceFile = item.getData();
                if (null == resourceFile) continue;
                if (resourceFile.isGif()) {
                    return true;
                }
            }
        }
        return false;
    }

    private void initUI() {
        ((BaseActivity) requireActivity()).setOnBackPressIntercept(() -> {
            tryToExit();
            return true;
        });
        binding.viewTopBar.tvTopbarLeft.setOnClickListener(v -> tryToExit());
        setTextBold(binding.viewTopBar.tvTopbarLeft);
        setTextBold(binding.viewTopBar.tvTopbarRight);
        binding.viewTopBar.tvTopbarTitle.setText(getString(R.string.materials));
        binding.viewTopBar.tvTopbarRight.setVisibility(View.VISIBLE);
        binding.viewTopBar.tvTopbarRight.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, 0, 0);
        binding.viewTopBar.tvTopbarRight.setOnClickListener(v -> {
            switch (adapter.getState()) {
                case MaterialsAdapter.STATE_EDIT:
                case MaterialsAdapter.STATE_NONE_SELECT: {
                    adapter.updateState(MaterialsAdapter.STATE_ALL_SELECT);
                    break;
                }
                case MaterialsAdapter.STATE_IDLE:
                case MaterialsAdapter.STATE_ALL_SELECT: {
                    adapter.updateState(MaterialsAdapter.STATE_NONE_SELECT);
                    break;
                }
            }
        });

        binding.btnDeleteFile.setOnClickListener(v -> {
            if (!adapter.isEditMode()) return;
            final List<ResourceFile> selectedItems = adapter.getSelectedItems();
            if (selectedItems.isEmpty()) {
                return;
            }
            isModifyResource = true;
            resourceViewModel.deleteResources(selectedItems);
            adapter.updateState(MaterialsAdapter.STATE_IDLE);
            resourceViewModel.readResources(customDialInfo.getSrcFilePath());
        });

        adapter = new MaterialsAdapter(this::updateTopBar);
        adapter.setOnItemClickListener((adapter1, view, position) -> {
            final MultiItem<ResourceFile> item = adapter.getItemOrNull(position);
            if (null == item) return;
            if (item.getItemType() == MaterialsAdapter.ITEM_ADD_RESOURCE) { //弹出添加资源对话框
                if (adapter.isEditMode()) return;
                if (isMaterialsFull()) {
                    showTips(getString(R.string.select_photo_limit));
                    return;
                }
                tryToSelectResource();
                return;
            }
            if (item.getItemType() != MaterialsAdapter.ITEM_RESOURCE) return;
            final ResourceFile resourceFile = item.getData();
            if (null == resourceFile) return;
            if (adapter.isEditMode()) {
                adapter.updateItemSelectState(position, !item.isSelected());
                return;
            }
            if (FileUtil.isGif(resourceFile.getFileName())) return;
            //进入裁剪界面
            String filePath = resourceFile.getFilePath();
            String cropFilePath = CustomDialUtil.getCropFilePath(filePath);
            goToCropPhoto(Uri.fromFile(new File(filePath)), cropFilePath);
        });
        binding.rvResource.setLayoutManager(new GridLayoutManager(requireContext(), 4));
        binding.rvResource.setAdapter(adapter);

        updateTopBar(MaterialsAdapter.STATE_IDLE);
    }

    private void setTextBold(TextView textView) {
        if (null == textView) return;
        if (textView.getTypeface() != null) {
            textView.setTypeface(textView.getTypeface(), Typeface.BOLD);
        } else {
            textView.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        }
    }

    private void updateTopBar(int state) {
        boolean isEditMode = state != MaterialsAdapter.STATE_IDLE;
        binding.viewTopBar.tvTopbarLeft.setText(isEditMode ? getString(R.string.finish) : "");
        binding.viewTopBar.tvTopbarLeft.setCompoundDrawablesRelativeWithIntrinsicBounds(isEditMode ?
                0 : R.drawable.ic_back_black, 0, 0, 0);

        String text;
        switch (state) {
            case MaterialsAdapter.STATE_EDIT:
            case MaterialsAdapter.STATE_NONE_SELECT:
                text = getString(R.string.select_all);
                break;
            case MaterialsAdapter.STATE_ALL_SELECT:
                text = getString(R.string.cancel_select_all);
                break;
            default:
                text = getString(R.string.select_resource);
                break;
        }
        binding.viewTopBar.tvTopbarRight.setText(text);

        if (!isEditMode) {
            UIHelper.gone(binding.btnDeleteFile);
            return;
        }
        UIHelper.show(binding.btnDeleteFile);
        List<ResourceFile> selectedList = adapter.getSelectedItems();
        boolean hasMaterials = !selectedList.isEmpty();
        binding.btnDeleteFile.setClickable(hasMaterials);
        binding.btnDeleteFile.setEnabled(hasMaterials);
        binding.btnDeleteFile.setBackgroundResource(hasMaterials ? R.drawable.bg_btn_c23_red_selector : R.drawable.bg_btn_c23_red_shape);
    }

    private void loadResource(List<ResourceFile> resourceFiles) {
        if (!isFragmentValid()) return;
        List<MultiItem<ResourceFile>> list = new ArrayList<>();
        for (ResourceFile file : resourceFiles) {
            list.add(new MultiItem<ResourceFile>(MaterialsAdapter.ITEM_RESOURCE)
                    .setData(file));
        }
        list.add(new MultiItem<>(MaterialsAdapter.ITEM_ADD_RESOURCE));
        adapter.setList(list);
    }

    private void goToCropPhoto(Uri uri, String outputPath) {
        JL_Log.d(tag, "goToCropPhoto", "outputPath : " + outputPath);
        CropPhotoActivity.start(requireContext(), CropPhotoActivity.CROP_TYPE_WATCH_BG, uri, outputPath,
                viewModel.getScreenWidth(), viewModel.getScreenHeight(),
                viewModel.isCircular(), viewModel.getRadius(), cropPhotoLauncher);
    }

    private void handleCropPhoto(Intent data) {
        if (data == null || !isFragmentValid()) return;
        if (AIManager.isInit() && AIManager.getInstance().isAIDialRunning()) return;
        Uri uri = UCrop.getOutput(data);
        if (uri == null) return;
        //裁剪文件路径
        String cropFilePath = UriTool.getPath(requireContext(), uri);
        JL_Log.d(tag, "handleCropPhoto", "cropFilePath : " + cropFilePath);
        isModifyResource = true;
    }

    private void tryToSelectResource() {
        if (null == customDialInfo) return;
        showSelectResourceWayDialog(customDialInfo.getResourceType(), new OnActionCallback<List<Uri>>() {
            @Override
            public void onSuccess(List<Uri> result) {
                if (null == result || result.isEmpty() || null == customDialInfo) return;
                final Uri fileUri = result.get(0);
                String filePath = UriTool.getPath(requireContext(), fileUri);
                if (null == filePath) return;
                File file = new File(filePath);
                File parentFile = file.getParentFile();
                if (null == parentFile) return;
                String srcFilePath = filePath;
                if (FileUtil.isGif(filePath)) {
                    File[] files = parentFile.listFiles();
                    if (null == files) return;
                    for (File resFile : files) {
                        if (!TextUtils.equals(resFile.getName(), file.getName())) {
                            resFile.delete(); //删除所有非选择的GIF文件
                        }
                    }
                } else {
                    srcFilePath = parentFile.getPath();
                }
                isModifyResource = true;
                JL_Log.d(tag, "tryToSelectResource", "srcFilePath : " + srcFilePath);
                customDialInfo.setSrcFilePath(srcFilePath);
                resourceViewModel.readResources(srcFilePath);
            }

            @Override
            public void onFail(BaseError error) {
                JL_Log.w(tag, "tryToSelectResource", "(onFail) ---> " + error);
            }
        });
    }

    private void tryToExit() {
        if (null == customDialInfo) {
            finish(100, () -> requireActivity().setResult(Activity.RESULT_CANCELED));
            return;
        }
        if (adapter.isEditMode()) {
            adapter.updateState(MaterialsAdapter.STATE_IDLE);
            return;
        }

        finish(300, () -> {
            Intent intent = new Intent();
            intent.putExtra(KEY_MODIFY_RESOURCE, isModifyResource);
            intent.putExtra(HealthConstant.KEY_CUSTOM_DIAL_INFO, customDialInfo.cloneMySelf());
            requireActivity().setResult(Activity.RESULT_OK, intent);
        });
    }

}