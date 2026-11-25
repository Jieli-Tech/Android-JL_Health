package com.jieli.watchtesttool.ui;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;

import androidx.fragment.app.Fragment;

import com.jieli.component.utils.SystemUtil;
import com.jieli.jl_rcsp.util.JL_Log;
import com.jieli.watchtesttool.R;
import com.jieli.watchtesttool.databinding.ActivityContentBinding;
import com.jieli.watchtesttool.ui.base.BaseActivity;

public class ContentActivity extends BaseActivity {
    public static final String FRAGMENT_TAG = "fragment_tag";
    public static final String FRAGMENT_DATA = "fragment_data";

    private static final long MIN_START_SPACE_TIME = 1000;//两次内容页面打开的最小时间间隔

    private ActivityContentBinding mContentBinding;
    private static long mLastStartTime = 0;
    private static String mLastFragmentName;



    public static boolean startContentActivity(Context context, String fragmentCanonicalName) {
        return startContentActivity(context, fragmentCanonicalName, null);
    }

    public static boolean startContentActivity(Context context, String fragmentCanonicalName, Bundle bundle) {
        if (null == context || null == fragmentCanonicalName || doubleStart(fragmentCanonicalName)) return false;
        Intent intent = new Intent(context, ContentActivity.class);
        intent.putExtra(ContentActivity.FRAGMENT_TAG, fragmentCanonicalName);
        intent.putExtra(ContentActivity.FRAGMENT_DATA, bundle);
        context.startActivity(intent);
        return true;
    }

    public static void startContentActivityForResult(Fragment fragment, String fragmentCanonicalName, Bundle bundle, int code) {
        if (null == fragment || null == fragmentCanonicalName || doubleStart(fragmentCanonicalName)) return;
        Intent intent = new Intent(fragment.requireContext(), ContentActivity.class);
        intent.putExtra(ContentActivity.FRAGMENT_TAG, fragmentCanonicalName);
        intent.putExtra(ContentActivity.FRAGMENT_DATA, bundle);
        fragment.startActivityForResult(intent, code);
    }

    //检测同一个页面的两次打开时间间隔，判断是否重复打开页面
    private static boolean doubleStart(String fragmentCanonicalName) {
        long currentStartTime = System.currentTimeMillis();
        if (fragmentCanonicalName.equals(mLastFragmentName)
                && currentStartTime - mLastStartTime < MIN_START_SPACE_TIME) {
//            JL_Log.d("ContentActivity", "double start activity");
            return true;
        }
        mLastFragmentName = fragmentCanonicalName;
        mLastStartTime = currentStartTime;
        return false;
    }


    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        SystemUtil.setImmersiveStateBar(getWindow(), true);
        mContentBinding = ActivityContentBinding.inflate(getLayoutInflater());
        setContentView(mContentBinding.getRoot());
        String fragmentName = getIntent().getStringExtra(FRAGMENT_TAG);
        if (null == fragmentName) {
            finish();
            return;
        }
        Bundle bundle = getIntent().getParcelableExtra(FRAGMENT_DATA);
        replaceFragment(R.id.cl_content, fragmentName, bundle);
    }

}