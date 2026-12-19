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
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.HashSet;
import java.util.Set;
import java.net.HttpURLConnection;
import java.net.URL;

public class MainActivity extends Activity {
    private static final String BASE = "https://raw.githubusercontent.com/novruxz23/halisaha-app/veri/";
    private static final String DATA_URL = BASE + "data.json";
    private static final String VIDEO_PREFIX = "https://github.com/novruxz23/halisaha-app/releases/download/";
    private final Set<String> busyDownloads = new HashSet<String>();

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

            @JavascriptInterface
            public void detail(final String file) {
                loadDetail(file);
            }

            @JavascriptInterface
            public void video(final String url) {
                loadVideo(url);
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

    // ---- oyuncu ayrintilari (kucuk json, telefonda saklanir) ----

    private void js(final String code) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (webView != null) webView.evaluateJavascript(code, null);
            }
        });
    }

    private boolean begin(String key) {
        synchronized (busyDownloads) {
            return busyDownloads.add(key);
        }
    }

    private void end(String key) {
        synchronized (busyDownloads) {
            busyDownloads.remove(key);
        }
    }

    private void loadDetail(final String file) {
        if (file == null || !file.matches("[A-Za-z0-9_.-]+\\.json")) return;
        if (!begin("d:" + file)) return;
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    File dir = new File(getFilesDir(), "details");
                    dir.mkdirs();
                    File f = new File(dir, file);
                    String text;
                    if (f.exists() && f.length() > 0) {
                        text = readFile(f);
                    } else {
                        HttpURLConnection c = (HttpURLConnection) new URL(BASE + file + "?t=" + System.currentTimeMillis()).openConnection();
                        c.setConnectTimeout(15000);
                        c.setReadTimeout(30000);
                        if (c.getResponseCode() != 200) throw new Exception("HTTP " + c.getResponseCode());
                        InputStream in = c.getInputStream();
                        ByteArrayOutputStream out = new ByteArrayOutputStream();
                        byte[] buf = new byte[8192];
                        int n;
                        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                        in.close();
                        c.disconnect();
                        text = out.toString("UTF-8");
                        new JSONObject(text);
                        FileOutputStream fo = new FileOutputStream(f);
                        fo.write(text.getBytes("UTF-8"));
                        fo.close();
                    }
                    js("window.__detail(" + JSONObject.quote(file) + "," + JSONObject.quote(text) + ")");
                } catch (Exception e) {
                    js("window.__detailErr(" + JSONObject.quote(file) + "," + JSONObject.quote(String.valueOf(e.getMessage())) + ")");
                } finally {
                    end("d:" + file);
                }
            }
        }).start();
    }

    private String readFile(File f) throws Exception {
        java.io.FileInputStream in = new java.io.FileInputStream(f);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        in.close();
        return out.toString("UTF-8");
    }

    // ---- video: bir kere indirilir, telefondan oynatilir (kasma olmaz) ----

    private void loadVideo(final String url) {
        if (url == null || !url.startsWith(VIDEO_PREFIX)) return;
        if (!begin("v:" + url)) return;
        new Thread(new Runnable() {
            @Override
            public void run() {
                File part = null;
                try {
                    File dir = new File(getFilesDir(), "videos");
                    dir.mkdirs();
                    String name = url.substring(url.lastIndexOf('/') + 1).replaceAll("[^A-Za-z0-9_.-]", "_");
                    File fin = new File(dir, name);
                    if (fin.exists() && fin.length() > 0) {
                        fin.setLastModified(System.currentTimeMillis());
                        js("window.__vr(" + JSONObject.quote(url) + "," + JSONObject.quote(android.net.Uri.fromFile(fin).toString()) + ")");
                        return;
                    }
                    part = new File(dir, name + ".part");
                    HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                    c.setConnectTimeout(20000);
                    c.setReadTimeout(30000);
                    c.setInstanceFollowRedirects(true);
                    if (c.getResponseCode() != 200) throw new Exception("HTTP " + c.getResponseCode());
                    long total = c.getContentLength();
                    InputStream in = c.getInputStream();
                    OutputStream out = new FileOutputStream(part);
                    byte[] buf = new byte[65536];
                    long got = 0;
                    int last = -1, n;
                    while ((n = in.read(buf)) > 0) {
                        out.write(buf, 0, n);
                        got += n;
                        if (total > 0) {
                            int pct = (int) (got * 100 / total);
                            if (pct != last) {
                                last = pct;
                                js("window.__vp(" + JSONObject.quote(url) + "," + pct + ")");
                            }
                        }
                    }
                    out.close();
                    in.close();
                    c.disconnect();
                    if (!part.renameTo(fin)) throw new Exception("Fayl yazıla bilmədi");
                    File[] all = dir.listFiles();
                    if (all != null && all.length > 3) {
                        java.util.Arrays.sort(all, new java.util.Comparator<File>() {
                            @Override
                            public int compare(File a, File b) {
                                return Long.valueOf(b.lastModified()).compareTo(Long.valueOf(a.lastModified()));
                            }
                        });
                        for (int i = 3; i < all.length; i++) all[i].delete();
                    }
                    js("window.__vr(" + JSONObject.quote(url) + "," + JSONObject.quote(android.net.Uri.fromFile(fin).toString()) + ")");
                } catch (Exception e) {
                    if (part != null) part.delete();
                    js("window.__ve(" + JSONObject.quote(url) + "," + JSONObject.quote(String.valueOf(e.getMessage())) + ")");
                } finally {
                    end("v:" + url);
                }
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
