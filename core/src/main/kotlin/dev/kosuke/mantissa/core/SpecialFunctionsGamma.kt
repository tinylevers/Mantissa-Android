package dev.kosuke.mantissa.core

import kotlin.math.abs
import kotlin.math.log10

/** Gamma, log-gamma, regularised incomplete gamma/beta functions, and their inverses to arbitrary precision. */

private object Bernoulli {
    const val COUNT: Int = 64

    val even: List<Rational> by lazy {
        val last = 2 * COUNT
        val numbers = Array(last + 1) { Rational.ZERO }
        numbers[0] = Rational.ONE
        for (m in 1..last) {
            var sum = Rational.ZERO
            for (k in 0 until m) {
                if (numbers[k].isZero) continue
                val choose = NumberTheory.combinations(m + 1, k) ?: continue
                sum += Rational(choose) * numbers[k]
            }
            numbers[m] = -sum / Rational(m + 1)
        }
        (1..COUNT).map { numbers[2 * it] }
    }
}

private val GAMMA_LIMIT = BigDecimal(100_000)

private fun orderOf(value: BigDecimal): Int = maxOf(0, value.decimalOrder ?: 0)

fun BigDecimal.lgamma(precision: Int = BigDecimal.DEFAULT_PRECISION): BigDecimal {
    require(precision >= 1) { "Precision must be at least 1" }
    if (signum <= 0) throw MathException(MathError.Domain)
    if (this > GAMMA_LIMIT) throw MathException(MathError.Overflow)

    val w = precision + 25 + 2 * orderOf(this)
    val tolerance = BigDecimal(BigInt.ONE, -(w + 2))
    val threshold = BigDecimal(w / 2 + 12)
    var z = roundedToSignificantDigits(w)
    var product = BigDecimal(1)
    while (z < threshold) {
        product = (product * z).roundedToSignificantDigits(w)
        z += BigDecimal(1)
    }
    val half = BigDecimal(BigInt(5), -1)
    var result = (z - half) * z.ln(w) - z
    result += (BigDecimal(2) * BigDecimal.pi(w)).ln(w) * half

    val squared = (z * z).roundedToSignificantDigits(w)
    var power = z
    var previous: BigDecimal? = null
    for (k in 1..Bernoulli.COUNT) {
        val coefficient = Bernoulli.even[k - 1] / Rational(2 * k * (2 * k - 1))
        val term = BigDecimal.fromRational(coefficient, w).dividedBy(power, w)
        if (previous != null && term.magnitude > previous) throw MathException(MathError.Overflow)
        result += term
        if (term.magnitude < tolerance) break
        previous = term.magnitude
        power = (power * squared).roundedToSignificantDigits(w)
    }
    return (result - product.ln(w)).roundedToSignificantDigits(precision)
}

fun BigDecimal.gamma(precision: Int = BigDecimal.DEFAULT_PRECISION): BigDecimal {
    require(precision >= 1) { "Precision must be at least 1" }
    if (signum > 0) {
        if (this > GAMMA_LIMIT) throw MathException(MathError.Overflow)
        val rough = SpecialDouble.logGamma(doubleValue)
        val extra = if (rough.isFinite()) maxOf(0, log10(maxOf(abs(rough), 1.0)).toInt()) else 6
        return lgamma(precision + 10 + extra).exp(precision)
    }
    if (isInteger) throw MathException(MathError.Domain)
    val w = precision + 25
    val one = BigDecimal(1)
    val pi = BigDecimal.pi(w)
    val sine = (pi * this).sin(w)
    val reflected = (one - this).gamma(w)
    return pi.dividedBy(sine * reflected, w).roundedToSignificantDigits(precision)
}

fun BigDecimal.Companion.gammaP(
    a: BigDecimal,
    x: BigDecimal,
    precision: Int = BigDecimal.DEFAULT_PRECISION,
): BigDecimal = incompleteGamma(a, x, precision).first

fun BigDecimal.Companion.gammaQ(
    a: BigDecimal,
    x: BigDecimal,
    precision: Int = BigDecimal.DEFAULT_PRECISION,
): BigDecimal = incompleteGamma(a, x, precision).second

