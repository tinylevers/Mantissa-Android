# Mantissa (Android)

A free, fully offline scientific and graphing calculator for Android (Kotlin + Jetpack Compose) that gives exact answers, solves equations, and keeps calculation history on-device.

> **Status:** a native Android port of the engine and UI of the iOS app (`tinylevers/Mantissa`).
> **iOS Baseline**: `v1.2.0` (`5136cb6` / tag `v1.2.0` `2cf42b3`, 2026-12-10, `MARKETING_VERSION: 1.2.0`, `CURRENT_PROJECT_VERSION: 36`).

## Install

Needs Android 8.0 or later.

1. From the [latest release](https://github.com/tinylevers/Mantissa-Android/releases/latest), download `Mantissa-<version>.apk` and `Mantissa-<version>.apk.sha256`.
2. To check the download, run this in the folder that holds both files (on Linux, `sha256sum -c`):

   ```bash
   shasum -a 256 -c Mantissa-<version>.apk.sha256
   ```

3. Open the APK on the phone. The first time, Android asks you to allow the browser or file manager to install unknown apps.
4. To update, install the newer APK over the old one. History and settings stay.

The app has been tried on an Android emulator, not yet on a physical device.

## Differences from the iOS app

The app follows the iOS baseline above, with the fixes of later iOS releases. What differs:

Features of iOS 1.3.0 that are not here yet:

- Saving into a folder chosen while calculating. A history backup from iOS 1.3.0 is imported, and its folders appear as lists.
- Undo and redo of the formula.
- Copying a formula or an answer as LaTeX.
- The line under the formula that names a function's arguments.

Answers that differ because a fault has been fixed here and not yet in the iOS app:

- A root where the curve only touches the axis is found: `e^x = x + 1` gives 0, `ln(x) = x - 1` gives 1 and `ln(x/π) = x/π - 1` gives ≈ 3.1415927.
- A curve that only comes close to the axis is given no root (`e^(-1/x) = 0`). Where an equation has a root whose value is too small to work out, it is reported as not supported.
- Graphs and roots with large exponents are not lost: `exp(1000(x-1)) = x/7` gives both its roots, and `10^(400(x-1))` is drawn.
- A root next to 0 has its own digits (`x + x^3 + sin(x) = 10^(-100)` gives ≈ 5×10⁻¹⁰¹), or the equation is reported as not supported.
- Equations whose solutions lie beside every pole of the gamma function, such as `gamma(x) = 1`, are reported as not supported instead of listing only some.
- The graph of `1/gamma(x)` marks all its zeros.
- No root or turn is marked where a graph is zero over a stretch or too small to hold: near the root of `(x+1)^300`, beside 0 in `e^(-1/x)` or on a step of `floor x`.
- A determinant of up to 6 rows with roots or constants in it is a plain sum of products, not a nested fraction.
- Matrices and systems of equations with many different roots or constants, which would run for minutes or never end, are given up on: they are reported as too large or as not supported.
- An exact answer too large to write out (such as the roots of some systems with many square roots) is shown as a decimal only, or reported as too large where it has no decimal.

Differences that come from the platform:

- The graph has no audio graph, which is a feature of iOS's screen reader.
- Curves of a graph always differ by dashes as well as colour, because Android has no "Differentiate Without Colour" setting.
- On a tablet, History and Settings open as dialogs where the iPad shows popovers.
- Keyboard shortcuts use Ctrl where the iOS app uses Command.
- The cursor blinks in two steps, as Android's text fields do, instead of fading.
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
