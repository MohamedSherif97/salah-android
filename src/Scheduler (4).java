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
    static final String CHANNEL_REMINDER = "reminder";
    static final String ACTION_REMINDER = "com.mohamed.salah.REMINDER";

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

    /** A separate, quieter channel so he can turn the reminder off and keep the adhan. */
    static void createReminderChannel(Context c) {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm == null || nm.getNotificationChannel(CHANNEL_REMINDER) != null) return;
        NotificationChannel ch = new NotificationChannel(CHANNEL_REMINDER, "قبل الصلاة", NotificationManager.IMPORTANCE_DEFAULT);
        ch.setDescription("تنبيه هادي قبل وقت الصلاة");
        nm.createNotificationChannel(ch);
    }

    /** The adhan actually started: remember which prayer, so a silent one can be reported. */
    static void noteFired(Context c, long at, String name) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putLong("lastFiredAt", at).putString("lastFiredName", name).apply();
    }

    /** The most recent prayer time that has passed, and whether its alarm ever fired. */
    static String[] missed(Context c) {
        String json = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null);
        if (json == null) return null;
        long now = System.currentTimeMillis();
        long lastFired = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong("lastFiredAt", 0L);
        try {
            JSONArray list = new JSONArray(json);
            long best = 0;
            String name = null;
            for (int i = 0; i < list.length(); i++) {
                JSONObject o = list.getJSONObject(i);
                long at = o.getLong("at");
                if (at <= now && at > best) { best = at; name = o.optString("name", ""); }
            }
            if (best > lastFired && name != null) {
                return new String[]{name, String.valueOf(best)};
            }
        } catch (Exception ignored) { }
        return null;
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

                // The reminder goes ahead of the prayer by however many minutes
                // the page asked for. A page that sends no lead sets none, so an
                // older page and a newer app still agree.
                int lead = o.optInt("lead", 0);
                if (lead > 0) {
                    long early = at - lead * 60000L;
                    if (early > now) {
                        PendingIntent rp = reminder(c, early, name, lead);
                        if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, early, rp);
                        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, early, rp);
                    }
                }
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

    /** A second alarm, on its own action, so it can never be mistaken for the adhan. */
    private static PendingIntent reminder(Context c, long at, String name, int lead) {
        int code = (int) (at / 60000L);
        Intent i = new Intent(c, AdhanReceiver.class);
        i.setAction(ACTION_REMINDER);
        i.putExtra("name", name);
        i.putExtra("lead", lead);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getBroadcast(c, code, i, flags);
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
