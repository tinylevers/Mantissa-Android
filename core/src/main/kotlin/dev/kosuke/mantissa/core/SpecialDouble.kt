package dev.kosuke.mantissa.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Double-precision special functions (gamma, incomplete gamma/beta, erfc, normal quantile)
 * used for plotting and as initial Newton guesses for high-precision [BigDecimal] functions.
 */
internal object SpecialDouble {
    private val SQRT_PI: Double = sqrt(PI)
    private val HALF_LN_TWO_PI: Double = 0.5 * ln(2.0 * PI)
    private const val LANCZOS_G: Double = 7.0
    private val LANCZOS_COEFFS: DoubleArray = doubleArrayOf(
        0.99999999999980993,
        676.5203681218851,
        -1259.1392167224028,
        771.32342877765313,
        -176.61502916214059,
        12.507343278686905,
        -0.13857109526572012,
        9.9843695780195716e-6,
        1.5056327351493116e-7,
    )

    /**
     * Computes `ln Gamma(x)` for `x > 0` via the g=7 9-term Lanczos approximation with reflection for `x < 0.5`.
     */
    fun logGamma(x: Double): Double {
        if (x.isNaN() || x < 0.0) return Double.NaN
        if (x == 0.0 || x.isInfinite()) return Double.POSITIVE_INFINITY
        if (x == 1.0 || x == 2.0) return 0.0
        if (x < 0.5) {
            if (x < 1e-10) {
                return -ln(x) - 0.5772156649015329 * x
            }
            return ln(PI) - ln(sin(PI * x)) - logGamma(1.0 - x)
        }
        val z = x - 1.0
        var sum = LANCZOS_COEFFS[0]
        for (i in 1 until LANCZOS_COEFFS.size) {
            sum += LANCZOS_COEFFS[i] / (z + i)
        }
        val t = z + LANCZOS_G + 0.5
        return HALF_LN_TWO_PI + (z + 0.5) * ln(t) - t + ln(sum)
    }

    /**
     * Computes the complementary error function `erfc(x)` using the positive-term series for `|x| < 1.5`
     * and Lentz's continued fraction for `|x| >= 1.5`.
     */
    fun erfc(x: Double): Double {
        if (x.isNaN()) return Double.NaN
        if (x == Double.POSITIVE_INFINITY) return 0.0
        if (x == Double.NEGATIVE_INFINITY) return 2.0
        if (x == 0.0) return 1.0
        val ax = abs(x)
        val positive = if (ax < 1.5) erfcSeries(ax) else erfcContinuedFraction(ax)
        return if (x < 0.0) 2.0 - positive else positive
    }

    private fun erfcSeries(x: Double): Double {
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
        val erfValue = (2.0 / SQRT_PI) * exp(-x2) * sum
        return 1.0 - erfValue
    }

    private fun erfcContinuedFraction(x: Double): Double {
        if (x > 27.3) return 0.0
        val tiny = 1e-300
        var f = x
        var c = x
        var d = 0.0
        var k = 0
        while (k < 100_000) {
            k += 1
            val a = 0.5 * k
            d = x + a * d
            if (abs(d) < tiny) d = tiny
            c = x + a / c
            if (abs(c) < tiny) c = tiny
            d = 1.0 / d
            val delta = c * d
            f *= delta
            if (abs(delta - 1.0) < 1e-16) break
        }
        return exp(-x * x) / (SQRT_PI * f)
    }

    /**
     * Computes the regularised lower and upper incomplete gamma functions `(P(a, x), Q(a, x))`.
     */
    fun gamma(a: Double, x: Double): Pair<Double, Double> {
        if (!(a > 0.0 && x >= 0.0 && a.isFinite() && !x.isNaN())) return Double.NaN to Double.NaN
        if (x == 0.0) return 0.0 to 1.0
        if (x.isInfinite()) return 1.0 to 0.0
        val logFactor = a * ln(x) - x - logGamma(a)
        if (x < a + 1.0) {
            var term = 1.0 / a
            var sum = term
            var n = 0.0
            while (abs(term) > abs(sum) * 1e-17 && n < 100_000.0) {
                n += 1.0
                term *= x / (a + n)
                sum += term
            }
            val p = exp(logFactor) * sum
            return min(p, 1.0) to max(1.0 - p, 0.0)
        }
        val tiny = 1e-300
        var b = x + 1.0 - a
        var c = 1.0 / tiny
        var d = 1.0 / b
        var f = d
        var n = 0.0
        while (n < 100_000.0) {
            n += 1.0
            val an = -n * (n - a)
            b += 2.0
            d = an * d + b
            if (abs(d) < tiny) d = tiny
            c = b + an / c
            if (abs(c) < tiny) c = tiny
            d = 1.0 / d
            val delta = d * c
            f *= delta
            if (abs(delta - 1.0) < 1e-16) break
        }
        val q = exp(logFactor) * f
        return max(1.0 - q, 0.0) to min(q, 1.0)
    }

