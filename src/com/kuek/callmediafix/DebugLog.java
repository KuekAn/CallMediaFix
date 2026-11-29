package com.kuek.callmediafix;

import android.content.Context;
import android.util.Log;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * App-side log the app can show on screen. This Honor build drops normal
 * app log lines from logcat, so decisions are also kept in a small file.
 */
final class DebugLog {
    static final String TAG = "CallMediaFix";
    private static final long MAX_BYTES = 256 * 1024;
    private static final SimpleDateFormat FMT = new SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US);

    private DebugLog() {}

    private static File file(Context c) {
        return new File(c.getFilesDir(), "debug.log");
    }

    static synchronized void add(Context c, String msg) {
        Log.w(TAG, msg);
        File f = file(c);
        try {
            if (f.length() > MAX_BYTES) {
                // Keep the newer half.
                byte[] all = Files.readAllBytes(f.toPath());
                int start = all.length / 2;
                while (start < all.length && all[start] != '\n') start++;
                byte[] tail = java.util.Arrays.copyOfRange(all, Math.min(start + 1, all.length), all.length);
                Files.write(f.toPath(), tail);
            }
            try (FileWriter w = new FileWriter(f, true)) {
                w.write(FMT.format(new Date()) + "  " + msg + "\n");
            }
        } catch (IOException e) {
            Log.w(TAG, "log write failed", e);
        }
    }

    /** Newest lines first. */
    static synchronized String read(Context c, int maxLines) {
        File f = file(c);
        if (!f.exists()) return "(empty)";
        try {
            String[] lines = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8).split("\n");
            StringBuilder sb = new StringBuilder();
            for (int i = lines.length - 1, n = 0; i >= 0 && n < maxLines; i--, n++) {
                sb.append(lines[i]).append('\n');
            }
            return sb.length() == 0 ? "(empty)" : sb.toString();
        } catch (IOException e) {
            return "read failed: " + e;
        }
    }

    static synchronized void clear(Context c) {
        file(c).delete();
    }
}
