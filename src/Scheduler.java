package com.mohamed.salah;

import android.app.AlarmManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * One exact alarm per prayer, a month at a time, from the list the page hands
 * over. The list is kept in preferences so a reboot, a time change or a new
 * time zone can set them all again without the page.
 */
public class Scheduler {

    static final String PREFS = "salah";
    static final String KEY = "schedule";
    static final String CHANNEL = "adhan";

    static void createChannel(Context c) {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm == null || nm.getNotificationChannel(CHANNEL) != null) return;
        NotificationChannel ch = new NotificationChannel(CHANNEL, "الأذان", NotificationManager.IMPORTANCE_HIGH);
        ch.setDescription("الأذان في وقت كل صلاة");
        // The service plays the recording itself; the notification stays quiet.
        ch.setSound(null, null);
        ch.enableVibration(false);
        nm.createNotificationChannel(ch);
    }

    static void save(Context c, String json) {
        SharedPreferences p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        p.edit().putString(KEY, json).apply();
    }

    static void reschedule(Context c) {
        String json = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null);
        if (json == null) return;

        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;

        boolean exact = true;
        if (Build.VERSION.SDK_INT >= 31) exact = am.canScheduleExactAlarms();

        long now = System.currentTimeMillis();
        try {
            JSONArray list = new JSONArray(json);
            for (int i = 0; i < list.length(); i++) {
                JSONObject o = list.getJSONObject(i);
                long at = o.getLong("at");
                String name = o.optString("name", "");
                if (at <= now) continue;
                PendingIntent pi = pending(c, at, name);
                if (exact) {
                    am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
                } else {
                    // No permission: still fire, just not to the second.
                    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
                }
            }
        } catch (Exception e) {
            // A broken list is not worth crashing over; the next open replaces it.
        }
    }

    static void cancel(Context c, long at, String name) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am != null) am.cancel(pending(c, at, name));
    }

    /** The request code is the minute itself, so the same prayer is the same alarm. */
    private static PendingIntent pending(Context c, long at, String name) {
        int code = (int) (at / 60000L);
        Intent i = new Intent(c, AdhanReceiver.class);
        i.putExtra("name", name);
        i.putExtra("at", at);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getBroadcast(c, code, i, flags);
    }
}
