package com.mohamed.salah;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** A reboot, an update, a new time zone or a clock change clears the alarms. */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        Scheduler.createChannel(c);
        Scheduler.reschedule(c);
    }
}
