package com.jieli.healthaide.ui.mine.about;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.net.http.SslError;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.ConsoleMessage;
import android.webkit.SslErrorHandler;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.jieli.healthaide.databinding.FragmentWebBinding;
import com.jieli.healthaide.tool.net.NetWorkStateModel;
import com.jieli.healthaide.tool.net.NetworkStateHelper;
import com.jieli.healthaide.ui.ContentActivity;
import com.jieli.healthaide.ui.base.BaseFragment;
import com.jieli.jl_rcsp.util.JL_Log;


/**
 * @author : chensenhua
 * @e-mail : chensenhua@zh-jieli.com
 * @date : 3/11/21 9:19 AM
 * @desc :
 */
public final class WebFragment extends BaseFragment implements NetworkStateHelper.Listener {

    final static String KEY_URL = "url";
    final static String KEY_TITLE = "title";

    /**
     * 主框架加载失败后的自动重试次数与重试间隔
     */
    private static final int MAX_RETRY_COUNT = 2;
    private static final long RETRY_DELAY = 1000L;

    FragmentWebBinding binding;

    private String url;

    /**
     * 本轮加载已重试的次数，网络恢复重载时归零
     */
    private int retryCount;

    /**
     * 主框架本轮加载是否失败，用于网络恢复后自动重载
     */
    private boolean loadFailed;


    public static void start(Context context, String title, String url) {
        Bundle bundle = new Bundle();
        bundle.putString(WebFragment.KEY_TITLE, title);
        bundle.putString(WebFragment.KEY_URL, url);
        ContentActivity.startContentActivity(context, WebFragment.class.getCanonicalName(), bundle);

    }

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {

        binding = FragmentWebBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        Bundle bundle = getArguments();
        if (bundle == null) {
            requireActivity().finish();
            return;
        }
        url = bundle.getString(KEY_URL);
        if (url == null || url.isEmpty()) {
            requireActivity().finish();
            return;
        }
        String title = bundle.getString(KEY_TITLE);

        binding.layoutTopbar.tvTopbarLeft.setOnClickListener(v -> requireActivity().onBackPressed());
        binding.layoutTopbar.tvTopbarTitle.setText(title);
        initWebSettings();
        binding.webAbout.setWebViewClient(mWebViewClient);
        binding.webAbout.setWebChromeClient(mWebChromeClient);
        loadUrl();
    }

    @Override
    public void onNetworkStateChange(NetWorkStateModel model) {
        JL_Log.d(tag, "onNetworkStateChange", "model = " + model);
        if (model == null || !model.isAvailable()) return;
        //网络恢复后重载此前加载失败的页面
        if (!loadFailed) return;
        JL_Log.i(tag, "onNetworkStateChange", "network available, reload failed page. url = " + url);
        retryCount = 0;
        loadUrl();
    }

    private void loadUrl() {
        if (binding == null || url == null) return;
        //新一轮加载开始，先清掉上一轮的失败标记；失败回调里会重新置位
        loadFailed = false;
        JL_Log.d(tag, "loadUrl", "url = " + url + "\tretryCount = " + retryCount);
        binding.webAbout.loadUrl(url);
    }

