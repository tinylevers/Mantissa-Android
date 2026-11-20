# Third-party material

Mantissa's own code is licensed under GPL-3.0 (`LICENSE`, Copyright (c) 2026 Kosuke Satake).

## Core engine (`:core`)

The calculation engine is written in Kotlin using only the Kotlin and Java standard libraries (including `java.math.BigInteger` as the backing integer representation inside `BigInt`). No third-party math library is bundled.

## Android app (`:app`)

Standard AndroidX, Jetpack Compose, and Material 3 libraries (Apache License 2.0) will be recorded here with exact versions as dependencies are added in Gradle.

## Used to build and test, not shipped

| What | Where | Licence |
|---|---|---|
| Reference test vectors (`integer`, `rational`, `decimal`, `statistics`) | `docs/reference-vectors/*.json` (copied from iOS `Mantissa` generated via Python 3 stdlib) | PSF License (numerical outputs only) |
| JUnit 5 / Kotlin Test | `:core` and `:app` test targets | EPL-2.0 / Apache-2.0 |
