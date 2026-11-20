# Mantissa (Android)

A free, fully offline scientific and graphing calculator for Android (Kotlin + Jetpack Compose) that gives exact answers, solves equations, and keeps calculation history on-device.

> **Status: In development.** Porting the engine and UI from the iOS app (`kosuke-apps/Mantissa`) to native Android.

## Privacy

Mantissa performs every calculation locally on your device. It has no server, no account, no ads, and no analytics, and requests no network permission. See [`PRIVACY.md`](PRIVACY.md).

## Build and test

Requires JDK 21 and the Android SDK (`ANDROID_HOME`).

```bash
./gradlew :core:test          # Pure Kotlin/JVM engine unit & oracle vector tests
./gradlew :app:assembleDebug  # Debug APK build
```

## Licence

GPL-3.0, Copyright (c) 2026 Kosuke Satake ([`LICENSE`](LICENSE)). Third-party libraries and reference test vectors are documented in [`THIRD_PARTY.md`](THIRD_PARTY.md).

Built with AI assistance; design, review, and verification are by Kosuke Satake.
