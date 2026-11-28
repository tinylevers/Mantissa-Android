# Third-party material

Mantissa's own code is licensed under GPL-3.0 (`LICENSE`, Copyright (c) 2026 Kosuke Satake).

## Core engine (`:core`)

The calculation engine is written in Kotlin using only the Kotlin and Java standard libraries (including `java.math.BigInteger` as the backing integer representation inside `BigInt`). No third-party math library is bundled.

## Android app (`:app`)

| Component | Artifact | Version | Licence |
|---|---|---|---|
| Kotlin Standard Library | `org.jetbrains.kotlin:kotlin-stdlib` | `2.3.20` | Apache-2.0 |
| Kotlinx Coroutines Android | `org.jetbrains.kotlinx:kotlinx-coroutines-android` | `1.10.2` | Apache-2.0 |
| AndroidX Core KTX | `androidx.core:core-ktx` | `1.18.0` | Apache-2.0 |
| AndroidX AppCompat | `androidx.appcompat:appcompat` | `1.7.1` | Apache-2.0 |
| AndroidX Activity Compose | `androidx.activity:activity-compose` | `1.13.0` | Apache-2.0 |
| AndroidX Lifecycle Runtime KTX | `androidx.lifecycle:lifecycle-runtime-ktx` | `2.10.0` | Apache-2.0 |
| Jetpack Compose BOM | `androidx.compose:compose-bom` (`ui`, `ui-tooling-preview`, `material3`) | `2026.03.01` | Apache-2.0 |

## Used to build and test, not shipped

| What | Where / Artifact | Version | Licence |
|---|---|---|---|
| Gradle Wrapper | `gradle/wrapper/` | `9.1.0` | Apache-2.0 |
| Android Gradle Plugin | `com.android.application` | `9.0.1` | Apache-2.0 |
| Kotlin Gradle Plugins | `org.jetbrains.kotlin.jvm`, `org.jetbrains.kotlin.plugin.compose` | `2.3.20` | Apache-2.0 |
| Jetpack Compose UI Tooling (debug only) | `androidx.compose.ui:ui-tooling` | via Compose BOM `2026.03.01` | Apache-2.0 |
| Kotlinx Coroutines Test | `org.jetbrains.kotlinx:kotlinx-coroutines-test` | `1.10.2` | Apache-2.0 |
| JUnit 5 (Jupiter & Platform Launcher) | `org.junit.jupiter:junit-jupiter`, `org.junit.platform:junit-platform-launcher` | `5.11.4` / `1.11.4` | EPL-2.0 |
| Reference test vectors (`integer`, `rational`, `decimal`, `statistics`) | `docs/reference-vectors/*.json` (copied from iOS `Mantissa`, generated via Python 3 stdlib) | — | PSF License (numerical outputs only) |
