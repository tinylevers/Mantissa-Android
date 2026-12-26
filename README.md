# Mantissa (Android)

A free, fully offline scientific and graphing calculator for Android (Kotlin + Jetpack Compose) that gives exact answers, solves equations, and keeps calculation history on-device.

> **Status:** a native Android port of the engine and UI of the iOS app (`tinylevers/Mantissa`).
> **iOS Baseline**: `v1.2.0` (`5136cb6` / tag `v1.2.0` `2cf42b3`, 2026-12-10, `MARKETING_VERSION: 1.2.0`, `CURRENT_PROJECT_VERSION: 36`).

## Differences from the iOS app

- A history backup made by either app is imported by the other. The folders of iOS 1.3.0 appear as lists here.
- The graph shows points when tapped; it has no hold-and-drag trace and no audio graph.
- The history and settings take part in Android's own backup.

## Privacy

Mantissa performs every calculation locally on your device. It has no server, no account, no ads, and no analytics, and requests no network permission. See [`PRIVACY.md`](PRIVACY.md).

## Build and test

Requires JDK 21 and the Android SDK (`ANDROID_HOME`).

```bash
./gradlew :core:test              # Pure Kotlin/JVM engine unit & oracle vector tests
./gradlew :app:testDebugUnitTest  # Android app model, history, settings & accessibility tests
./gradlew :app:assembleDebug      # Debug APK build
./gradlew :app:lintDebug          # Android lint checks
```

## Licence

GPL-3.0, Copyright (c) 2026 Kosuke Satake ([`LICENSE`](LICENSE)). Third-party libraries and reference test vectors are documented in [`THIRD_PARTY.md`](THIRD_PARTY.md).

Built with AI assistance; design, review, and verification are by Kosuke Satake.
