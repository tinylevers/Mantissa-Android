package dev.kosuke.mantissa.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs

class ComplexTests {
    private fun exact(text: String): String = Calculator().evaluate(text).exact.toString()

    @Test
    fun powersOfI() {
        val cases = listOf(
            "i" to "i", "i*i" to "-1", "i^2" to "-1", "i^3" to "-i", "i^4" to "1", "i^5" to "i",
            "i^-1" to "-i", "i^-2" to "-1", "i^-3" to "i", "i^101" to "i", "i^100" to "1",
            "1/i" to "-i", "i^0" to "1", "i³" to "-i",
        )
        for ((input, expected) in cases) {
            assertEquals(expected, exact(input), input)
        }
    }

    @Test
    fun rootsOfNegativeNumbers() {
        val cases = listOf(
            "√(-1)" to "i", "√(-4)" to "2i", "√(-12)" to "2√3i", "√(-2)*√(-2)" to "-2",
            "√(-4)*√(-9)" to "-6", "(-4)^(1/2)" to "2i", "(-1)^(1/2)" to "i", "(-9)^(3/2)" to "-27i",
            "(-4)^(-1/2)" to "-i/2", "√(-1/4)" to "i/2", "(√(-3))^2" to "-3",
        )
        for ((input, expected) in cases) {
            assertEquals(expected, exact(input), input)
        }
    }

    @Test
    fun complexArithmetic() {
        val cases = listOf(
            "1+i" to "1 + i", "(1+i)+(1-i)" to "2", "(1+i)(1-i)" to "2", "(1+i)^2" to "2i",
            "(1+i)^4" to "-4", "(2+3i)(4-5i)" to "23 + 2i", "(3+4i)(3-4i)" to "25",
            "i(1+i)" to "-1 + i", "2i+3i" to "5i", "3-i-i" to "3 - 2i", "(1+2i)^2" to "-3 + 4i",
            "(1+i)^3" to "-2 + 2i", "(1-i)^2" to "-2i", "i^2+1" to "0",
        )
        for ((input, expected) in cases) {
            assertEquals(expected, exact(input), input)
        }
    }

    @Test
    fun complexDivision() {
        val cases = listOf(
            "1/(1+i)" to "(1 - i)/2", "1/(1-i)" to "(1 + i)/2", "(1+i)/(1-i)" to "i",
            "1/(3+4i)" to "(3 - 4i)/25", "(2+i)/(1+2i)" to "(4 - 3i)/5", "1/(2i)" to "-i/2",
            "i/(1+i)" to "(1 + i)/2", "(1+i)/(1+i)" to "1", "1/(1+√2+i)" to "(√2 + √2i - 2i)/4",
        )
        for ((input, expected) in cases) {
            assertEquals(expected, exact(input), input)
        }
    }

    @Test
    fun complexAbsoluteValue() {
        val cases = listOf(
            "|3+4i|" to "5", "|i|" to "1", "|-2i|" to "2", "|1+i|" to "√2", "|5-12i|" to "13", "|3|" to "3",
        )
        for ((input, expected) in cases) {
            assertEquals(expected, exact(input), input)
        }
    }

    @Test
    fun eulerFormula() {
        val cases = listOf(
            "e^(iπ)" to "-1", "e^(2iπ)" to "1", "e^(iπ/2)" to "i", "e^(-iπ/2)" to "-i",
            "e^(iπ/6)" to "(√3 + i)/2", "e^(3iπ)" to "-1", "e^(iπ/4)" to "(√2 + √2i)/2",
        )
        for ((input, expected) in cases) {
            assertEquals(expected, exact(input), input)
        }
    }

    @Test
    fun complexSquareRoots() {
        val cases = listOf(
            "√(3+4i)" to "2 + i", "√(3-4i)" to "2 - i", "√(2i)" to "1 + i", "√(-2i)" to "1 - i",
            "√(-3+4i)" to "1 + 2i", "√(-1/2+√3i/2)" to "(1 + √3i)/2", "√(5+12i)" to "3 + 2i",
            "√(-5+12i)" to "2 + 3i", "(3+4i)^(1/2)" to "2 + i", "√(i)" to "(√2 + √2i)/2",
        )
        for ((input, expected) in cases) {
            assertEquals(expected, exact(input), input)
        }
    }

    @Test
    fun rootsOfI() {
        assertEquals("(√2 + √2i)/2", exact("i^(1/2)"))
        assertEquals("(√2 + √2i)/2", exact("(-1)^(1/4)"))
        assertEquals("(√3 + i)/2", exact("(-1)^(1/6)"))
    }

    @Test
    fun complexApproximations() {
        fun complex(text: String, digits: Int = 30): ComplexDecimal {
            val result = Calculator(CalculatorSettings(precision = digits)).evaluate(text).complexApproximation
            assertNotNull(result, "Expected complexApproximation for $text")
            return result!!
        }

        val root = complex("(1+i)/√2", 20)
        assertEquals(requireDecimal("0.70710678118654752440"), root.real)
        assertEquals(requireDecimal("0.70710678118654752440"), root.imaginary)

        val unit = complex("e^(i)", 20)
        assertEquals(requireDecimal("0.54030230586813971740"), unit.real)
        assertEquals(requireDecimal("0.84147098480789650665"), unit.imaginary)

        assertEquals("0", Calculator().evaluate("e^(i*π)+1").exact.toString())
        assertEquals("1 + i", Calculator().evaluate("(-4)^(1/4)").exact.toString())
    }

    @Test
    fun principalPowers() {
        val root = Calculator().evaluate("(1+i)^(1/2)").complexApproximation!!
        assertTrue(abs(root.real.doubleValue - 1.09868411346781) < 1e-13)
        assertTrue(abs(root.imaginary.doubleValue - 0.45508986056222733) < 1e-13)

        val power = Calculator().evaluate("i^i")
        assertNull(power.complexApproximation)
        assertNotNull(power.approximation)
        assertTrue(abs(power.approximation!!.doubleValue - 0.20787957635076193) < 1e-15)

        assertEquals("-2 + i", Calculator().evaluate("(-8)^(1/3)+i").exact.toString())
    }

    @Test
    fun complexExponentOverflowAndCancellingImaginary() {
        val posOverflow = Calculator().evaluate("(100+i)^1500000000")
        assertNull(posOverflow.complexApproximation)
        assertMathError(MathError.Overflow) { posOverflow.exact.complexApproximation() }

        val negOverflow = Calculator().evaluate("(100+i)^(-1500000000)")
        assertNull(negOverflow.complexApproximation)
        assertMathError(MathError.Overflow) { negOverflow.exact.complexApproximation() }

        val cancelled = Calculator(CalculatorSettings(AngleUnit.Radians)).evaluate("sin(1 * e^i * (cos(1) - i*sin(1)))")
        assertNull(cancelled.approximationError)
        assertEquals(
            requireDecimal("0.84147098480789650665"),
            cancelled.approximation!!.roundedToSignificantDigits(20),
        )
    }
}
