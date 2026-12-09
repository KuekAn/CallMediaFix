package com.kuek.callmediafix.kit;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;

/**
 * Foreground service with a silent notification. Keeps the process (and the
 * accessibility service in it) at foreground priority, and checks every 60 s
 * that the accessibility service is still bound.
 */
public class KeepAliveService extends Service {
    private static final String CHANNEL = "keepalive";
    private static final int NOTIF_ID = 4242;
    private static final long CHECK_MS = 60_000L;

    private final Handler handler = new Handler(Looper.getMainLooper());

    public static void start(Context c) {
        try {
            c.startForegroundService(new Intent(c, KeepAliveService.class));
        } catch (Exception e) {
            DebugLog.add(c, "keep-alive start refused: " + e.getClass().getSimpleName());
        }
    }

    /** Rebuilds the notification, e.g. after a toggle shown on it changed. */
    public static void refresh(Context c) {
        if (c.getSystemService(NotificationManager.class).getNotificationChannel(CHANNEL) != null) {
            c.getSystemService(NotificationManager.class).notify(NOTIF_ID, build(c));
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        goForeground();
        DebugLog.add(this, "keep-alive started");
        handler.postDelayed(check, 5_000L);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        goForeground();
        return START_STICKY;
    }

    private static Notification build(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm.getNotificationChannel(CHANNEL) == null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "Keep running",
                    NotificationManager.IMPORTANCE_MIN);
            ch.setDescription("Keeps " + Kit.appName + " alive in the background. You can hide this channel.");
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
        }
        Intent open = new Intent(c, Kit.mainActivity).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent pi = PendingIntent.getActivity(c, 0, open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Builder b = new Notification.Builder(c, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
                .setContentTitle(Kit.appName + " is running")
                .setContentIntent(pi)
                .setOngoing(true)
                .setShowWhen(false);
        if (Kit.decorator != null) Kit.decorator.decorate(c, b);
        return b.build();
    }

    private void goForeground() {
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(NOTIF_ID, build(this), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            } else {
                startForeground(NOTIF_ID, build(this));
            }
        } catch (Exception e) {
            DebugLog.add(this, "startForeground failed: " + e);
        }
    }

    private final Runnable check = new Runnable() {
        @Override
        public void run() {
            Kit.repairIfNeeded(KeepAliveService.this, "60 s check");
            handler.postDelayed(this, CHECK_MS);
        }
    };

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        scheduleRestart();
        super.onTaskRemoved(rootIntent);
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(check);
        DebugLog.add(this, "keep-alive stopped; restarting in 3 s");
        scheduleRestart();
        super.onDestroy();
    }

    private void scheduleRestart() {
        try {
            PendingIntent pi = PendingIntent.getForegroundService(this, 1,
                    new Intent(this, KeepAliveService.class),
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            getSystemService(AlarmManager.class).setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    SystemClock.elapsedRealtime() + 3_000L, pi);
        } catch (Exception e) {
            DebugLog.add(this, "restart schedule failed: " + e);
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
