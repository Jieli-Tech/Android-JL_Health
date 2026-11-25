package com.jieli.watchtesttool.ui.test;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.WindowManager;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.jieli.component.utils.SystemUtil;
import com.jieli.component.utils.ToastUtil;
import com.jieli.watchtesttool.R;
import com.jieli.watchtesttool.databinding.ActivityStressTestBinding;
import com.jieli.watchtesttool.tool.stress.StressCaseResult;
import com.jieli.watchtesttool.tool.stress.StressCaseStatus;
import com.jieli.watchtesttool.tool.stress.StressReportResult;
import com.jieli.watchtesttool.tool.stress.StressTestPlan;
import com.jieli.watchtesttool.tool.stress.StressTestSession;
import com.jieli.watchtesttool.tool.stress.TestReportExporter;
import com.jieli.watchtesttool.ui.base.BaseActivity;
import com.jieli.watchtesttool.ui.widget.dialog.LoadingDialog;
import com.jieli.watchtesttool.ui.widget.dialog.TipsDialog;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * @author zqjasonZhong
 * @email zhongzhuocheng@zh-jieli.com
 * @desc 压测界面：展示测试内容、进度、耗时与结果，并导出测试报告
 * @since 2026/10/21
 */
public class StressTestActivity extends BaseActivity {

    public static final String KEY_STRESS_PLAN = "key_stress_plan";

    private static final long TIMER_INTERVAL = 500L;

    private ActivityStressTestBinding mBinding;
    private StressTestViewModel mViewModel;
    private StressCaseResultAdapter mResultAdapter;
    private LoadingDialog mLoadingDialog;
    private TestReportExporter mReportExporter;

    private ExecutorService mExecutor;
    private boolean mResultShown;
    private boolean mExportPromptShown;
    private boolean mExporting;

    private final Handler mTimerHandler = new Handler(Looper.getMainLooper());
    private final Runnable mTimerTask = this::refreshElapsedTime;

    private final ActivityResultLauncher<String> mExportLauncher =
            registerForActivityResult(new ActivityResultContracts.CreateDocument("application/zip"),
                    this::handleExportUri);

    public static void start(Context context, StressTestPlan plan) {
        if (null == context || null == plan) return;
        Intent intent = new Intent(context, StressTestActivity.class);
        intent.putExtra(KEY_STRESS_PLAN, plan);
        if (!(context instanceof android.app.Activity)) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        context.startActivity(intent);
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        SystemUtil.setImmersiveStateBar(getWindow(), true);
        mBinding = ActivityStressTestBinding.inflate(getLayoutInflater());
        setContentView(mBinding.getRoot());
        StressTestPlan plan = (StressTestPlan) getIntent().getSerializableExtra(KEY_STRESS_PLAN);
        if (null == plan || plan.isEmpty()) {
            ToastUtil.showToastShort(getString(R.string.stress_test_no_plan));
            finish();
            return;
        }
        mExecutor = Executors.newSingleThreadExecutor();
        mReportExporter = new TestReportExporter();
        mViewModel = new ViewModelProvider(this, new StressTestViewModel.Factory(getApplicationContext(), plan))
                .get(StressTestViewModel.class);
        initUI();
        addObserver();
        updateTestInfo(plan);
        setOnBackPressIntercept(() -> {
            tryFinish();
            return true;
        });
        if (mViewModel.isFinished()) {
            showResult(mViewModel.getSession());
        } else {
            mViewModel.start();
            mTimerHandler.post(mTimerTask);
        }
    }

    @Override
    protected void onDestroy() {
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        mTimerHandler.removeCallbacksAndMessages(null);
        dismissLoadingDialog();
        if (null != mExecutor) {
            mExecutor.shutdownNow();
            mExecutor = null;
        }
        super.onDestroy();
    }

    private void initUI() {
        mBinding.viewTopbar.tvTitle.setText(R.string.stress_test);
        mBinding.viewTopbar.tvLeft.setOnClickListener(v -> tryFinish());
        mBinding.viewTopbar.tvRight.setVisibility(View.GONE);
        mResultAdapter = new StressCaseResultAdapter();
        mBinding.rvTestCases.setLayoutManager(new LinearLayoutManager(this));
        mBinding.rvTestCases.setAdapter(mResultAdapter);
        mBinding.btnStopTest.setOnClickListener(v -> confirmStop());
        mBinding.btnExportReport.setOnClickListener(v -> launchExport());
        mBinding.btnCloseResult.setOnClickListener(v -> finish());
        mBinding.tvTestElapsed.setText(getString(R.string.stress_test_elapsed, formatDuration(0)));
    }

