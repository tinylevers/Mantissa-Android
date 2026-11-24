package dev.kosuke.mantissa.core

import kotlin.math.E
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
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sinh
import kotlin.math.sqrt
import kotlin.math.tan
import kotlin.math.tanh
import kotlin.math.truncate

/** A function of one real variable in [Double]: `NaN` means undefined, infinity means a pole. */
typealias RealFunction = (Double) -> Double

/** A function of two real variables `(x, y)` for implicit curves and shaded regions. */
typealias PlaneFunction = (Double, Double) -> Double

/**
 * Compiles an exact [Expr] into a fast [Double] closure for graph sampling and analysis.
 * This is the only place in `:core` where [Double] is used for plotted outputs; no exact result comes from here.
 */
internal object DoubleCompiler {
    private val SQRT_PI: Double = sqrt(PI)
    private const val EXACT_DOUBLE_INTEGER_LIMIT: Double = 4503599627370496.0 // 2^52

    fun compile(expression: Expr, variable: String = "x"): RealFunction {
        val plane = compilePlane(expression, x = variable, y = null)
        return { x -> plane(x, Double.NaN) }
    }

    /** Compiles [expression] as a function of two variables; any other symbol evaluates to `NaN`. */
    fun compilePlane(expression: Expr, x: String = "x", y: String? = "y"): PlaneFunction =
        compile(expression, xVar = x, yVar = y)

    private fun compile(expression: Expr, xVar: String, yVar: String?): PlaneFunction {
        return when (expression) {
            is Expr.Number -> {
                val number = double(expression.value)
                val fn: PlaneFunction = { _, _ -> number }
                fn
            }

            is Expr.Constant -> {
                // A graph is of a real function; the imaginary unit has no real value.
                val number = when (expression.constant) {
                    MathConstant.Pi -> PI
                    MathConstant.E -> E
                    MathConstant.Infinity -> Double.POSITIVE_INFINITY
                    MathConstant.I -> Double.NaN
                }
                val fn: PlaneFunction = { _, _ -> number }
                fn
            }

            is Expr.Symbol -> when (expression.name) {
                xVar -> { x, _ -> x }
                yVar -> { _, y -> y }
                else -> { _, _ -> Double.NaN }
            }

            is Expr.Sum -> {
                val parts = expression.terms.map { compile(it, xVar, yVar) }
                val fn: PlaneFunction = { x, y ->
                    var total = 0.0
                    for (part in parts) total += part(x, y)
                    total
                }
                fn
            }

            is Expr.Product -> {
                val parts = expression.factors.map { compile(it, xVar, yVar) }
                val fn: PlaneFunction = { x, y ->
                    var result = 1.0
                    for (part in parts) result *= part(x, y)
                    result
                }
                fn
            }

            is Expr.Power -> power(compile(expression.base, xVar, yVar), expression.exponent, xVar, yVar)

            is Expr.Function -> {
                val compiled = expression.arguments.map { compile(it, xVar, yVar) }
                apply(expression.function, compiled)
            }
        }
    }

    /** `0^-1` is undefined, not an infinity that later turns `1 / (1 / 0)` into `0`. */
    private fun finiteOrUndefined(value: Double): Double = if (value.isInfinite()) Double.NaN else value

    private fun double(value: Rational): Double =
        BigDecimal.fromRational(value, precision = 20).doubleValue

