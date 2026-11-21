package dev.kosuke.mantissa.core

import java.math.BigInteger
import kotlin.math.abs
import kotlin.math.log10

/**
 * Arbitrary-precision decimal number `significand * 10^exponent` in canonical form
 * (no trailing zeros in [significand]; zero is `0 * 10^0`).
 *
 * `+`, `-`, and `*` are exact. Division, roots, and transcendental functions take a [precision]
 * (significant digits) and round half away from zero once at the end.
 */
class BigDecimal(
    significand: BigInt,
    exponent: Int = 0,
) : Comparable<BigDecimal> {
    val significand: BigInt
    val exponent: Int

    init {
        if (significand.isZero) {
            this.significand = BigInt.ZERO
            this.exponent = 0
        } else {
            var v = significand.value
            var exp = exponent
            // Only even integers can be divisible by 10, so odd significands need no division checks.
            if (!v.testBit(0)) {
                val billion = BigInteger.valueOf(1_000_000_000L)
                val ten = BigInteger.TEN
                while (true) {
                    val qr = v.divideAndRemainder(billion)
                    if (qr[1].signum() != 0) break
                    v = qr[0]
                    exp += 9
                }
                while (true) {
                    val qr = v.divideAndRemainder(ten)
                    if (qr[1].signum() != 0) break
                    v = qr[0]
                    exp += 1
                }
            }
            this.significand = BigInt(v)
            this.exponent = exp
        }
    }

    constructor(value: Long) : this(BigInt(value), 0)
    constructor(value: Int) : this(BigInt(value), 0)

    val isZero: Boolean get() = significand.isZero
    val isNegative: Boolean get() = significand.isNegative
    val signum: Int get() = significand.signum
    val isInteger: Boolean get() = exponent >= 0
    val magnitude: BigDecimal get() = if (isNegative) -this else this

    val decimalOrder: Int?
        get() = if (isZero) null else significand.decimalDigitCount + exponent

    val rational: Rational
        get() = if (exponent >= 0) {
            Rational(significand * BigInt.power10(exponent))
        } else {
            Rational(significand, BigInt.power10(-exponent))
        }

    val doubleValue: Double get() = toString().toDoubleOrNull() ?: 0.0

    val floor: BigInt
        get() = if (exponent >= 0) {
            significand * BigInt.power10(exponent)
        } else {
            significand.floorDividedBy(BigInt.power10(-exponent))
        }

    val asLong: Long?
        get() {
            if (isZero) return 0L
            if (!isInteger) return null
            val order = decimalOrder ?: return 0L
            if (order > 19) return null
            return (significand * BigInt.power10(exponent)).asLong
        }

    val asInt: Int?
        get() = asLong?.let { if (it in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()) it.toInt() else null }

    internal val doubled: BigDecimal get() = BigDecimal(significand * BigInt(2), exponent)
    internal val halved: BigDecimal get() = BigDecimal(significand * BigInt(5), exponent - 1)

    /**
     * Rounds half away from zero to [digits] significant digits.
     */
    fun roundedToSignificantDigits(digits: Int): BigDecimal {
        require(digits >= 1) { "Significant digits must be at least 1" }
        val count = significand.decimalDigitCount
        return if (count <= digits) this else droppingLowDigits(count - digits)
    }

    /**
     * Rounds half away from zero to [places] digits after the decimal point (or before when negative).
     */
    fun roundedToPlaces(places: Int): BigDecimal {
        val dropLong = -places.toLong() - exponent.toLong()
        if (dropLong <= 0L) return this
        if (dropLong > significand.decimalDigitCount.toLong()) return BigDecimal(0)
        return droppingLowDigits(dropLong.toInt())
    }

    private fun droppingLowDigits(count: Int): BigDecimal {
        val divisor = BigInt.power10(count)
        var (quotient, remainder) = significand.magnitude.quotientAndRemainder(divisor)
        if (remainder + remainder >= divisor) {
            quotient += BigInt.ONE
        }
        return BigDecimal(if (isNegative) -quotient else quotient, exponent + count)
    }

    operator fun unaryMinus(): BigDecimal = BigDecimal(-significand, exponent)

    operator fun plus(other: BigDecimal): BigDecimal {
        if (isZero) return other
        if (other.isZero) return this
        val targetExponent = minOf(exponent, other.exponent)
        return BigDecimal(
            alignedSignificand(targetExponent) + other.alignedSignificand(targetExponent),
            targetExponent,
        )
    }

    operator fun minus(other: BigDecimal): BigDecimal = this + (-other)

    operator fun times(other: BigDecimal): BigDecimal =
        BigDecimal(significand * other.significand, exponent + other.exponent)

    /**
     * Computes `this + other` rounded to [precision] significant digits without aligning operands
     * separated by more than `precision + 3` orders of magnitude.
     */
    fun adding(other: BigDecimal, precision: Int): BigDecimal {
        require(precision >= 1) { "Precision must be at least 1" }
        val order = decimalOrder
        val otherOrder = other.decimalOrder
        if (order == null || otherOrder == null) {
            return (if (isZero) other else this).roundedToSignificantDigits(precision)
        }
        if (order.toLong() - otherOrder.toLong() > precision.toLong() + 3L) {
            return roundedToSignificantDigits(precision)
        }
        if (otherOrder.toLong() - order.toLong() > precision.toLong() + 3L) {
            return other.roundedToSignificantDigits(precision)
        }
        return (this + other).roundedToSignificantDigits(precision)
    }

    private fun alignedSignificand(targetExponent: Int): BigInt {
        val gap = exponent.toLong() - targetExponent.toLong()
        require(gap in 0L..100_000_000L) { "Exponents are too far apart to add exactly" }
        return if (gap == 0L) significand else significand * BigInt.power10(gap.toInt())
    }

    /**
     * Computes `this / divisor` rounded half away from zero to [precision] significant digits.
     */
    fun dividedBy(divisor: BigDecimal, precision: Int = DEFAULT_PRECISION): BigDecimal {
        require(precision >= 1) { "Precision must be at least 1" }
        if (divisor.isZero) throw MathException(MathError.DivisionByZero)
        if (isZero) return this
        val numeratorDigits = significand.decimalDigitCount
        val divisorDigits = divisor.significand.decimalDigitCount
        val shift = maxOf(0, precision + 2 + divisorDigits - numeratorDigits)
        val (quotient, remainder) = (significand.magnitude * BigInt.power10(shift))
            .quotientAndRemainder(divisor.significand.magnitude)
        return roundedQuotient(
            quotient = quotient,
            hasRemainder = !remainder.isZero,
            exponent = exponent - divisor.exponent - shift,
            negative = isNegative != divisor.isNegative,
            precision = precision,
        )
    }

    /**
     * Computes the principal square root rounded to [precision] significant digits.
     */
    fun squareRoot(precision: Int = DEFAULT_PRECISION): BigDecimal {
        require(precision >= 1) { "Precision must be at least 1" }
        if (isNegative) throw MathException(MathError.Domain)
        if (isZero) return this

        var radicand = significand
        var exp = exponent
        if ((exp and 1) != 0) {
            radicand *= BigInt.TEN
            exp -= 1
        }
        val pairs = maxOf(0, (2 * (precision + 2) - radicand.decimalDigitCount + 1) / 2)
        radicand *= BigInt.power10(2 * pairs)
        val root = radicand.integerSquareRoot()
        return roundedQuotient(
            quotient = root,
            hasRemainder = root * root != radicand,
            exponent = exp / 2 - pairs,
            negative = false,
            precision = precision,
        )
    }

    /**
     * Raises `this` to an integer [exponent], rounded to [precision] significant digits.
     * `0^0` throws [MathError.Domain].
     */
    fun power(exponent: Long, precision: Int = DEFAULT_PRECISION): BigDecimal {
        require(precision >= 1) { "Precision must be at least 1" }
        if (isZero) {
            if (exponent == 0L) throw MathException(MathError.Domain)
            if (exponent < 0L) throw MathException(MathError.DivisionByZero)
            return this
        }
        if (exponent == 0L) return BigDecimal(1)

        val expMag: ULong = if (exponent < 0L) (0uL - exponent.toULong()) else exponent.toULong()
        val approximate = magnitude.doubleValue
        val digitsPerFactor = if (approximate.isFinite() && approximate > 0.0) {
            abs(log10(approximate))
        } else {
            abs((decimalOrder ?: 0).toDouble())
        }
        if (digitsPerFactor * expMag.toDouble() >= 1_000_000_000.0) {
            throw MathException(MathError.Overflow)
        }

        val exponentBits = 64 - expMag.countLeadingZeroBits()
        val working = precision + 10 + exponentBits
        var result = BigDecimal(1)
        var base = roundedToSignificantDigits(working)
        var remaining = expMag
        while (remaining > 0uL) {
            if ((remaining and 1uL) == 1uL) {
                result = (result * base).roundedToSignificantDigits(working)
            }
            remaining = remaining shr 1
            if (remaining > 0uL) {
                base = (base * base).roundedToSignificantDigits(working)
            }
        }
        return if (exponent < 0L) {
            BigDecimal(1).dividedBy(result, precision)
        } else {
            result.roundedToSignificantDigits(precision)
        }
    }

    fun power(exponent: Int, precision: Int = DEFAULT_PRECISION): BigDecimal =
        power(exponent.toLong(), precision)

    override fun compareTo(other: BigDecimal): Int {
        val s1 = signum
        val s2 = other.signum
        if (s1 != s2) return s1.compareTo(s2)
        val lhsOrder = decimalOrder ?: return 0
        val rhsOrder = other.decimalOrder ?: return 0
        if (lhsOrder != rhsOrder) {
            return if (isNegative) rhsOrder.compareTo(lhsOrder) else lhsOrder.compareTo(rhsOrder)
        }
        val targetExponent = minOf(exponent, other.exponent)
        return alignedSignificand(targetExponent).compareTo(other.alignedSignificand(targetExponent))
    }

    override fun equals(other: Any?): Boolean =
        this === other || (other is BigDecimal && significand == other.significand && exponent == other.exponent)

    override fun hashCode(): Int = 31 * significand.hashCode() + exponent

    override fun toString(): String {
        if (isZero) return "0"
        val digits = significand.magnitude.toString()
        val sign = if (isNegative) "-" else ""
        val scientificExponent = exponent.toLong() + digits.length.toLong() - 1L
        if (exponent >= 0 && scientificExponent < 21L) {
            return sign + digits + "0".repeat(exponent)
        }
        if (exponent < 0 && scientificExponent >= -6L) {
            if (scientificExponent >= 0L) {
                val split = digits.length + exponent
                return sign + digits.substring(0, split) + "." + digits.substring(split)
            }
            return sign + "0." + "0".repeat((-scientificExponent - 1L).toInt()) + digits
        }
        val mantissa = if (digits.length == 1) digits else digits.substring(0, 1) + "." + digits.substring(1)
        val expSign = if (scientificExponent >= 0L) "+" else "-"
        val expMag = abs(scientificExponent)
        return "$sign${mantissa}e$expSign$expMag"
    }

    companion object {
        const val DEFAULT_PRECISION: Int = 50

        /**
         * Parses a decimal literal such as `12`, `-1.25`, `.5`, or `2.5e-30`, rejecting exponents beyond ±1,000,000,000.
         */
        fun parse(text: String): BigDecimal? {
            val parts = parseDecimalParts(text, maxExponentMagnitude = 1_000_000_000) ?: return null
            return BigDecimal(if (parts.negative) -parts.digits else parts.digits, parts.exponent)
        }

        /**
         * Converts [value] to a [BigDecimal] rounded to [precision] significant digits.
         */
        fun fromRational(value: Rational, precision: Int = DEFAULT_PRECISION): BigDecimal =
            BigDecimal(value.numerator).dividedBy(BigDecimal(value.denominator), precision)

        internal fun roundedQuotient(
            quotient: BigInt,
            hasRemainder: Boolean,
            exponent: Int,
            negative: Boolean,
            precision: Int,
        ): BigDecimal {
            var q = quotient
            var exp = exponent
            if (hasRemainder) {
                // Append a synthetic 1 digit so half-way rounding knows the exact magnitude is strictly larger.
                q = q * BigInt.TEN + BigInt.ONE
                exp -= 1
            }
            return BigDecimal(if (negative) -q else q, exp).roundedToSignificantDigits(precision)
        }
    }
}
