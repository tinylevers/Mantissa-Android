package dev.kosuke.mantissa.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class BigIntTests {
    @Test
    fun matchesReferenceVectors() {
        val root = TestResources.loadJsonObject("integer-vectors.json")
        val items = root.requireArray("integers")
        assertTrue(items.size > 400)
        for (raw in items) {
            val item = raw as JsonValue.Obj
            val aText = item.requireString("a")
            val bText = item.requireString("b")
            val a = assertNotNullAndGet(BigInt.parse(aText), aText)
            val b = assertNotNullAndGet(BigInt.parse(bText), bText)

            assertEquals(item.requireString("sum"), (a + b).toString(), "$aText + $bText")
            assertEquals(item.requireString("difference"), (a - b).toString(), "$aText - $bText")
            assertEquals(item.requireString("product"), (a * b).toString(), "$aText * $bText")
            assertEquals(item.requireString("gcd"), BigInt.gcd(a, b).toString(), "gcd($aText, $bText)")
            val cmp = when {
                a < b -> -1
                a > b -> 1
                else -> 0
            }
            assertEquals(item.requireInt("compare"), cmp, "compare $aText, $bText")

            val quotient = item.optionalString("quotient")
            val remainder = item.optionalString("remainder")
            if (quotient != null && remainder != null) {
                val (q, r) = a.quotientAndRemainder(b)
                assertEquals(quotient, q.toString(), "$aText / $bText")
                assertEquals(remainder, r.toString(), "$aText % $bText")
                assertEquals(quotient, (a / b).toString(), "$aText / $bText operator")
                assertEquals(remainder, (a % b).toString(), "$aText % $bText operator")
            }
            val floorQuotient = item.optionalString("floorQuotient")
            if (floorQuotient != null) {
                assertEquals(floorQuotient, a.floorDividedBy(b).toString(), "floor($aText / $bText)")
            }
            assertEquals(item.requireInt("digits"), a.decimalDigitCount, "digits of $aText")
            val rootExpected = item.optionalString("isqrt")
            if (rootExpected != null) {
                assertEquals(rootExpected, a.integerSquareRoot().toString(), "isqrt($aText)")
            }
        }
    }

    @Test
    fun powers() {
        val root = TestResources.loadJsonObject("integer-vectors.json")
        for (raw in root.requireArray("powers")) {
            val item = raw as JsonValue.Obj
            val baseText = item.requireString("base")
            val exp = item.requireInt("exponent")
            val base = assertNotNullAndGet(BigInt.parse(baseText), baseText)
            assertEquals(item.requireString("result"), base.power(exp).toString(), "$baseText^$exp")
        }
    }

    @Test
    fun divisionIdentity() {
        val generator = SplitMix64(42uL)
        repeat(3000) {
            val a = randomBigInt((generator.next() % 12uL).toInt() + 1, generator)
            val b = randomBigInt((generator.next() % 6uL).toInt() + 1, generator)
            if (b.isZero) return@repeat
            val (q, r) = a.quotientAndRemainder(b)
            assertEquals(a, q * b + r, "$a / $b")
            assertTrue(r.magnitude < b.magnitude, "$a % $b")
        }
    }

    @Test
    fun signedDivision() {
        val cases = listOf(
            7 to 2, -7 to 2, 7 to -2, -7 to -2,
            0 to 5, 6 to 3, -6 to 3, 1 to 1_000_000,
        )
        for ((a, b) in cases) {
            val (q, r) = BigInt(a).quotientAndRemainder(BigInt(b))
            assertEquals(BigInt(a / b), q, "$a / $b")
            assertEquals(BigInt(a % b), r, "$a % $b")
        }
    }

    @Test
    fun zeroHasNoSign() {
        assertEquals(BigInt(0), -BigInt(0))
        assertFalse((-BigInt(0)).isNegative)
        assertEquals(0, (BigInt(5) - BigInt(5)).signum)
        assertFalse(BigInt.parse("-0")!!.isNegative)
        assertEquals(BigInt(0).hashCode(), (-BigInt(0)).hashCode())
        assertEquals(BigInt(0), BigInt(-5) * BigInt(0))
        assertFalse((BigInt(-5) * BigInt(0)).isNegative)
    }

    @Test
    fun longAndIntConversion() {
        val longValues = listOf(
            0L, 1L, -1L, 42L,
            Int.MAX_VALUE.toLong(), Int.MIN_VALUE.toLong(),
            1L shl 32, -(1L shl 32),
            Long.MAX_VALUE, Long.MIN_VALUE, Long.MAX_VALUE - 1L,
        )
        for (value in longValues) {
            assertEquals(value, BigInt(value).asLong, "$value")
            assertEquals(value.toString(), BigInt(value).toString(), "$value")
        }
        assertNull((BigInt(Long.MAX_VALUE) + BigInt(1)).asLong)
        assertNull((BigInt(Long.MIN_VALUE) - BigInt(1)).asLong)
        assertNull(BigInt.parse("18446744073709551616")!!.asLong)

        assertEquals(Int.MAX_VALUE, BigInt(Int.MAX_VALUE).asInt)
        assertEquals(Int.MIN_VALUE, BigInt(Int.MIN_VALUE).asInt)
        assertNull((BigInt(Int.MAX_VALUE) + BigInt(1)).asInt)
        assertNull((BigInt(Int.MIN_VALUE) - BigInt(1)).asInt)
    }

    @Test
    fun parsing() {
        assertEquals(BigInt(7), BigInt.parse("007"))
        assertEquals(BigInt(12), BigInt.parse("+12"))
        assertEquals(BigInt(-12), BigInt.parse("-12"))
        val badInputs = listOf("", "-", "+", "1_000", "1.5", " 1", "1 ", "0x1F", "١٢", "--1", "1-")
        for (bad in badInputs) {
            assertNull(BigInt.parse(bad), "Expected null for '$bad'")
        }
    }

    @Test
    fun printing() {
        val texts = listOf(
            "0", "1", "999999999", "1000000000", "1000000001", "100000000000000000000",
            "-4294967296", "340282366920938463463374607431768211456",
        )
        for (text in texts) {
            assertEquals(text, BigInt.parse(text)!!.toString())
        }
    }

    @Test
    fun smallFacts() {
        assertEquals(0, BigInt(0).bitWidth)
        assertEquals(1, BigInt(1).bitWidth)
        assertEquals(8, BigInt(255).bitWidth)
        assertEquals(9, BigInt(256).bitWidth)
        assertEquals(9, BigInt(-256).bitWidth)
        assertEquals(33, BigInt(1L shl 32).bitWidth)
        assertTrue(BigInt(10).isEven)
        assertFalse(BigInt(-7).isEven)
        assertTrue(BigInt(0).isEven)
        assertEquals("1267650600228229401496703205376", BigInt(2).power(100).toString())
        assertEquals(BigInt(-27), BigInt(-3).power(3))
        assertEquals(BigInt(1), BigInt(0).power(0))
        assertEquals(BigInt(1), BigInt(7).power(0))
    }

    @Test
    fun ordering() {
        val texts = listOf(
            "-100000000000000000000", "-4294967296", "-1", "0", "1",
            "4294967295", "4294967296", "99999999999999999999",
        )
        val values = texts.map { BigInt.parse(it)!! }
        for (i in values.indices) {
            for (j in values.indices) {
                assertEquals(i < j, values[i] < values[j], "${values[i]} < ${values[j]}")
                assertEquals(i == j, values[i] == values[j], "${values[i]} == ${values[j]}")
            }
        }
    }

    private fun <T> assertNotNullAndGet(value: T?, label: String): T {
        assertNotNull(value, "Unexpected null for $label")
        return value!!
    }
}
