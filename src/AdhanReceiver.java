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
        long at = i.getLongExtra("at", 0L);

        Intent svc = new Intent(c, AdhanService.class);
        svc.putExtra("name", name);
        if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(svc);
        else c.startService(svc);

        // Drop this one from the list so a reboot does not repeat a prayer that
        // has already been called.
        Scheduler.cancel(c, at, name);
    }
}
