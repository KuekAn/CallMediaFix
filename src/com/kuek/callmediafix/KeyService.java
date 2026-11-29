package com.kuek.callmediafix;

import android.accessibilityservice.AccessibilityService;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.drawable.Icon;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;

/**
 * During a call (MODE_IN_CALL / MODE_IN_COMMUNICATION):
 *  - volume keys change media volume while media is playing (or played in the last few seconds);
 *  - "hold": media volume is put back if something lowers it;
 *  - "guard": call volume is put back if it is lowered while media plays, and optionally kept
 *    at or above a floor. Android caps media during a call to roughly the call volume, so a low
 *    call volume makes media very quiet even at 15/15.
 */
public class KeyService extends AccessibilityService {
    static volatile KeyService instance;

    private static final String CH = "status";
    private static final int NOTIF_ID = 1;
    private static final long RECENT_MEDIA_MS = 15_000;
    private static final long SELF_MUSIC_MS = 500;
    private static final long SELF_VOICE_MS = 1_500;
    private static final long POLL_MS = 1_000;

    private AudioManager am;
    private final Handler h = new Handler(Looper.getMainLooper());

    private boolean inCallState;
    private int wantedMusic = -1;
    private int wantedVoice = -1;
    private long selfMusicUntil;
    private int lastVoiceSet = -1;
    private long lastVoiceSetAt;
    private long lastMediaAt;     // last time isMusicActive() was true during this call
    private long lastPassThroughAt;
    private final boolean[] consumedDown = new boolean[2];

    private final AudioManager.OnModeChangedListener modeListener = this::onMode;

    private final Runnable poll = new Runnable() {
        @Override public void run() {
            if (!inCallState) return;
            boolean was = recentMedia(now());
            if (am.isMusicActive()) {
                if (!was) log("media started playing (call vol " + voice() + ", media " + music() + ")");
                lastMediaAt = now();
                enforceFloor("media playing");
            }
            h.postDelayed(this, POLL_MS);
        }
    };

