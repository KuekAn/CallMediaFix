package com.kuek.callmediafix.kit;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.graphics.Typeface;
import android.os.Bundle;
import android.widget.Button;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/** Debug log (newest first), opened from the app's menu. */
public class LogActivity extends Activity {
    private TextView log;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setTitle(Kit.appName + " log");
        int pad = KitUi.dp(this, 12);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);
        root.setFitsSystemWindows(true);

        LinearLayout row = new LinearLayout(this);
        row.addView(button("Refresh", this::refresh));
        row.addView(button("Copy", () -> {
            getSystemService(ClipboardManager.class).setPrimaryClip(
                    ClipData.newPlainText(Kit.appName + " log", DebugLog.read(this, 5000)));
            Toast.makeText(this, "Log copied", Toast.LENGTH_SHORT).show();
        }));
        row.addView(button("Clear", () -> {
            DebugLog.clear(this);
            refresh();
        }));
        root.addView(row);

        log = new TextView(this);
        log.setTypeface(Typeface.MONOSPACE);
        log.setTextSize(12);
        log.setTextIsSelectable(true);
        HorizontalScrollView h = new HorizontalScrollView(this);
        h.addView(log);
        ScrollView v = new ScrollView(this);
        v.addView(h);
        root.addView(v, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    private void refresh() {
        log.setText(DebugLog.read(this, 1000));
    }

    private Button button(String text, Runnable r) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setOnClickListener(v -> r.run());
        return b;
    }
}
