package com.mohamed.salah;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/**
 * The quiet notice that comes before a prayer, so he can stop what he is doing
 * instead of hearing the adhan from the middle of something.
 *
 * It is deliberately not the adhan: no service, no full screen, one line and
 * one tap to open the app.
 */
final class Reminder {

    private static final int NOTE_ID = 11;

    private Reminder() { }

    static void show(Context c, String name, int lead) {
        if (name == null || name.isEmpty()) name = "الصلاة";
        String text = lead > 0 ? "بعد " + arabicNumber(lead) + " دقايق" : "قرب وقتها";

        Intent open = new Intent(c, MainActivity.class);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        PendingIntent openApp = PendingIntent.getActivity(c, 11, open, flags);

        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(c, Scheduler.CHANNEL_REMINDER)
                : new Notification.Builder(c);
        b.setContentTitle(name)
                .setContentText(text)
                .setSmallIcon(R.drawable.ic_stat_adhan)
                .setAutoCancel(true)
                .setContentIntent(openApp);

        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) {
            try { nm.notify(NOTE_ID, b.build()); } catch (SecurityException e) { /* permission refused */ }
        }
    }

    /** 10 reads as ١٠ on an Arabic phone. */
    private static String arabicNumber(int n) {
        String digits = String.valueOf(n);
        StringBuilder out = new StringBuilder(digits.length());
        for (int i = 0; i < digits.length(); i++) {
            char d = digits.charAt(i);
            out.append(d >= '0' && d <= '9' ? (char) ('\u0660' + (d - '0')) : d);
        }
        return out.toString();
    }
}
