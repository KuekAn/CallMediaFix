# Call Media Fix

An Android accessibility service that fixes media volume during VoIP and phone calls
(WhatsApp, Telegram and so on). It was built for an Honor tablet running Android 15 and needs Android 12 or newer.

## The problem

- During a call, the volume keys change **call** volume, not media volume.
- During a call, Android caps media (`STREAM_MUSIC`) at about the call
  (`STREAM_VOICE_CALL`) volume. If call volume is low, media is very quiet even at 15/15.
  Any volume press the system handles itself lowers call volume and makes media quieter.

## What it does

While a call is active (`MODE_IN_CALL` / `MODE_IN_COMMUNICATION`):

| Toggle | Effect |
|---|---|
| Volume keys to media | Volume keys change media volume while media is playing or played in the last 15 s |
| Hold media volume | If something else lowers media volume, it is restored |
| Guard call volume | If call volume is lowered while media plays, it is restored |
| Minimum call volume | Optional floor for call volume while media plays (slider, off by default) |

Each toggle is available in the app, in Quick Settings tiles and as buttons on the ongoing notification.

The toggles are also buttons on the app's ongoing notification.

### Staying alive (1.2)

The service is kept running by the same keep-alive kit as the author's other tablet apps:

- a foreground service with a silent notification, so HONOR/Huawei power managers don't treat the app as empty and force-stop it;
- a 60 s check plus a watchdog alarm, and a restart on boot, on app update and whenever the process starts;
- self re-arm: after a force-stop Android leaves the service listed as enabled but never binds it again. With `WRITE_SECURE_SETTINGS` (granted once over adb) the app removes and re-adds its entry, which makes Android bind it. If you switch the service off yourself, it stays off.

The main screen has a **Keep running** section with a check for each of these, and shortcuts to battery optimisation, notification settings and Honor/Huawei **App launch**.

**Show log** (in the ⋮ menu) shows the app's debug log. HONOR builds drop app log lines from logcat, so the log is kept in the app's own storage.

## Install

1. Install the APK.
2. Open the app and tap **Open accessibility settings**, then turn the service on.
3. Optional but recommended, once over USB:
   `adb shell pm grant com.kuek.callmediafix android.permission.WRITE_SECURE_SETTINGS`
   so the app can restart its own service after the system kills it.
4. Under **Keep running**, turn off battery optimisation, and on Honor/Huawei set the app to
   *Manage manually* in **App launch** with all switches on.

## Build

No Gradle or Kotlin needed, only an Android SDK (any build-tools, platform 35 or newer) and JDK 17.
From Git Bash:

```bash
bash build.sh        # -> build/CallMediaFix-<version>.apk
```

The SDK is taken from `$ANDROID_HOME` (else `~/.androidtools/sdk`), the JDK from `$JAVA_HOME`
(else `~/.androidtools/jdk-*`). The script compiles resources with aapt2, Java with javac, dexes
with d8, then zipaligns and signs with a local keystore (`keystore/`, created on the first build
and not committed). The shared keep-alive/log code is in `src/com/kuek/callmediafix/kit/`.

## Notes

- The only key events the service reads are volume up/down. It reads no screen content.
- Media sounding "call-like" during a call is caused by the system's echo cancellation. It
  can't be switched off without root.
