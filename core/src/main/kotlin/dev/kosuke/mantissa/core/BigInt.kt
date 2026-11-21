package dev.kosuke.mantissa.core

import java.math.BigInteger

/**
 * Arbitrary-precision signed integer backed by [BigInteger] with truncating division semantics
 * matching iOS Mantissa's `BigInt`. Zero is never negative.
 */
class BigInt internal constructor(
    internal val value: BigInteger,
) : Comparable<BigInt> {
    constructor() : this(BigInteger.ZERO)
    constructor(value: Int) : this(BigInteger.valueOf(value.toLong()))
    constructor(value: Long) : this(BigInteger.valueOf(value))

    val isZero: Boolean get() = value.signum() == 0
    val isEven: Boolean get() = !value.testBit(0)
    val isOne: Boolean get() = value == BigInteger.ONE
    val isNegative: Boolean get() = value.signum() < 0
    val signum: Int get() = value.signum()
    val bitWidth: Int get() = value.abs().bitLength()
    val magnitude: BigInt get() = if (isNegative) BigInt(value.abs()) else this
    val asLong: Long? get() = if (value.bitLength() <= 63) value.toLong() else null
    val asInt: Int? get() = if (value.bitLength() <= 31) value.toInt() else null

    /**
     * Raises `this` to [exponent], which must not be negative.
     */
    fun power(exponent: Int): BigInt {
        require(exponent >= 0) { "BigInt.power needs a non-negative exponent" }
        return BigInt(value.pow(exponent))
    }

    /**
     * Returns `(quotient, remainder)` truncated toward zero so `remainder` carries the dividend's sign.
     */
    fun quotientAndRemainder(divisor: BigInt): Pair<BigInt, BigInt> {
        require(!divisor.isZero) { "Division by zero" }
        val qr = value.divideAndRemainder(divisor.value)
        return BigInt(qr[0]) to BigInt(qr[1])
    }

    operator fun unaryMinus(): BigInt = BigInt(value.negate())
    operator fun plus(other: BigInt): BigInt = BigInt(value.add(other.value))
    operator fun minus(other: BigInt): BigInt = BigInt(value.subtract(other.value))
    operator fun times(other: BigInt): BigInt = BigInt(value.multiply(other.value))

    operator fun div(other: BigInt): BigInt {
        require(!other.isZero) { "Division by zero" }
        return BigInt(value.divide(other.value))
    }

    operator fun rem(other: BigInt): BigInt {
        require(!other.isZero) { "Division by zero" }
        return BigInt(value.remainder(other.value))
    }

    override fun compareTo(other: BigInt): Int = value.compareTo(other.value)

    override fun equals(other: Any?): Boolean =
        this === other || (other is BigInt && value == other.value)

    override fun hashCode(): Int = value.hashCode()
    override fun toString(): String = value.toString()

    companion object {
        val ZERO: BigInt = BigInt(BigInteger.ZERO)
        val ONE: BigInt = BigInt(BigInteger.ONE)
        val TEN: BigInt = BigInt(BigInteger.TEN)

        /**
         * Parses an optionally signed run of ASCII decimal digits, returning `null` for invalid inputs.
         */
        fun parse(text: String): BigInt? {
            if (text.isEmpty()) return null
            val first = text[0]
            val start = if (first == '+' || first == '-') 1 else 0
            if (start >= text.length) return null
            for (i in start until text.length) {
                val c = text[i]
                if (c < '0' || c > '9') return null
            }
            return BigInt(BigInteger(text))
        }

        /**
         * Returns the non-negative greatest common divisor of [a] and [b]; `gcd(0, 0)` is `0`.
         */
        fun gcd(a: BigInt, b: BigInt): BigInt = BigInt(a.value.gcd(b.value))
    }
}