private fun incompleteGamma(
    a: BigDecimal,
    x: BigDecimal,
    precision: Int,
    logGammaA: BigDecimal? = null,
): Pair<BigDecimal, BigDecimal> {
    require(precision >= 1) { "Precision must be at least 1" }
    if (a.signum <= 0 || x.isNegative) throw MathException(MathError.Domain)
    if (x.isZero) return BigDecimal(0) to BigDecimal(1)
    if (a > GAMMA_LIMIT || x > GAMMA_LIMIT) throw MathException(MathError.Overflow)

    val w = precision + 25 + 2 * maxOf(orderOf(a), orderOf(x))
    val tolerance = BigDecimal(BigInt.ONE, -(w + 2))
    val one = BigDecimal(1)
    val logGammaOfA = logGammaA ?: a.lgamma(w)
    val logFactor = a * x.ln(w) - x - logGammaOfA
    val factor = logFactor.exp(w)

    val upperIsSmall = SpecialDouble.gamma(a.doubleValue, x.doubleValue).second < 1e-10
    if (x < a + one || !upperIsSmall) {
        var term = one.dividedBy(a, w)
        var sum = term
        var n = 0
        while (term.magnitude > sum.magnitude * tolerance) {
            n += 1
            term = (term * x).dividedBy(a + BigDecimal(n), w)
            sum += term
            if (n >= 1_000_000) throw MathException(MathError.Overflow)
        }
        val lower = (factor * sum).roundedToSignificantDigits(w)
        return lower.roundedToSignificantDigits(precision) to (one - lower).roundedToSignificantDigits(precision)
    }

    var f = x + one - a
    var c = f
    var d = BigDecimal(0)
    var n = 0
    while (true) {
        n += 1
        val numerator = -BigDecimal(n) * (BigDecimal(n) - a)
        val denominator = x + BigDecimal(2 * n + 1) - a
        d = denominator + numerator * d
        c = denominator + numerator.dividedBy(c, w)
        d = one.dividedBy(d, w)
        val delta = (c * d).roundedToSignificantDigits(w)
        f = (f * delta).roundedToSignificantDigits(w)
        if ((delta - one).magnitude < tolerance) break
        if (n >= 1_000_000) throw MathException(MathError.Overflow)
    }
    val upper = factor.dividedBy(f, w)
    return (one - upper).roundedToSignificantDigits(precision) to upper.roundedToSignificantDigits(precision)
}

private fun logBetaFunction(a: BigDecimal, b: BigDecimal, working: Int): BigDecimal =
    a.lgamma(working) + b.lgamma(working) - (a + b).lgamma(working)

fun BigDecimal.Companion.betaI(
    x: BigDecimal,
    a: BigDecimal,
    b: BigDecimal,
    precision: Int = BigDecimal.DEFAULT_PRECISION,
): BigDecimal = incompleteBeta(x, a, b, precision).first

fun BigDecimal.Companion.betaIComplement(
    x: BigDecimal,
    a: BigDecimal,
    b: BigDecimal,
    precision: Int = BigDecimal.DEFAULT_PRECISION,
): BigDecimal = incompleteBeta(x, a, b, precision).second

private fun incompleteBeta(
    x: BigDecimal,
    a: BigDecimal,
    b: BigDecimal,
    precision: Int,
    logBeta: BigDecimal? = null,
): Pair<BigDecimal, BigDecimal> {
    require(precision >= 1) { "Precision must be at least 1" }
    val one = BigDecimal(1)
    if (a.signum <= 0 || b.signum <= 0 || x.isNegative || x > one) throw MathException(MathError.Domain)
    if (x.isZero) return BigDecimal(0) to one
    if (x == one) return one to BigDecimal(0)
    if (a > GAMMA_LIMIT || b > GAMMA_LIMIT) throw MathException(MathError.Overflow)

    val w = precision + 25 + 2 * maxOf(orderOf(a), orderOf(b))
    val logBetaOfAB = logBeta ?: logBetaFunction(a, b, w)
    val logFront = a * x.ln(w) + b * (one - x).ln(w) - logBetaOfAB
    val front = logFront.exp(w)
    val switchPoint = (a + one).dividedBy(a + b + BigDecimal(2), 20)
    if (x < switchPoint) {
        val lower = front.dividedBy(a, w) * betaFraction(x, a, b, w)
        return lower.roundedToSignificantDigits(precision) to (one - lower).roundedToSignificantDigits(precision)
    }
    val upper = front.dividedBy(b, w) * betaFraction(one - x, b, a, w)
    return (one - upper).roundedToSignificantDigits(precision) to upper.roundedToSignificantDigits(precision)
}

