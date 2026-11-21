package dev.kosuke.mantissa.core

/** Constants and elementary transcendental functions on [BigDecimal] with 15 guard digits and cancellation handling. */

private const val GUARD_DIGITS = 15
private val EIGHT_TENTHS = BigDecimal(BigInt(8), -1)
private val SIXTEEN_TENTHS = BigDecimal(BigInt(16), -1)

private fun BigDecimal.isNegligibleSquare(precision: Int): Boolean {
    val order = decimalOrder ?: return true
    return 2L * order.toLong() <= -(precision.toLong() + 2L)
}

fun BigDecimal.Companion.pi(precision: Int = BigDecimal.DEFAULT_PRECISION): BigDecimal {
    require(precision >= 1) { "Precision must be at least 1" }
    val fixed = FixedPoint(precision + GUARD_DIGITS)
    return fixed.decimal(fixed.pi).roundedToSignificantDigits(precision)
}

fun BigDecimal.Companion.e(precision: Int = BigDecimal.DEFAULT_PRECISION): BigDecimal {
    require(precision >= 1) { "Precision must be at least 1" }
    val fixed = FixedPoint(precision + GUARD_DIGITS)
    return fixed.decimal(fixed.exponential(fixed.one)).roundedToSignificantDigits(precision)
}

fun BigDecimal.exp(precision: Int = BigDecimal.DEFAULT_PRECISION): BigDecimal {
    require(precision >= 1) { "Precision must be at least 1" }
    val order = decimalOrder ?: return BigDecimal(1)
    if (order > 9) throw MathException(MathError.Overflow)

    val fixed = FixedPoint(precision + GUARD_DIGITS + maxOf(order, 0))
    val ln10 = fixed.ln10
    val x = fixed.scaled(this)
    val decades = x.floorDividedBy(ln10)
    val value = fixed.exponential(x - decades * ln10)
    val decadeCount = decades.asInt ?: throw MathException(MathError.Overflow)
    return BigDecimal(value, decadeCount - fixed.digits).roundedToSignificantDigits(precision)
}

fun BigDecimal.ln(precision: Int = BigDecimal.DEFAULT_PRECISION): BigDecimal {
    require(precision >= 1) { "Precision must be at least 1" }
    val order = decimalOrder
    if (signum <= 0 || order == null) throw MathException(MathError.Domain)
    if (this == BigDecimal(1)) return BigDecimal(0)

    // Keep values in [0.1, 10) free of decade shifts so numbers near 1 avoid subtracting nearly equal logs.
    val decades = if (order == 0 || order == 1) 0 else order - 1
    var y = BigDecimal(significand, exponent - decades)
    var doublings = 0
    while (y >= SIXTEEN_TENTHS) {
        y = y.halved
        doublings -= 1
    }
    while (y < EIGHT_TENTHS) {
        y = y.doubled
        doublings += 1
    }

    var extra = 0
    if (doublings == 0 && decades == 0) {
        val deviation = y - BigDecimal(1)
        val deviationOrder = deviation.decimalOrder ?: return BigDecimal(0)
        if (-deviationOrder > precision + 5) return deviation.roundedToSignificantDigits(precision)
        extra = maxOf(0, -deviationOrder)
    }

    val fixed = FixedPoint(precision + GUARD_DIGITS + extra)
    val z = fixed.scaled(y)
    var result = BigInt(2) * fixed.arctanh(fixed.divide(z - fixed.one, z + fixed.one))
    if (doublings != 0) result -= BigInt(doublings) * fixed.ln2
    if (decades != 0) result += BigInt(decades) * fixed.ln10
    return fixed.decimal(result).roundedToSignificantDigits(precision)
}

fun BigDecimal.log(base: BigDecimal, precision: Int = BigDecimal.DEFAULT_PRECISION): BigDecimal {
    require(precision >= 1) { "Precision must be at least 1" }
    val working = precision + GUARD_DIGITS
    val numerator = ln(working)
    val denominator = base.ln(working)
    if (denominator.isZero) throw MathException(MathError.Domain)
    return numerator.dividedBy(denominator, precision)
}

fun BigDecimal.log10(precision: Int = BigDecimal.DEFAULT_PRECISION): BigDecimal =
    log(BigDecimal(10), precision)

fun BigDecimal.power(exponent: BigDecimal, precision: Int = BigDecimal.DEFAULT_PRECISION): BigDecimal {
    require(precision >= 1) { "Precision must be at least 1" }
    exponent.asLong?.let { return power(it, precision) }
    if (isZero) {
        if (exponent.isNegative) throw MathException(MathError.DivisionByZero)
        return this
    }
    if (isNegative) throw MathException(MathError.Domain)

    val rough = ln(20)
    val productOrder = maxOf((exponent * rough).decimalOrder ?: 0, 0)
    if (productOrder > 10) throw MathException(MathError.Overflow)
    val product = exponent * ln(precision + GUARD_DIGITS + productOrder)
    return product.exp(precision)
}

