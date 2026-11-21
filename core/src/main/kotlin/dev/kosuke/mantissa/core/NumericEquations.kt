package dev.kosuke.mantissa.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.acosh
import kotlin.math.asin
import kotlin.math.asinh
import kotlin.math.atan
import kotlin.math.atanh
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.cosh
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sinh
import kotlin.math.sqrt
import kotlin.math.tan
import kotlin.math.tanh

/** Numerical solver for transcendental equations without closed forms (`[-100, 100]` sampling + 60-digit Newton refinement). */
internal object NumericEquations {
    const val WINDOW: Double = 100.0
    private const val MAX_ROOTS: Int = 30
    private const val SAMPLES: Int = 8000

    fun solve(expression: Expr, variable: String): List<SolvedValue>? {
        val plotted = if (variable == "x") {
            expression
        } else {
            expression.substituting(variable, Expr.Symbol("x"))
        } ?: return null
        if (plotted.freeSymbols != setOf("x")) return null

        val f = DoubleExprCompiler.compile(plotted, variable = "x")
        val found = findRoots1D(f, xMin = -WINDOW, xMax = WINDOW, samples = SAMPLES)
        if (found.isEmpty() || found.size > MAX_ROOTS) return null

        val values = ArrayList<SolvedValue>()
        for (rootX in found) {
            val start = BigDecimal.parse(rootX.toString()) ?: continue
            val refined = refine(expression, variable, start = start) ?: continue
            val value = simpleFraction(refined, expression, variable)
                ?: SolvedValue(exact = null, approximation = ComplexDecimal(real = refined))
            if (TranscendentalSolver.verifies(value, expression, variable)) {
                values.add(value)
            }
        }
        return if (values.isEmpty()) null else EquationSolver.sortedAndDistinct(values)
    }

    private fun refine(expression: Expr, variable: String, start: BigDecimal): BigDecimal? {
        fun value(x: BigDecimal): BigDecimal? {
            val result = try {
                expression.approximation(precision = 60, values = mapOf(variable to x))
            } catch (_: MathException) {
                return null
            }
            val order = result.decimalOrder
            if (order != null && abs(order) > 1000) return null
            return result
        }

        var x = start
        repeat(10) {
            val f = value(x) ?: return null
            if (f.isZero) return x
            val step = BigDecimal(BigInt.ONE, -25) * maxOf(BigDecimal(1), x.magnitude)
            val f1 = value(x.adding(step, precision = 70)) ?: return x
            val slope = try {
                f1.adding(-f, precision = 70).dividedBy(step, precision = 60)
            } catch (_: MathException) {
                return x
            }
            if (slope.isZero) return x
            val change = try {
                f.dividedBy(slope, precision = 60)
            } catch (_: MathException) {
                return x
            }
            val next = x.adding(-change, precision = 70)
            if (next.adding(-x, precision = 70).magnitude <
                BigDecimal(BigInt.ONE, -45) * maxOf(BigDecimal(1), x.magnitude)
            ) {
                return next.roundedToSignificantDigits(50)
            }
            x = next
        }
        return x.roundedToSignificantDigits(50)
    }

    private fun simpleFraction(root: BigDecimal, expression: Expr, variable: String): SolvedValue? {
        for (denominator in 1..24) {
            val scaled = root * BigDecimal(denominator)
            val nearest = scaled.roundedToPlaces(0)
            if ((scaled - nearest).magnitude >= BigDecimal(BigInt.ONE, -25)) continue
            val exactRational = Rational(nearest.floor, BigInt(denominator))
            val exact = Expr.Number(exactRational)
            val candidate = SolvedValue(
                exact = exact,
                approximation = ComplexDecimal(real = BigDecimal.fromRational(exactRational, precision = 50)),
            )
            if (TranscendentalSolver.verifies(candidate, expression, variable)) return candidate
        }
        return null
    }

    // MARK: 1D Root Finder (sign-change bisection + touching-zero extrema golden-section search)

    private data class Sample(
        val x: Double,
        val y: Double,
    )

