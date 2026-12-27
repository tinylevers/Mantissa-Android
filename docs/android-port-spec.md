# Mantissa Android Port Specification

This document defines the phased roadmap for porting iOS `Mantissa` ([tinylevers/Mantissa](https://github.com/tinylevers/Mantissa)) to native Android (`Kotlin + Jetpack Compose`) inside `Mantissa-Android`.

## Milestones

### M1-0: Project Skeleton & Test Harness Wiring
- Scaffold Android Gradle project (`android create empty-activity` or clean Gradle Kotlin DSL with AGP 9 / Compose BOM / Kotlin 2.x).
- Configure two modules:
  - `:core` (`kotlin("jvm")`, JUnit 5, `docs/reference-vectors/*.json` copied/wired into `core/src/test/resources/`).
  - `:app` (`com.android.application`, `applicationId = "dev.kosuke.mantissa"`, `namespace = "dev.kosuke.mantissa"`, `minSdk = 26`, `targetSdk = 36`, `compileSdk = 36`, Jetpack Compose + Material 3, depends on `:core`).
- Verify `./gradlew :core:test` and `./gradlew :app:assembleDebug` succeed on JDK 21.

### M1-1: Numeric Foundation (`:core`)
Port from [`Sources/MantissaCore/`](https://github.com/tinylevers/Mantissa/tree/main/Sources/MantissaCore):
- `MathError.kt` (typed error hierarchy: `DivisionByZero`, `Domain`, `Overflow`, `NotNumeric`)
- `BigInt.kt` + `BigIntMath.kt` (backed by `java.math.BigInteger`, truncating division matching Swift `Int`/`BigInt`, floor division, `isqrt`, decimal digit count)
- `Rational.kt` (canonical reduced fractions, exact decimal literal parser)
- `BigDecimal.kt` (`significand * 10^exponent`, exact `+ - *`, rounded division/sqrt/intPow, half-away-from-zero)
- `FixedPoint.kt` & `BigDecimalFunctions.kt` (`pi`, `e`, `exp`, `ln`, `log`, `power`, trig, inverse trig, hyperbolic with 15 guard digits + cancellation handling)
- `NumberTheory.kt` (trial-division factoring, factorial, `nCr`, `nPr`, exact log)
- `ComplexDecimal.kt`, `SpecialDouble.kt`, `SpecialFunctions.kt` (`erf`, `erfc`, `probit`, `gamma`, `gammainc`, `gammaincinv`, `betainc`, `betaincinv`)
- **Acceptance Gate**: 100% exact pass on `integer-vectors.json`, `rational-vectors.json`, and `decimal-vectors.json` (15, 50, 100 digits exact last digit).

### M1-2: Syntax, Canonical Expressions & Calculator (`:core`)
Port:
- `Syntax.kt`, `Lexer.kt`, `Parser.kt` (including full-width Japanese characters, implicit multiplication, `%`, `°`, `!`)
- `Expr.kt`, `ExprBuild.kt`, `ExprFunctions.kt`, `ExprApproximation.kt`, `ExprComplexApproximation.kt`, `ExprDescription.kt`, `ExprPresentation.kt`
- `Builder.kt`, `BuilderFunctions.kt`, `Calculator.kt`
- **Acceptance Gate**: Ported `ParserTests`, `ExprTests`, `ComplexTests`, and property tests pass 100%.

### M1-3: Algebra, Calculus, Matrix & Statistics (`:core`)
Split into three focused sub-phases:
- **M1-3a (`algebra/`)**: `Atoms`, `Expand`, `Polynomial`, `RationalPolynomial`, `PolynomialRoots`, `NumericRoots`, `Factor`, `MultiPolynomial` (+ GCD/Factor with work budget), `UnivariateFactoring`, `TrigonometricReduction`, `TrigonometricSimplify`, `PeriodicInequalities`, `Solver`, `SystemSolver`, `InequalitySolver`, `TranscendentalSolver` (abs, exp, log, radical, trig, numeric), `CalculatorSolve`.
- **M1-3b (`calculus/`)**: `Differentiation`, `Integration` (verified by differentiation), `Limits`, `Series`, `GaussianIntegrals`, `QuadraticRadicals`, `Simplify`, `Calculus`.
- **M1-3c (`matrix/` & `statistics/`)**: `Matrix` (up to 10x10 exact / 200x10 data), arithmetic, elimination/det/inv/rank/rref, vectors, eigen, `Worksheet`, `DataSet`, `PairedData`, `Regression`, `Report`, `Distributions`.
- **Acceptance Gate**: Ported unit suites + 100% exact pass on `statistics-vectors.json`.

### M1-4: Math Editor Model & Plot Engine (`:core`)
Port:
- `editor/`: `MathNode`, `MathEditor`, `MathEditorMatrix`, `MathNodeText`, `MathNodePlainText`, `SyntaxLayout`, `Typesetter`
- `plot/`: `DoubleCompiler`, `PlotFunction`, `PlotRelation`, `PlotContours`, `PlotViewport`, `PlotAnalysis`
- **Acceptance Gate**: Editor interaction tests, plot contour/root/extrema tests, and `RandomInputTests` fuzzing gate.

### M1-5: Jetpack Compose UI, Localization & Accessibility (`:app`)
Build native Android UI following iOS feature parity ([`docs/`](https://github.com/tinylevers/Mantissa/tree/main/docs): `screen-design.md`, `ipad-design.md`, `accessibility.md`, `statistics.md`):
- `MathView` (Compose Canvas typesetting of `MathNode` tree with cursor and selection)
- `GraphView` (Compose Canvas pan/pinch zoom, curve/contour drawing, tappable roots/extrema/intersections)
- Maths Keyboard (7 pages: Basic, Functions, Trig, Calculus, Matrix, Statistics, Probability; 3 modes: Standard, Matrix, Stat; long-press slide alternatives)
- Result & Solutions display (exact answer with its decimal below, expanded/factored forms, regression/statistics reports)
- History (on-device persistence, search/save/clear)
- Settings (angle unit, significant digits, keyboard mode, in-app language EN/JA)
- Responsive layouts (`WindowSizeClass`: phone single-column vs tablet split keys + side-by-side graph/history)
- TalkBack spoken math descriptions (`SpokenMath` EN/JA) and semantics audit
- **Acceptance Gate**: `compose-preview` visual & component-tree check + AVD (`medium_phone`) smoke & layout audit via `android-device-hub` / `android layout` / `android screen`.
