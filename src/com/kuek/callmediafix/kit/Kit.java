package com.kuek.callmediafix.kit;

import android.Manifest;
import android.accessibilityservice.AccessibilityService;
import android.app.Activity;
import android.app.AlarmManager;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;

import java.util.ArrayList;
import java.util.List;

/**
 * Shared keep-alive kit (same file in every app, only the package differs).
 *
 * What keeps the accessibility service alive:
 *  1. KeepAliveService: a foreground service with a silent notification, so the
 *     process is never "empty" (HONOR/Huawei power managers force-stop empty ones).
 *  2. A 60 s check inside that service plus an inexact 60 s alarm (KitReceiver).
 *  3. Re-arm: after a force-stop Android keeps the service listed as enabled but
 *     never binds it again. With WRITE_SECURE_SETTINGS (granted over adb) the app
 *     removes and re-adds its entry, which makes Android bind it.
 *  4. "Wanted" flag: set when the service connects, cleared only in onUnbind (the
 *     user switching it off). A force-stop skips onUnbind, so the app knows to
 *     re-arm instead of respecting an "off".
 *  5. Restart on boot, on app update, and whenever the process starts (App).
 */
public final class Kit {
    private Kit() { }

    // --- configuration, set once in App.onCreate ---
    static String appName = "App";
    static Class<? extends AccessibilityService> serviceClass;
    static Class<? extends Activity> mainActivity;
    /** Optional: adds actions to the keep-alive notification. */
    public static NotificationDecorator decorator;

    public interface NotificationDecorator {
        void decorate(Context c, android.app.Notification.Builder b);
    }

    public static void init(Context c, String name, Class<? extends AccessibilityService> service,
                            Class<? extends Activity> main) {
        configure(name, service, main);
        KeepAliveService.start(c);
        scheduleWatchdog(c);
    }

    /** Names only, for an app that uses the log screen but has its own keep-alive. */
    public static void configure(String name, Class<? extends AccessibilityService> service,
                                 Class<? extends Activity> main) {
        appName = name;
        serviceClass = service;
        mainActivity = main;
        DebugLog.tag = name.replace(" ", "");
    }

    public static String appName() { return appName; }

    // --- state ---
    private static volatile boolean running;
    private static long lastRepairAt;
    private static final long REPAIR_DEBOUNCE_MS = 10_000L;
    private static final long WATCHDOG_MS = 60_000L;
    private static final Handler H = new Handler(Looper.getMainLooper());

    /** True while Android has the accessibility service bound in this process. */
    public static boolean running() { return running; }

    private static SharedPreferences p(Context c) {
        return c.getSharedPreferences("kit", Context.MODE_PRIVATE);
    }

    public static boolean wanted(Context c) { return p(c).getBoolean("wanted", false); }

    private static void setWanted(Context c, boolean on) {
        p(c).edit().putBoolean("wanted", on).commit();
    }

    // --- hooks for the accessibility service ---
    public static void onServiceConnected(AccessibilityService s) {
        running = true;
        setWanted(s, true);
        DebugLog.add(s, "service connected");
        KeepAliveService.start(s);
    }

    /** Only called when Android unbinds cleanly: the user switched the service off. */
    public static void onServiceUnbind(AccessibilityService s) {
        running = false;
        setWanted(s, false);
        DebugLog.add(s, "service switched off (unbind); will not re-arm");
    }

    public static void onServiceDestroyed(AccessibilityService s) {
        running = false;
        DebugLog.add(s, "service destroyed");
    }

    // --- checks ---
    public static String serviceId(Context c) {
        return new ComponentName(c, serviceClass).flattenToString();
    }

    private static String enabledList(Context c) {
        String s = Settings.Secure.getString(c.getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        return s == null ? "" : s;
    }

    public static boolean listedInSettings(Context c) {
        String id = serviceId(c);
        String shortId = c.getPackageName() + "/" + serviceClass.getName().replace(c.getPackageName(), "");
        for (String e : enabledList(c).split(":")) {
            if (e.equalsIgnoreCase(id) || e.equalsIgnoreCase(shortId)) return true;
        }
        return false;
    }

    public static boolean canWriteSecure(Context c) {
        return c.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS)
                == PackageManager.PERMISSION_GRANTED;
    }

    public static boolean batteryExempt(Context c) {
        return c.getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(c.getPackageName());
    }

    public static boolean notificationsOn(Context c) {
        return c.getSystemService(NotificationManager.class).areNotificationsEnabled();
    }

    public static String grantCommand(Context c) {
        return "adb shell pm grant " + c.getPackageName() + " android.permission.WRITE_SECURE_SETTINGS";
    }

    // --- repair ---
    /**
     * If the service should be on but isn't bound, remove and re-add its entry so
     * Android binds it. Main thread or any thread; work is posted to the main thread.
     */
    public static void repairIfNeeded(Context ctx, String reason) {
        Context c = ctx.getApplicationContext();
        H.post(() -> {
            if (running) return;
            boolean listed = listedInSettings(c);
            if (!wanted(c) && !listed) return;     // user never enabled it, or switched it off
            if (!canWriteSecure(c)) {
                DebugLog.add(c, "service not running (" + reason + "); can't re-arm without WRITE_SECURE_SETTINGS");
                return;
            }
            long now = SystemClock.elapsedRealtime();
            if (now - lastRepairAt < REPAIR_DEBOUNCE_MS) return;
            lastRepairAt = now;
            String id = serviceId(c);
            List<String> others = new ArrayList<>();
            for (String e : enabledList(c).split(":")) {
                if (!e.isEmpty() && !e.equalsIgnoreCase(id)) others.add(e);
            }
            try {
                putList(c, String.join(":", others));
                H.postDelayed(() -> {
                    List<String> all = new ArrayList<>(others);
                    all.add(id);
                    putList(c, String.join(":", all));
                    Settings.Secure.putInt(c.getContentResolver(), Settings.Secure.ACCESSIBILITY_ENABLED, 1);
                }, 400);
                DebugLog.add(c, "re-armed service (" + reason + (listed ? ", was listed but not bound)" : ", was removed)"));
            } catch (SecurityException e) {
                DebugLog.add(c, "re-arm failed: " + e);
            }
        });
    }

    private static void putList(Context c, String v) {
        Settings.Secure.putString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, v);
    }

    // --- watchdog alarm ---
    static void scheduleWatchdog(Context c) {
        Intent i = new Intent(c, KitReceiver.class).setAction(KitReceiver.ACTION_WATCHDOG);
        PendingIntent pi = PendingIntent.getBroadcast(c, 7, i,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        c.getSystemService(AlarmManager.class).setRepeating(AlarmManager.ELAPSED_REALTIME_WAKEUP,
                SystemClock.elapsedRealtime() + WATCHDOG_MS, WATCHDOG_MS, pi);
    }
}
