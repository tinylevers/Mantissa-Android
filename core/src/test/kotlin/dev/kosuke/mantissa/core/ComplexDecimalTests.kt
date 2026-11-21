package dev.kosuke.mantissa.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs
import kotlin.math.max

class ComplexDecimalTests {
    @Test
    fun arithmeticAndPolar() {
        val a = ComplexDecimal(BigDecimal(3), BigDecimal(4))
        val b = ComplexDecimal(BigDecimal(1), BigDecimal(-2))
        assertEquals(ComplexDecimal(BigDecimal(4), BigDecimal(2)), a.adding(b, 20))
        assertEquals(ComplexDecimal(BigDecimal(11), BigDecimal(-2)), a.multipliedBy(b, 20))
        assertEquals(ComplexDecimal(BigDecimal(-1), BigDecimal(2)), a.dividedBy(b, 20))
        assertEquals(BigDecimal(5), a.magnitude(20))
        assertEquals(ComplexDecimal(BigDecimal(-7), BigDecimal(24)), a.power(2, 20))
        assertEquals("3 + 4i", a.toString())
        assertEquals("1 - 2i", b.toString())
        assertMathError(MathError.DivisionByZero) { a.dividedBy(ComplexDecimal(BigDecimal(0)), 20) }
        assertMathError(MathError.Domain) { ComplexDecimal(BigDecimal(0)).ln(20) }
        assertMathError(MathError.Domain) { ComplexDecimal(BigDecimal(0)).argument(20) }
    }

    @Test
    fun transcendentalFunctionsMatchPythonCmath() {
        data class Case(val fn: String, val re: String, val im: String, val expRe: Double, val expIm: Double)
        val cases = listOf(
            Case("exp", "1", "2", -1.1312043837568135, 2.4717266720048188),
            Case("exp", "-3", "0.5", 0.04369226300728118, 0.02386919206778745),
            Case("exp", "10", "-10", -18481.78033459865, 11982.862390657456),
            Case("ln", "-3", "4", 1.6094379124341003, 2.214297435588181),
            Case("ln", "1", "1", 0.34657359027997264, 0.7853981633974483),
            Case("ln", "-1", "0", 0.0, 3.141592653589793),
            Case("ln", "0", "-2", 0.6931471805599453, -1.5707963267948966),
            Case("ln", "5", "-12", 2.5649493574615367, -1.176005207095135),
            Case("sin", "1", "2", 3.165778513216168, 1.959601041421606),
            Case("sin", "-3", "0.5", -0.15913058529843999, -0.5158804424525267),
            Case("sin", "0", "1", 0.0, 1.1752011936438014),
            Case("cos", "1", "2", 2.0327230070196656, -3.0518977991517997),
            Case("cos", "-3", "0.5", -1.1163412445261518, 0.0735369737112366),
            Case("cos", "0", "1", 1.5430806348152437, 0.0),
            Case("sinh", "1", "2", -0.4890562590412937, 1.4031192506220405),
            Case("sinh", "-3", "0.5", -8.791512343493714, 4.82669427481082),
            Case("cosh", "1", "2", -0.64214812471552, 1.0686074213827783),
            Case("cosh", "-3", "0.5", 8.835204606500994, -4.802825082743033),
        )
        fun close(value: BigDecimal, expected: Double): Boolean =
            abs(value.doubleValue - expected) <= 1e-12 * max(1.0, abs(expected))

        for (c in cases) {
            val z = ComplexDecimal(requireDecimal(c.re), requireDecimal(c.im))
            val result = when (c.fn) {
                "exp" -> z.exp(30)
                "ln" -> z.ln(30)
                "sin" -> z.sin(30)
                "cos" -> z.cos(30)
                "sinh" -> z.sinh(30)
                else -> z.cosh(30)
            }
            assertTrue(
                close(result.real, c.expRe) && close(result.imaginary, c.expIm),
                "${c.fn}(${c.re}, ${c.im}) = $result, expected (${c.expRe}, ${c.expIm})",
            )
        }
    }
}
