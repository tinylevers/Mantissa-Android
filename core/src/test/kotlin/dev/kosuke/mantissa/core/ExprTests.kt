package dev.kosuke.mantissa.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Test

class ExprTests {
    private val x = Expr.Symbol("x")
    private val y = Expr.Symbol("y")
    private val half = Expr.fraction(1, 2)

    @Test
    fun sums() {
        assertEquals(Expr.integer(2) * x, x + x)
        assertEquals(Expr.ZERO, x - x)
        assertEquals(x, (x + y) - y)
        assertEquals(Expr.integer(5) * x, Expr.integer(3) * x + Expr.integer(2) * x)
        assertEquals(x + Expr.integer(3), x + Expr.ONE + Expr.integer(2))
        assertEquals(y + x, x + y)
        assertEquals(Expr.integer(2) * x + Expr.integer(2) * y, (x + y) + (x + y))
        assertEquals(Expr.integer(2) * Expr.PI, Expr.PI + Expr.PI)
        assertEquals(Expr.integer(3), Expr.integer(1) + Expr.integer(2))
    }

    @Test
    fun products() {
        assertEquals(x.raisedTo(Expr.integer(2)), x * x)
        assertEquals(y * x, x * y)
        assertEquals(Expr.integer(6) * x, Expr.integer(2) * x * Expr.integer(3))
        assertEquals(Expr.ZERO, x * Expr.ZERO)
        assertEquals(x, x * Expr.ONE)
        assertEquals(
            x.raisedTo(Expr.integer(2)) * y.raisedTo(Expr.integer(2)),
            (x * y).raisedTo(Expr.integer(2)),
        )
        assertEquals(Expr.ONE, x.dividedBy(x))
        assertEquals(x, (x * y).dividedBy(y))
        assertEquals(
            Expr.integer(2).raisedTo(x + y),
            Expr.integer(2).raisedTo(x) * Expr.integer(2).raisedTo(y),
        )
        assertEquals(Expr.ONE, Expr.E.raisedTo(x) * Expr.E.raisedTo(-x))
    }

    @Test
    fun distribution() {
        assertEquals(Expr.integer(2) * x + Expr.integer(2), Expr.integer(2) * (x + Expr.ONE))
        assertEquals(half * x + half * y, half * (x + y))
        assertEquals(y - x, Expr.integer(-1) * (x - y))
        assertEquals(-x - Expr.ONE, -(x + Expr.ONE))
    }

    @Test
    fun numberPowers() {
        fun power(base: Int, exp: Expr): Expr = Expr.integer(base).raisedTo(exp)
        assertEquals(Expr.integer(1024), power(2, Expr.integer(10)))
        assertEquals(Expr.fraction(1, 8), power(2, Expr.integer(-3)))
        assertEquals(Expr.integer(2), power(4, half))
        assertEquals(Expr.integer(2), power(8, Expr.fraction(1, 3)))
        assertEquals(Expr.integer(4), power(8, Expr.fraction(2, 3)))
        assertEquals(Expr.integer(-2), power(-8, Expr.fraction(1, 3)))
        assertEquals(Expr.integer(2) * power(3, half), power(12, half))
        assertEquals(Expr.integer(2), power(2, half) * power(2, half))
        assertEquals(Expr.integer(2) * power(2, Expr.fraction(1, 4)), power(2, Expr.fraction(5, 4)))
        assertEquals(half * power(2, half), power(2, Expr.fraction(-1, 2)))
        assertEquals(power(2, half) * power(3, half), power(6, half))
        assertEquals(Expr.integer(2) * Expr.I, power(-4, half))
    }

    @Test
    fun powerOfPower() {
        assertNotEquals(x, x.raisedTo(Expr.integer(2)).raisedTo(half))
        assertEquals(x, x.raisedTo(half).raisedTo(Expr.integer(2)))
        assertEquals(x.raisedTo(Expr.integer(6)), x.raisedTo(Expr.integer(2)).raisedTo(Expr.integer(3)))
        assertEquals(Expr.PI, Expr.PI.raisedTo(Expr.integer(2)).raisedTo(half))
        assertEquals(Expr.E.raisedTo(Expr.integer(2) * x), Expr.E.raisedTo(x).raisedTo(Expr.integer(2)))
    }

    @Test
    fun specialValues() {
        assertEquals(Expr.ZERO, Expr.ZERO.raisedTo(Expr.integer(3)))
        assertEquals(Expr.ONE, Expr.ONE.raisedTo(x))
        assertEquals(Expr.ONE, x.raisedTo(Expr.ZERO))
        assertEquals(x, x.raisedTo(Expr.ONE))
        assertMathError(MathError.NoValue) { Expr.ZERO.raisedTo(Expr.ZERO) }
        assertMathError(MathError.DivisionByZero) { Expr.ZERO.raisedTo(Expr.MINUS_ONE) }
        assertMathError(MathError.DivisionByZero) { Expr.ONE.dividedBy(Expr.ZERO) }
        assertMathError(MathError.DivisionByZero) { x.dividedBy(x - x) }
    }

