# RallyRun TAS Android

A small Android WebView app for RallyRun test sessions. It opens `https://rallyrun.io/` and injects `app/src/main/assets/driver.js`, which adds the touch-friendly TAS panel.

Build locally with JDK 17, Android SDK platform 35, and Gradle 8.9:

```sh
gradle --no-daemon assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`. The GitHub Actions workflow `RallyRun Android APK` builds and uploads the same APK as the `RallyRun-TAS-Android` artifact.

Keep RallyRun in the foreground while a sequence runs. Android may throttle timers in the background. The APK is an unpackaged test helper, not a Play Store release.
