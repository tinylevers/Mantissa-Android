package dev.kosuke.mantissa.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class BigDecimalTests {
    @Test
    fun matchesReferenceVectors() {
        val root = TestResources.loadJsonObject("decimal-vectors.json")
        val items = root.requireArray("arithmetic")
        assertTrue(items.size >= 250)
        for (raw in items) {
            val item = raw as JsonValue.Obj
            val aText = item.requireString("a")
            val bText = item.requireString("b")
            val a = requireDecimal(aText)
            val b = requireDecimal(bText)

            assertEquals(requireDecimal(item.requireString("sum")), a + b, "$aText + $bText")
            assertEquals(requireDecimal(item.requireString("difference")), a - b, "$aText - $bText")
            assertEquals(requireDecimal(item.requireString("product")), a * b, "$aText * $bText")
            val cmp = when {
                a < b -> -1
                a > b -> 1
                else -> 0
            }
            assertEquals(item.requireInt("compare"), cmp, "compare $aText, $bText")
            val q50 = item.optionalString("quotient50")
            val q7 = item.optionalString("quotient7")
            if (q50 != null && q7 != null) {
                assertEquals(requireDecimal(q50), a.dividedBy(b, 50), "$aText / $bText to 50 digits")
                assertEquals(requireDecimal(q7), a.dividedBy(b, 7), "$aText / $bText to 7 digits")
            }
        }
    }

    @Test
    fun rounding() {
        val root = TestResources.loadJsonObject("decimal-vectors.json")
        for (raw in root.requireArray("rounding")) {
            val item = raw as JsonValue.Obj
            val xText = item.requireString("x")
            val x = requireDecimal(xText)
            val digits = item.requireInt("digits")
            val places = item.requireInt("places")
            assertEquals(
                requireDecimal(item.requireString("toDigits")),
                x.roundedToSignificantDigits(digits),
                "$xText to $digits digits",
            )
            assertEquals(
                requireDecimal(item.requireString("toPlaces")),
                x.roundedToPlaces(places),
                "$xText to $places places",
            )
        }
    }

    @Test
    fun roundingExtremes() {
        assertEquals(BigDecimal(0), requireDecimal("1e-1000000").roundedToPlaces(2))
        assertEquals(BigDecimal(0), requireDecimal("-1e-1000000").roundedToPlaces(2))
        assertEquals(requireDecimal("1e1000000"), requireDecimal("1e1000000").roundedToPlaces(2))
        assertEquals(BigDecimal(0), requireDecimal("0.4e-3").roundedToPlaces(3))
        assertEquals(requireDecimal("0.001"), requireDecimal("0.5e-3").roundedToPlaces(3))
        assertEquals(requireDecimal("-0.001"), requireDecimal("-0.5e-3").roundedToPlaces(3))
    }

    @Test
    fun squareRoots() {
        val root = TestResources.loadJsonObject("decimal-vectors.json")
        for (raw in root.requireArray("roots")) {
            val item = raw as JsonValue.Obj
            val xText = item.requireString("x")
            val precision = item.requireInt("precision")
            val expected = requireDecimal(item.requireString("expected"))
            assertEquals(expected, requireDecimal(xText).squareRoot(precision), "sqrt($xText) to $precision digits")
        }
    }

    @Test
    fun integerPowers() {
        val root = TestResources.loadJsonObject("decimal-vectors.json")
        for (raw in root.requireArray("powers")) {
            val item = raw as JsonValue.Obj
            val xText = item.requireString("x")
            val n = item.requireInt("n")
            val precision = item.requireInt("precision")
            val expected = requireDecimal(item.requireString("expected"))
            assertEquals(expected, requireDecimal(xText).power(n, precision), "$xText^$n to $precision digits")
        }
    }

    @Test
    fun parsingAndPrinting() {
        val cases = listOf(
            "0" to "0",
            "-0" to "0",
            "12" to "12",
            "1.50" to "1.5",
            "0.001" to "0.001",
            "0.0000001" to "1e-7",
            "1e-7" to "1e-7",
            "123456789012345678901" to "123456789012345678901",
            "1e20" to "100000000000000000000",
            "1e21" to "1e+21",
            "-2.5e-30" to "-2.5e-30",
            "12345.678" to "12345.678",
            "1.5E+3" to "1500",
            ".5" to "0.5",
            "5." to "5",
            "100" to "100",
            "-0.05" to "-0.05",
        )
        for ((input, printed) in cases) {
            val value = requireDecimal(input)
            assertEquals(printed, value.toString(), input)
            assertEquals(value, requireDecimal(value.toString()), "round trip of $input")
        }
        val badInputs = listOf("", ".", "-", "e5", "1e", "1.2.3", "1,5", "abc", "1e1000000001", "--1", "1 2", "0x10")
        for (bad in badInputs) {
            assertNull(BigDecimal.parse(bad), "Expected null for '$bad'")
        }
    }

    @Test
    fun canonicalForm() {
        assertEquals(requireDecimal("1.5"), requireDecimal("1.50"))
        assertEquals(BigDecimal(BigInt(1), 2), requireDecimal("100"))
        assertEquals(BigDecimal(0).hashCode(), requireDecimal("0.0").hashCode())
        assertEquals(BigDecimal(0), requireDecimal("-0"))
        assertEquals(requireDecimal("1000").hashCode(), requireDecimal("1e3").hashCode())
        assertNull(BigDecimal(0).decimalOrder)
        assertEquals(4, requireDecimal("1234").decimalOrder)
        assertEquals(0, requireDecimal("0.5").decimalOrder)
        assertEquals(-1, requireDecimal("0.05").decimalOrder)
        assertEquals(1, requireDecimal("9.99").decimalOrder)
    }

    @Test
    fun conversions() {
        assertEquals(Rational(1, 8), requireDecimal("0.125").rational)
        assertEquals(Rational(-250), requireDecimal("-2.5e2").rational)
        assertEquals(requireDecimal("0.3333333333"), BigDecimal.fromRational(Rational(1, 3), 10))
        assertEquals(requireDecimal("0.66667"), BigDecimal.fromRational(Rational(2, 3), 5))
        assertEquals(requireDecimal("1.25"), BigDecimal.fromRational(Rational(5, 4), 20))
        assertEquals(BigInt(2), requireDecimal("2.5").floor)
        assertEquals(BigInt(-3), requireDecimal("-2.5").floor)
        assertEquals(BigInt(-2), requireDecimal("-2").floor)
        assertEquals(BigInt.parse("1000000000000000000000000000000"), requireDecimal("1e30").floor)
        assertEquals(42L, requireDecimal("42").asLong)
        assertEquals(42, requireDecimal("42").asInt)
        assertNull(requireDecimal("4.2").asLong)
        assertNull(requireDecimal("1e30").asLong)
        assertEquals(0L, BigDecimal(0).asLong)
        assertEquals(0.1, requireDecimal("0.1").doubleValue)
        assertEquals(1e-300, requireDecimal("1e-300").doubleValue)
    }

    @Test
    fun errors() {
        assertMathError(MathError.DivisionByZero) { BigDecimal(1).dividedBy(BigDecimal(0)) }
        assertMathError(MathError.Domain) { BigDecimal(-4).squareRoot() }
        assertMathError(MathError.Domain) { BigDecimal(0).power(0) }
        assertMathError(MathError.DivisionByZero) { BigDecimal(0).power(-1) }
        assertEquals(BigDecimal(0), BigDecimal(0).dividedBy(BigDecimal(5)))
        assertEquals(BigDecimal(0), BigDecimal(0).squareRoot())
    }

    @Test
    fun exactResults() {
        assertEquals(BigDecimal(2), BigDecimal(4).squareRoot())
        assertEquals(requireDecimal("0.01"), requireDecimal("0.0001").squareRoot())
        assertEquals(requireDecimal("1.5"), requireDecimal("2.25").squareRoot())
        assertEquals(requireDecimal("2.25"), requireDecimal("1.5").power(2))
        assertEquals(requireDecimal("0.25"), BigDecimal(2).power(-2))
        assertEquals(requireDecimal("1e30"), BigDecimal(10).power(30))
        assertEquals(requireDecimal("0.125"), BigDecimal(1).dividedBy(BigDecimal(8)))
        assertEquals(requireDecimal("0.3"), requireDecimal("0.1") + requireDecimal("0.2"))
    }

    @Test
    fun squareRootOfTwo() {
        val root = BigDecimal(2).squareRoot(60)
        assertEquals(
            requireDecimal("1.41421356237309504880168872420969807856967187537694807317668"),
            root,
        )
    }
}