    @Test
    fun stability() {
        val samples = listOf(
            x + y + Expr.ONE,
            Expr.integer(2) * x * y,
            x.raisedTo(Expr.integer(2)) + Expr.integer(3) * x + Expr.integer(2),
            x.dividedBy(y),
            Expr.fraction(1, 3) * Expr.PI,
            Expr.integer(2).raisedTo(half) + Expr.integer(3).raisedTo(half),
            Expr.apply(MathFunction.Sin, listOf(x)) * Expr.apply(MathFunction.Cos, listOf(y)),
            Expr.ONE.dividedBy(x + Expr.ONE),
            Expr.E.raisedTo(x + Expr.ONE),
            Expr.integer(-3) * x - y,
            Expr.apply(MathFunction.Ln, listOf(x)) + Expr.PI,
        )
        for (sample in samples) {
            assertEquals(sample, sample.rebuilt(), sample.toString())
        }
    }

    @Test
    fun functions() {
        assertEquals(Expr.ZERO, Expr.apply(MathFunction.Sin, listOf(Expr.ZERO)))
        assertEquals(Expr.ONE, Expr.apply(MathFunction.Cos, listOf(Expr.ZERO)))
        assertEquals(-Expr.apply(MathFunction.Sin, listOf(x)), Expr.apply(MathFunction.Sin, listOf(-x)))
        assertEquals(Expr.apply(MathFunction.Cos, listOf(x)), Expr.apply(MathFunction.Cos, listOf(-x)))
        assertEquals(-Expr.apply(MathFunction.Tan, listOf(x)), Expr.apply(MathFunction.Tan, listOf(-x)))
        assertEquals(Expr.apply(MathFunction.Abs, listOf(x)), Expr.apply(MathFunction.Abs, listOf(-x)))
        assertEquals(Expr.integer(3) * Expr.apply(MathFunction.Abs, listOf(x)), Expr.apply(MathFunction.Abs, listOf(Expr.integer(-3) * x)))
        assertEquals(Expr.PI, Expr.apply(MathFunction.Abs, listOf(Expr.PI)))
        assertEquals(Expr.ONE, Expr.apply(MathFunction.Ln, listOf(Expr.E)))
        assertEquals(Expr.ZERO, Expr.apply(MathFunction.Sinh, listOf(Expr.ZERO)))
        assertEquals(Expr.ONE, Expr.apply(MathFunction.Cosh, listOf(Expr.ZERO)))
        assertEquals(Expr.ZERO, Expr.apply(MathFunction.Acosh, listOf(Expr.ONE)))
        assertEquals(Expr.Function(MathFunction.Factorial, listOf(x)), Expr.apply(MathFunction.Factorial, listOf(x)))
        assertMathError(MathError.NoValue) { Expr.apply(MathFunction.Atanh, listOf(Expr.ONE)) }
        assertMathError(MathError.Domain) { Expr.apply(MathFunction.Acosh, listOf(half)) }
        assertMathError(MathError.Domain) { Expr.apply(MathFunction.Log, listOf(Expr.integer(4), Expr.ONE)) }
        assertMathError(MathError.Domain) { Expr.apply(MathFunction.Log, listOf(Expr.integer(-4), Expr.integer(2))) }
        assertMathError(MathError.Overflow) { Expr.apply(MathFunction.Factorial, listOf(Expr.integer(1_000_000))) }
    }

    @Test
    fun approximations() {
        val root = Expr.integer(2).raisedTo(half)
        assertEquals(requireDecimal("1.41421356237309504880168872421"), root.approximation(30))
        assertEquals(BigDecimal(2), (root * root).approximation())
        assertEquals(requireDecimal("0.33333"), Expr.fraction(1, 3).approximation(5))
        assertEquals(requireDecimal("3.5"), (x + Expr.ONE).approximation(values = mapOf("x" to requireDecimal("2.5"))))
        assertMathError(MathError.NotNumeric) { (x + Expr.ONE).approximation() }
        assertMathError(MathError.Domain) { Expr.integer(-4).raisedTo(half).approximation() }
        assertEquals(BigDecimal(-2), Expr.integer(-8).raisedTo(Expr.fraction(1, 3)).approximation())

        val angle = Expr.PI * Expr.E.raisedTo(Expr.integer(90)) * Expr.fraction(1, 180)
        val cosine = Expr.apply(MathFunction.Cos, listOf(angle))
        assertEquals(requireDecimal("0.354232625401768305449396433387"), cosine.approximation(30))

        val huge = Expr.PI * Expr.E.raisedTo(Expr.integer(232)) * Expr.fraction(1, 180)
        assertEquals(
            requireDecimal("0.2469891127822497174158862923241675331468"),
            Expr.apply(MathFunction.Tan, listOf(huge)).approximation(40),
        )
    }
}
