package com.mohamed.salah;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.webkit.GeolocationPermissions;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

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

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Scheduler.createChannel(this);
        askNotifications();

        web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setGeolocationEnabled(true);

        web.setWebViewClient(new WebViewClient());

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
        web.loadUrl("file:///android_asset/index.html");

        askLocation();
    }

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

    @Override
    protected void onDestroy() {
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
    }
}
