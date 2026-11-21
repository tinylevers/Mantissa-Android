package dev.kosuke.mantissa.core

import kotlin.math.abs

/**
 * Canonical exact fraction of two [BigInt]s, always reduced to lowest terms with a positive denominator.
 */
class Rational(
    numerator: BigInt,
    denominator: BigInt = BigInt.ONE,
) : Comparable<Rational> {
    val numerator: BigInt
    val denominator: BigInt

    init {
        require(!denominator.isZero) { "A fraction needs a non-zero denominator" }
        var num = numerator
        var den = denominator
        if (den.isNegative) {
            num = -num
            den = -den
        }
        val divisor = BigInt.gcd(num, den)
        if (!divisor.isOne) {
            num /= divisor
            den /= divisor
        }
        this.numerator = num
        this.denominator = den
    }

    constructor(numerator: Long, denominator: Long = 1L) : this(BigInt(numerator), BigInt(denominator))
    constructor(numerator: Int, denominator: Int = 1) : this(BigInt(numerator), BigInt(denominator))

    val isZero: Boolean get() = numerator.isZero
    val isInteger: Boolean get() = denominator.isOne
    val isNegative: Boolean get() = numerator.isNegative
    val signum: Int get() = numerator.signum

    val reciprocal: Rational
        get() {
            require(!isZero) { "Division by zero" }
            return Rational(denominator, numerator)
        }

    val magnitude: Rational get() = if (isNegative) -this else this

    /**
     * Raises `this` to an integer [exponent]; negative exponents require a non-zero value.
     */
    fun power(exponent: Int): Rational {
        if (exponent < 0) {
            val base = reciprocal
            if (exponent == Int.MIN_VALUE) {
                if (base.magnitude == ONE) return ONE
                throw IllegalArgumentException("Exponent overflow in Rational.power")
            }
            return base.power(-exponent)
        }
        return Rational(numerator.power(exponent), denominator.power(exponent))
    }

    operator fun unaryMinus(): Rational = Rational(-numerator, denominator)

    operator fun plus(other: Rational): Rational =
        Rational(numerator * other.denominator + other.numerator * denominator, denominator * other.denominator)

    operator fun minus(other: Rational): Rational = this + (-other)

    operator fun times(other: Rational): Rational =
        Rational(numerator * other.numerator, denominator * other.denominator)

    operator fun div(other: Rational): Rational = this * other.reciprocal

    override fun compareTo(other: Rational): Int =
        (numerator * other.denominator).compareTo(other.numerator * denominator)

    override fun equals(other: Any?): Boolean =
        this === other || (other is Rational && numerator == other.numerator && denominator == other.denominator)

    override fun hashCode(): Int = 31 * numerator.hashCode() + denominator.hashCode()

    override fun toString(): String = if (isInteger) numerator.toString() else "$numerator/$denominator"

    companion object {
        val ZERO: Rational = Rational(BigInt.ZERO)
        val ONE: Rational = Rational(BigInt.ONE)

        /**
         * Parses a decimal literal such as `12`, `-1.25`, `.5`, or `2.5e-3`, rejecting exponents beyond ±10,000.
         */
        fun parseDecimal(text: String): Rational? {
            val parts = parseDecimalParts(text, maxExponentMagnitude = 10_000) ?: return null
            val scale = BigInt.power10(abs(parts.exponent))
            val value = if (parts.exponent >= 0) Rational(parts.digits * scale) else Rational(parts.digits, scale)
            return if (parts.negative) -value else value
        }
    }
}
