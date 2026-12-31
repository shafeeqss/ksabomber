package com.ksa.bomber;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.Settings;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

public class MainActivity extends Activity {

    private WebView webView;
    private String endpointJson = "[]";

    private final BomberService.Callback serviceCallback =
            new BomberService.Callback() {

                @Override
                public void onStats(int sent, int hit, int miss) {
                    js("NB.onStat(" + sent + "," + hit + "," + miss + ")");
                }

                @Override
                public void onHit(String name, boolean ok) {
                    js("NB.onHit(" + JSONObject.quote(name) + "," + ok + ")");
                }

                @Override
                public void onFinished(int hit, int miss, int total) {
                    js("NB.onDone(" + hit + "," + miss + "," + total + ")");
                }
            };

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        getWindow().setStatusBarColor(Color.rgb(5, 7, 11));
        getWindow().setNavigationBarColor(Color.rgb(5, 7, 11));

        try {
            endpointJson = readAsset("endpoints.json");
        } catch (Exception e) {
            endpointJson = "[]";
        }

        BomberService.setCallback(serviceCallback);

        webView = new WebView(this);
        webView.setBackgroundColor(Color.rgb(5, 7, 11));

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(true);
        settings.setAllowContentAccess(false);

        webView.setWebViewClient(new WebViewClient());
        webView.addJavascriptInterface(new AndroidBridge(), "NBAndroid");

        setContentView(webView);
        webView.loadUrl("file:///android_asset/index.html");

        if (Build.VERSION.SDK_INT >= 33) {
            if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(
                        new String[]{
                                android.Manifest.permission.POST_NOTIFICATIONS
                        },
                        40
                );
            }
        }
    }

    private void js(String script) {
        runOnUiThread(() -> {
            if (webView != null && !isDestroyed()) {
                webView.evaluateJavascript(script, null);
            }
        });
    }

    private String readAsset(String name) throws Exception {
        try (InputStream input = getAssets().open(name);
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {

            byte[] buffer = new byte[8192];
            int count;

            while ((count = input.read(buffer)) != -1) {
                output.write(buffer, 0, count);
            }

            return new String(output.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    public class AndroidBridge {

        @JavascriptInterface
        public String endpoints() {
            return endpointJson;
        }

        @JavascriptInterface
        public boolean start(String phone, String category, int delay) {
            try {
                if (phone == null || !phone.matches("\\d{10}")) {
                    return false;
                }

                if (new JSONArray(endpointJson).length() == 0) {
                    return false;
                }

                String selected = category == null
                        ? "mix"
                        : category.toLowerCase(Locale.US);

                if (!selected.equals("sms")
                        && !selected.equals("call")
                        && !selected.equals("wa")
                        && !selected.equals("mix")) {
                    selected = "mix";
                }

                int safeDelay = Math.max(80, Math.min(delay, 1500));

                Intent intent = new Intent(
                        MainActivity.this,
                        BomberService.class
                );

                intent.setAction(BomberService.ACTION_START);
                intent.putExtra(BomberService.EXTRA_PHONE, phone);
                intent.putExtra(BomberService.EXTRA_CATEGORY, selected);
                intent.putExtra(BomberService.EXTRA_DELAY, safeDelay);

                if (Build.VERSION.SDK_INT >= 26) {
                    startForegroundService(intent);
                } else {
                    startService(intent);
                }

                return true;
            } catch (Exception e) {
                toast("Engine start error: " + e.getMessage());
                return false;
            }
        }

        @JavascriptInterface
        public void stop() {
            try {
                Intent intent = new Intent(
                        MainActivity.this,
                        BomberService.class
                );
                intent.setAction(BomberService.ACTION_STOP);
                startService(intent);
            } catch (Exception ignored) {
            }
        }

        @JavascriptInterface
        public void toast(final String message) {
            runOnUiThread(() ->
                    Toast.makeText(
                            MainActivity.this,
                            message,
                            Toast.LENGTH_SHORT
                    ).show()
            );
        }

        @JavascriptInterface
        public void vibrate(long milliseconds) {
            try {
                Vibrator vibrator =
                        (Vibrator) getSystemService(VIBRATOR_SERVICE);

                if (vibrator == null) return;

                if (Build.VERSION.SDK_INT >= 26) {
                    vibrator.vibrate(
                            VibrationEffect.createOneShot(
                                    milliseconds,
                                    VibrationEffect.DEFAULT_AMPLITUDE
                            )
                    );
                } else {
                    vibrator.vibrate(milliseconds);
                }
            } catch (Exception ignored) {
            }
        }

        @JavascriptInterface
        public void battery() {
            runOnUiThread(() -> {
                try {
                    Intent intent = new Intent(
                            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS
                    );
                    intent.setData(Uri.parse(
                            "package:" + getPackageName()
                    ));
                    startActivity(intent);
                } catch (Exception e) {
                    try {
                        startActivity(new Intent(
                                Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS
                        ));
                    } catch (Exception error) {
                        toast("Battery settings available nahi hain");
                    }
                }
            });
        }
    }

    @Override
    protected void onDestroy() {
        BomberService.clearCallback(serviceCallback);

        if (webView != null) {
            webView.destroy();
            webView = null;
        }

        super.onDestroy();
    }
}
