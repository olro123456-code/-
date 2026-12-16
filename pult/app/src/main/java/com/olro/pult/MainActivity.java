package com.olro.pult;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

/** Opens Oleg's control panel (Apps Script web app) full screen. */
public class MainActivity extends Activity {

    private static final String HOME =
        "https://script.google.com/macros/s/AKfycbyk6fvDc-lzW8JNrFgL9kD8X_CyBmV0cF2McxQoQm04Vp9ZFbUE0Zh4eYd1rYPfJ3jZdQ/exec?admin=7KX92";

    /** When the app comes back after this long, the list is loaded again. */
    private static final long RELOAD_AFTER_MS = 30_000;

    private WebView web;
    private ProgressBar bar;
    private LinearLayout errorBox;
    private long lastLoad;
    private boolean mainFrameFailed;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.WHITE);

        web = new WebView(this);
        root.addView(web, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        bar.setIndeterminate(false);
        FrameLayout.LayoutParams barLp = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(4), Gravity.TOP);
        root.addView(bar, barLp);

        errorBox = buildErrorBox();
        root.addView(errorBox, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        errorBox.setVisibility(View.GONE);

        root.addView(buildRefreshButton(), refreshLp());

        setContentView(root);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setSupportZoom(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setJavaScriptCanOpenWindowsAutomatically(true);
        // target="_blank" links open in this same view
        s.setSupportMultipleWindows(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);

        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        // the panel itself runs in an iframe on script.googleusercontent.com
        cm.setAcceptThirdPartyCookies(web, true);

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                return handleUrl(req.getUrl());
            }

            @Override
            public void onPageStarted(WebView view, String url, Bitmap favicon) {
                mainFrameFailed = false;
                bar.setVisibility(View.VISIBLE);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                bar.setVisibility(View.GONE);
                if (!mainFrameFailed) {
                    errorBox.setVisibility(View.GONE);
                    web.setVisibility(View.VISIBLE);
                }
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest req, WebResourceError err) {
                if (req.isForMainFrame()) {
                    mainFrameFailed = true;
                    showError();
                }
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int p) {
                bar.setProgress(p);
                if (p >= 100) bar.setVisibility(View.GONE);
            }
        });

        loadHome();
    }

    /** Google pages (and their redirects) stay inside the app; anything else opens outside. */
    private boolean handleUrl(Uri uri) {
        String scheme = uri.getScheme();
        if ("http".equals(scheme) || "https".equals(scheme)) {
            return false;
        }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, uri));
        } catch (Exception ignored) {
        }
        return true;
    }

    private void loadHome() {
        lastLoad = SystemClock.elapsedRealtime();
        errorBox.setVisibility(View.GONE);
        web.setVisibility(View.VISIBLE);
        web.loadUrl(HOME);
    }

    private void showError() {
        bar.setVisibility(View.GONE);
        web.setVisibility(View.INVISIBLE);
        errorBox.setVisibility(View.VISIBLE);
    }

    @Override
    protected void onResume() {
        super.onResume();
        web.onResume();
        if (SystemClock.elapsedRealtime() - lastLoad > RELOAD_AFTER_MS) {
            loadHome();
        }
    }

    @Override
    protected void onPause() {
        web.onPause();
        CookieManager.getInstance().flush();
        super.onPause();
    }

    /**
     * Back never walks the page history: an old entry could be a block/unblock link
     * and would switch that person again. Off the panel, back returns to the panel.
     */
    @Override
    public void onBackPressed() {
        String url = web.getUrl();
        if (url != null && !url.startsWith("https://script.google.com/macros/")) {
            loadHome();
            return;
        }
        super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        if (web != null) web.destroy();
        super.onDestroy();
    }

    private LinearLayout buildErrorBox() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setBackgroundColor(Color.WHITE);
        box.setPadding(dp(24), dp(24), dp(24), dp(24));

        TextView t = new TextView(this);
        t.setText("Не получилось открыть пульт.\nПроверь интернет и попробуй ещё раз.");
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        t.setTextColor(0xFF333333);
        t.setGravity(Gravity.CENTER);
        box.addView(t);

        Button b = new Button(this);
        b.setText("Повторить");
        b.setOnClickListener(v -> loadHome());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(20);
        box.addView(b, lp);
        return box;
    }

    private View buildRefreshButton() {
        TextView b = new TextView(this);
        b.setText("⟳");
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        b.setTextColor(Color.WHITE);
        b.setGravity(Gravity.CENTER);
        b.setContentDescription("Обновить");
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(0xCC1F2A44);
        b.setBackground(bg);
        b.setElevation(dp(4));
        b.setOnClickListener(v -> loadHome());
        return b;
    }

    private FrameLayout.LayoutParams refreshLp() {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(52), dp(52),
            Gravity.BOTTOM | Gravity.START);
        lp.leftMargin = dp(16);
        lp.bottomMargin = dp(20);
        return lp;
    }

    private int dp(int v) {
        return Math.round(TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }
}
