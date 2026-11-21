package dev.kosuke.mantissa.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class BigDecimalFunctionTests {
    private fun evaluate(item: JsonValue.Obj, precision: Int): BigDecimal {
        val fn = item.requireString("fn")
        if (fn == "pi") return BigDecimal.pi(precision)
        if (fn == "e") return BigDecimal.e(precision)
        val x = requireDecimal(item.optionalString("x") ?: "0")
        return when (fn) {
            "exp" -> x.exp(precision)
            "ln" -> x.ln(precision)
            "sqrt" -> x.squareRoot(precision)
            "sin" -> x.sin(precision)
            "cos" -> x.cos(precision)
            "tan" -> x.tan(precision)
            "atan" -> x.arctangent(precision)
            "asin" -> x.arcsine(precision)
            "acos" -> x.arccosine(precision)
            "sinh" -> x.sinh(precision)
            "cosh" -> x.cosh(precision)
            "tanh" -> x.tanh(precision)
            "asinh" -> x.asinh(precision)
            "acosh" -> x.acosh(precision)
            "atanh" -> x.atanh(precision)
            "pow" -> x.power(requireDecimal(item.optionalString("y") ?: "0"), precision)
            "log" -> x.log(requireDecimal(item.optionalString("y") ?: "10"), precision)
            else -> error("Unknown function: $fn")
        }
    }

    private fun verifyOracleAt(precision: Int) {
        val root = TestResources.loadJsonObject("decimal-vectors.json")
        val functions = root.requireArray("functions")
        assertTrue(functions.size >= 450)
        val mismatches = mutableListOf<String>()
        for (raw in functions) {
            val item = raw as JsonValue.Obj
            val expected = requireDecimal(item.requireString("expected")).roundedToSignificantDigits(precision)
            val fn = item.requireString("fn")
            val x = item.optionalString("x") ?: ""
            val y = item.optionalString("y")
            val label = if (y != null) "$fn($x, $y)" else "$fn($x)"
            try {
                val actual = evaluate(item, precision)
                if (actual != expected) {
                    mismatches.add("$label = $actual, expected $expected")
                }
            } catch (e: Exception) {
                mismatches.add("$label threw $e")
            }
        }
        assertTrue(
            mismatches.isEmpty(),
            "Precision $precision: ${mismatches.size} mismatches, first: ${mismatches.take(8)}",
        )
    }

    @Test
    fun matchesOracle15Digits() = verifyOracleAt(15)

    @Test
    fun matchesOracle50Digits() = verifyOracleAt(50)

    @Test
    fun matchesOracle100Digits() = verifyOracleAt(100)

    @Test
    fun constants() {
        assertEquals(requireDecimal("3.1415926535897932384626433832795028841971693993751"), BigDecimal.pi())
        assertEquals(requireDecimal("2.7182818284590452353602874713526624977572470937"), BigDecimal.e())
    }

    @Test
    fun manyDigits() {
        val pi = BigDecimal.pi(1000)
        assertEquals(1000, pi.significand.decimalDigitCount)
        assertEquals(BigDecimal.pi(), pi.roundedToSignificantDigits(50))
        assertEquals(BigDecimal.e(), BigDecimal.e(1000).roundedToSignificantDigits(50))
    }

    @Test
    fun exactAnswers() {
        assertEquals(BigDecimal(3), BigDecimal(1000).log10())
        assertEquals(BigDecimal(10), BigDecimal(1024).log(BigDecimal(2)))
        assertEquals(BigDecimal(-3), requireDecimal("0.001").log10())
        assertEquals(BigDecimal(0), BigDecimal(1).ln())
        assertEquals(BigDecimal(1), BigDecimal(0).exp())
        assertEquals(BigDecimal(3), BigDecimal(9).power(requireDecimal("0.5")))
        assertEquals(
            BigDecimal(2),
            BigDecimal(8).power(requireDecimal("0.3333333333333333333333333333333333333333333333333333"))
                .roundedToSignificantDigits(20),
        )
        assertEquals(BigDecimal(0), BigDecimal(0).sin())
        assertEquals(BigDecimal(1), BigDecimal(0).cos())
        assertEquals(BigDecimal(0), BigDecimal(0).arctangent())
        assertEquals(BigDecimal.pi(52).halved.roundedToSignificantDigits(50), BigDecimal(1).arcsine())
        assertEquals(BigDecimal(0), BigDecimal(1).arccosine())
        assertEquals(BigDecimal.pi(), BigDecimal(-1).arccosine())
        assertEquals(BigDecimal.pi(52).halved.halved.roundedToSignificantDigits(50), BigDecimal(1).arctangent())
    }

    @Test
    fun trigonometricCancellation() {
        val pi = BigDecimal.pi(50)
        val sine = pi.sin(20)
        val distance = BigDecimal.pi(100) - pi
        val order = sine.decimalOrder
        assertTrue(order != null && order < -48 && order > -52, "Unexpected order for $sine")
        assertEquals(distance.roundedToSignificantDigits(20), sine)
    }

    @Test
    fun pythagoreanIdentity() {
        for (text in listOf("0.3", "1", "2.5", "-4", "17", "123.456", "1e6", "1e15", "-1e25", "1e-8")) {
            val x = requireDecimal(text)
            val s = x.sin(60)
            val c = x.cos(60)
            val err = (s * s + c * c - BigDecimal(1)).magnitude
            assertTrue(err < requireDecimal("1e-58"), "sin^2+cos^2 for $text: off by $err")
            val t = x.tan(40)
            val ratio = s.dividedBy(c, 40)
            assertEquals(ratio, t, "tan for $text")
        }
    }

    @Test
    fun logarithmIdentities() {
        for (text in listOf("0.001", "0.5", "1.0000001", "3", "123456.789", "1e40", "1e-40")) {
            val x = requireDecimal(text)
            val roundTrip = x.ln(70).exp(50)
            assertEquals(x.roundedToSignificantDigits(50), roundTrip, "exp(ln $text)")
        }
        val a = requireDecimal("12.5")
        val b = requireDecimal("0.003")
        val sum = a.ln(60) + b.ln(60)
        val product = (a * b).ln(50)
        assertEquals(product, sum.roundedToSignificantDigits(50))
    }

    @Test
    fun inverses() {
        for (text in listOf("0.3", "-0.7", "1.2", "-1.4")) {
            val x = requireDecimal(text)
            assertEquals(x.roundedToSignificantDigits(50), x.sin(70).arcsine(50), "asin(sin $text)")
            assertEquals(x.roundedToSignificantDigits(50), x.tan(70).arctangent(50), "atan(tan $text)")
        }
        for (text in listOf("0.3", "1", "2.5", "3.1")) {
            val x = requireDecimal(text)
            assertEquals(x.roundedToSignificantDigits(50), x.cos(70).arccosine(50), "acos(cos $text)")
        }
        for (text in listOf("0.3", "-2", "10", "1e-9")) {
            val x = requireDecimal(text)
            assertEquals(x.roundedToSignificantDigits(50), x.sinh(70).asinh(50), "asinh(sinh $text)")
            assertEquals(x.roundedToSignificantDigits(50), x.tanh(70).atanh(50), "atanh(tanh $text)")
        }
        assertEquals(requireDecimal("2.5"), requireDecimal("2.5").cosh(70).acosh(50))
    }

    @Test
    fun extremeArguments() {
        val tiny = requireDecimal("1e-1000000")
        val results = listOf(
            tiny.sin(), tiny.tan(), tiny.arctangent(), tiny.sinh(),
            tiny.tanh(), tiny.asinh(), tiny.atanh(), tiny.arcsine(),
        )
        for (r in results) {
            assertEquals(tiny, r)
        }
        assertEquals(BigDecimal(1), tiny.cos())
        assertEquals(BigDecimal(1), tiny.exp())
        val nearlyOne = BigDecimal(1) + requireDecimal("1e-1000")
        assertEquals(requireDecimal("1e-1000"), nearlyOne.ln())
        assertEquals(requireDecimal("2e-1000").squareRoot(50), nearlyOne.acosh())
        assertEquals(BigDecimal.pi(52).halved.roundedToSignificantDigits(50), tiny.arccosine())

        assertEquals(BigDecimal(1), requireDecimal("1e500").tanh())
        assertEquals(BigDecimal(1), requireDecimal("1e50").tanh())
        assertEquals(BigDecimal(-1), requireDecimal("-1e50").tanh())
        assertEquals(BigDecimal.pi(52).halved.roundedToSignificantDigits(50), requireDecimal("1e300").arctangent())
        assertEquals(
            (BigDecimal(10).ln(60) * BigDecimal(1000)).roundedToSignificantDigits(50),
            requireDecimal("1e1000").ln(),
        )
    }

    @Test
    fun errors() {
        assertMathError(MathError.Domain) { BigDecimal(0).ln() }
        assertMathError(MathError.Domain) { BigDecimal(-1).ln() }
        assertMathError(MathError.Domain) { BigDecimal(2).arcsine() }
        assertMathError(MathError.Domain) { requireDecimal("-1.0001").arccosine() }
        assertMathError(MathError.Domain) { requireDecimal("0.5").acosh() }
        assertMathError(MathError.Domain) { BigDecimal(1).atanh() }
        assertMathError(MathError.Domain) { BigDecimal(-1).atanh() }
        assertMathError(MathError.Domain) { BigDecimal(-2).power(requireDecimal("0.5")) }
        assertMathError(MathError.Domain) { BigDecimal(5).log(BigDecimal(1)) }
        assertMathError(MathError.Domain) { BigDecimal(5).log(BigDecimal(-2)) }
        assertMathError(MathError.DivisionByZero) { BigDecimal(0).power(requireDecimal("-0.5")) }
        assertMathError(MathError.Overflow) { requireDecimal("1e10").exp() }
        assertMathError(MathError.Overflow) { requireDecimal("-1e10").exp() }
        assertMathError(MathError.Overflow) { requireDecimal("1e2000").sin() }
        assertMathError(MathError.Overflow) { BigDecimal(10).power(2_000_000_000L) }
        assertMathError(MathError.Overflow) { BigDecimal(2).power(requireDecimal("1e100000000"), 50) }
    }

    @Test
    fun largeAcoshAndInvalidPrecisionGuards() {
        val large = requireDecimal("1e200000000")
        assertEquals((large * BigDecimal(2)).ln(50), large.acosh(50))
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException::class.java) {
            BigDecimal(0).power(requireDecimal("0.5"), 0)
        }
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException::class.java) {
            BigDecimal(0).sinh(0)
        }
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException::class.java) {
            BigDecimal(0).cosh(0)
        }
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException::class.java) {
            BigDecimal(1000).tanh(0)
        }
    }
}