    private fun power(base: PlaneFunction, exponent: Expr, xVar: String, yVar: String?): PlaneFunction {
        if (exponent is Expr.Number) {
            val value = exponent.value
            if (value.isInteger) {
                val whole = value.numerator.asInt
                if (whole != null) {
                    val n = whole.toDouble()
                    return { x, y ->
                        val b = base(x, y)
                        if (b.isNaN()) Double.NaN else finiteOrUndefined(b.pow(n))
                    }
                }
            }
            // A rational power: an odd root of a negative number is real, an even root is not.
            val p = double(value)
            val oddDenominator = !value.denominator.isEven
            val oddNumerator = !value.numerator.isEven
            return { x, y ->
                val b = base(x, y)
                if (b.isNaN()) {
                    Double.NaN
                } else if (b >= 0.0) {
                    finiteOrUndefined(b.pow(p))
                } else if (!oddDenominator) {
                    Double.NaN
                } else {
                    val magnitude = (-b).pow(p)
                    finiteOrUndefined(if (oddNumerator) -magnitude else magnitude)
                }
            }
        }
        val powerFn = compile(exponent, xVar, yVar)
        return { x, y ->
            val b = base(x, y)
            val p = powerFn(x, y)
            if (b.isNaN() || p.isNaN()) {
                Double.NaN
            } else if (b >= 0.0 || (p.isFinite() && p == truncate(p))) {
                finiteOrUndefined(b.pow(p))
            } else {
                Double.NaN
            }
        }
    }

    private fun apply(function: MathFunction, arguments: List<PlaneFunction>): PlaneFunction {
        val f = arguments[0]
        return when (function) {
            MathFunction.Sin -> { x, y -> sin(f(x, y)) }
            MathFunction.Cos -> { x, y -> cos(f(x, y)) }
            MathFunction.Tan -> { x, y -> tan(f(x, y)) }
            MathFunction.Asin -> { x, y -> asin(f(x, y)) }
            MathFunction.Acos -> { x, y -> acos(f(x, y)) }
            MathFunction.Atan -> { x, y -> atan(f(x, y)) }
            MathFunction.Sinh -> { x, y -> sinh(f(x, y)) }
            MathFunction.Cosh -> { x, y -> cosh(f(x, y)) }
            MathFunction.Tanh -> { x, y -> tanh(f(x, y)) }
            MathFunction.Asinh -> { x, y -> asinh(f(x, y)) }
            MathFunction.Acosh -> { x, y -> acosh(f(x, y)) }
            MathFunction.Atanh -> { x, y -> atanh(f(x, y)) }
            MathFunction.Ln -> { x, y ->
                val v = f(x, y)
                if (v > 0.0) ln(v) else Double.NaN
            }
            MathFunction.Log -> {
                val base = arguments[1]
                { x, y ->
                    val value = f(x, y)
                    val radix = base(x, y)
                    if (value > 0.0 && radix > 0.0) ln(value) / ln(radix) else Double.NaN
                }
            }
            MathFunction.Abs -> { x, y -> abs(f(x, y)) }
            MathFunction.Floor -> { x, y -> floor(f(x, y)) }
            MathFunction.Ceil -> { x, y -> ceil(f(x, y)) }
            MathFunction.Round -> { x, y -> roundHalfAwayFromZero(f(x, y)) }
            MathFunction.Factorial -> { x, y ->
                val n = f(x, y)
                if (n >= 0.0 && n == truncate(n) && n <= 170.0) tgamma(n + 1.0) else Double.NaN
            }
            MathFunction.Combinations, MathFunction.Permutations -> {
                val r = arguments[1]
                { x, y ->
                    val n = f(x, y)
                    val k = r(x, y)
                    if (n >= 0.0 && k >= 0.0 && k <= n && n == truncate(n) && k == truncate(k) && n <= 170.0) {
                        val permutations = tgamma(n + 1.0) / tgamma(n - k + 1.0)
                        if (function == MathFunction.Permutations) permutations else permutations / tgamma(k + 1.0)
                    } else {
                        Double.NaN
                    }
                }
            }
            MathFunction.Erf -> { x, y -> erf(f(x, y)) }
            MathFunction.Erfc -> { x, y -> SpecialDouble.erfc(f(x, y)) }
            MathFunction.Probit -> { x, y -> NormalDouble.quantile(f(x, y)) }
            MathFunction.Gamma -> { x, y -> tgamma(f(x, y)) }
            MathFunction.Gammainc -> {
                val argument = arguments[1]
                { x, y -> SpecialDouble.gamma(f(x, y), argument(x, y)).first }
            }
            MathFunction.Gammaincinv -> {
                val probability = arguments[1]
                { x, y -> SpecialDouble.inverseGamma(f(x, y), probability(x, y)) }
            }
            MathFunction.Betainc -> {
                val a = arguments[1]
                val b = arguments[2]
                { x, y ->
                    val t = f(x, y)
                    SpecialDouble.beta(t, 1.0 - t, a(x, y), b(x, y)).first
                }
            }
            MathFunction.Betaincinv -> {
                val a = arguments[1]
                val b = arguments[2]
                { x, y -> SpecialDouble.inverseBeta(f(x, y), a(x, y), b(x, y)) }
            }
            MathFunction.Gcd, MathFunction.Lcm -> {
                val other = arguments[1]
                { x, y ->
                    val a = f(x, y)
                    val b = other(x, y)
                    if (!a.isFinite() || !b.isFinite() ||
                        a != truncate(a) || b != truncate(b) ||
                        abs(a) >= 1e15 || abs(b) >= 1e15
                    ) {
                        Double.NaN
                    } else {
                        val p0 = abs(a).toLong()
                        val q0 = abs(b).toLong()
                        var p = p0
                        var q = q0
                        while (q != 0L) {
                            val remainder = p % q
                            p = q
                            q = remainder
                        }
                        if (function == MathFunction.Gcd) {
                            p.toDouble()
                        } else if (p == 0L) {
                            0.0
                        } else {
                            (p0 / p).toDouble() * q0.toDouble()
                        }
                    }
                }
            }
        }
    }

