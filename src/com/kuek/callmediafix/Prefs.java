package com.kuek.callmediafix;

import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.service.quicksettings.TileService;

/** Boolean toggles (default on) plus the call-volume floor. */
final class Prefs {
    static final String KEYS = "redirect_keys";
    static final String HOLD = "hold_media_volume";
    static final String GUARD = "guard_call_volume";
    static final String FLOOR = "call_volume_floor";

    private Prefs() {}

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences("prefs", Context.MODE_PRIVATE);
    }

    static boolean get(Context c, String key) {
        return sp(c).getBoolean(key, true);
    }

    static void set(Context c, String key, boolean value) {
        if (get(c, key) == value) return;
        sp(c).edit().putBoolean(key, value).apply();
        changed(c);
    }

    static void toggle(Context c, String key) {
        set(c, key, !get(c, key));
    }

    /** 0 = off. Otherwise call volume is kept at least this high while media plays in a call. */
    static int floor(Context c) {
        return sp(c).getInt(FLOOR, 0);
    }

    static void setFloor(Context c, int v) {
        sp(c).edit().putInt(FLOOR, v).apply();
        KeyService s = KeyService.instance;
        if (s != null) s.enforceFloor("floor changed");
    }

    private static void changed(Context c) {
        TileService.requestListeningState(c, new ComponentName(c, KeysTile.class));
        TileService.requestListeningState(c, new ComponentName(c, HoldTile.class));
        TileService.requestListeningState(c, new ComponentName(c, GuardTile.class));
        KeyService s = KeyService.instance;
        com.kuek.callmediafix.kit.KeepAliveService.refresh(c);
    }
}
