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

The app also has:
- A debug log on the main screen. Some builds (Honor) drop app log lines from logcat, so the
  log is kept in the app's own storage.
- Shortcuts to the settings that stop the service being killed: battery optimisation,
  Honor "App launch", app info, notification settings and the app's accessibility page.

## Install

1. Install the APK from Releases.
2. Open the app and tap **Accessibility: Call Media Fix**, then turn the service on.
3. Under **Keep the service running**, allow unrestricted battery use. On Honor/Huawei, open
   **App launch** and set the app to *Manage manually* with all switches on.

## Build

No Gradle or Kotlin needed, only the Android SDK (build-tools 36.1.0, platform android-36)
and JDK 11 or newer. From Git Bash:

```bash
bash build.sh
```

The script compiles resources with aapt2, compiles Java with javac, dexes with d8, then
zipaligns and signs with a local keystore (`keystore/`, created the first time and not committed).
Edit `SDK` at the top of `build.sh` if your SDK lives elsewhere.

## Notes

- The only key events the service reads are volume up/down. It reads no screen content.
- Media sounding "call-like" during a call is caused by the system's echo cancellation. It
  can't be switched off without root.
