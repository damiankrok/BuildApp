package com.buildplan.marcowkipreview;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.location.Location;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.util.Collections;
import javax.net.ssl.HttpsURLConnection;

/** Isolated preview. The only document the WebView can load ships inside this APK. */
public final class HouseActivity extends Activity {
    private static final String ORIGIN = "https://appassets.androidplatform.net";
    private static final String NOAA = "https://tgftp.nws.noaa.gov/data/observations/metar/stations/";
    private static final String COARSE = Manifest.permission.ACCESS_COARSE_LOCATION;
    private static final int LOCATE = 17;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private CancellationSignal pending;
    private WebView web;

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().setStatusBarColor(Color.rgb(19, 36, 54));
        getWindow().setNavigationBarColor(Color.rgb(19, 36, 54));
        web = new WebView(this);
        web.setBackgroundColor(Color.rgb(19, 36, 54));
        WebSettings settings = web.getSettings();
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setGeolocationEnabled(false);
        settings.setJavaScriptEnabled(true);
        settings.setCacheMode(WebSettings.LOAD_NO_CACHE);
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView w, WebResourceRequest r) {
                return true;
            }
            @Override public WebResourceResponse shouldInterceptRequest(WebView w, WebResourceRequest r) {
                String url = r.getUrl().toString();
                try {
                    if ("GET".equals(r.getMethod()) && url.equals(ORIGIN + "/index.html")) {
                        return new WebResourceResponse("text/html", "UTF-8", getAssets().open("index.html"));
                    }
                    String prefix = ORIGIN + "/metar/";
                    if ("GET".equals(r.getMethod()) && url.startsWith(prefix)) {
                        String file = url.substring(prefix.length());
                        if (Stations.FILES.contains(file)) return observation(file);
                    }
                } catch (IOException ignored) {
                    // The view offers manual conditions if the station is unavailable.
                }
                return new WebResourceResponse("text/plain", "UTF-8", 404, "Unavailable",
                    Collections.emptyMap(), new ByteArrayInputStream(new byte[0]));
            }
        });
        web.addJavascriptInterface(new Object() {
            @JavascriptInterface public void locate() {
                runOnUiThread(() -> {
                    if (web == null || pending != null) return;
                    if (checkSelfPermission(COARSE) == PackageManager.PERMISSION_GRANTED) locateOnce();
                    else requestPermissions(new String[]{COARSE}, LOCATE);
                });
            }
        }, "Phone");
        setContentView(web);
        web.loadUrl(ORIGIN + "/index.html");
    }

    private WebResourceResponse observation(String file) throws IOException {
        HttpsURLConnection cn = (HttpsURLConnection) new URL(NOAA + file).openConnection();
        cn.setInstanceFollowRedirects(false);
        cn.setConnectTimeout(3500);
        cn.setReadTimeout(4000);
        cn.setUseCaches(false);
        try {
            if (cn.getResponseCode() != 200) throw new IOException("No observation");
            ByteArrayOutputStream data = new ByteArrayOutputStream();
            try (InputStream input = cn.getInputStream()) {
                byte[] buffer = new byte[1024];
                int n;
                while ((n = input.read(buffer)) != -1) {
                    if (data.size() + n > 8192) throw new IOException("Invalid response");
                    data.write(buffer, 0, n);
                }
            }
            return new WebResourceResponse("text/plain", "UTF-8",
                new ByteArrayInputStream(data.toByteArray()));
        } finally {
            cn.disconnect();
        }
    }

    @Override public void onRequestPermissionsResult(int code, String[] names, int[] grants) {
        super.onRequestPermissionsResult(code, names, grants);
        if (code != LOCATE) return;
        if (grants.length > 0 && grants[0] == PackageManager.PERMISSION_GRANTED) locateOnce();
        else deliver(null);
    }

    private void locateOnce() {
        LocationManager lm = getSystemService(LocationManager.class);
        CancellationSignal signal = new CancellationSignal();
        pending = signal;
        try {
            lm.getCurrentLocation(LocationManager.NETWORK_PROVIDER, signal, getMainExecutor(),
                p -> { if (pending == signal) deliver(p); });
            handler.postDelayed(() -> { if (pending == signal) deliver(null); }, 12000);
        } catch (SecurityException | IllegalArgumentException unavailable) {
            deliver(null);
        }
    }

    private void cancelFix() {
        if (pending != null) pending.cancel();
        pending = null;
        handler.removeCallbacksAndMessages(null);
    }

    private void deliver(Location p) {
        cancelFix();
        String values = p == null ? "null" : p.getLatitude() + "," + p.getLongitude();
        if (web != null) web.evaluateJavascript("window.locationResponse(" + values + ")", null);
    }

    @Override public void onBackPressed() {
        web.evaluateJavascript("window.backFromScene && window.backFromScene()", value -> {
            if (!"true".equals(value)) finish();
        });
    }

    @Override protected void onPause() {
        if (pending != null) deliver(null);
        web.onPause();
        super.onPause();
    }

    @Override protected void onResume() {
        super.onResume();
        web.onResume();
    }

    @Override protected void onDestroy() {
        cancelFix();
        web.removeJavascriptInterface("Phone");
        web.destroy();
        web = null;
        super.onDestroy();
    }
}