    /** Rounds half away from zero (`toNearestOrAwayFromZero`), avoiding `floor(v + 0.5)` pitfalls. */
    private fun roundHalfAwayFromZero(v: Double): Double {
        if (!v.isFinite() || v == 0.0 || abs(v) >= EXACT_DOUBLE_INTEGER_LIMIT) return v
        val mag = abs(v)
        val flo = floor(mag)
        val roundedMag = if (mag - flo >= 0.5) flo + 1.0 else flo
        return if (v < 0.0) -roundedMag else roundedMag
    }

    /** Computes `erf(x)` via direct Taylor series for `|x| < 1.5` (no cancellation near 0) and `erfc` for `|x| >= 1.5`. */
    private fun erf(x: Double): Double {
        if (x.isNaN() || x == 0.0) return x
        if (x < 0.0) return -erf(-x)
        if (x >= 1.5) return 1.0 - SpecialDouble.erfc(x)
        val x2 = x * x
        val twoX2 = 2.0 * x2
        var term = x
        var sum = x
        var n = 0
        while (term > sum * 1e-17 && n < 1000) {
            n += 1
            term *= twoX2 / (2 * n + 1)
            sum += term
        }
        return (2.0 / SQRT_PI) * exp(-x2) * sum
    }

    /** Computes `Gamma(x)` using exact products for small integers, `exp(logGamma)` for `x > 0`, and Euler reflection for `x < 0`. */
    private fun tgamma(x: Double): Double {
        if (x.isNaN()) return Double.NaN
        if (x > 172.0) return Double.POSITIVE_INFINITY
        if (x <= 0.0) {
            if (x == Double.NEGATIVE_INFINITY || x == truncate(x)) return Double.NaN
            // Nearest integer reduction keeps `delta = x - k` in [-0.5, 0.5] exact by Sterbenz's lemma.
            val k = roundHalfAwayFromZero(x)
            val delta = x - k
            val sine = sin(PI * delta)
            val sinPiX = if ((k.toLong() and 1L) == 0L) sine else -sine
            val reflectedArg = 1.0 - x
            if (reflectedArg > 171.0) {
                if (x < -1e15) return 0.0
                val magnitude = exp(ln(PI) - ln(abs(sinPiX)) - SpecialDouble.logGamma(reflectedArg))
                return if (sinPiX < 0.0) -magnitude else magnitude
            }
            return PI / (sinPiX * tgamma(reflectedArg))
        }
        if (x == truncate(x)) {
            var product = 1.0
            val limit = x.toInt()
            var k = 2
            while (k < limit) {
                product *= k.toDouble()
                k += 1
            }
            return product
        }
        return exp(SpecialDouble.logGamma(x))
    }
}
