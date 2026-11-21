package dev.kosuke.mantissa.core

/**
 * Integer helpers for the exact layer: trial-division factoring, factorials, counting, and exact logarithms.
 */
object NumberTheory {
    data class PrimePower(val prime: BigInt, val exponent: Int)
    data class Factorization(val primes: List<PrimePower>, val cofactor: BigInt)

    const val MAX_EXACT_BITS: Int = 70_000
    const val LARGEST_FACTORIAL_ARGUMENT: Int = 6265

    private const val NATIVE_LIMIT: Long = 1_000_000L
    private const val BIG_LIMIT: Int = 50_000

    /**
     * Factors a positive integer by trial division up to 10^6 for 64-bit values or 50,000 for larger ones.
     */
    fun factor(value: BigInt): Factorization {
        require(value.signum > 0) { "Only positive integers can be factored" }
        value.asLong?.let { return factorNative(it) }
        return factorBig(value)
    }

    private fun factorNative(value: Long): Factorization {
        var remaining = value
        val primes = ArrayList<PrimePower>()

        fun divideOut(divisor: Long) {
            var count = 0
            while (remaining % divisor == 0L) {
                remaining /= divisor
                count += 1
            }
            if (count > 0) primes.add(PrimePower(BigInt(divisor), count))
        }

        divideOut(2L)
        var divisor = 3L
        while (divisor <= NATIVE_LIMIT && divisor * divisor <= remaining) {
            divideOut(divisor)
            divisor += 2L
        }
        if (remaining == 1L) return Factorization(primes, BigInt.ONE)
        if (divisor * divisor > remaining) {
            primes.add(PrimePower(BigInt(remaining), 1))
            return Factorization(primes, BigInt.ONE)
        }
        return Factorization(primes, BigInt(remaining))
    }

    private fun factorBig(value: BigInt): Factorization {
        var remaining = value
        val primes = ArrayList<PrimePower>()

        fun divideOut(divisor: Int) {
            val factor = BigInt(divisor)
            var count = 0
            while (true) {
                val (quotient, remainder) = remaining.quotientAndRemainder(factor)
                if (!remainder.isZero) break
                remaining = quotient
                count += 1
            }
            if (count > 0) primes.add(PrimePower(factor, count))
        }

        divideOut(2)
        var divisor = 3
        while (divisor <= BIG_LIMIT) {
            divideOut(divisor)
            divisor += 2
        }
        if (remaining.isOne) return Factorization(primes, BigInt.ONE)
        val bound = BigInt(divisor)
        if (bound * bound > remaining) {
            primes.add(PrimePower(remaining, 1))
            return Factorization(primes, BigInt.ONE)
        }
        return Factorization(primes, remaining)
    }

    /**
     * Computes `n!`, or `null` when [n] is negative or exceeds [LARGEST_FACTORIAL_ARGUMENT].
     */
    fun factorial(n: Int): BigInt? {
        if (n < 0 || n > LARGEST_FACTORIAL_ARGUMENT) return null
        return if (n < 2) BigInt.ONE else product(2, n)
    }

    private fun product(first: Int, last: Int): BigInt {
        if (last - first < 4) {
            var small = 1L
            for (factor in first..last) {
                small *= factor.toLong()
            }
            return BigInt(small)
        }
        val middle = first + (last - first) / 2
        return product(first, middle) * product(middle + 1, last)
    }

    /**
     * Computes `C(n, r)`, or `null` when out of range or larger than [MAX_EXACT_BITS].
     */
    fun combinations(n: Int, r: Int): BigInt? {
        if (n < 0 || r < 0 || r > n) return null
        val k = minOf(r, n - r)
        var result = BigInt.ONE
        if (k >= 1) {
            for (index in 1..k) {
                result = result * BigInt(n - k + index) / BigInt(index)
                if (result.bitWidth > MAX_EXACT_BITS) return null
            }
        }
        return result
    }

    /**
     * Computes `P(n, r)`, or `null` when out of range or larger than [MAX_EXACT_BITS].
     */
    fun permutations(n: Int, r: Int): BigInt? {
        if (n < 0 || r < 0 || r > n) return null
        var result = BigInt.ONE
        if (r >= 1) {
            for (index in 0 until r) {
                result *= BigInt(n - index)
                if (result.bitWidth > MAX_EXACT_BITS) return null
            }
        }
        return result
    }

    /**
     * Returns `t` such that `base^t == value` for positive rationals with `base != 1`, or `null` if none exists.
     */
    fun exactLogarithm(value: Rational, base: Rational): Rational? {
        if (value.signum <= 0 || base.signum <= 0 || base == Rational.ONE) return null
        val valueVector = primeVector(value)
        val baseVector = primeVector(base)
        val pivot = baseVector.entries.firstOrNull { it.value != 0 } ?: return null
        val ratio = Rational(valueVector[pivot.key] ?: 0) / Rational(pivot.value)
        for (key in valueVector.keys + baseVector.keys) {
            val expected = ratio * Rational(baseVector[key] ?: 0)
            if (expected != Rational(valueVector[key] ?: 0)) return null
        }
        return ratio
    }

    private fun primeVector(value: Rational): Map<BigInt, Int> {
        val vector = HashMap<BigInt, Int>()
        for ((part, sign) in listOf(value.numerator to 1, value.denominator to -1)) {
            val factorization = factor(part)
            for (entry in factorization.primes) {
                vector[entry.prime] = (vector[entry.prime] ?: 0) + sign * entry.exponent
            }
            if (!factorization.cofactor.isOne) {
                vector[factorization.cofactor] = (vector[factorization.cofactor] ?: 0) + sign
            }
        }
        return vector
    }
}
