package com.kuek.callmediafix.kit;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Boot, app update and the 60 s watchdog alarm: make sure everything is up. */
public class KitReceiver extends BroadcastReceiver {
    static final String ACTION_WATCHDOG = "kit.WATCHDOG";

    @Override
    public void onReceive(Context c, Intent i) {
        String a = String.valueOf(i.getAction());
        String reason;
        switch (a) {
            case Intent.ACTION_BOOT_COMPLETED: reason = "boot"; break;
            case Intent.ACTION_MY_PACKAGE_REPLACED: reason = "app updated"; break;
            default: reason = "watchdog";
        }
        // App.onCreate already ran (the process started for this broadcast),
        // which starts the keep-alive service and the alarm.
        if (!reason.equals("watchdog")) DebugLog.add(c, reason);
        KeepAliveService.start(c);
        Kit.scheduleWatchdog(c);
        Kit.repairIfNeeded(c, reason);
    }
}
