package dev.kosuke.mantissa.core

import java.math.BigInteger
import kotlin.math.abs

/**
 * `10` raised to [exponent], which must not be negative.
 */
fun BigInt.Companion.power10(exponent: Int): BigInt {
    require(exponent >= 0) { "BigInt.power10 needs a non-negative exponent" }
    return when (exponent) {
        0 -> BigInt.ONE
        1 -> BigInt.TEN
        else -> BigInt(BigInteger.TEN.pow(exponent))
    }
}

/**
 * Number of decimal digits in the magnitude; 1 for zero.
 */
val BigInt.decimalDigitCount: Int
    get() {
        if (isZero) return 1
        // 2^(b-1) <= magnitude < 2^b, so estimate with b*log10(2) and adjust in both directions.
        var digits = ((bitWidth - 1).toDouble() * 0.301_029_995_663_981_2).toInt() + 1
        val absValue = magnitude
        while (digits > 1 && absValue < BigInt.power10(digits - 1)) {
            digits -= 1
        }
        while (absValue >= BigInt.power10(digits)) {
            digits += 1
        }
        return digits
    }

/**
 * Largest integer whose square is at most `this` (must be non-negative).
 * Implemented with Newton's method for Android API 26 compatibility.
 */
fun BigInt.integerSquareRoot(): BigInt {
    require(!isNegative) { "The square root of a negative number is not an integer" }
    if (isZero) return this
    // Newton's method from above: 2^ceil(bitWidth/2) >= sqrt(n); iterates decrease to floor(sqrt(n)).
    val n = value
    var guess = BigInteger.ONE.shiftLeft((bitWidth + 1) / 2)
    while (true) {
        val next = guess.add(n.divide(guess)).shiftRight(1)
        if (next >= guess) return BigInt(guess)
        guess = next
    }
}

/**
 * Quotient rounded toward negative infinity (unlike `/`, which truncates toward zero).
 */
fun BigInt.floorDividedBy(divisor: BigInt): BigInt {
    val (quotient, remainder) = quotientAndRemainder(divisor)
    if (!remainder.isZero && remainder.isNegative != divisor.isNegative) {
        return quotient - BigInt.ONE
    }
    return quotient
}

/**
 * Parsed components of a decimal literal before constructing a [Rational] or [BigDecimal].
 */
internal data class ParsedDecimalParts(
    val negative: Boolean,
    val digits: BigInt,
    val exponent: Int,
)

/**
 * Strictly parses an ASCII decimal literal such as `12`, `-1.25`, `.5`, or `2.5e-30` with exponent
 * magnitude bounded by [maxExponentMagnitude].
 */
internal fun parseDecimalParts(text: String, maxExponentMagnitude: Int): ParsedDecimalParts? {
    if (text.isEmpty()) return null
    var start = 0
    var negative = false
    val first = text[0]
    if (first == '-' || first == '+') {
        negative = first == '-'
        start = 1
    }
    var rest = text.substring(start)

    var exponent = 0
    val marker = rest.indexOfFirst { it == 'e' || it == 'E' }
    if (marker >= 0) {
        val expValue = parseBoundedAsciiInt(rest.substring(marker + 1), maxExponentMagnitude) ?: return null
        exponent = expValue
        rest = rest.substring(0, marker)
    }

    val point = rest.indexOf('.')
    val integerPart: String
    val fractionPart: String
    if (point >= 0) {
        integerPart = rest.substring(0, point)
        fractionPart = rest.substring(point + 1)
    } else {
        integerPart = rest
        fractionPart = ""
    }

    val digitText = integerPart + fractionPart
    if (digitText.isEmpty()) return null
    for (i in 0 until digitText.length) {
        val c = digitText[i]
        if (c < '0' || c > '9') return null
    }
    val digits = BigInt.parse(digitText) ?: return null
    val totalExponent = exponent.toLong() - fractionPart.length.toLong()
    if (abs(totalExponent) > Int.MAX_VALUE.toLong()) return null
    return ParsedDecimalParts(negative = negative, digits = digits, exponent = totalExponent.toInt())
}

/**
 * Strictly parses an optionally signed ASCII decimal integer whose magnitude is at most [maxMagnitude].
 */
private fun parseBoundedAsciiInt(text: String, maxMagnitude: Int): Int? {
    if (text.isEmpty()) return null
    var start = 0
    var negative = false
    val first = text[0]
    if (first == '-' || first == '+') {
        negative = first == '-'
        start = 1
    }
    if (start >= text.length) return null
    var magnitude = 0L
    val limit = maxMagnitude.toLong()
    for (i in start until text.length) {
        val c = text[i]
        if (c < '0' || c > '9') return null
        magnitude = magnitude * 10L + (c - '0').toLong()
        if (magnitude > limit) return null
    }
    return if (negative) (-magnitude).toInt() else magnitude.toInt()
}