fun BigDecimal.sin(precision: Int = BigDecimal.DEFAULT_PRECISION): BigDecimal =
    sineAndCosine(precision).first

fun BigDecimal.cos(precision: Int = BigDecimal.DEFAULT_PRECISION): BigDecimal =
    sineAndCosine(precision).second

fun BigDecimal.tan(precision: Int = BigDecimal.DEFAULT_PRECISION): BigDecimal {
    require(precision >= 1) { "Precision must be at least 1" }
    val working = precision + GUARD_DIGITS
    val (sine, cosine) = sineAndCosine(working)
    return sine.dividedBy(cosine, precision)
}

private fun BigDecimal.sineAndCosine(precision: Int): Pair<BigDecimal, BigDecimal> {
    require(precision >= 1) { "Precision must be at least 1" }
    val order = decimalOrder ?: return this to BigDecimal(1)
    if (isNegligibleSquare(precision)) return roundedToSignificantDigits(precision) to BigDecimal(1)
    if (order > 1000) throw MathException(MathError.Overflow)

    val integerDigits = maxOf(order, 0)
    val needed = precision + 10 + integerDigits
    var extra = 0
    while (true) {
        val fixed = FixedPoint(precision + GUARD_DIGITS + integerDigits + extra)
        val halfPi = fixed.pi / BigInt(2)
        val x = fixed.scaled(this)
        val quarterTurns = (x + halfPi / BigInt(2)).floorDividedBy(halfPi)
        val r = x - quarterTurns * halfPi
        val significant = if (r.isZero) 0 else r.magnitude.decimalDigitCount
        if (significant < needed) {
            extra += needed - significant + 1
            continue
        }

        val sine = fixed.sine(r)
        val cosine = fixed.cosine(r)
        var turn = (quarterTurns % BigInt(4)).asInt ?: 0
        if (turn < 0) turn += 4
        val (sinValue, cosValue) = when (turn) {
            0 -> sine to cosine
            1 -> cosine to -sine
            2 -> -sine to -cosine
            else -> -cosine to sine
        }
        return fixed.decimal(sinValue).roundedToSignificantDigits(precision) to
            fixed.decimal(cosValue).roundedToSignificantDigits(precision)
    }
}

fun BigDecimal.arctangent(precision: Int = BigDecimal.DEFAULT_PRECISION): BigDecimal {
    require(precision >= 1) { "Precision must be at least 1" }
    val order = decimalOrder ?: return this
    if (isNegligibleSquare(precision)) return roundedToSignificantDigits(precision)
    if (order > precision + GUARD_DIGITS) {
        val quarterTurn = (BigDecimal.pi(precision + GUARD_DIGITS) * BigDecimal(BigInt(5), -1))
            .roundedToSignificantDigits(precision)
        return if (isNegative) -quarterTurn else quarterTurn
    }

    val fixed = FixedPoint(precision + GUARD_DIGITS + maxOf(0, -order))
    val invert = magnitude > BigDecimal(1)
    val a = fixed.scaled(magnitude)
    var t = if (invert) fixed.divide(fixed.one, a) else a
    val halvings = 4
    repeat(halvings) {
        val root = fixed.squareRoot(fixed.one + fixed.multiply(t, t))
        t = fixed.divide(t, fixed.one + root)
    }
    var result = fixed.arctan(t) * BigInt(1 shl halvings)
    if (invert) result = fixed.pi / BigInt(2) - result
    return fixed.decimal(if (isNegative) -result else result).roundedToSignificantDigits(precision)
}

fun BigDecimal.arcsine(precision: Int = BigDecimal.DEFAULT_PRECISION): BigDecimal {
    require(precision >= 1) { "Precision must be at least 1" }
    val one = BigDecimal(1)
    if (magnitude > one) throw MathException(MathError.Domain)
    if (isNegligibleSquare(precision)) return roundedToSignificantDigits(precision)
    if (magnitude == one) {
        val halfPi = BigDecimal.pi(precision + 2).halved.roundedToSignificantDigits(precision)
        return if (isNegative) -halfPi else halfPi
    }
    val working = precision + GUARD_DIGITS
    val root = (one - this * this).squareRoot(working)
    return dividedBy(root, working).arctangent(precision)
}

