package com.mohamed.salah;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.pm.PackageManager;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Build;
import android.os.Bundle;
import android.view.Surface;
import android.webkit.GeolocationPermissions;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

/**
 * The same screens as the web app, in a WebView, with two things added: the
 * page hands the next month of prayer times to the native side, which sets an
 * exact alarm for each of them, and the WebView is allowed to answer when the
 * page asks where it is. Without that second part there is no position, no
 * times, and nothing to schedule.
 */
public class MainActivity extends Activity {

    private static final int ASK = 1;
    private WebView web;

    // The compass. A WebView has no deviceorientation of its own, so the page
    // would fall back to "point north and turn" inside the app. These fields
    // hand it a real heading instead.
    private boolean fromDownloaded = false;
    private boolean alive = false;
    private long lastBack = 0;
    private final android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());
    private SensorManager sensors;
    private Sensor rotation;
    private final float[] rotMatrix = new float[9];
    private final float[] angles = new float[3];
    private long lastHeadingMs = 0;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Scheduler.createChannel(this);
        Scheduler.createReminderChannel(this);
        askNotifications();

        web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setGeolocationEnabled(true);

        web.setWebViewClient(new WebViewClient() {
            /*
             * A finished document proves nothing: the old download loaded its
             * own scripts, failed, and still reported "finished" with an empty
             * page. The page itself calls pageReady() when it is alive; that is
             * the only proof accepted, and the watchdog below is what happens
             * when it never comes.
             */
            @Override public void onReceivedError(WebView v, WebResourceRequest req, WebResourceError err) {
                if (req != null && req.isForMainFrame() && fromDownloaded) {
                    // The downloaded copy failed to open: throw it away and use the floor.
                    WebUpdater.discard(MainActivity.this);
                    fromDownloaded = false;
                    loadPage();
                }
            }
        });

        // A WebView refuses every position request until the app answers one,
        // so this callback is the whole reason the times can be right at all.
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onGeolocationPermissionsShowPrompt(String origin, GeolocationPermissions.Callback callback) {
                callback.invoke(origin, hasLocation(), false);
            }
        });

        web.addJavascriptInterface(new Bridge(this), "AndroidBridge");
        setContentView(web);
        loadPage();
        refreshWebInBackground();

        askLocation();
    }

    /** The bundled pages are the floor; a downloaded copy sits on top only while it works. */
    private void loadPage() {
        java.io.File dir = WebUpdater.activeDir(this);
        fromDownloaded = dir != null;
        alive = false;
        if (fromDownloaded) {
            web.loadUrl("file://" + dir.getAbsolutePath() + "/index.html");
            watchdog();
        } else {
            web.loadUrl("file:///android_asset/index.html");
        }
    }

    /**
     * If a downloaded copy has not called pageReady() a few seconds after it
     * opened, it is not working: throw it away and open the bundled copy in
     * the same launch, so nobody is left staring at an empty screen.
     */
    private void watchdog() {
        handler.removeCallbacksAndMessages(null);
        handler.postDelayed(new Runnable() {
            @Override public void run() {
                if (fromDownloaded && !alive) {
                    WebUpdater.discard(MainActivity.this);
                    fromDownloaded = false;
                    loadPage();
                }
            }
        }, 6000);
    }

    /** Called from the page when it is actually running. */
    void pageReady() {
        alive = true;
        handler.removeCallbacksAndMessages(null);
        if (fromDownloaded) WebUpdater.markProven(this);
    }

    private void refreshWebInBackground() {
        new Thread(new Runnable() {
            @Override public void run() { WebUpdater.check(MainActivity.this); }
        }, "web-update").start();
    }

    /** What the page asks for: the two settings that can silence the adhan. */
    private String healthJson() {
        boolean battery = Health.batteryOk(this);
        boolean exact = Health.exactOk(this);
        String[] missed = Scheduler.missed(this);
        StringBuilder sb = new StringBuilder();
        sb.append("{\"battery\":").append(battery)
          .append(",\"exact\":").append(exact)
          .append(",\"restricted\":").append(Health.backgroundRestricted(this))
          .append(",\"webVersion\":").append(WebUpdater.installedVersion(this))
          .append(",\"webSource\":\"").append(fromDownloaded ? "downloaded" : "bundled").append("\"")
          .append(",\"versionName\":\"").append(BuildConfig.VERSION_NAME).append("\"")
          .append(",\"versionCode\":").append(BuildConfig.VERSION_CODE);
        if (missed != null) {
            sb.append(",\"missed\":{\"name\":\"").append(missed[0]).append("\",\"at\":").append(missed[1]).append("}");
        }
        sb.append("}");
        return sb.toString();
    }

    /** Registered only while the qibla screen is open, so nothing runs in the background. */
    void startCompass() {
        if (sensors == null) sensors = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
        if (sensors == null) return;
        if (rotation == null) rotation = sensors.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
        if (rotation == null) return;      // no magnetometer: the page keeps its fallback
        sensors.registerListener(compass, rotation, SensorManager.SENSOR_DELAY_UI);
    }

    void stopCompass() {
        if (sensors != null) sensors.unregisterListener(compass);
    }

    private final SensorEventListener compass = new SensorEventListener() {
        @Override public void onSensorChanged(SensorEvent e) {
            long now = System.currentTimeMillis();
            if (now - lastHeadingMs < 80) return;      // 12 a second is plenty for a dial
            lastHeadingMs = now;

            SensorManager.getRotationMatrixFromVector(rotMatrix, e.values);
            SensorManager.getOrientation(rotMatrix, angles);
            float deg = (float) Math.toDegrees(angles[0]);
            deg = (deg + 360f) % 360f;

            // Keep "top of the phone" as the reference even when the screen turns.
            int turn = 0;
            try {
                int r = getWindowManager().getDefaultDisplay().getRotation();
                if (r == Surface.ROTATION_90) turn = 90;
                else if (r == Surface.ROTATION_180) turn = 180;
                else if (r == Surface.ROTATION_270) turn = 270;
            } catch (Exception ignored) { /* portrait is the default */ }
            deg = (deg + turn) % 360f;

            float acc;
            switch (e.accuracy) {
                case SensorManager.SENSOR_STATUS_ACCURACY_HIGH: acc = 5; break;
                case SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM: acc = 12; break;
                case SensorManager.SENSOR_STATUS_ACCURACY_LOW: acc = 25; break;
                default: acc = -1; break;   // unreliable: the page says so instead of guessing
            }
            if (web != null) {
                web.evaluateJavascript(
                        "window.__heading && window.__heading(" + deg + "," + acc + ")", null);
            }
        }

        @Override public void onAccuracyChanged(Sensor sensor, int accuracy) { }
    };

    private boolean hasLocation() {
        return checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private void askNotifications() {
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, ASK);
        }
    }

    /** Asked once, with a plain reason, because a refusal still leaves a city choice. */
    private void askLocation() {
        if (hasLocation()) return;
        new AlertDialog.Builder(this)
                .setTitle("موقعك")
                .setMessage("التطبيق بياخد موقعك عشان يحسب مواقيت الصلاة لمكانك انت، مش لمكان تاني. الموقع بيتحفظ على الموبايل وبس، ومش بيتبعت لأي حد. لو مش عايز، هتقدر تختار مدينتك من الشاشة.")
                .setPositiveButton("موافق", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        requestPermissions(new String[]{
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION}, ASK);
                    }
                })
                .setNegativeButton("اختار مدينتي", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { }
                })
                .show();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] granted) {
        super.onRequestPermissionsResult(code, perms, granted);
        // Reload so the page asks for the position again, now that it can be
        // answered. Without this the page keeps the failure it already saw.
        if (web != null) web.reload();
    }

    /*
     * Back goes back inside the app first: it closes the adhkar page, the
     * qibla sheet or the city sheet, and only on the home screen does it
     * leave. On home a second press within two seconds closes the app, so one
     * stray press never shuts it.
     */
    @Override
    public void onBackPressed() {
        if (web == null) {
            super.onBackPressed();
            return;
        }
        if (web.canGoBack()) {
            web.goBack();
            return;
        }
        web.evaluateJavascript("(window.__back&&window.__back())?1:0", new ValueCallback<String>() {
            @Override public void onReceiveValue(String value) {
                if ("1".equals(value)) return;
                if (System.currentTimeMillis() - lastBack < 2000) {
                    finish();
                } else {
                    lastBack = System.currentTimeMillis();
                    Toast.makeText(MainActivity.this, "دوس رجوع تاني عشان تقفل التطبيق", Toast.LENGTH_SHORT).show();
                }
            }
        });
    }

    /*
     * The settings that can silence the adhan are changed in the system
     * screens, and coming back from them does not reload the page. So every
     * resume asks the page to read the state again and repaint the warning.
     */
    @Override
    protected void onResume() {
        super.onResume();
        refreshHealth();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) refreshHealth();
    }

    private void refreshHealth() {
        if (web == null) return;
        web.evaluateJavascript("window.__nativeRefresh&&window.__nativeRefresh()", null);
    }

    protected void onDestroy() {
        stopCompass();
        if (web != null) web.destroy();
        super.onDestroy();
    }

    /** What the page can call. */
    public static class Bridge {
        private final Context ctx;

        Bridge(Context ctx) { this.ctx = ctx; }

        @JavascriptInterface
        public void setSchedule(String json) {
            Scheduler.save(ctx, json);
            Scheduler.reschedule(ctx);
        }

        @JavascriptInterface
        public void stopAdhan() {
            AdhanService.stop(ctx);
        }

        /** أذان الفجر لوحده ولا زي باقي الصلوات. الخدمة بتقرا نفس القيمة. */
        @JavascriptInterface
        public void setFajrAdhan(boolean on) {
            ctx.getSharedPreferences(Scheduler.PREFS, Context.MODE_PRIVATE)
                    .edit().putBoolean("fajrAdhan", on).apply();
        }

        @JavascriptInterface
        public String fajrAdhan() {
            return ctx.getSharedPreferences(Scheduler.PREFS, Context.MODE_PRIVATE)
                    .getBoolean("fajrAdhan", true) ? "1" : "0";
        }

        @JavascriptInterface
        public String health() {
            if (ctx instanceof MainActivity) return ((MainActivity) ctx).healthJson();
            return "{}";
        }

        @JavascriptInterface
        public void openBatterySettings() {
            Health.openBattery(ctx);
        }

        @JavascriptInterface
        public void openExactAlarmSettings() {
            Health.openExact(ctx);
        }

        @JavascriptInterface
        public void openAppSettings() {
            Health.openApp(ctx);
        }

        @JavascriptInterface
        public void pageReady() {
            if (ctx instanceof MainActivity) ((MainActivity) ctx).pageReady();
        }

        @JavascriptInterface
        public void startCompass() {
            if (ctx instanceof MainActivity) ((MainActivity) ctx).startCompass();
        }

        @JavascriptInterface
        public void stopCompass() {
            if (ctx instanceof MainActivity) ((MainActivity) ctx).stopCompass();
        }
    }
}