    private data class Extremum(
        val x: Double,
        val y: Double,
        val isMaximum: Boolean,
    )

    private fun findRoots1D(f: (Double) -> Double, xMin: Double, xMax: Double, samples: Int): List<Double> {
        val data = ArrayList<Sample>(samples)
        for (index in 0 until samples) {
            val x = xMin + (xMax - xMin) * index.toDouble() / (samples - 1).toDouble()
            data.add(Sample(x = x, y = f(x)))
        }
        val roots = rootsOf(f, data).toMutableList()
        for (extremum in extremaOf(f, data)) {
            if (abs(extremum.y) < 1e-9 && roots.none { abs(it - extremum.x) < 1e-6 }) {
                roots.add(extremum.x)
            }
        }
        roots.sort()
        return roots
    }

    private fun rootsOf(f: (Double) -> Double, data: List<Sample>): List<Double> {
        val roots = ArrayList<Double>()
        fun add(x: Double) {
            if (roots.none { abs(it - x) < 1e-9 * max(1.0, abs(x)) }) {
                roots.add(x)
            }
        }
        for (index in 0 until (data.size - 1)) {
            val p = data[index]
            val q = data[index + 1]
            if (!p.y.isFinite() || !q.y.isFinite()) continue
            if (p.y == 0.0) {
                add(p.x)
                continue
            }
            if (p.y * q.y >= 0.0) continue

            var low = p.x
            var high = q.x
            var lowValue = p.y
            for (step in 0 until 200) {
                val middle = (low + high) / 2.0
                val value = f(middle)
                if (!value.isFinite()) break
                if (value == 0.0) {
                    low = middle
                    high = middle
                    break
                }
                if ((value < 0.0) == (lowValue < 0.0)) {
                    low = middle
                    lowValue = value
                } else {
                    high = middle
                }
                if (high - low <= 1e-15 * max(1.0, abs(low))) break
            }
            val x = (low + high) / 2.0
            val y = f(x)
            if (y.isFinite() && abs(y) <= 1e-6 * max(abs(p.y), abs(q.y)) + 1e-9) {
                add(x)
            }
        }
        return roots
    }

    private fun extremaOf(f: (Double) -> Double, data: List<Sample>): List<Extremum> {
        val found = ArrayList<Extremum>()
        if (data.size < 3) return found
        var previousSign = 0.0
        var previousStart = 0
        for (index in 0 until (data.size - 1)) {
            val a = data[index]
            val b = data[index + 1]
            if (!a.y.isFinite() || !b.y.isFinite()) {
                previousSign = 0.0
                continue
            }
            val slope = b.y - a.y
            if (slope == 0.0) continue
            val sign = if (slope > 0.0) 1.0 else -1.0
            val prevSign = previousSign
            val prevStart = previousStart
            previousSign = sign
            previousStart = index
            if (prevSign == 0.0 || sign == prevSign) continue

            val isMaximum = prevSign > 0.0
            val low = data[prevStart].x
            val high = b.x
            val x = goldenSection(f, a = low, b = high, maximizing = isMaximum)
            val y = f(x)
            if (!y.isFinite() || abs(y) >= 1e12) continue
            val step = (high - low) * 1e-4
            val left = f(x - step)
            val right = f(x + step)
            val tolerance = 1e-3 * max(1.0, abs(y))
            if (!left.isFinite() || !right.isFinite() || abs(left - y) > tolerance || abs(right - y) > tolerance) {
                continue
            }
            if (found.any { abs(it.x - x) < 1e-7 * max(1.0, abs(x)) }) continue
            found.add(Extremum(x = x, y = y, isMaximum = isMaximum))
        }
        return found
    }

