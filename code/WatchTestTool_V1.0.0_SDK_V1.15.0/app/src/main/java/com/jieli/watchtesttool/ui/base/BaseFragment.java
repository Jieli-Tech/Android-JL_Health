package com.jieli.watchtesttool.ui.base;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;

import com.jieli.component.utils.ToastUtil;
import com.jieli.jl_rcsp.util.JL_Log;
import com.jieli.watchtesttool.R;
import com.jieli.watchtesttool.ui.widget.dialog.LoadingDialog;
import com.jieli.watchtesttool.ui.widget.dialog.PermissionTipsDialog;
import com.jieli.watchtesttool.ui.widget.dialog.CommonDialog;
import com.jieli.watchtesttool.ui.widget.dialog.TipsDialog;

/**
 * Des:
 * Author: Bob
 * Date:21-3-2
 * UpdateRemark:
 */
public abstract class BaseFragment extends Fragment {

    /***
     * 退出界面操作
     */
    public final static int OP_FINISH = 0;
    /**
     * 返回界面操作
     */
    public final static int OP_BACK = 1;

    protected final String tag = getClass().getSimpleName();

    private PermissionTipsDialog mPermissionTipsDialog;

    private TipsDialog mTipsDialog;

    private LoadingDialog mLoadingDialog;

    protected final Handler uiHandler = new Handler(Looper.getMainLooper(), this::handleUIMessage);

    private Runnable exitRunnable;

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        dismissTipsDialog();
        dismissPermissionTipsDialog();
        dismissLoading();
    }

    public void replaceFragment(int containerId, String fragmentName, Bundle bundle) {
        FragmentManager fragmentManager = getChildFragmentManager();
        Fragment fragment = fragmentManager.findFragmentByTag(fragmentName);
        if (fragment == null && fragmentName != null) {
            try {
                fragment = (Fragment) Class.forName(fragmentName).newInstance();
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
        if (fragment != null) {
            FragmentTransaction fragmentTransaction = fragmentManager.beginTransaction();
            for (Fragment f : fragmentManager.getFragments()) {
                fragmentTransaction.hide(f);
            }

            if (!fragment.isAdded()) {
                fragmentTransaction.add(containerId, fragment, fragmentName);
            }
            if (null != bundle) {
                fragment.setArguments(bundle);
            }
            fragmentTransaction.show(fragment);
            fragmentTransaction.commitAllowingStateLoss();
        }
    }

    protected boolean isFragmentValid() {
        return !isDetached() && isAdded();
    }

    protected boolean handleUIMessage(@NonNull Message message) {
        return true;
    }

    public void showTips(int resId) {
        showTips(getString(resId));
    }

    public void showTips(String tips) {
        ToastUtil.showToastShort(tips);
        JL_Log.d(tag, tips);
    }

    protected void back(long delay, ExitHandler handler) {
        exit(OP_BACK, delay, handler);
    }

    protected void back() {
        back(0, null);
    }

    protected void finish(long delay, ExitHandler handler) {
        exit(OP_FINISH, delay, handler);
    }

    protected void finish() {
        finish(0, null);
    }

    protected void showPermissionTipsDialog(String content) {
        dismissPermissionTipsDialog();
        mPermissionTipsDialog = new PermissionTipsDialog.Builder().tips(content).build();
        mPermissionTipsDialog.show(getChildFragmentManager(), PermissionTipsDialog.class.getSimpleName());
    }

    protected void dismissPermissionTipsDialog() {
        if (null != mPermissionTipsDialog) {
            if (mPermissionTipsDialog.isShow()) {
                mPermissionTipsDialog.dismiss();
            }
            mPermissionTipsDialog = null;
        }
    }

    protected void showTipsDialog(String title, String content) {
        showTipsDialog(title, content, null);
    }

    protected void showTipsDialog(String title, String content, Runnable handler) {
        dismissTipsDialog();
        TipsDialog.Builder builder = new TipsDialog.Builder();
        builder.setCancelable(false);
        mTipsDialog = builder
                .title(title)
                .content(content)
                .confirmBtn(getString(R.string.sure), (dialog, view, data) -> {
                    dialog.dismiss();
                    if (null != handler) {
                        handler.run();
                    }
                })
                .build();
        mTipsDialog.show(getChildFragmentManager(), TipsDialog.class.getSimpleName());
    }

    protected void dismissTipsDialog() {
        if (null != mTipsDialog) {
            if (mTipsDialog.isShow()) {
                mTipsDialog.dismiss();
            }
            mTipsDialog = null;
        }
    }

    protected void showLoading() {
        showLoading(null);
    }

    protected void showLoading(String content) {
        showLoading(content, true);
    }

    protected void showLoading(String content, boolean isCancelable) {
        if (null == mLoadingDialog) {
            mLoadingDialog = (LoadingDialog) new LoadingDialog.Builder()
                    .text(content)
                    .setCancelable(isCancelable)
                    .build();
        } else {
            CommonDialog.Builder baseBuilder = mLoadingDialog.getBuilder();
            if (baseBuilder instanceof LoadingDialog.Builder) {
                LoadingDialog.Builder builder = (LoadingDialog.Builder) baseBuilder;
                builder.text(content);
            }
        }
        if (!mLoadingDialog.isShow()) {
            mLoadingDialog.show(getChildFragmentManager(), LoadingDialog.class.getSimpleName());
        } else {
            mLoadingDialog.updateUI();
        }
    }

    protected void dismissLoading() {
        if (null != mLoadingDialog) {
            if (mLoadingDialog.isShow()) {
                mLoadingDialog.dismiss();
            }
            mLoadingDialog = null;
        }
    }

    private void exit(int op, long delay, ExitHandler handler) {
        if (!isFragmentValid()) return;
        if (null != exitRunnable) {
            uiHandler.removeCallbacks(exitRunnable);
            exitRunnable = null;
        }
        if (null != handler) {
            handler.run();
        }
        if (delay <= 0) {
            if (op == OP_BACK) {
                requireActivity().onBackPressed();
                return;
            }
            requireActivity().finish();
            return;
        }
        exitRunnable = () -> exit(op, 0, null);
        uiHandler.postDelayed(exitRunnable, delay);
    }

    public interface ExitHandler {

        void run();
    }
}