    /**
     * Computes the regularised incomplete beta function `(I_x(a, b), 1 - I_x(a, b))` using `y = 1 - x`.
     */
    fun beta(x: Double, y: Double, a: Double, b: Double): Pair<Double, Double> {
        if (!(a > 0.0 && b > 0.0 && a.isFinite() && b.isFinite() &&
                x >= 0.0 && y >= 0.0 && x.isFinite() && y.isFinite())
        ) {
            return Double.NaN to Double.NaN
        }
        if (x == 0.0) return 0.0 to 1.0
        if (y == 0.0) return 1.0 to 0.0
        val logFront = a * ln(x) + b * ln(y) - (logGamma(a) + logGamma(b) - logGamma(a + b))
        if (x < (a + 1.0) / (a + b + 2.0)) {
            val lower = exp(logFront) / a * betaFraction(x, a, b)
            return lower to (1.0 - lower)
        }
        val upper = exp(logFront) / b * betaFraction(y, b, a)
        return (1.0 - upper) to upper
    }

    private fun betaFraction(x: Double, a: Double, b: Double): Double {
        val tiny = 1e-300
        var c = 1.0
        var d = 1.0 - (a + b) * x / (a + 1.0)
        if (abs(d) < tiny) d = tiny
        d = 1.0 / d
        var f = d
        var m = 0.0
        while (m < 100_000.0) {
            m += 1.0
            val even = m * (b - m) * x / ((a + 2.0 * m - 1.0) * (a + 2.0 * m))
            d = 1.0 + even * d
            if (abs(d) < tiny) d = tiny
            c = 1.0 + even / c
            if (abs(c) < tiny) c = tiny
            d = 1.0 / d
            f *= d * c
            val odd = -(a + m) * (a + b + m) * x / ((a + 2.0 * m) * (a + 2.0 * m + 1.0))
            d = 1.0 + odd * d
            if (abs(d) < tiny) d = tiny
            c = 1.0 + odd / c
            if (abs(c) < tiny) c = tiny
            d = 1.0 / d
            val delta = d * c
            f *= delta
            if (abs(delta - 1.0) < 1e-16) break
        }
        return f
    }

    /**
     * Finds `x` such that `P(a, x) = p` by bisection on `ln x`.
     */
    fun inverseGamma(a: Double, p: Double): Double {
        if (!(a > 0.0 && a.isFinite() && p > 0.0 && p < 1.0)) return Double.NaN
        var low = -700.0
        var high = ln(max(a, 1.0) + 40.0 * sqrt(max(a, 1.0)) + 100.0)
        while (gamma(a, exp(high)).first < p && high < 700.0) {
            high += 1.0
        }
        repeat(200) {
            val middle = (low + high) / 2.0
            if (gamma(a, exp(middle)).first < p) low = middle else high = middle
        }
        return exp((low + high) / 2.0)
    }

    /**
     * Finds `x` such that `I_x(a, b) = p` by bisection on `logit(x)`.
     */
    fun inverseBeta(p: Double, a: Double, b: Double): Double {
        if (!(a > 0.0 && b > 0.0 && a.isFinite() && b.isFinite() && p > 0.0 && p < 1.0)) return Double.NaN
        var low = -700.0
        var high = 700.0
        repeat(200) {
            val u = (low + high) / 2.0
            val x = 1.0 / (1.0 + exp(-u))
            val y = 1.0 / (1.0 + exp(u))
            if (beta(x, y, a, b).first < p) low = u else high = u
        }
        return 1.0 / (1.0 + exp(-(low + high) / 2.0))
    }
}

internal object NormalDouble {
    private val SQRT_TWO: Double = sqrt(2.0)

    /**
     * Returns the standard normal quantile `z` with `Phi(z) = p`, or `NaN` outside `(0, 1)`.
     */
    fun quantile(p: Double): Double {
        if (!(p > 0.0 && p < 1.0)) return Double.NaN
        if (p == 0.5) return 0.0
        val upper = p > 0.5
        val q = if (upper) 1.0 - p else p
        var low = -40.0
        var high = 0.0
        repeat(80) {
            val middle = (low + high) / 2.0
            if (0.5 * SpecialDouble.erfc(-middle / SQRT_TWO) < q) low = middle else high = middle
        }
        val z = (low + high) / 2.0
        return if (upper) -z else z
    }
}
