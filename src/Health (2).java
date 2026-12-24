package com.mohamed.salah;

import android.app.AlarmManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;

/**
 * Why the adhan can be silent, said out loud.
 *
 * An adhan app that goes quiet because of a system setting it never mentioned
 * is broken, not unlucky. These are the two settings that stop an alarm on a
 * Samsung phone: the app being battery-restricted, and the app losing the
 * right to schedule exact alarms. Both are readable, both are fixable with one
 * screen, and neither is the notification permission.
 */
final class Health {

    private Health() { }

    static boolean batteryOk(Context c) {
        if (Build.VERSION.SDK_INT < 23) return true;
        PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
        return pm != null && pm.isIgnoringBatteryOptimizations(c.getPackageName());
    }

    static boolean exactOk(Context c) {
        if (Build.VERSION.SDK_INT < 31) return true;
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        return am != null && am.canScheduleExactAlarms();
    }

    /*
     * Samsung's "Allow background activity" is a different switch from the Doze
     * exemption above, and it can be off while the app still counts as
     * unrestricted for Doze. Read it too, so the app says which one is shut.
     */
    static boolean backgroundRestricted(Context c) {
        if (Build.VERSION.SDK_INT < 28) return false;
        android.app.ActivityManager am =
            (android.app.ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
        return am != null && am.isBackgroundRestricted();
    }

    /** The app's own settings page, where that background switch lives. */
    static void openApp(Context c) {
        openAppSettings(c);
    }

    /** Straight to the screen that turns the restriction off, for this app only. */
    static void openBattery(Context c) {
        if (Build.VERSION.SDK_INT >= 23) {
            try {
                Intent i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
                i.setData(Uri.parse("package:" + c.getPackageName()));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                c.startActivity(i);
                return;
            } catch (Exception ignored) { /* some phones hide it */ }
        }
        openAppSettings(c);
    }

    static void openExact(Context c) {
        if (Build.VERSION.SDK_INT >= 31) {
            try {
                Intent i = new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM);
                i.setData(Uri.parse("package:" + c.getPackageName()));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                c.startActivity(i);
                return;
            } catch (Exception ignored) { }
        }
        openAppSettings(c);
    }

    private static void openAppSettings(Context c) {
        try {
            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
            i.setData(Uri.parse("package:" + c.getPackageName()));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(i);
        } catch (Exception ignored) { }
    }
}
