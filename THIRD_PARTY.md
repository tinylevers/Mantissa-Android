# Third-party material

Mantissa's own code is licensed under GPL-3.0 (`LICENSE`, Copyright (c) 2026 Kosuke Satake).

## Core engine (`:core`)

The calculation engine is written in Kotlin using only the Kotlin and Java standard libraries (including `java.math.BigInteger` as the backing integer representation inside `BigInt`). No third-party math library is bundled.

## Android app (`:app`)

Everything on the release runtime classpath, as listed by
`./gradlew :app:dependencies --configuration releaseRuntimeClasspath`. All of it is under the Apache License 2.0,
whose text ships inside the app (`app/src/main/res/raw/license_apache2.txt`) and can be read from the
third-party licences screen. Version entries named `*-bom` are version lists, not code.

| Group | Artifacts | Version | Licence |
|---|---|---|---|
| `androidx.activity` | `activity-compose`, `activity-ktx`, `activity` | `1.13.0` | Apache-2.0 |
| `androidx.annotation` | `annotation-experimental` | `1.4.1` | Apache-2.0 |
| `androidx.annotation` | `annotation-jvm`, `annotation` | `1.9.1` | Apache-2.0 |
| `androidx.appcompat` | `appcompat-resources`, `appcompat` | `1.7.1` | Apache-2.0 |
| `androidx.arch.core` | `core-common`, `core-runtime` | `2.2.0` | Apache-2.0 |
| `androidx.autofill` | `autofill` | `1.0.0` | Apache-2.0 |
| `androidx.collection` | `collection-jvm`, `collection-ktx`, `collection` | `1.5.0` | Apache-2.0 |
| `androidx.compose.animation` | `animation-android`, `animation-core-android`, `animation-core`, `animation` | `1.10.6` | Apache-2.0 |
| `androidx.compose.foundation` | `foundation-android`, `foundation-layout-android`, `foundation-layout`, `foundation` | `1.10.6` | Apache-2.0 |
| `androidx.compose.material3` | `material3-android`, `material3` | `1.4.0` | Apache-2.0 |
| `androidx.compose.material` | `material-ripple-android`, `material-ripple` | `1.10.6` | Apache-2.0 |
| `androidx.compose.runtime` | `runtime-android`, `runtime-annotation-android`, `runtime-annotation`, `runtime-retain-android`, `runtime-retain`, `runtime-saveable-android`, `runtime-saveable`, `runtime` | `1.10.6` | Apache-2.0 |
| `androidx.compose.ui` | `ui-android`, `ui-geometry-android`, `ui-geometry`, `ui-graphics-android`, `ui-graphics`, `ui-text-android`, `ui-text`, `ui-tooling-preview-android`, `ui-tooling-preview`, `ui-unit-android`, `ui-unit`, `ui-util-android`, `ui-util`, `ui` | `1.10.6` | Apache-2.0 |
| `androidx.compose` | `compose-bom` | `2026.03.01` | Apache-2.0 |
| `androidx.concurrent` | `concurrent-futures` | `1.1.0` | Apache-2.0 |
| `androidx.core` | `core-ktx`, `core` | `1.18.0` | Apache-2.0 |
| `androidx.core` | `core-viewtree` | `1.0.0` | Apache-2.0 |
| `androidx.cursoradapter` | `cursoradapter` | `1.0.0` | Apache-2.0 |
| `androidx.customview` | `customview-poolingcontainer`, `customview` | `1.0.0` | Apache-2.0 |
| `androidx.documentfile` | `documentfile` | `1.0.0` | Apache-2.0 |
| `androidx.drawerlayout` | `drawerlayout` | `1.0.0` | Apache-2.0 |
| `androidx.dynamicanimation` | `dynamicanimation` | `1.0.0` | Apache-2.0 |
| `androidx.emoji2` | `emoji2-views-helper`, `emoji2` | `1.4.0` | Apache-2.0 |
| `androidx.fragment` | `fragment` | `1.5.4` | Apache-2.0 |
| `androidx.graphics` | `graphics-path` | `1.0.1` | Apache-2.0 |
| `androidx.interpolator` | `interpolator` | `1.0.0` | Apache-2.0 |
| `androidx.legacy` | `legacy-support-core-utils` | `1.0.0` | Apache-2.0 |
| `androidx.lifecycle` | `lifecycle-common-java8`, `lifecycle-common-jvm`, `lifecycle-common`, `lifecycle-livedata-core-ktx`, `lifecycle-livedata-core`, `lifecycle-livedata`, `lifecycle-process`, `lifecycle-runtime-android`, `lifecycle-runtime-compose-android`, `lifecycle-runtime-compose`, `lifecycle-runtime-ktx-android`, `lifecycle-runtime-ktx`, `lifecycle-runtime`, `lifecycle-viewmodel-android`, `lifecycle-viewmodel-ktx`, `lifecycle-viewmodel-savedstate-android`, `lifecycle-viewmodel-savedstate`, `lifecycle-viewmodel` | `2.10.0` | Apache-2.0 |
| `androidx.loader` | `loader` | `1.0.0` | Apache-2.0 |
| `androidx.localbroadcastmanager` | `localbroadcastmanager` | `1.0.0` | Apache-2.0 |
| `androidx.navigationevent` | `navigationevent-android`, `navigationevent-compose-android`, `navigationevent-compose`, `navigationevent` | `1.0.0` | Apache-2.0 |
| `androidx.print` | `print` | `1.0.0` | Apache-2.0 |
| `androidx.profileinstaller` | `profileinstaller` | `1.4.0` | Apache-2.0 |
| `androidx.resourceinspection` | `resourceinspection-annotation` | `1.0.1` | Apache-2.0 |
| `androidx.savedstate` | `savedstate-android`, `savedstate-compose-android`, `savedstate-compose`, `savedstate-ktx`, `savedstate` | `1.4.0` | Apache-2.0 |
| `androidx.startup` | `startup-runtime` | `1.1.1` | Apache-2.0 |
| `androidx.tracing` | `tracing` | `1.2.0` | Apache-2.0 |
| `androidx.transition` | `transition` | `1.6.0` | Apache-2.0 |
| `androidx.vectordrawable` | `vectordrawable-animated`, `vectordrawable` | `1.1.0` | Apache-2.0 |
| `androidx.versionedparcelable` | `versionedparcelable` | `1.1.1` | Apache-2.0 |
| `androidx.viewpager` | `viewpager` | `1.0.0` | Apache-2.0 |
| `androidx.window` | `window-core-android`, `window-core`, `window` | `1.5.0` | Apache-2.0 |
| `com.google.guava` | `listenablefuture` | `1.0` | Apache-2.0 |
| `org.jetbrains.kotlin` | `kotlin-stdlib` | `2.3.20` | Apache-2.0 |
| `org.jetbrains.kotlinx` | `kotlinx-coroutines-android`, `kotlinx-coroutines-bom`, `kotlinx-coroutines-core-jvm`, `kotlinx-coroutines-core` | `1.10.2` | Apache-2.0 |
| `org.jetbrains.kotlinx` | `kotlinx-serialization-bom`, `kotlinx-serialization-core-jvm`, `kotlinx-serialization-core` | `1.7.3` | Apache-2.0 |
| `org.jetbrains` | `annotations` | `23.0.0` | Apache-2.0 |
| `org.jspecify` | `jspecify` | `1.0.0` | Apache-2.0 |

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