    private fun goldenSection(f: (Double) -> Double, a: Double, b: Double, maximizing: Boolean): Double {
        val ratio = (sqrt(5.0) - 1.0) / 2.0
        var low = a
        var high = b
        val sign = if (maximizing) -1.0 else 1.0
        var c = high - ratio * (high - low)
        var d = low + ratio * (high - low)
        var fc = sign * f(c)
        var fd = sign * f(d)
        for (step in 0 until 200) {
            if (high - low <= 1e-14 * max(1.0, abs(low))) break
            if (fc < fd) {
                high = d
                d = c
                fd = fc
                c = high - ratio * (high - low)
                fc = sign * f(c)
            } else {
                low = c
                c = d
                fc = fd
                d = low + ratio * (high - low)
                fd = sign * f(d)
            }
        }
        return (low + high) / 2.0
    }
}

private object DoubleExprCompiler {
    fun compile(expression: Expr, variable: String = "x"): (Double) -> Double {
        return when (expression) {
            is Expr.Number -> {
                val number = BigDecimal.fromRational(expression.value, precision = 20).doubleValue
                return { _ -> number }
            }
            is Expr.Constant -> {
                val number = when (expression.constant) {
                    MathConstant.Pi -> Math.PI
                    MathConstant.E -> Math.E
                    MathConstant.Infinity -> Double.POSITIVE_INFINITY
                    MathConstant.I -> Double.NaN
                }
                return { _ -> number }
            }
            is Expr.Symbol -> {
                if (expression.name == variable) {
                    return { x -> x }
                } else {
                    return { _ -> Double.NaN }
                }
            }
            is Expr.Sum -> {
                val parts = expression.terms.map { compile(it, variable) }
                return { x ->
                    var total = 0.0
                    for (part in parts) total += part(x)
                    total
                }
            }
            is Expr.Product -> {
                val parts = expression.factors.map { compile(it, variable) }
                return { x ->
                    var result = 1.0
                    for (part in parts) result *= part(x)
                    result
                }
            }
            is Expr.Power -> compilePower(compile(expression.base, variable), expression.exponent, variable)
            is Expr.Function -> {
                val compiled = expression.arguments.map { compile(it, variable) }
                compileFunction(expression.function, compiled)
            }
        }
    }

    private fun finiteOrUndefined(value: Double): Double = if (value.isInfinite()) Double.NaN else value

    private fun roundNearestOrAway(value: Double): Double =
        if (!value.isFinite()) {
            value
        } else if (value >= 0.0) {
            floor(value + 0.5)
        } else {
            ceil(value - 0.5)
        }

    private fun tgamma(x: Double): Double {
        if (x.isNaN()) return Double.NaN
        if (x > 0.0) return exp(SpecialDouble.logGamma(x))
        if (x == roundNearestOrAway(x)) return Double.NaN
        return PI / (sin(PI * x) * exp(SpecialDouble.logGamma(1.0 - x)))
    }

    private fun compilePower(
        base: (Double) -> Double,
        exponent: Expr,
        variable: String,
    ): (Double) -> Double {
        if (exponent is Expr.Number) {
            val value = exponent.value
            val whole = if (value.isInteger) value.numerator.asInt else null
            if (whole != null) {
                val n = whole.toDouble()
                return { x -> finiteOrUndefined(base(x).pow(n)) }
            }
            val p = BigDecimal.fromRational(value, precision = 20).doubleValue
            val oddDenominator = !value.denominator.isEven
            val oddNumerator = !value.numerator.isEven
            return { x ->
                val b = base(x)
                if (b >= 0.0) {
                    finiteOrUndefined(b.pow(p))
                } else if (!oddDenominator) {
                    Double.NaN
                } else {
                    val magnitude = (-b).pow(p)
                    finiteOrUndefined(if (oddNumerator) -magnitude else magnitude)
                }
            }
        }
        val power = compile(exponent, variable)
        return { x ->
            val b = base(x)
            val p = power(x)
            if (b >= 0.0 || p == roundNearestOrAway(p)) {
                finiteOrUndefined(b.pow(p))
            } else {
                Double.NaN
            }
        }
    }