private fun betaFraction(x: BigDecimal, a: BigDecimal, b: BigDecimal, working: Int): BigDecimal {
    val one = BigDecimal(1)
    val two = BigDecimal(2)
    val tolerance = BigDecimal(BigInt.ONE, -(working + 2))
    var c = one
    var d = one.dividedBy(one - ((a + b) * x).dividedBy(a + one, working), working)
    var f = d
    var m = 0
    while (true) {
        m += 1
        val bigM = BigDecimal(m)
        val even = (bigM * (b - bigM) * x).dividedBy((a + two * bigM - one) * (a + two * bigM), working)
        d = one.dividedBy(one + even * d, working)
        c = one + even.dividedBy(c, working)
        f = (f * d * c).roundedToSignificantDigits(working)
        val odd = (-(a + bigM) * (a + b + bigM) * x).dividedBy((a + two * bigM) * (a + two * bigM + one), working)
        d = one.dividedBy(one + odd * d, working)
        c = one + odd.dividedBy(c, working)
        val delta = (c * d).roundedToSignificantDigits(working)
        f = (f * delta).roundedToSignificantDigits(working)
        if ((delta - one).magnitude < tolerance) break
        if (m >= 1_000_000) throw MathException(MathError.Overflow)
    }
    return f
}

private fun newtonSchedule(full: Int): List<Int> {
    val steps = ArrayList<Int>()
    var digits = 14
    while (digits < full) {
        digits = minOf(2 * digits + 4, full)
        steps.add(digits + 8)
    }
    return steps.map { minOf(it, full) } + listOf(full)
}

fun BigDecimal.Companion.inverseGammaP(
    a: BigDecimal,
    p: BigDecimal,
    precision: Int = BigDecimal.DEFAULT_PRECISION,
): BigDecimal {
    require(precision >= 1) { "Precision must be at least 1" }
    val one = BigDecimal(1)
    if (a.signum <= 0 || p.signum <= 0 || p >= one) throw MathException(MathError.Domain)
    val w = precision + 25 + 2 * orderOf(a)
    var x = BigDecimal.parse(SpecialDouble.inverseGamma(a.doubleValue, p.doubleValue).toString()) ?: one
    if (x.signum <= 0) x = BigDecimal(BigInt.ONE, -300)

    val useUpper = p > BigDecimal(BigInt(5), -1)
    val target = if (useUpper) one - p else p
    val tolerance = BigDecimal(BigInt.ONE, -(precision + 4))
    val logGammaA = a.lgamma(w)
    for (digits in newtonSchedule(w) + listOf(w)) {
        val (lower, upper) = incompleteGamma(a, x, digits, logGammaA)
        val residual = (if (useUpper) upper else lower) - target
        val logDensity = (a - one) * x.ln(digits) - x - logGammaA
        val density = logDensity.exp(digits)
        var step = residual.dividedBy(density, digits)
        if (useUpper) step = -step
        var next = x - step
        while (next.signum <= 0) {
            step = step.dividedBy(BigDecimal(2), digits)
            next = x - step
        }
        x = next.roundedToSignificantDigits(digits)
        if (digits == w && step.magnitude <= x.magnitude * tolerance) break
    }
    return x.roundedToSignificantDigits(precision)
}

fun BigDecimal.Companion.inverseBetaI(
    p: BigDecimal,
    a: BigDecimal,
    b: BigDecimal,
    precision: Int = BigDecimal.DEFAULT_PRECISION,
): BigDecimal {
    require(precision >= 1) { "Precision must be at least 1" }
    val one = BigDecimal(1)
    if (a.signum <= 0 || b.signum <= 0 || p.signum <= 0 || p >= one) throw MathException(MathError.Domain)
    val w = precision + 25 + 2 * maxOf(orderOf(a), orderOf(b))
    var x = BigDecimal.parse(SpecialDouble.inverseBeta(p.doubleValue, a.doubleValue, b.doubleValue).toString())
        ?: BigDecimal(BigInt(5), -1)
    if (x.signum <= 0) x = BigDecimal(BigInt.ONE, -300)
    if (x >= one) x = one - BigDecimal(BigInt.ONE, -16)

    val useUpper = p > BigDecimal(BigInt(5), -1)
    val target = if (useUpper) one - p else p
    val tolerance = BigDecimal(BigInt.ONE, -(precision + 4))
    val logBeta = logBetaFunction(a, b, w)
    for (digits in newtonSchedule(w) + listOf(w)) {
        val (lower, upper) = incompleteBeta(x, a, b, digits, logBeta)
        val residual = (if (useUpper) upper else lower) - target
        val logDensity = (a - one) * x.ln(digits) + (b - one) * (one - x).ln(digits) - logBeta
        val density = logDensity.exp(digits)
        var step = residual.dividedBy(density, digits)
        if (useUpper) step = -step
        var next = x - step
        while (next.signum <= 0 || next >= one) {
            step = step.dividedBy(BigDecimal(2), digits)
            next = x - step
        }
        x = next.roundedToSignificantDigits(digits)
        if (digits == w && step.magnitude <= x.magnitude * tolerance) break
    }
    return x.roundedToSignificantDigits(precision)
}
