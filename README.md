# Mantissa (Android)

A free, fully offline scientific and graphing calculator for Android (Kotlin + Jetpack Compose) that gives exact answers, solves equations, and keeps calculation history on-device.

> **Status:** a native Android port of the engine and UI of the iOS app (`tinylevers/Mantissa`).
> **iOS Baseline**: `v1.2.0` (`5136cb6` / tag `v1.2.0` `2cf42b3`, 2026-12-10, `MARKETING_VERSION: 1.2.0`, `CURRENT_PROJECT_VERSION: 36`).

## Differences from the iOS app

The app follows the iOS baseline above, with the fixes of later iOS releases. What differs:

Features of iOS 1.3.0 that are not here yet:

- Saving into a folder chosen while calculating. A history backup from iOS 1.3.0 is imported, and its folders appear as lists.
- Undo and redo of the formula.
- Copying a formula or an answer as LaTeX.
- The line under the formula that names a function's arguments.

Differences that come from the platform:

- The graph has no audio graph, which is a feature of iOS's screen reader.
- Curves of a graph always differ by dashes as well as colour, because Android has no "Differentiate Without Colour" setting.
- On a tablet, History and Settings open as dialogs where the iPad shows popovers.
- Keyboard shortcuts use Ctrl where the iOS app uses Command.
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
