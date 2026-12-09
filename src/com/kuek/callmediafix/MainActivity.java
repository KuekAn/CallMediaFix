package com.kuek.callmediafix;

import android.app.Activity;
import android.graphics.Typeface;
import android.media.AudioManager;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

import com.kuek.callmediafix.kit.KitUi;

public class MainActivity extends Activity {
    private LinearLayout root;
    private TextView now;
    private TextView floorLabel;
    private Switch keys;
    private Switch hold;
    private Switch guard;
    private SeekBar floor;
    private KitUi.Section keepRunning;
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

        keepRunning = KitUi.addKeepRunning(this, root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    @Override
    public boolean onCreateOptionsMenu(Menu m) {
        KitUi.addMenu(m);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        return KitUi.onMenu(this, item) || super.onOptionsItemSelected(item);
    }

    private void refresh() {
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
        keepRunning.refresh();
    }

    private void showFloor(int p) {
        floorLabel.setText("Minimum call volume while media plays: " + (p == 0 ? "off" : String.valueOf(p)));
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

    private Switch toggle(String s, String key) {
        Switch w = new Switch(this);
        w.setText(s);
        w.setPadding(0, pad / 4, 0, pad / 4);
        w.setOnCheckedChangeListener((v, on) -> Prefs.set(this, key, on));
        root.addView(w);
        return w;
    }
}
