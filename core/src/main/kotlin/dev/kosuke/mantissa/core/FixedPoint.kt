package dev.kosuke.mantissa.core

/**
 * Fixed-point arithmetic on [BigInt]: a value `v` stands for `v / 10^digits`.
 * Used internally by transcendental functions with guard digits and truncation toward zero.
 */
internal class FixedPoint(val digits: Int) {
    val one: BigInt = BigInt.power10(digits)

    fun multiply(a: BigInt, b: BigInt): BigInt = (a * b) / one

    fun divide(a: BigInt, b: BigInt): BigInt = (a * one) / b

    fun squareRoot(a: BigInt): BigInt = (a * one).integerSquareRoot()

    fun scaled(x: BigDecimal): BigInt {
        val shift = x.exponent.toLong() + digits.toLong()
        if (shift >= 0L) return x.significand * BigInt.power10(shift.toInt())
        if (-shift > x.significand.decimalDigitCount.toLong()) return BigInt.ZERO
        return x.significand / BigInt.power10((-shift).toInt())
    }

    fun decimal(a: BigInt): BigDecimal = BigDecimal(a, -digits)

    /** π by Machin's formula: `16 atan(1/5) - 4 atan(1/239)`. */
    val pi: BigInt
        get() = BigInt(16) * reciprocalArcSeries(5, alternating = true) -
            BigInt(4) * reciprocalArcSeries(239, alternating = true)

    /** `ln 2 = 2 atanh(1/3)`. */
    val ln2: BigInt get() = BigInt(2) * reciprocalArcSeries(3, alternating = false)

    /** `ln 10 = 3 ln 2 + ln(5/4) = 6 atanh(1/3) + 2 atanh(1/9)`. */
    val ln10: BigInt
        get() = BigInt(6) * reciprocalArcSeries(3, alternating = false) +
            BigInt(2) * reciprocalArcSeries(9, alternating = false)

    fun arctanh(t: BigInt): BigInt = arcSeries(t, alternating = false)

    fun arctan(t: BigInt): BigInt = arcSeries(t, alternating = true)

    fun sine(r: BigInt): BigInt {
        val rSquared = multiply(r, r)
        var term = r
        var sum = r
        var k = 1L
        while (true) {
            term = -multiply(term, rSquared) / BigInt((2L * k) * (2L * k + 1L))
            if (term.isZero) return sum
            sum += term
            k += 1L
        }
    }

    fun cosine(r: BigInt): BigInt {
        val rSquared = multiply(r, r)
        var term = one
        var sum = one
        var k = 1L
        while (true) {
            term = -multiply(term, rSquared) / BigInt((2L * k - 1L) * (2L * k))
            if (term.isZero) return sum
            sum += term
            k += 1L
        }
    }

    /**
     * Computes `e^r` for `0 <= r <= ln 10` by halving `r` ten times before Taylor evaluation
     * and squaring ten times afterward.
     */
    fun exponential(r: BigInt): BigInt {
        val halvings = 10
        val reduced = r / BigInt(1 shl halvings)
        var term = one
        var sum = one
        var k = 1
        while (true) {
            term = multiply(term, reduced) / BigInt(k)
            if (term.isZero) break
            sum += term
            k += 1
        }
        repeat(halvings) {
            sum = multiply(sum, sum)
        }
        return sum
    }

    private fun reciprocalArcSeries(n: Int, alternating: Boolean): BigInt {
        val nSquared = BigInt(n.toLong() * n.toLong())
        var power = one / BigInt(n)
        var sum = power
        var k = 1L
        while (true) {
            power /= nSquared
            if (power.isZero) return sum
            val term = power / BigInt(2L * k + 1L)
            sum = if (alternating && (k and 1L) == 1L) sum - term else sum + term
            k += 1L
        }
    }

    private fun arcSeries(t: BigInt, alternating: Boolean): BigInt {
        val tSquared = multiply(t, t)
        var power = t
        var sum = t
        var k = 1L
        while (true) {
            power = multiply(power, tSquared)
            if (power.isZero) return sum
            val term = power / BigInt(2L * k + 1L)
            sum = if (alternating && (k and 1L) == 1L) sum - term else sum + term
            k += 1L
        }
    }
}