    private fun compileFunction(
        function: MathFunction,
        arguments: List<(Double) -> Double>,
    ): (Double) -> Double {
        val f = arguments[0]
        return when (function) {
            MathFunction.Sin -> { x -> sin(f(x)) }
            MathFunction.Cos -> { x -> cos(f(x)) }
            MathFunction.Tan -> { x -> tan(f(x)) }
            MathFunction.Asin -> { x -> asin(f(x)) }
            MathFunction.Acos -> { x -> acos(f(x)) }
            MathFunction.Atan -> { x -> atan(f(x)) }
            MathFunction.Sinh -> { x -> sinh(f(x)) }
            MathFunction.Cosh -> { x -> cosh(f(x)) }
            MathFunction.Tanh -> { x -> tanh(f(x)) }
            MathFunction.Asinh -> { x -> asinh(f(x)) }
            MathFunction.Acosh -> { x -> acosh(f(x)) }
            MathFunction.Atanh -> { x -> atanh(f(x)) }
            MathFunction.Ln -> { x ->
                val v = f(x)
                if (v > 0.0) ln(v) else Double.NaN
            }
            MathFunction.Log -> {
                val base = arguments[1]
                return { x ->
                    val value = f(x)
                    val radix = base(x)
                    if (value > 0.0 && radix > 0.0) ln(value) / ln(radix) else Double.NaN
                }
            }
            MathFunction.Abs -> { x -> abs(f(x)) }
            MathFunction.Floor -> { x -> floor(f(x)) }
            MathFunction.Ceil -> { x -> ceil(f(x)) }
            MathFunction.Round -> { x -> roundNearestOrAway(f(x)) }
            MathFunction.Factorial -> { x ->
                val n = f(x)
                if (n >= 0.0 && n == roundNearestOrAway(n) && n <= 170.0) tgamma(n + 1.0) else Double.NaN
            }
            MathFunction.Combinations, MathFunction.Permutations -> {
                val r = arguments[1]
                return { x ->
                    val n = f(x)
                    val k = r(x)
                    if (n >= 0.0 && k >= 0.0 && k <= n &&
                        n == roundNearestOrAway(n) && k == roundNearestOrAway(k) && n <= 170.0
                    ) {
                        val permutations = tgamma(n + 1.0) / tgamma(n - k + 1.0)
                        if (function == MathFunction.Permutations) permutations else permutations / tgamma(k + 1.0)
                    } else {
                        Double.NaN
                    }
                }
            }
            MathFunction.Erf -> { x -> 1.0 - SpecialDouble.erfc(f(x)) }
            MathFunction.Erfc -> { x -> SpecialDouble.erfc(f(x)) }
            MathFunction.Probit -> { x -> NormalDouble.quantile(f(x)) }
            MathFunction.Gamma -> { x -> tgamma(f(x)) }
            MathFunction.Gammainc -> {
                val argument = arguments[1]
                return { x -> SpecialDouble.gamma(f(x), argument(x)).first }
            }
            MathFunction.Gammaincinv -> {
                val probability = arguments[1]
                return { x -> SpecialDouble.inverseGamma(f(x), probability(x)) }
            }
            MathFunction.Betainc -> {
                val a = arguments[1]
                val b = arguments[2]
                return { x ->
                    val t = f(x)
                    SpecialDouble.beta(t, 1.0 - t, a(x), b(x)).first
                }
            }
            MathFunction.Betaincinv -> {
                val a = arguments[1]
                val b = arguments[2]
                return { x -> SpecialDouble.inverseBeta(f(x), a(x), b(x)) }
            }
            MathFunction.Gcd, MathFunction.Lcm -> {
                val other = arguments[1]
                return { x ->
                    val a = f(x)
                    val b = other(x)
                    if (a == roundNearestOrAway(a) && b == roundNearestOrAway(b) && abs(a) < 1e15 && abs(b) < 1e15) {
                        var p = abs(a).toLong()
                        var q = abs(b).toLong()
                        val product = p * q
                        while (q != 0L) {
                            val tmp = q
                            q = p % q
                            p = tmp
                        }
                        if (function == MathFunction.Gcd) {
                            p.toDouble()
                        } else if (p == 0L) {
                            0.0
                        } else {
                            (product / p).toDouble()
                        }
                    } else {
                        Double.NaN
                    }
                }
            }
        }
    }
}
