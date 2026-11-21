package dev.kosuke.mantissa.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RationalTests {
    private fun parseFraction(text: String): Rational {
        val parts = text.split("/", limit = 2)
        val numerator = BigInt.parse(parts[0]) ?: error("Invalid numerator: $text")
        val denominator = if (parts.size == 2) BigInt.parse(parts[1]) ?: error("Invalid denominator: $text") else BigInt.ONE
        return Rational(numerator, denominator)
    }

    @Test
    fun matchesReferenceVectors() {
        val root = TestResources.loadJsonObject("rational-vectors.json")
        val fractions = root.requireArray("fractions")
        assertTrue(fractions.size >= 300)
        for (raw in fractions) {
            val item = raw as JsonValue.Obj
            val aText = item.requireString("a")
            val bText = item.requireString("b")
            val a = parseFraction(aText)
            val b = parseFraction(bText)

            assertEquals(item.requireString("sum"), (a + b).toString(), "$aText + $bText")
            assertEquals(item.requireString("difference"), (a - b).toString(), "$aText - $bText")
            assertEquals(item.requireString("product"), (a * b).toString(), "$aText * $bText")
            val cmp = when {
                a < b -> -1
                a > b -> 1
                else -> 0
            }
            assertEquals(item.requireInt("compare"), cmp, "compare $aText, $bText")
            val quotient = item.optionalString("quotient")
            if (quotient != null) {
                assertEquals(quotient, (a / b).toString(), "$aText / $bText")
            }
        }
    }

    @Test
    fun canonicalForm() {
        assertEquals(Rational(1, 2), Rational(2, 4))
        assertEquals(Rational(-1, 2), Rational(2, -4))
        assertEquals(Rational(1, 2), Rational(-2, -4))
        assertEquals(Rational(0), Rational(0, 7))
        assertEquals(BigInt.ONE, Rational(0, -7).denominator)
        assertTrue(Rational(6, 3).isInteger)
        assertFalse(Rational(1, 3).isInteger)
        assertEquals(Rational(1, 2).hashCode(), Rational(2, 4).hashCode())
        assertEquals("-1/2", Rational(-3, 6).toString())
        assertEquals("2", Rational(8, 4).toString())
    }

    @Test
    fun powers() {
        assertEquals(Rational(8, 27), Rational(2, 3).power(3))
        assertEquals(Rational(9, 4), Rational(2, 3).power(-2))
        assertEquals(Rational(-8, 27), Rational(-2, 3).power(3))
        assertEquals(Rational(1), Rational(5, 7).power(0))
        assertEquals(Rational(0), Rational(0).power(5))
        assertEquals(Rational(1), Rational(1).power(Int.MIN_VALUE))
        assertEquals(Rational(1), Rational(-1).power(Int.MIN_VALUE))
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException::class.java) {
            Rational(0).power(Int.MIN_VALUE)
        }
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException::class.java) {
            Rational(2, 3).power(Int.MIN_VALUE)
        }
    }

    @Test
    fun decimalLiterals() {
        val root = TestResources.loadJsonObject("rational-vectors.json")
        for (raw in root.requireArray("decimals")) {
            val item = raw as JsonValue.Obj
            val text = item.requireString("text")
            val parsed = Rational.parseDecimal(text)
            assertNotNull(parsed, "Failed to parse decimal '$text'")
            assertEquals(parseFraction(item.requireString("value")), parsed, text)
        }
        for (raw in root.requireArray("invalidDecimals")) {
            val text = (raw as JsonValue.Str).value
            assertNull(Rational.parseDecimal(text), "Expected null for invalid decimal '$text'")
        }
    }

    @Test
    fun decimalAddition() {
        val sum = Rational.parseDecimal("0.1")!! + Rational.parseDecimal("0.2")!!
        assertEquals(Rational.parseDecimal("0.3"), sum)
    }

    @Test
    fun ordering() {
        assertTrue(Rational(1, 3) < Rational(1, 2))
        assertTrue(Rational(-1, 2) < Rational(-1, 3))
        assertTrue(Rational(-1, 2) < Rational(1, 1000))
        assertEquals(-1, Rational(-3, 4).signum)
        assertEquals(0, Rational(0).signum)
        assertEquals(Rational(3, 4), Rational(-3, 4).magnitude)
        assertEquals(Rational(-4, 3), Rational(-3, 4).reciprocal)
    }
}