    private final BroadcastReceiver volReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (!inCall()) return;
            int type = i.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1);
            int val = i.getIntExtra("android.media.EXTRA_VOLUME_STREAM_VALUE", -1);
            int prev = i.getIntExtra("android.media.EXTRA_PREV_VOLUME_STREAM_VALUE", -1);
            if (val < 0 || val == prev) return;
            if (type == AudioManager.STREAM_MUSIC) onMusicChanged(val, prev);
            else if (type == AudioManager.STREAM_VOICE_CALL) onVoiceChanged(val, prev);
        }
    };

    private static long now() {
        return SystemClock.elapsedRealtime();
    }

    private void log(String s) {
        DebugLog.add(this, s);
    }

    private int music() { return am.getStreamVolume(AudioManager.STREAM_MUSIC); }
    private int voice() { return am.getStreamVolume(AudioManager.STREAM_VOICE_CALL); }

    boolean inCall() {
        if (am == null) return false;
        int m = am.getMode();
        return m == AudioManager.MODE_IN_CALL || m == AudioManager.MODE_IN_COMMUNICATION;
    }

    private boolean recentMedia(long t) {
        return lastMediaAt > 0 && t - lastMediaAt < RECENT_MEDIA_MS;
    }

    /** True if media is playing now or was during the last RECENT_MEDIA_MS (pauses, buffering, seeking). */
    private boolean mediaActive() {
        long t = now();
        if (am.isMusicActive()) {
            lastMediaAt = t;
            return true;
        }
        return recentMedia(t);
    }

    // ---- lifecycle ----

    @Override
    protected void onServiceConnected() {
        instance = this;
        am = getSystemService(AudioManager.class);
        am.addOnModeChangedListener(getMainExecutor(), modeListener);
        IntentFilter f = new IntentFilter("android.media.VOLUME_CHANGED_ACTION");
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(volReceiver, f, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(volReceiver, f);
        log("service connected, mode=" + am.getMode());
        if (inCall()) onCallStart();
        refreshNotification();
    }

    @Override
    public void onDestroy() {
        log("service destroyed");
        instance = null;
        h.removeCallbacks(poll);
        try { unregisterReceiver(volReceiver); } catch (RuntimeException ignored) {}
        if (am != null) am.removeOnModeChangedListener(modeListener);
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null) nm.cancel(NOTIF_ID);
        super.onDestroy();
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) {}
    @Override public void onInterrupt() {}

    private void onMode(int mode) {
        boolean c = inCall();
        log("mode=" + mode + " inCall=" + c);
        if (c && !inCallState) onCallStart();
        else if (!c && inCallState) onCallEnd();
        refreshNotification();
    }

    private void onCallStart() {
        inCallState = true;
        wantedMusic = music();
        wantedVoice = voice();
        lastMediaAt = am.isMusicActive() ? now() : 0;
        log("call start: media " + wantedMusic + ", call vol " + wantedVoice + ", floor " + Prefs.floor(this));
        h.removeCallbacks(poll);
        h.post(poll);
    }

    private void onCallEnd() {
        log("call end: media " + music() + ", call vol " + voice());
        inCallState = false;
        wantedMusic = -1;
        wantedVoice = -1;
        lastMediaAt = 0;
        h.removeCallbacks(poll);
    }

    // ---- keys ----

    @Override
    protected boolean onKeyEvent(KeyEvent e) {
        int code = e.getKeyCode();
        int idx;
        int dir;
        if (code == KeyEvent.KEYCODE_VOLUME_UP) { idx = 0; dir = AudioManager.ADJUST_RAISE; }
        else if (code == KeyEvent.KEYCODE_VOLUME_DOWN) { idx = 1; dir = AudioManager.ADJUST_LOWER; }
        else return false;

        if (e.getAction() == KeyEvent.ACTION_UP) {
            boolean c = consumedDown[idx];
            consumedDown[idx] = false;
            return c;
        }
        if (e.getAction() != KeyEvent.ACTION_DOWN || am == null) return false;

        String name = idx == 0 ? "UP" : "DOWN";
        int rep = e.getRepeatCount();
        boolean call = inCall();
        boolean keysOn = Prefs.get(this, Prefs.KEYS);
        boolean playing = am.isMusicActive();
        if (playing) lastMediaAt = now();
        boolean media = playing || recentMedia(now());
        boolean redirect = call && keysOn && media;

        if (!redirect) {
            consumedDown[idx] = false;
            if (call) {
                lastPassThroughAt = now();
                if (rep == 0) {
                    log("key " + name + " -> system (call vol " + voice() + "): keysOn=" + keysOn
                            + " playing=" + playing + " recent=" + recentMedia(now()));
                }
            }
            return false;
        }

        selfMusicUntil = now() + SELF_MUSIC_MS;
        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, AudioManager.FLAG_SHOW_UI);
        wantedMusic = music();
        consumedDown[idx] = true;
        if (rep == 0 || rep % 10 == 0) {
            log("key " + name + (rep > 0 ? " (held " + rep + ")" : "") + " -> media " + wantedMusic
                    + (playing ? "" : " [paused <15s]") + ", call vol " + voice());
        }
        return true;
    }

    // ---- volume changes ----

    private void onMusicChanged(int val, int prev) {
        if (now() < selfMusicUntil) return;
        if (Prefs.get(this, Prefs.HOLD) && wantedMusic >= 0 && val < wantedMusic) {
            log("media " + prev + " -> " + val + " by something else, restoring " + wantedMusic);
            setMusic(wantedMusic);
        } else {
            log("media " + prev + " -> " + val + " (accepted)");
            wantedMusic = val;
        }
    }

    private void onVoiceChanged(int val, int prev) {
        long t = now();
        if (val == lastVoiceSet && t - lastVoiceSetAt < SELF_VOICE_MS) return;
        boolean guard = Prefs.get(this, Prefs.GUARD);
        boolean media = mediaActive();
        long sinceKey = lastPassThroughAt == 0 ? -1 : t - lastPassThroughAt;
        String src = sinceKey >= 0 && sinceKey < 1000 ? "key seen by app " + sinceKey + "ms ago"
                : "no key seen by app";

        if (!guard || !media || val > prev) {
            log("call vol " + prev + " -> " + val + " (accepted; media=" + media + ", guard=" + guard + ", " + src + ")");
            wantedVoice = val;
            if (guard && media) enforceFloor("after call vol change");
            return;
        }
        // Lowered while media plays: this is what makes media quiet. Put it back.
        int base = wantedVoice >= 0 ? wantedVoice : prev;
        int target = Math.max(base, Prefs.floor(this));
        target = Math.min(target, am.getStreamMaxVolume(AudioManager.STREAM_VOICE_CALL));
        if (target > val) {
            log("call vol " + prev + " -> " + val + " while media plays (" + src + "), restoring " + target);
            setVoice(target);
        } else {
            wantedVoice = val;
        }
    }

    /** Raise call volume to the floor while media plays in a call. */
    void enforceFloor(String why) {
        if (!inCallState || am == null || !Prefs.get(this, Prefs.GUARD)) return;
        int f = Math.min(Prefs.floor(this), am.getStreamMaxVolume(AudioManager.STREAM_VOICE_CALL));
        if (f <= 0 || !mediaActive()) return;
        int cur = voice();
        if (cur < f) {
            log("call vol " + cur + " below floor " + f + " (" + why + "), raising");
            setVoice(f);
            wantedVoice = Math.max(wantedVoice, f);
        }
    }

    private void setMusic(int v) {
        selfMusicUntil = now() + SELF_MUSIC_MS;
        am.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0);
    }

    private void setVoice(int v) {
        lastVoiceSet = v;
        lastVoiceSetAt = now();
        am.setStreamVolume(AudioManager.STREAM_VOICE_CALL, v, 0);
    }

    // ---- notification ----

    private Notification.Action action(String key, String label) {
        boolean on = Prefs.get(this, key);
        Intent i = new Intent(this, ToggleReceiver.class).putExtra("key", key);
        PendingIntent pi = PendingIntent.getBroadcast(this, key.hashCode(), i,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Action.Builder(Icon.createWithResource(this, R.drawable.ic_tile),
                label + ": " + (on ? "ON" : "OFF"), pi).build();
    }

    void refreshNotification() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CH, "Status and toggles",
                NotificationManager.IMPORTANCE_LOW));
        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        boolean call = inCall();
        Notification n = new Notification.Builder(this, CH)
                .setSmallIcon(R.drawable.ic_tile)
                .setContentTitle(call ? "In call: media fixes active" : "Call Media Fix")
                .setContentText("Tap a button to toggle")
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(open)
                .addAction(action(Prefs.KEYS, "Keys to media"))
                .addAction(action(Prefs.HOLD, "Hold media"))
                .addAction(action(Prefs.GUARD, "Guard call"))
                .build();
        nm.notify(NOTIF_ID, n);
    }
}
