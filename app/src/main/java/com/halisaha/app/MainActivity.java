package com.halisaha.app;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Bundle;
import android.view.View;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

public class MainActivity extends Activity {
    private static final String DATA_URL =
        "https://raw.githubusercontent.com/novruxz23/halisaha-app/veri/data.json";

    private WebView webView;
    private View customView;
    private WebChromeClient.CustomViewCallback customCallback;

    private boolean pageReady = false;
    private volatile String lastJson = null;
    private volatile String lastStatus = "Gözlənilir…";
    private volatile boolean running = false;
    private Thread worker;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(Color.WHITE);
        getWindow().setNavigationBarColor(Color.WHITE);
        getWindow().getDecorView().setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR |
            View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        );

        SharedPreferences prefs = getSharedPreferences("halisaha", MODE_PRIVATE);
        String saved = prefs.getString("data", null);
        if (saved != null) {
            lastJson = saved;
            lastStatus = "Saxlanılmış məlumat";
        }

        webView = new WebView(this);
        webView.setBackgroundColor(Color.WHITE);
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(true);
        settings.setAllowFileAccessFromFileURLs(true);
        settings.setMediaPlaybackRequiresUserGesture(false);

        webView.addJavascriptInterface(new Object() {
            @JavascriptInterface
            public void refresh() {
                startFetch();
            }
        }, "Android");

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                pageReady = true;
                deliver();
            }
        });
        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onShowCustomView(View view, CustomViewCallback callback) {
                if (customView != null) {
                    callback.onCustomViewHidden();
                    return;
                }
                customView = view;
                customCallback = callback;
                setContentView(view);
                view.setBackgroundColor(Color.BLACK);
                getWindow().getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_FULLSCREEN |
                    View.SYSTEM_UI_FLAG_HIDE_NAVIGATION |
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY |
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                );
            }

            @Override
            public void onHideCustomView() {
                leaveFullscreen();
            }
        });
        setContentView(webView);
        webView.loadUrl("file:///android_asset/www/index.html");
    }

    // ---- veri: Android indirir, WebView'a verir ----

    private String download() throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(DATA_URL + "?t=" + System.currentTimeMillis()).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(20000);
        c.setUseCaches(false);
        c.setRequestProperty("Cache-Control", "no-cache");
        int code = c.getResponseCode();
        if (code != 200) {
            c.disconnect();
            throw new Exception("HTTP " + code);
        }
        InputStream in = c.getInputStream();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        in.close();
        c.disconnect();
        String text = out.toString("UTF-8");
        JSONObject o = new JSONObject(text);
        if (!o.has("matches")) throw new Exception("data.json formatı yanlışdır");
        return text;
    }

    private void fetchOnce() {
        try {
            String text = download();
            getSharedPreferences("halisaha", MODE_PRIVATE).edit().putString("data", text).apply();
            lastJson = text;
            lastStatus = "GitHub OK";
        } catch (Exception e) {
            lastStatus = "Xəta: " + e.getMessage();
        }
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                deliver();
            }
        });
    }

    private void startFetch() {
        new Thread(new Runnable() {
            @Override
            public void run() {
                fetchOnce();
            }
        }).start();
    }

    private void deliver() {
        if (!pageReady || webView == null) return;
        String js;
        if (lastJson != null) {
            js = "window.__setData(" + JSONObject.quote(lastJson) + "," + JSONObject.quote(lastStatus) + ")";
        } else {
            js = "window.__setNet(" + JSONObject.quote(lastStatus) + ")";
        }
        webView.evaluateJavascript(js, null);
    }

    @Override
    protected void onResume() {
        super.onResume();
        running = true;
        if (worker == null || !worker.isAlive()) {
            worker = new Thread(new Runnable() {
                @Override
                public void run() {
                    while (running) {
                        fetchOnce();
                        try {
                            Thread.sleep(5000);
                        } catch (InterruptedException e) {
                            return;
                        }
                    }
                }
            });
            worker.start();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        running = false;
        if (worker != null) worker.interrupt();
    }

    // ---- tam ekran video ----

    private void leaveFullscreen() {
        if (customView == null) return;
        setContentView(webView);
        getWindow().getDecorView().setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR |
            View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        );
        if (customCallback != null) customCallback.onCustomViewHidden();
        customView = null;
        customCallback = null;
    }

    @Override
    public void onBackPressed() {
        if (customView != null) leaveFullscreen();
        else if (webView != null && webView.canGoBack()) webView.goBack();
        else super.onBackPressed();
    }
}