    /**
     * 加载失败后延时自动重试，超过 {@link #MAX_RETRY_COUNT} 次则放弃并打日志。
     * 用 {@link #uiHandler} 投递，{@link BaseFragment#onDestroyView()} 会统一清理，无需自行移除。
     */
    private void retryLoad(String reason) {
        if (binding == null || retryCount >= MAX_RETRY_COUNT) {
            JL_Log.e(tag, "retryLoad", "give up. url = " + url + "\treason = " + reason);
            return;
        }
        retryCount++;
        JL_Log.w(tag, "retryLoad", "retry " + retryCount + "/" + MAX_RETRY_COUNT + " after " + RETRY_DELAY + "ms. reason = " + reason);
        uiHandler.postDelayed(this::loadUrl, RETRY_DELAY);
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void initWebSettings() {
        WebSettings settings = binding.webAbout.getSettings();
        settings.setDefaultTextEncodingName("UTF-8");
        //注意：这里刻意不调用 setUserAgentString("User-Agent:Android")。
        //该方法接收的是 UA 的值而不是整行请求头，带上 "User-Agent:" 前缀后实际发出的请求头会变成
        //"User-Agent: User-Agent:Android"，属于非法 UA，会被政务站等带 WAF 的站点直接拒绝。
        //不覆盖 UA，让 WebView 使用自身默认的浏览器 UA。
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setAllowFileAccess(true);
        settings.setSupportZoom(true);
        settings.setUseWideViewPort(true);
    }

    /**
     * 主框架加载失败时的诊断与重试入口。
     * 此前没有任何 WebViewClient，加载失败既无日志也无重试，只能看到白屏。
     */
    private final WebViewClient mWebViewClient = new WebViewClient() {

        @Override
        public void onPageStarted(WebView view, String url, Bitmap favicon) {
            super.onPageStarted(view, url, favicon);
            JL_Log.d(tag, "onPageStarted", "url = " + url);
        }

        @Override
        public void onPageFinished(WebView view, String url) {
            super.onPageFinished(view, url);
            //这里刻意不重置 retryCount：失败时 WebView 渲染错误页同样会回调 onPageFinished，
            //在重置会导致"失败 -> 重试 -> 重置 -> 再失败"的无限重试。
            JL_Log.d(tag, "onPageFinished", "url = " + url + "\tloadFailed = " + loadFailed);
        }

        @Override
        public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
            super.onReceivedError(view, request, error);
            //先打日志再判断：子资源失败同样是空白页的成因，不能因为不是主框架就静默丢弃
            JL_Log.e(tag, "onReceivedError", "isMainFrame = " + request.isForMainFrame()
                    + "\turl = " + request.getUrl()
                    + "\tcode = " + error.getErrorCode()
                    + "\tdesc = " + error.getDescription());
            if (!request.isForMainFrame()) return;//子资源失败不影响主框架流程，只记录不重试
            loadFailed = true;
            //网络层失败通常是瞬时的（超时/DNS/连接被重置），值得重试
            retryLoad("onReceivedError " + error.getErrorCode());
        }

        @Override
        public void onReceivedHttpError(WebView view, WebResourceRequest request, WebResourceResponse errorResponse) {
            super.onReceivedHttpError(view, request, errorResponse);
            //同上，先打日志再判断
            JL_Log.e(tag, "onReceivedHttpError", "isMainFrame = " + request.isForMainFrame()
                    + "\turl = " + request.getUrl()
                    + "\tstatus = " + errorResponse.getStatusCode()
                    + "\treason = " + errorResponse.getReasonPhrase());
            if (!request.isForMainFrame()) return;
            loadFailed = true;
            //只记录状态码，不自动重试：4xx/5xx 多为确定性结果，重试无意义
        }

        @Override
        public void onReceivedSslError(WebView view, SslErrorHandler handler, SslError error) {
            //先不放行：证书校验失败多为证书链不完整，也可能是中间人劫持。
            //这里只把完整错误打进日志，确认原因后再决定是否针对特定域名放行。
            loadFailed = true;
            JL_Log.e(tag, "onReceivedSslError", "url = " + error.getUrl()
                    + "\tprimaryError = " + error.getPrimaryError()
                    + "\tcert = " + error.getCertificate());
            handler.cancel();
        }
    };

    /**
     * 抓 WebView 控制台的 JS 报错。备案站是 Vue 单页应用，
     * 脚本一报错页面就是空白，而这种情况不会触发任何 onReceivedXxxError。
     */
    private final WebChromeClient mWebChromeClient = new WebChromeClient() {

        @Override
        public boolean onConsoleMessage(ConsoleMessage consoleMessage) {
            JL_Log.d(tag, "onConsoleMessage", consoleMessage.messageLevel()
                    + " " + consoleMessage.message()
                    + " @ " + consoleMessage.sourceId() + ":" + consoleMessage.lineNumber());
            return true;
        }
    };
}
