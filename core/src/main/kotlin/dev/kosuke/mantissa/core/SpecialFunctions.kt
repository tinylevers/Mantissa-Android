package dev.kosuke.mantissa.core

import kotlin.math.sqrt

/** Error function and standard normal quantile (probit) to arbitrary precision. */

private val ERF_LIMIT = BigDecimal(300)
private val ERF_SWITCH = BigDecimal(3)
private val SQRT_TWO = sqrt(2.0)

fun BigDecimal.erf(precision: Int = BigDecimal.DEFAULT_PRECISION): BigDecimal {
    require(precision >= 1) { "Precision must be at least 1" }
    if (isZero) return this
    if (magnitude > ERF_LIMIT) return if (isNegative) BigDecimal(-1) else BigDecimal(1)
    val working = precision + 20
    val x = magnitude
    val value = if (x < ERF_SWITCH) {
        erfSeries(x, working)
    } else {
        BigDecimal(1).adding(-erfcFraction(x, working), working)
    }
    return (if (isNegative) -value else value).roundedToSignificantDigits(precision)
}

fun BigDecimal.erfc(precision: Int = BigDecimal.DEFAULT_PRECISION): BigDecimal {
    require(precision >= 1) { "Precision must be at least 1" }
    val working = precision + 20
    if (magnitude > ERF_LIMIT) {
        if (isNegative) return BigDecimal(2)
        throw MathException(MathError.Overflow)
    }
    val x = magnitude
    val positive = if (x < ERF_SWITCH) {
        BigDecimal(1).adding(-erfSeries(x, working), working)
    } else {
        erfcFraction(x, working)
    }
    val result = if (isNegative) BigDecimal(2).adding(-positive, working) else positive
    return result.roundedToSignificantDigits(precision)
}

private fun erfSeries(x: BigDecimal, working: Int): BigDecimal {
    if (x.isZero) return x
    val order = x.decimalOrder ?: return x
    if (2L * order.toLong() <= -(working.toLong() + 4L)) {
        val root = BigDecimal.pi(working).squareRoot(working)
        val prefactor = BigDecimal(2).dividedBy(root, working)
        return (prefactor * x).roundedToSignificantDigits(working)
    }
    val x2 = (x * x).roundedToSignificantDigits(working)
    val twoX2 = x2 + x2
    var term = x
    var sum = x
    var n = 0
    val tolerance = BigDecimal(BigInt.ONE, -(working + 2))
    while (true) {
        n += 1
        term = (term * twoX2).dividedBy(BigDecimal(2 * n + 1), working)
        sum = sum.adding(term, working)
        if (term.magnitude < sum.magnitude * tolerance) break
        if (n >= 200_000) throw MathException(MathError.Overflow)
    }
    val root = BigDecimal.pi(working).squareRoot(working)
    val prefactor = BigDecimal(2).dividedBy(root, working)
    return (prefactor * (-x2).exp(working) * sum).roundedToSignificantDigits(working)
}

private fun erfcFraction(x: BigDecimal, working: Int): BigDecimal {
    val x2 = (x * x).roundedToSignificantDigits(working)
    val tolerance = BigDecimal(BigInt.ONE, -(working + 2))
    var f = x
    var c = x
    var d = BigDecimal(0)
    var k = 0
    while (true) {
        k += 1
        val a = BigDecimal(k).halved
        d = x + a * d
        c = x + a.dividedBy(c, working)
        d = BigDecimal(1).dividedBy(d, working)
        val delta = (c * d).roundedToSignificantDigits(working)
        f = (f * delta).roundedToSignificantDigits(working)
        if ((delta - BigDecimal(1)).magnitude < tolerance) break
        if (k >= 200_000) throw MathException(MathError.Overflow)
    }
    val root = BigDecimal.pi(working).squareRoot(working)
    val prefactor = (-x2).exp(working).dividedBy(root, working)
    return prefactor.dividedBy(f, working)
}

fun BigDecimal.probit(precision: Int = BigDecimal.DEFAULT_PRECISION): BigDecimal {
    require(precision >= 1) { "Precision must be at least 1" }
    val one = BigDecimal(1)
    if (signum <= 0 || this >= one) throw MathException(MathError.Domain)
    val half = BigDecimal(BigInt(5), -1)
    if (this == half) return BigDecimal(0)
    val upper = this > half
    val tail = if (upper) one - this else this
    val z = lowerQuantile(tail, precision)
    return if (upper) -z else z
}

private fun lowerQuantile(q: BigDecimal, precision: Int): BigDecimal {
    val working = precision + 20
    var z = startingQuantile(q)
    val root2 = BigDecimal(2).squareRoot(working)
    val tau = (BigDecimal(2) * BigDecimal.pi(working)).squareRoot(working)
    val tolerance = BigDecimal(BigInt.ONE, -(precision + 4))
    repeat(12) {
        val argument = (-z).dividedBy(root2, working)
        val cdf = argument.erfc(working).halved
        val density = (-(z * z).halved).exp(working).dividedBy(tau, working)
        val step = (cdf - q).dividedBy(density, working)
        z = (z - step).roundedToSignificantDigits(working)
        if (step.magnitude <= z.magnitude * tolerance) return z.roundedToSignificantDigits(precision)
    }
    return z.roundedToSignificantDigits(precision)
}

private fun startingQuantile(q: BigDecimal): BigDecimal {
    val value = q.doubleValue
    if (value < 1e-300) {
        val l = q.ln(30)
        val a = -(l + l)
        val z2 = a - a.ln(30) - (BigDecimal(2) * BigDecimal.pi(30)).ln(30)
        return -z2.squareRoot(30)
    }
    var low = -40.0
    var high = 0.0
    repeat(80) {
        val middle = (low + high) / 2.0
        if (0.5 * SpecialDouble.erfc(-middle / SQRT_TWO) < value) low = middle else high = middle
    }
    return BigDecimal.parse(low.toString()) ?: BigDecimal(0)
}
