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
 * A value in [Double] with a bound on what rounding may have done to it. Terms that cancel to no more than their bound are
 * zero as far as this arithmetic can tell, and are taken as zero: `sin²x + cos²x − 1` otherwise comes out as ±10⁻¹⁶ here
 * and there, which draws a ragged line with thousands of roots. Only sums are settled like this; nothing else cancels.
 */
internal class Bounded(val value: Double, val error: Double) {
    companion object {
        fun exact(value: Double) = Bounded(value, 0.0)

        fun settled(value: Double, error: Double) =
            Bounded(if (abs(value) <= error && error.isFinite()) 0.0 else value, error)
    }
}

internal typealias BoundedFunction = (Bounded, Bounded) -> Bounded

/**
 * Compiles an exact [Expr] into a fast [Double] closure for graph sampling and analysis.
 * This is the only place in `:core` where [Double] is used for plotted outputs; no exact result comes from here.
 */
internal object DoubleCompiler {
    private val SQRT_PI: Double = sqrt(PI)
    private const val EXACT_DOUBLE_INTEGER_LIMIT: Double = 4503599627370496.0 // 2^52
    private val EPSILON: Double = Math.ulp(1.0)

    fun compile(expression: Expr, variable: String = "x"): RealFunction {
        val bounded = compileBounded(expression, x = variable, y = null)
        return { x -> bounded(Bounded.exact(x), Bounded.exact(Double.NaN)).value }
    }

    /** Compiles [expression] as a function of two variables; any other symbol evaluates to `NaN`. */
    fun compilePlane(expression: Expr, x: String = "x", y: String? = "y"): PlaneFunction {
        val bounded = compileBounded(expression, x = x, y = y)
        return { a, b -> bounded(Bounded.exact(a), Bounded.exact(b)).value }
    }

    /** The same with the bound carried along, for what takes the value of one function into another. */
    fun compileBounded(expression: Expr, x: String = "x", y: String? = "y"): BoundedFunction =
        compile(expression, xVar = x, yVar = y)

    private fun compile(expression: Expr, xVar: String, yVar: String?): BoundedFunction {
        return when (expression) {
            is Expr.Number -> {
                val number = double(expression.value)
                val constant = Bounded(number, if (expression.value.isInteger) 0.0 else EPSILON * abs(number))
                val fn: BoundedFunction = { _, _ -> constant }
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
                val constant = Bounded(number, if (number.isFinite()) EPSILON * number else 0.0)
                val fn: BoundedFunction = { _, _ -> constant }
                fn
            }

            is Expr.Symbol -> when (expression.name) {
                xVar -> { x, _ -> x }
                yVar -> { _, y -> y }
                else -> { _, _ -> Bounded.exact(Double.NaN) }
            }

            is Expr.Sum -> {
                val parts = expression.terms.map { compile(it, xVar, yVar) }
                // Adding n numbers one by one rounds n − 1 times, each by at most half a unit in the last place of the
                // sizes added.
                val roundings = maxOf(2, parts.size) / 2.0
                val fn: BoundedFunction = { x, y ->
                    var total = 0.0
                    var size = 0.0
                    var inherited = 0.0
                    for (part in parts) {
                        val term = part(x, y)
                        total += term.value
                        size += abs(term.value)
                        inherited += term.error
                    }
                    Bounded.settled(total, inherited + EPSILON * roundings * size)
                }
                fn
            }

            is Expr.Product -> {
                val parts = joinedExponentials(expression.factors, xVar, yVar)
                    ?: expression.factors.map { compile(it, xVar, yVar) }
                val fn: BoundedFunction = { x, y ->
                    var result = 1.0
                    var error = 0.0
                    for (part in parts) {
                        val factor = part(x, y)
                        error = abs(result) * factor.error + abs(factor.value) * error + error * factor.error
                        result *= factor.value
                        error += EPSILON * abs(result)
                    }
                    Bounded(result, error)
                }
                fn
            }

            is Expr.Power -> {
                val raised = power(compile(expression.base, xVar, yVar), expression.exponent, xVar, yVar)
                val base = expression.base
                if (base is Expr.Function && base.function == MathFunction.Gamma &&
                    (expression.exponent.rational?.signum ?: 0) < 0
                ) {
                    zeroAtPoles(compile(base.arguments[0], xVar, yVar), raised)
                } else {
                    raised
                }
            }

            is Expr.Function -> {
                val compiled = expression.arguments.map { compile(it, xVar, yVar) }
                apply(expression.function, compiled)
            }
        }
    }