fun BigDecimal.arccosine(precision: Int = BigDecimal.DEFAULT_PRECISION): BigDecimal {
    require(precision >= 1) { "Precision must be at least 1" }
    val one = BigDecimal(1)
    if (magnitude > one) throw MathException(MathError.Domain)
    val order = decimalOrder
    if (order == null || -(order.toLong()) > precision.toLong() + 5L) {
        return BigDecimal.pi(precision + 2).halved.roundedToSignificantDigits(precision)
    }
    if (this == one) return BigDecimal(0)
    if (this == -one) return BigDecimal.pi(precision)

    val working = precision + GUARD_DIGITS
    val root = (one - this * this).squareRoot(working)
    val positive = root.dividedBy(magnitude, working).arctangent(working)
    if (!isNegative) return positive.roundedToSignificantDigits(precision)
    return (BigDecimal.pi(working) - positive).roundedToSignificantDigits(precision)
}

fun BigDecimal.sinh(precision: Int = BigDecimal.DEFAULT_PRECISION): BigDecimal {
    require(precision >= 1) { "Precision must be at least 1" }
    val order = decimalOrder ?: return this
    if (isNegligibleSquare(precision)) return roundedToSignificantDigits(precision)
    val (up, down) = hyperbolicParts(precision + GUARD_DIGITS + maxOf(0, -order))
    val half = down?.let { (up - it).halved } ?: up.halved
    return (if (isNegative) -half else half).roundedToSignificantDigits(precision)
}

fun BigDecimal.cosh(precision: Int = BigDecimal.DEFAULT_PRECISION): BigDecimal {
    require(precision >= 1) { "Precision must be at least 1" }
    if (decimalOrder == null) return BigDecimal(1)
    val (up, down) = hyperbolicParts(precision + GUARD_DIGITS)
    return (down?.let { (up + it).halved } ?: up.halved).roundedToSignificantDigits(precision)
}

fun BigDecimal.tanh(precision: Int = BigDecimal.DEFAULT_PRECISION): BigDecimal {
    require(precision >= 1) { "Precision must be at least 1" }
    val order = decimalOrder ?: return this
    if (isNegligibleSquare(precision)) return roundedToSignificantDigits(precision)
    val working = precision + GUARD_DIGITS + maxOf(0, -order)
    if (magnitude.doubleValue > 1.16 * (working + 5).toDouble()) {
        return BigDecimal(if (isNegative) -1 else 1)
    }
    val (up, down) = hyperbolicParts(working)
    if (down == null) return BigDecimal(if (isNegative) -1 else 1)
    val ratio = (up - down).dividedBy(up + down, precision)
    return if (isNegative) -ratio else ratio
}

private fun BigDecimal.hyperbolicParts(working: Int): Pair<BigDecimal, BigDecimal?> {
    val up = magnitude.exp(working)
    if (magnitude.doubleValue > 2.31 * (working + 5).toDouble()) return up to null
    return up to BigDecimal(1).dividedBy(up, working)
}

fun BigDecimal.asinh(precision: Int = BigDecimal.DEFAULT_PRECISION): BigDecimal {
    require(precision >= 1) { "Precision must be at least 1" }
    val order = decimalOrder ?: return this
    if (isNegligibleSquare(precision)) return roundedToSignificantDigits(precision)
    val working = precision + GUARD_DIGITS + maxOf(0, -order)
    val value = if (order > working + 5) {
        magnitude.doubled.ln(working)
    } else {
        val root = (magnitude * magnitude + BigDecimal(1)).squareRoot(working)
        (magnitude + root).ln(working)
    }
    return (if (isNegative) -value else value).roundedToSignificantDigits(precision)
}

fun BigDecimal.acosh(precision: Int = BigDecimal.DEFAULT_PRECISION): BigDecimal {
    require(precision >= 1) { "Precision must be at least 1" }
    val one = BigDecimal(1)
    if (this < one) throw MathException(MathError.Domain)
    if (this == one) return BigDecimal(0)
    val order = decimalOrder!!
    if (order > precision + GUARD_DIGITS + 5) return doubled.ln(precision)

    var extra = 0
    if (order <= 1) {
        val deviation = this - one
        val deviationOrder = deviation.decimalOrder ?: 0
        if (-deviationOrder > precision + 5) return deviation.doubled.squareRoot(precision)
        extra = maxOf(0, -deviationOrder)
    }

    val working = precision + GUARD_DIGITS + extra
    val root = (this * this - one).squareRoot(working)
    return (this + root).ln(precision)
}

fun BigDecimal.atanh(precision: Int = BigDecimal.DEFAULT_PRECISION): BigDecimal {
    require(precision >= 1) { "Precision must be at least 1" }
    val one = BigDecimal(1)
    if (magnitude >= one) throw MathException(MathError.Domain)
    val order = decimalOrder ?: return this
    if (isNegligibleSquare(precision)) return roundedToSignificantDigits(precision)
    val working = precision + GUARD_DIGITS + maxOf(0, -order)
    val ratio = (one + this).dividedBy(one - this, working)
    return ratio.ln(working).halved.roundedToSignificantDigits(precision)
}