    private void addObserver() {
        mViewModel.mProgressMLD.observe(this, this::updateProgress);
        mViewModel.mLogMLD.observe(this, log -> mBinding.tvTestLog.setText(log));
        mViewModel.mResultsMLD.observe(this, results -> {
            if (null == results) return;
            mResultAdapter.setNewInstance(new ArrayList<>(results));
        });
        mViewModel.mFinishedMLD.observe(this, finished -> {
            if (null == finished || !finished) return;
            showResult(mViewModel.getSession());
        });
        mViewModel.mStoppingMLD.observe(this, stopping -> {
            if (null == stopping || !stopping || null == mBinding) return;
            mBinding.btnStopTest.setEnabled(false);
            mBinding.btnStopTest.setText(R.string.stress_test_stopping);
        });
    }

    private void updateTestInfo(StressTestPlan plan) {
        mBinding.viewTopbar.tvDesc.setVisibility(View.VISIBLE);
        mBinding.viewTopbar.tvDesc.setText(plan.getDeviceName());
        if (plan.isSingleCase()) {
            mBinding.tvTestType.setText(String.format(Locale.getDefault(), "%s - %s",
                    getString(R.string.stress_test_single), plan.getCases().get(0).getName()));
        } else {
            mBinding.tvTestType.setText(R.string.stress_test_combined);
        }
        mBinding.tvTestContent.setText(plan.getSummary());
        mBinding.tvTestInterval.setText(String.format(Locale.getDefault(), "%s: %s   %s: %s",
                getString(R.string.stress_test_interval),
                getString(R.string.stress_test_interval_value, plan.getIntervalMs() / 1000),
                getString(R.string.stress_test_rounds),
                getString(R.string.stress_test_rounds_value, plan.getRounds())));
        mBinding.tvTestConsumed.setText(getString(R.string.stress_test_consumed, 0));
        mBinding.tvTestProgress.setText(getString(R.string.stress_test_completed, 0, plan.getTotalIterations(), 0));
    }

    private void updateProgress(StressTestViewModel.RunProgress progress) {
        if (null == progress || mResultShown) return;
        int total = progress.getTotalIterations();
        int completed = progress.getCompletedIterations();
        int percent = total <= 0 ? 0 : Math.min(100, completed * 100 / total);
        mBinding.pbTestProgress.setProgress(percent);
        mBinding.tvTestProgress.setText(getString(R.string.stress_test_completed, completed, total, percent));
        if (progress.getCaseName().isEmpty()) {
            mBinding.tvTestCurrent.setText(progress.getTaskName());
        } else {
            mBinding.tvTestCurrent.setText(getString(R.string.stress_test_current,
                    progress.getCaseName(), progress.getIteration(), progress.getCaseCount()));
        }
        mBinding.tvTestConsumed.setText(getString(R.string.stress_test_consumed, completed));
    }

    private void refreshElapsedTime() {
        if (null == mBinding || mResultShown) return;
        mBinding.tvTestElapsed.setText(getString(R.string.stress_test_elapsed,
                formatDuration(mViewModel.getElapsedMs())));
        mTimerHandler.postDelayed(mTimerTask, TIMER_INTERVAL);
    }

    private void showResult(StressTestSession session) {
        if (mResultShown || null == session || null == mBinding) return;
        mResultShown = true;
        mTimerHandler.removeCallbacks(mTimerTask);
        mBinding.btnStopTest.setVisibility(View.GONE);
        mBinding.llResultCard.setVisibility(View.VISIBLE);
        List<StressCaseResult> results = session.getCaseResults();
        mResultAdapter.setNewInstance(new ArrayList<>(results));
        int passed = countStatus(results, StressCaseStatus.SUCCESS);
        int failed = countStatus(results, StressCaseStatus.FAILED) + countStatus(results, StressCaseStatus.CANCELED);
        int skipped = countStatus(results, StressCaseStatus.SKIPPED) + countStatus(results, StressCaseStatus.PENDING);
        int total = session.getTotalIterations();
        int completed = session.getCompletedIterations();
        int percent = total <= 0 ? 0 : Math.min(100, completed * 100 / total);
        if (session.getReportResult() == StressReportResult.PASS) {
            percent = 100;
        }
        mBinding.pbTestProgress.setProgress(percent);
        mBinding.tvTestProgress.setText(getString(R.string.stress_test_completed, completed, total, percent));
        mBinding.tvTestConsumed.setText(getString(R.string.stress_test_consumed, completed));
        mBinding.tvTestElapsed.setText(getString(R.string.stress_test_elapsed,
                formatDuration(session.getElapsedMs())));
        StressReportResult reportResult = session.getReportResult();
        if (reportResult == StressReportResult.PASS) {
            mBinding.tvResultStatus.setText(R.string.stress_test_result_pass);
            mBinding.tvResultStatus.setTextColor(ContextCompat.getColor(this, R.color.auxiliary_success));
        } else if (reportResult == StressReportResult.CANCELED) {
            mBinding.tvResultStatus.setText(R.string.stress_test_result_canceled);
            mBinding.tvResultStatus.setTextColor(ContextCompat.getColor(this, R.color.auxiliary_warn));
        } else {
            mBinding.tvResultStatus.setText(R.string.stress_test_result_fail);
            mBinding.tvResultStatus.setTextColor(ContextCompat.getColor(this, R.color.auxiliary_error));
        }
        mBinding.tvResultSummary.setText(getString(R.string.stress_test_result_summary,
                passed, failed, skipped, formatDuration(session.getElapsedMs())));
        if (!mExportPromptShown) {
            mExportPromptShown = true;
            mBinding.getRoot().post(this::showExportConfirmDialog);
        }
    }

