# Mantissa (Android)

Native Android port (Kotlin + Jetpack Compose) of Mantissa, a free, fully offline scientific and graphing calculator with exact symbolic results, equation solving, calculus, matrices, statistics, and history.

Workspace rules live in `~/Developer/AGENTS.md`; this file adds project-specific rules.

## Reference

- **Canonical iOS reference**: [tinylevers/Mantissa](https://github.com/tinylevers/Mantissa).
- **iOS Baseline**: `v1.2.0` (`5136cb6` / tag `v1.2.0` `2cf42b3`, 2026-12-10, `MARKETING_VERSION: 1.2.0`, `CURRENT_PROJECT_VERSION: 36`).
- **Detailed port roadmap**: [`docs/android-port-spec.md`](docs/android-port-spec.md).

## Technical Context

- **Application ID / Namespace**: `dev.kosuke.mantissa`
- **Licence**: GPL-3.0 (`Copyright (c) 2026 Kosuke Satake`). No third-party math dependencies in `:core`.
- **Toolchain**: JDK 21, `android` CLI, Android SDK (API 36, Build-Tools 36.1.0).
- **Module architecture**:
  - `:core` — Pure Kotlin/JVM library (`org.jetbrains.kotlin.jvm`, zero Android SDK dependencies) containing the exact calculation engine (`dev.kosuke.mantissa.core.*`), editor tree model, and plot engine. Runs fast JUnit tests via `./gradlew :core:test`.
  - `:app` — Android Jetpack Compose + Material 3 application (`dev.kosuke.mantissa.*`) with custom Canvas `MathView` / `GraphView`, 7-page maths keyboard (3 modes: Standard, Matrices, Statistics & Probability), history, settings (angle unit, digits, in-app language EN/JA via per-app locale), TalkBack accessibility, and responsive tablet layout.
- **Core numeric design decisions**:
  - `BigInt`: Thin immutable value wrapper backed by JVM standard `java.math.BigInteger` (zero external dependencies, fast, truncating division semantics matching iOS `BigInt`). Must pass every case in `integer-vectors.json`.
  - `Rational`, `BigDecimal`, `FixedPoint`, `BigDecimalFunctions`, `ComplexDecimal`, `SpecialFunctions`: Follow the exact algorithms and guard-digit discipline in [`docs/design.md`](https://github.com/tinylevers/Mantissa/blob/main/docs/design.md). Must match `rational-vectors.json`, `decimal-vectors.json` (exact last digit at 15, 50, 100 significant digits), and `statistics-vectors.json`.
  - `Double` is used only in `plot/` and as initial Newton guesses in `SpecialDouble` — never for exact results.
- **Localization**: English base (`values/strings.xml`) with maintained Japanese localization (`values-ja/strings.xml`), plus in-app language switcher (System default / English / 日本語) using `AppCompatDelegate.setApplicationLocales` / AndroidX per-app locales. Never hard-code user-visible strings.

## Commands

- Core unit & oracle tests: `./gradlew :core:test`
- Full debug build: `./gradlew :app:assembleDebug`
- Lint & static checks: `./gradlew :app:lintDebug`
- Launch on emulator: `android emulator start medium_phone` then `android run`

## Definition of Done

- All edge and error states (`divisionByZero`, `domain`, `overflow`, malformed input) return typed errors and never crash.
- Reference vector suites (`integer`, `rational`, `decimal`, `statistics`) pass 100% with exact last-digit parity.
- Random-input fuzzing (`RandomInputTests` equivalent) completes cleanly without hangs or uncaught exceptions (work budgets enforced on multivariate polynomials / factoring).
- UI verified in light & dark themes, English & Japanese, large font scales, and TalkBack semantics on an Android emulator (and tablet width).
- Never commit local home-directory absolute paths, personal emails, `.label.toml`, or build caches. Keep `push-guard` hook active.