    /**
     * The parts of a product with its powers of positive numbers worked out as one power of e, when one of them could be
     * out of range on its own: `e^(1000(x − 1))` is held as `e^(1000x) · e^(−1000)`, and `10^(400(x − 1))` as
     * `10^(400x) / 10^400`, whose first factor overflows long before the product does. `null` for a product that can be
     * taken as it is.
     */
    private fun joinedExponentials(factors: List<Expr>, xVar: String, yVar: String?): List<BoundedFunction>? {
        val exponents = ArrayList<Expr>()
        val others = ArrayList<Expr>()
        var scale = Rational(1)
        var varies = false
        for (factor in factors) {
            if (factor is Expr.Number) {
                scale *= factor.value
                continue
            }
            var exponent: Expr? = null
            var logarithm: Expr? = null
            if (factor is Expr.Power) {
                val base = factor.base
                if (base == Expr.Constant(MathConstant.E)) {
                    exponent = factor.exponent
                } else if (base is Expr.Number && base.value.signum > 0) {
                    exponent = factor.exponent
                    logarithm = Expr.Function(MathFunction.Ln, listOf(base))
                }
            }
            if (exponent == null) {
                others.add(factor)
                continue
            }
            varies = varies || exponent.contains(xVar) || (yVar != null && exponent.contains(yVar))
            exponents.add(if (logarithm == null) exponent else Expr.Product(listOf(logarithm, exponent)))
        }
        if (!varies || scale.signum == 0) return null
        val size = BigDecimal.fromRational(scale, precision = 20).magnitude
        if (exponents.size <= 1 && abs(size.decimalOrder ?: 0) <= 100) return null
        val shift = try {
            size.ln(precision = 20).doubleValue
        } catch (_: MathException) {
            return null
        }

        val total = compile(Expr.Sum(exponents), xVar, yVar)
        val sign = if (scale.signum < 0) -1.0 else 1.0
        val power: BoundedFunction = { x, y ->
            val sum = total(x, y)
            val exponent = Bounded.settled(sum.value + shift, sum.error + EPSILON * (abs(sum.value) + abs(shift)))
            val value = through(exponent) { exp(it) }
            Bounded(sign * value.value, value.error)
        }
        return listOf(power) + others.map { compile(it, xVar, yVar) }
    }

    /**
     * [g] of a value that is itself uncertain: how far [g] moves over the uncertainty, plus the rounding of its result. A
     * large value that the uncertainty moves by as much as itself is next to a pole, where this says nothing: it is left
     * out, so that a sum does not take the pole for a cancellation.
     */
    private fun through(argument: Bounded, g: (Double) -> Double): Bounded {
        val value = g(argument.value)
        var error = EPSILON * abs(value)
        if (argument.error > 0.0) {
            val spread = maxOf(
                abs(g(argument.value + argument.error) - value),
                abs(g(argument.value - argument.error) - value),
            )
            if (spread.isFinite() && spread <= maxOf(abs(value) / 2.0, 1.0)) error += spread
        }
        return Bounded(value, error)
    }

    private fun unary(f: BoundedFunction, g: (Double) -> Double): BoundedFunction = { x, y -> through(f(x, y), g) }

    /** A function that only rounds its own result: a step function, or one of whole numbers. */
    private fun plain(value: Double): Bounded = Bounded(value, EPSILON * abs(value))

    /** `1/Γ` is zero where Γ has a pole, and its graph crosses the axis there. */
    private fun zeroAtPoles(argument: BoundedFunction, reciprocal: BoundedFunction): BoundedFunction = { x, y ->
        val a = argument(x, y).value
        if (a <= 0.0 && a.isFinite() && a == truncate(a)) Bounded.exact(0.0) else reciprocal(x, y)
    }

    /** `0^-1` is undefined, not an infinity that later turns `1 / (1 / 0)` into `0`. */
    private fun finiteOrUndefined(value: Double): Double = if (value.isInfinite()) Double.NaN else value

    private fun double(value: Rational): Double =
        BigDecimal.fromRational(value, precision = 20).doubleValue