    private int countStatus(List<StressCaseResult> results, StressCaseStatus status) {
        int count = 0;
        for (StressCaseResult result : results) {
            if (result.getStatus() == status) count++;
        }
        return count;
    }

    private void confirmStop() {
        if (mViewModel.isFinished()) {
            showResult(mViewModel.getSession());
            return;
        }
        if (mViewModel.isStopping()) {
            showTips(getString(R.string.stress_test_stopping_tip));
            return;
        }
        TipsDialog.Builder builder = new TipsDialog.Builder()
                .title(getString(R.string.stress_test))
                .content(getString(R.string.stress_test_stop_confirm))
                .cancelBtn(getString(R.string.cancel), (dialog, view, data) -> dialog.dismiss())
                .confirmBtn(getString(R.string.sure), (dialog, view, data) -> {
                    dialog.dismiss();
                    mViewModel.stop();
                });
        builder.setCancelable(false);
        builder.build().show(getSupportFragmentManager(), "stress_stop_confirm");
    }

    private void tryFinish() {
        if (null == mViewModel || mViewModel.isFinished()) {
            finish();
            return;
        }
        if (mViewModel.isStopping()) {
            showTips(getString(R.string.stress_test_stopping_tip));
            return;
        }
        confirmStop();
    }

    private void showExportConfirmDialog() {
        if (isFinishing()) return;
        new TipsDialog.Builder()
                .title(getString(R.string.stress_test))
                .content(getString(R.string.stress_test_export_confirm))
                .cancelBtn(getString(R.string.cancel), (dialog, view, data) -> dialog.dismiss())
                .confirmBtn(getString(R.string.stress_test_export_report), (dialog, view, data) -> {
                    dialog.dismiss();
                    launchExport();
                })
                .build()
                .show(getSupportFragmentManager(), "stress_export_confirm");
    }

    private void launchExport() {
        if (mExporting || null == mViewModel || null == mViewModel.getSession()) return;
        mExportLauncher.launch(mReportExporter.buildFileName(mViewModel.getSession()));
    }

    private void handleExportUri(@Nullable Uri uri) {
        if (null == uri || null == mViewModel || null == mExecutor || mExecutor.isShutdown()) return;
        if (mExporting) return;
        mExporting = true;
        final Context appContext = getApplicationContext();
        final StressTestSession session = mViewModel.getSession();
        showLoadingDialog();
        mExecutor.execute(() -> {
            TestReportExporter.ExportResult result = mReportExporter.export(appContext, session);
            boolean success = false;
            String error = null;
            if (result.isSuccess()) {
                File zipFile = result.getZipFile();
                success = mReportExporter.copyToUri(appContext, zipFile, uri);
                if (!success) {
                    error = "copy report failed";
                }
                if (null != zipFile) {
                    //noinspection ResultOfMethodCallIgnored
                    zipFile.delete();
                }
            } else {
                error = result.getError();
            }
            final boolean exportSuccess = success;
            final String exportError = error;
            runOnUiThread(() -> {
                mExporting = false;
                dismissLoadingDialog();
                if (isFinishing() || isDestroyed()) return;
                if (exportSuccess) {
                    showTips(getString(R.string.stress_test_export_success));
                } else {
                    showTips(getString(R.string.stress_test_export_failed,
                            null == exportError ? "" : exportError));
                }
            });
        });
    }

    private void showLoadingDialog() {
        if (isFinishing()) return;
        dismissLoadingDialog();
        mLoadingDialog = new LoadingDialog.Builder()
                .text(getString(R.string.stress_test_exporting))
                .build();
        mLoadingDialog.setCancelable(false);
        mLoadingDialog.show(getSupportFragmentManager(), LoadingDialog.class.getSimpleName());
    }

    private void dismissLoadingDialog() {
        if (null != mLoadingDialog) {
            if (mLoadingDialog.isShow()) mLoadingDialog.dismiss();
            mLoadingDialog = null;
        }
    }

    private String formatDuration(long durationMs) {
        long totalSeconds = Math.max(0, durationMs) / 1000;
        long hours = totalSeconds / 3600;
        long minutes = (totalSeconds % 3600) / 60;
        long seconds = totalSeconds % 60;
        return String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds);
    }
}
