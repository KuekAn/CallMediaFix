package com.kuek.callmediafix;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Typeface;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {
    private static final String HONOR_SM = "com.hihonor.systemmanager";

    private LinearLayout root;
    private TextView status;
    private TextView now;
    private TextView battery;
    private TextView floorLabel;
    private TextView logView;
    private Switch keys;
    private Switch hold;
    private Switch guard;
    private SeekBar floor;
    private int pad;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 0);
        pad = (int) (16 * getResources().getDisplayMetrics().density);

        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(root);
        setContentView(scroll);

        status = text("");
        status.setTypeface(Typeface.DEFAULT_BOLD);
        now = text("");
        button("Refresh", v -> refresh());

        header("Fixes");
        keys = toggle("Volume keys change media during a call", Prefs.KEYS);
        hold = toggle("Stop media volume dropping during a call", Prefs.HOLD);
        guard = toggle("Stop call volume being lowered while media plays", Prefs.GUARD);

        floorLabel = text("");
        floor = new SeekBar(this);
        AudioManager am = getSystemService(AudioManager.class);
        floor.setMax(am.getStreamMaxVolume(AudioManager.STREAM_VOICE_CALL));
        floor.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean user) {
                showFloor(p);
                if (user) Prefs.setFloor(MainActivity.this, p);
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        root.addView(floor);
        small("During a call Android caps media at about the call volume, so a low call volume "
                + "makes media quiet even at full media volume. The guard puts call volume back if it is "
                + "lowered while media plays; the minimum raises it to at least that level.");

        header("Keep the service running");
        battery = text("");
        button("Battery optimisation: allow unrestricted", v -> openBattery());
        button("Honor App launch (set Manage manually, all on)", v -> openAppLaunch());
        button("App info (battery, permissions)", v -> openAppInfo());
        button("Notification settings (keep status notification on)", v -> openNotifications());
        button("Accessibility: Call Media Fix", v -> openAccessibility());
        small("Also lock the app in Recents: open Recents, swipe down on the Call Media Fix card "
                + "(or tap its lock icon) so the cleanup button skips it.");

        header("Debug log (newest first)");
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.addView(smallButton("Refresh", v -> refreshLog()));
        row.addView(smallButton("Copy", v -> copyLog()));
        row.addView(smallButton("Clear", v -> { DebugLog.clear(this); refreshLog(); }));
        root.addView(row);
        logView = text("");
        logView.setTypeface(Typeface.MONOSPACE);
        logView.setTextSize(11);
        logView.setTextIsSelectable(true);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    private void refresh() {
        status.setText(KeyService.instance != null ? "Service: running"
                : "Service: OFF. Enable Call Media Fix in Accessibility.");
        AudioManager am = getSystemService(AudioManager.class);
        int mode = am.getMode();
        String m = mode == AudioManager.MODE_IN_CALL ? "phone call"
                : mode == AudioManager.MODE_IN_COMMUNICATION ? "VoIP call" : "no call (mode " + mode + ")";
        now.setText("Now: " + m + ", media " + am.getStreamVolume(AudioManager.STREAM_MUSIC) + "/"
                + am.getStreamMaxVolume(AudioManager.STREAM_MUSIC) + ", call vol "
                + am.getStreamVolume(AudioManager.STREAM_VOICE_CALL) + "/"
                + am.getStreamMaxVolume(AudioManager.STREAM_VOICE_CALL)
                + (am.isMusicActive() ? ", media playing" : ""));
        keys.setChecked(Prefs.get(this, Prefs.KEYS));
        hold.setChecked(Prefs.get(this, Prefs.HOLD));
        guard.setChecked(Prefs.get(this, Prefs.GUARD));
        int f = Prefs.floor(this);
        floor.setProgress(f);
        showFloor(f);
        PowerManager pm = getSystemService(PowerManager.class);
        battery.setText(pm.isIgnoringBatteryOptimizations(getPackageName())
                ? "Battery optimisation: off for this app (good)"
                : "Battery optimisation: ON for this app (may be killed)");
        refreshLog();
    }

    private void showFloor(int p) {
        floorLabel.setText("Minimum call volume while media plays: " + (p == 0 ? "off" : String.valueOf(p)));
    }

    private void refreshLog() {
        logView.setText(DebugLog.read(this, 300));
    }

    private void copyLog() {
        ClipboardManager cm = getSystemService(ClipboardManager.class);
        cm.setPrimaryClip(ClipData.newPlainText("Call Media Fix log", DebugLog.read(this, 2000)));
        Toast.makeText(this, "Log copied", Toast.LENGTH_SHORT).show();
    }

    // ---- settings shortcuts ----

    private boolean tryStart(Intent i) {
        try {
            startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            DebugLog.add(this, "settings intent failed: " + i + " " + e.getClass().getSimpleName());
            return false;
        }
    }

    private Uri pkgUri() {
        return Uri.parse("package:" + getPackageName());
    }

    private void openBattery() {
        PowerManager pm = getSystemService(PowerManager.class);
        if (!pm.isIgnoringBatteryOptimizations(getPackageName())
                && tryStart(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkgUri()))) return;
        if (tryStart(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))) return;
        openAppInfo();
    }

    private void openAppLaunch() {
        Intent[] tries = {
            new Intent().setComponent(new ComponentName(HONOR_SM,
                    HONOR_SM + ".startupmgr.ui.StartupNormalAppListActivity")),
            new Intent().setComponent(new ComponentName(HONOR_SM,
                    HONOR_SM + ".appcontrol.activity.StartupAppControlActivity")),
            new Intent("hihonor.intent.action.HSM_STARTUPAPP_MANAGER"),
            new Intent("hihonor.intent.action.POWER_MANAGER"),
        };
        for (Intent i : tries) {
            if (tryStart(i)) {
                Toast.makeText(this, "Find Call Media Fix, turn off auto-manage, enable all three",
                        Toast.LENGTH_LONG).show();
                return;
            }
        }
        Toast.makeText(this, "Honor App launch page not found, opening App info", Toast.LENGTH_SHORT).show();
        openAppInfo();
    }

    private void openAppInfo() {
        tryStart(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri()));
    }

    private void openNotifications() {
        if (!tryStart(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()))) openAppInfo();
    }

    private void openAccessibility() {
        Intent d = new Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS")
                .putExtra(Intent.EXTRA_COMPONENT_NAME,
                        new ComponentName(this, KeyService.class).flattenToString());
        if (!tryStart(d)) tryStart(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
    }

    // ---- view helpers ----

    private TextView text(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setPadding(0, pad / 4, 0, pad / 4);
        root.addView(t);
        return t;
    }

    private void small(String s) {
        TextView t = text(s);
        t.setTextSize(12);
        t.setAlpha(0.75f);
    }

    private void header(String s) {
        TextView t = text(s);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextSize(17);
        t.setPadding(0, pad, 0, pad / 4);
    }

    private void button(String s, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        root.addView(b);
    }

    private Button smallButton(String s, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        return b;
    }

    private Switch toggle(String s, String key) {
        Switch w = new Switch(this);
        w.setText(s);
        w.setPadding(0, pad / 4, 0, pad / 4);
        w.setOnCheckedChangeListener((v, on) -> Prefs.set(this, key, on));
        root.addView(w);
        return w;
    }
}
