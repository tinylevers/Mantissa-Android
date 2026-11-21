package dev.kosuke.mantissa.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class NumberTheoryTests {
    private fun factors(text: String): List<String> {
        val result = NumberTheory.factor(BigInt.parse(text)!!)
        val parts = result.primes.map {
            if (it.exponent == 1) "${it.prime}" else "${it.prime}^${it.exponent}"
        }.toMutableList()
        if (!result.cofactor.isOne) parts.add("[${result.cofactor}]")
        return parts
    }

    @Test
    fun smallFactorizations() {
        assertEquals(emptyList<String>(), factors("1"))
        assertEquals(listOf("2"), factors("2"))
        assertEquals(listOf("2^2", "3"), factors("12"))
        assertEquals(listOf("2^3", "3^2", "5"), factors("360"))
        assertEquals(listOf("97"), factors("97"))
        assertEquals(listOf("1000000007"), factors("1000000007"))
        assertEquals(listOf("71", "839", "1471", "6857"), factors("600851475143"))
        assertEquals(listOf("999999000001"), factors("999999000001"))
        assertEquals(listOf("7^2", "73", "127", "337", "92737", "649657"), factors("9223372036854775807"))
    }

    @Test
    fun bigFactorizations() {
        assertEquals(listOf("2^70", "3", "5^2"), factors("88544371553805847756800"))
        val fermat = BigInt.parse("18446744073709551617")!!
        val result = NumberTheory.factor(fermat)
        assertTrue(result.primes.isEmpty() || result.primes.map { it.prime } == listOf(BigInt(274177)))
        var product = result.cofactor
        for (entry in result.primes) {
            product *= entry.prime.power(entry.exponent)
        }
        assertEquals(fermat, product)
    }

    @Test
    fun factorizationsMultiplyBack() {
        val generator = SplitMix64(7uL)
        repeat(200) {
            val value = BigInt((generator.next() % 1_000_000_000_000uL).toLong() + 1L)
            val result = NumberTheory.factor(value)
            var product = result.cofactor
            for (entry in result.primes) {
                product *= entry.prime.power(entry.exponent)
            }
            assertEquals(value, product, "$value")
            assertTrue(result.cofactor.isOne, "$value should factor completely")
        }
    }

    @Test
    fun counting() {
        assertEquals(BigInt(1), NumberTheory.factorial(0))
        assertEquals(BigInt(120), NumberTheory.factorial(5))
        assertEquals(BigInt.parse("2432902008176640000"), NumberTheory.factorial(20))
        assertNull(NumberTheory.factorial(-1))
        assertNull(NumberTheory.factorial(100_000))

        val edge = NumberTheory.LARGEST_FACTORIAL_ARGUMENT
        val last = NumberTheory.factorial(edge)
        assertNotNull(last)
        assertTrue(last!!.bitWidth <= NumberTheory.MAX_EXACT_BITS)
        assertTrue((last * BigInt(edge + 1)).bitWidth > NumberTheory.MAX_EXACT_BITS)
        assertNull(NumberTheory.factorial(edge + 1))
        assertNull(NumberTheory.factorial(Int.MAX_VALUE))

        assertEquals(BigInt(10), NumberTheory.combinations(5, 2))
        assertEquals(BigInt(2_598_960), NumberTheory.combinations(52, 5))
        assertEquals(BigInt(1), NumberTheory.combinations(10, 0))
        assertEquals(BigInt(1), NumberTheory.combinations(10, 10))
        assertNull(NumberTheory.combinations(3, 5))

        assertEquals(BigInt(20), NumberTheory.permutations(5, 2))
        assertEquals(BigInt(1), NumberTheory.permutations(5, 0))
        assertEquals(BigInt(120), NumberTheory.permutations(5, 5))
        assertNull(NumberTheory.permutations(-1, 0))
    }

    @Test
    fun exactLogarithms() {
        fun log(v: Rational, b: Rational): Rational? = NumberTheory.exactLogarithm(v, b)
        assertEquals(Rational(3), log(Rational(8), Rational(2)))
        assertEquals(Rational(3, 2), log(Rational(8), Rational(4)))
        assertEquals(Rational(-3), log(Rational(1, 8), Rational(2)))
        assertEquals(Rational(3), log(Rational(1000), Rational(10)))
        assertEquals(Rational(0), log(Rational(1), Rational(7)))
        assertEquals(Rational(2), log(Rational(9, 4), Rational(3, 2)))
        assertEquals(Rational(-1), log(Rational(2, 3), Rational(3, 2)))
        assertNull(log(Rational(5), Rational(3)))
        assertNull(log(Rational(6), Rational(2)))
        assertNull(log(Rational(0), Rational(2)))
        assertNull(log(Rational(4), Rational(1)))
        assertNull(log(Rational(-4), Rational(2)))
        assertEquals(Rational(1, 3), log(Rational(2), Rational(8)))
    }
}
