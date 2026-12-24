package com.mohamed.salah;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/** An exact alarm lands here. Starting the service is allowed from an exact alarm. */
public class AdhanReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context c, Intent i) {
        String name = i.getStringExtra("name");

        // The pre-prayer notice: a notification, never the adhan, and the adhan
        // alarm itself stays where it is.
        if (Scheduler.ACTION_REMINDER.equals(i.getAction())) {
            Reminder.show(c, name, i.getIntExtra("lead", 0));
            return;
        }

        long at = i.getLongExtra("at", 0L);

        Scheduler.noteFired(c, at, name);

        Intent svc = new Intent(c, AdhanService.class);
        svc.putExtra("name", name);
        if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(svc);
        else c.startService(svc);

        // Drop this one from the list so a reboot does not repeat a prayer that
        // has already been called.
        Scheduler.cancel(c, at, name);
    }
}