    private fun power(base: BoundedFunction, exponent: Expr, xVar: String, yVar: String?): BoundedFunction {
        if (exponent is Expr.Number) {
            val value = exponent.value
            if (value.isInteger) {
                val whole = value.numerator.asInt
                if (whole != null) {
                    val n = whole.toDouble()
                    return unary(base) { b -> if (b.isNaN()) Double.NaN else finiteOrUndefined(b.pow(n)) }
                }
            }
            // A rational power: an odd root of a negative number is real, an even root is not.
            val p = double(value)
            val oddDenominator = !value.denominator.isEven
            val oddNumerator = !value.numerator.isEven
            return unary(base) { b ->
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
        val raise = { b: Double, p: Double ->
            if (b.isNaN() || p.isNaN()) {
                Double.NaN
            } else if (b >= 0.0 || (p.isFinite() && p == truncate(p))) {
                finiteOrUndefined(b.pow(p))
            } else {
                Double.NaN
            }
        }
        return { x, y ->
            val b = base(x, y)
            val p = powerFn(x, y)
            val inBase = through(b) { raise(it, p.value) }
            val inExponent = through(p) { raise(b.value, it) }
            Bounded(inBase.value, inBase.error + inExponent.error)
        }
    }

    private fun apply(function: MathFunction, arguments: List<BoundedFunction>): BoundedFunction {
        val f = arguments[0]
        return when (function) {
            MathFunction.Sin -> unary(f) { sin(it) }
            MathFunction.Cos -> unary(f) { cos(it) }
            MathFunction.Tan -> unary(f) { tan(it) }
            MathFunction.Asin -> unary(f) { asin(it) }
            MathFunction.Acos -> unary(f) { acos(it) }
            MathFunction.Atan -> unary(f) { atan(it) }
            MathFunction.Sinh -> unary(f) { sinh(it) }
            MathFunction.Cosh -> unary(f) { cosh(it) }
            MathFunction.Tanh -> unary(f) { tanh(it) }
            MathFunction.Asinh -> unary(f) { asinh(it) }
            MathFunction.Acosh -> unary(f) { acosh(it) }
            MathFunction.Atanh -> unary(f) { atanh(it) }
            MathFunction.Ln -> unary(f) { if (it > 0.0) ln(it) else Double.NaN }
            MathFunction.Log -> {
                val base = arguments[1]
                { x, y ->
                    val radix = base(x, y).value
                    through(f(x, y)) { if (it > 0.0 && radix > 0.0) ln(it) / ln(radix) else Double.NaN }
                }
            }
            MathFunction.Abs -> unary(f) { abs(it) }
            MathFunction.Floor -> { x, y -> plain(floor(f(x, y).value)) }
            MathFunction.Ceil -> { x, y -> plain(ceil(f(x, y).value)) }
            MathFunction.Round -> { x, y -> plain(roundHalfAwayFromZero(f(x, y).value)) }
            MathFunction.Factorial -> { x, y ->
                val n = f(x, y).value
                plain(if (n >= 0.0 && n == truncate(n) && n <= 170.0) tgamma(n + 1.0) else Double.NaN)
            }
            MathFunction.Combinations, MathFunction.Permutations -> {
                val r = arguments[1]
                { x, y ->
                    val n = f(x, y).value
                    val k = r(x, y).value
                    if (n >= 0.0 && k >= 0.0 && k <= n && n == truncate(n) && k == truncate(k) && n <= 170.0) {
                        val permutations = tgamma(n + 1.0) / tgamma(n - k + 1.0)
                        plain(
                            if (function == MathFunction.Permutations) permutations else permutations / tgamma(k + 1.0),
                        )
                    } else {
                        Bounded.exact(Double.NaN)
                    }
                }
            }
            MathFunction.Erf -> unary(f) { erf(it) }
            MathFunction.Erfc -> unary(f) { SpecialDouble.erfc(it) }
            MathFunction.Probit -> unary(f) { NormalDouble.quantile(it) }
            MathFunction.Gamma -> unary(f) { tgamma(it) }
            MathFunction.Gammainc -> {
                val argument = arguments[1]
                { x, y -> plain(SpecialDouble.gamma(f(x, y).value, argument(x, y).value).first) }
            }
            MathFunction.Gammaincinv -> {
                val probability = arguments[1]
                { x, y -> plain(SpecialDouble.inverseGamma(f(x, y).value, probability(x, y).value)) }
            }
            MathFunction.Betainc -> {
                val a = arguments[1]
                val b = arguments[2]
                { x, y ->
                    val t = f(x, y).value
                    plain(SpecialDouble.beta(t, 1.0 - t, a(x, y).value, b(x, y).value).first)
                }
            }
            MathFunction.Betaincinv -> {
                val a = arguments[1]
                val b = arguments[2]
                { x, y -> plain(SpecialDouble.inverseBeta(f(x, y).value, a(x, y).value, b(x, y).value)) }
            }
            MathFunction.Gcd, MathFunction.Lcm -> {
                val other = arguments[1]
                { x, y ->
                    val a = f(x, y).value
                    val b = other(x, y).value
                    if (!a.isFinite() || !b.isFinite() ||
                        a != truncate(a) || b != truncate(b) ||
                        abs(a) >= 1e15 || abs(b) >= 1e15
                    ) {
                        Bounded.exact(Double.NaN)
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
                        plain(
                            if (function == MathFunction.Gcd) {
                                p.toDouble()
                            } else if (p == 0L) {
                                0.0
                            } else {
                                (p0 / p).toDouble() * q0.toDouble()
                            },
                        )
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
