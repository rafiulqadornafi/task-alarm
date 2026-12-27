# Task Alarm

An offline Android task alarm app. Save a task with a start date/time and an end date/time, and the alarm rings when the end time arrives, showing the task large on the screen.

## Features

- Add, edit, turn on/off, and remove tasks
- Any future start and end date and time
- Quick shortcuts: In 30 Minutes, In 1 Hour, Tomorrow, In 5 Days
- Custom alarm song from your phone or gallery, with a default tone fallback
- Full-screen ringing screen with Done, Snooze 5 Minutes, and Stop
- Tasks saved on the device in an SQLite database
- Alarms rescheduled after reboot
- Fully offline — the app has no internet permission
- Pure English interface

## Requirements

- Android 8.0 (API 26) or newer
- Notification, exact alarm, and full-screen permissions may need to be allowed in Android settings

## Build

The app is plain Java with no external libraries. `build.sh` builds the APK with the Android SDK build tools (aapt2, javac, d8, zipalign, apksigner). Point `ANDROID_HOME` at your Android SDK and run:

```sh
./build.sh
```

Signing uses a local debug keystore that is not included in this repository.

## Package

`com.taskalarm.offline` — version 1.3
