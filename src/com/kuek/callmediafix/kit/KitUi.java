package com.kuek.callmediafix.kit;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.provider.Settings;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/** The shared "Keep running" status section and the "Show log" menu item. */
public final class KitUi {
    private KitUi() { }

    private static final int MENU_LOG = 0x4b17;
    private static final String HONOR_SM = "com.hihonor.systemmanager";

    // --- menu ---
    public static void addMenu(Menu m) {
        m.add(Menu.NONE, MENU_LOG, 100, "Show log").setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER);
    }

    /** @return true if handled. */
    public static boolean onMenu(Activity a, MenuItem item) {
        if (item.getItemId() != MENU_LOG) return false;
        a.startActivity(new Intent(a, LogActivity.class));
        return true;
    }

    // --- "Keep running" section ---
    /** A section whose refresh() re-reads every check. */
    public static final class Section {
        final Activity a;
        final TextView service, repair, battery, notif;
        final Button batteryBtn, notifBtn, serviceBtn;

        Section(Activity a, LinearLayout root) {
            this.a = a;
            root.addView(header(a, "Keep running"));
            service = line(a, root);
            serviceBtn = button(a, root, "Open accessibility settings", () -> openAccessibility(a));
            repair = line(a, root);
            battery = line(a, root);
            batteryBtn = button(a, root, "Turn off battery optimisation", () -> openBattery(a));
            notif = line(a, root);
            notifBtn = button(a, root, "Notification settings", () -> openNotifications(a));
            TextView launch = line(a, root);
            launch.setText("•  Honor/Huawei App launch: set this app to \"Manage manually\" "
                    + "with Auto-launch, Secondary launch and Run in background all on.");
            button(a, root, "Open App launch", () -> openAppLaunch(a));
            TextView recents = line(a, root);
            recents.setText("•  If the app shows in Recents, lock its card (swipe it down or tap its "
                    + "lock icon) so the clear-all button skips it.");
            recents.setAlpha(0.75f);
        }

        public void refresh() {
            boolean run = Kit.running();
            set(service, run, run ? "Service is running (Accessibility)"
                    : Kit.listedInSettings(a) || Kit.wanted(a)
                        ? "Service was stopped by the system" + (Kit.canWriteSecure(a) ? ", restarting it..." : "")
                        : "Service is off: turn it on in Accessibility");
            serviceBtn.setVisibility(run ? View.GONE : View.VISIBLE);
            boolean w = Kit.canWriteSecure(a);
            set(repair, w, w ? "Can restart the service by itself"
                    : "Can't restart the service by itself. Run once over USB:\n" + Kit.grantCommand(a));
            repair.setTextIsSelectable(!w);
            boolean b = Kit.batteryExempt(a);
            set(battery, b, b ? "Battery optimisation is off for this app" : "Battery optimisation is on");
            batteryBtn.setVisibility(b ? View.GONE : View.VISIBLE);
            boolean n = Kit.notificationsOn(a);
            set(notif, n, n ? "Notifications allowed (needed for the keep-alive notice)" : "Notifications are off");
            notifBtn.setVisibility(n ? View.GONE : View.VISIBLE);
            if (!run) Kit.repairIfNeeded(a, "app opened");
        }

        private static void set(TextView t, boolean ok, String s) {
            t.setText((ok ? "✓  " : "✗  ") + s);
            t.setTextColor(ok ? Color.rgb(76, 175, 80) : Color.rgb(229, 57, 53));
        }
    }

    public static Section addKeepRunning(Activity a, LinearLayout root) {
        return new Section(a, root);
    }

    // --- settings shortcuts ---
    private static boolean tryStart(Context c, Intent i) {
        try {
            c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            return false;
        }
    }

    private static Uri pkg(Context c) { return Uri.parse("package:" + c.getPackageName()); }

    public static void openAppInfo(Context c) {
        tryStart(c, new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg(c)));
    }

    public static void openBattery(Context c) {
        if (!Kit.batteryExempt(c)
                && tryStart(c, new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkg(c)))) return;
        if (!tryStart(c, new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))) openAppInfo(c);
    }

    public static void openNotifications(Context c) {
        if (!tryStart(c, new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, c.getPackageName()))) openAppInfo(c);
    }

    public static void openAccessibility(Context c) {
        Intent d = new Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS")
                .putExtra(Intent.EXTRA_COMPONENT_NAME, Kit.serviceId(c));
        if (!tryStart(c, d)) tryStart(c, new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
    }

    public static void openAppLaunch(Context c) {
        Intent[] tries = {
            new Intent().setComponent(new ComponentName(HONOR_SM,
                    HONOR_SM + ".startupmgr.ui.StartupNormalAppListActivity")),
            new Intent().setComponent(new ComponentName(HONOR_SM,
                    HONOR_SM + ".appcontrol.activity.StartupAppControlActivity")),
            new Intent("hihonor.intent.action.HSM_STARTUPAPP_MANAGER"),
            new Intent().setComponent(new ComponentName("com.huawei.systemmanager",
                    "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity")),
            new Intent("huawei.intent.action.HSM_STARTUPAPP_MANAGER"),
        };
        for (Intent i : tries) {
            if (tryStart(c, i)) {
                Toast.makeText(c, "Find " + Kit.appName + ", turn off auto-manage, enable all three",
                        Toast.LENGTH_LONG).show();
                return;
            }
        }
        Toast.makeText(c, "App launch page not found, opening App info", Toast.LENGTH_SHORT).show();
        openAppInfo(c);
    }

    // --- view helpers (also usable by the apps) ---
    public static int dp(Context c, int v) {
        return (int) (v * c.getResources().getDisplayMetrics().density);
    }

    public static TextView header(Context c, String s) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(18);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0, dp(c, 20), 0, dp(c, 6));
        return t;
    }

    private static TextView line(Context c, LinearLayout root) {
        TextView t = new TextView(c);
        t.setTextSize(15);
        t.setPadding(0, dp(c, 6), 0, dp(c, 2));
        root.addView(t);
        return t;
    }

    private static Button button(Context c, LinearLayout root, String s, Runnable r) {
        Button b = new Button(c);
        b.setText(s);
        b.setAllCaps(false);
        b.setOnClickListener(v -> r.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        root.addView(b, lp);
        return b;
    }
}
