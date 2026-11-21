package dev.kosuke.mantissa.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs

/** Port of iOS `SolverTests.swift`. */
class SolverTests {
    private fun solutions(text: String): List<String> {
        val solved = Calculator().solve(text)
        assertTrue(solved is Solved.Values, "$text did not give values: $solved")
        val values = (solved as Solved.Values).values
        return values.map { value ->
            value.exact?.toString() ?: run {
                val z = value.approximation!!
                "≈" + if (z.isReal) {
                    z.real.roundedToSignificantDigits(6).toString()
                } else {
                    z.roundedToSignificantDigits(6).toString()
                }
            }
        }
    }

    @Test
    fun linearEquations() {
        val cases = listOf(
            "x+3=5" to listOf("2"),
            "2x-4=0" to listOf("2"),
            "3x+1=x-5" to listOf("-3"),
            "x/2=3" to listOf("6"),
            "0.5x=1" to listOf("2"),
            "5=x" to listOf("5"),
            "2(x+1)=10" to listOf("4"),
            "3-x=x" to listOf("3/2"),
            "1/x=4" to listOf("1/4"),
            "(x+1)/(x-1)=2" to listOf("3"),
            "√2x=2" to listOf("√2"),
            "πx=3" to listOf("3/π"),
            "x/3+x/4=7" to listOf("12"),
        )
        for ((input, expected) in cases) {
            assertEquals(expected, solutions(input), input)
        }
    }

    @Test
    fun quadraticEquations() {
        val cases = listOf(
            "x²-4=0" to listOf("-2", "2"),
            "x²=4" to listOf("-2", "2"),
            "x²-5x+6=0" to listOf("2", "3"),
            "2x²-3x-2=0" to listOf("-1/2", "2"),
            "x²+2x+1=0" to listOf("-1"),
            "x²=0" to listOf("0"),
            "x(x-3)=0" to listOf("0", "3"),
            "x²-2=0" to listOf("-√2", "√2"),
            "x²-2x-1=0" to listOf("1 - √2", "1 + √2"),
            "x²-x-1=0" to listOf("(1 - √5)/2", "(1 + √5)/2"),
            "3x²-2=0" to listOf("-√6/3", "√6/3"),
            "x²+1=0" to listOf("-i", "i"),
            "x²+4=0" to listOf("-2i", "2i"),
            "x²-2x+5=0" to listOf("1 - 2i", "1 + 2i"),
            "x²+x+1=0" to listOf("(-1 - √3i)/2", "(-1 + √3i)/2"),
            "(x-1)^2=9" to listOf("-2", "4"),
            "x²+x=0" to listOf("-1", "0"),
        )
        for ((input, expected) in cases) {
            assertEquals(expected, solutions(input), input)
        }
    }

    @Test
    fun higherDegreeEquations() {
        val cases = listOf(
            "(x-1)(x+2)(x-3)=0" to listOf("-2", "1", "3"),
            "x³=8" to listOf("2", "-1 - √3i", "-1 + √3i"),
            "x⁴=16" to listOf("-2", "2", "-2i", "2i"),
            "x⁴-5x²+4=0" to listOf("-2", "-1", "1", "2"),
            "x⁴+4=0" to listOf("-1 - i", "-1 + i", "1 - i", "1 + i"),
            "x³-x=0" to listOf("-1", "0", "1"),
            "x³+x²-2x=0" to listOf("-2", "0", "1"),
            "2x³-3x²-3x+2=0" to listOf("-1", "1/2", "2"),
            "x³=-8" to listOf("-2", "1 - √3i", "1 + √3i"),
            "x⁶=1" to listOf("-1", "1", "(-1 - √3i)/2", "(-1 + √3i)/2", "(1 - √3i)/2", "(1 + √3i)/2"),
        )
        for ((input, expected) in cases) {
            assertEquals(expected, solutions(input), input)
        }
    }

    @Test
    fun numericRootsAndResiduals() {
        val wallis = solutions("x³-2x-5=0")
        assertEquals(3, wallis.size)
        assertEquals("≈2.09455", wallis[0])
        assertEquals("≈-1.04728 - 1.13594i", wallis[1])
        assertEquals("≈1.1673", solutions("x⁵-x-1=0").first())
        assertEquals("≈-0.682328", solutions("x³+x+1=0").first())

        val solved = Calculator().solve("x⁵-x-1=0") as Solved.Values
        assertEquals(5, solved.values.size)
        for (value in solved.values) {
            val z = value.approximation!!
            var total = ComplexDecimal(BigDecimal(0))
            for (coefficient in listOf(-1, -1, 0, 0, 0, 1).reversed()) {
                total = total.multipliedBy(z, 60).adding(ComplexDecimal(BigDecimal(coefficient)), 60)
            }
            assertTrue((total.magnitudeSquared.decimalOrder ?: -999) < -80, "Residual of $z")
        }
    }

    @Test
    fun parametersUnknownSelectionSpecialCasesAndExtraneous() {
        assertEquals(listOf("-b/a"), solutions("ax+b=0"))
        assertEquals(listOf("5 - y/2"), solutions("2x+y=10"))
        assertEquals(listOf("√a", "-√a"), solutions("x²=a"))
        assertEquals(listOf("z/3 - 1/3"), solutions("z=3x+1"))

        fun variable(text: String): String? = when (val s = Calculator().solve(text)) {
            is Solved.Values -> s.variable
            is Solved.None -> s.variable
            is Solved.Everything -> s.variable
            is Solved.Intervals -> s.variable
            is Solved.PeriodicIntervals -> s.variable
            else -> null
        }

        assertEquals("x", variable("y+x=3"))
        assertEquals("y", variable("y+1=3"))
        assertEquals("a", variable("b+a=3"))
        assertEquals("z", variable("z-1=0"))

        assertEquals(Solved.None("x"), Calculator().solve("x+1=x"))
        assertEquals(Solved.None("x"), Calculator().solve("2x=2x+3"))
        assertEquals(Solved.Everything("x", emptyList()), Calculator().solve("x=x"))
        assertEquals(Solved.Everything("x", emptyList()), Calculator().solve("2(x+1)=2x+2"))
        assertEquals(Solved.Truth(true), Calculator().solve("1+1=2"))
        assertEquals(Solved.Truth(false), Calculator().solve("1+1=3"))
        assertEquals(Solved.Truth(true), Calculator().solve("√2*√3=√6"))
        assertEquals(Solved.Truth(true), Calculator().solve("sin(1)^2+cos(1)^2=1"))

        val everything = Calculator().solve("(x²-1)/(x-1)=x+1") as Solved.Everything
        assertEquals(listOf("1"), everything.excluding.map { it.exact?.toString() })

        assertEquals(listOf("-1"), solutions("(x²-1)/(x-1)=0"))
        assertEquals(listOf("1"), solutions("x+1/x=2"))
        assertEquals(listOf("(1 - √5)/2", "(1 + √5)/2"), solutions("1/x+1/(x+1)=1"))
        assertEquals(Solved.None("x"), Calculator().solve("1/(x-2)=1/(x-2)+1"))
        assertEquals(Solved.None("x"), Calculator().solve("x/(x-1)=1/(x-1)"))

        val sqrt2 = (Calculator().solve("x²-2=0") as Solved.Values).values
        assertEquals(requireDecimal("1.414213562"), sqrt2[1].approximation?.real?.roundedToSignificantDigits(10))
        val imag2 = (Calculator().solve("x²+4=0") as Solved.Values).values
        assertEquals(ComplexDecimal(BigDecimal(0), BigDecimal(2)), imag2[1].approximation)
    }

    @Test
    fun randomPolynomials() {
        val random = SplitMix64(90210uL)
        fun int(range: IntRange): Int =
            random.next().mod((range.last - range.first + 1).toULong()).toInt() + range.first

        var checked = 0
        val rounds = 80
        for (round in 0 until rounds) {
            val coefficients: List<Int> = if (round % 3 == 0) {
                var coeffs = listOf(int(1..3))
                repeat(int(1..4)) {
                    val root = int(-4..4)
                    val next = IntArray(coeffs.size + 1)
                    for ((power, coefficient) in coeffs.withIndex()) {
                        next[power + 1] += coefficient
                        next[power] -= root * coefficient
                    }
                    coeffs = next.toList()
                }
                coeffs
            } else {
                val coeffs = (0..int(1..6)).map { int(-9..9) }.toMutableList()
                if (coeffs.last() == 0) coeffs[coeffs.lastIndex] = int(1..9)
                coeffs
            }
            val polynomial = RationalPolynomial(coefficients.map { Rational(it) })
            if (polynomial.degree < 1) continue

            val sb = StringBuilder()
            for ((power, coefficient) in coefficients.withIndex()) {
                if (coefficient != 0) {
                    sb.append(if (coefficient < 0) "-" else "+").append(abs(coefficient)).append("*x^").append(power)
                }
            }
            val text = sb.toString()
            val solved = Calculator().solve("$text=0") as Solved.Values
            assertEquals(polynomial.squarefree.degree, solved.values.size, text)

            for (value in solved.values) {
                val z = value.approximation
                assertNotNull(z, text)
                var total = ComplexDecimal(BigDecimal(0))
                var scale = BigDecimal(0)
                for ((power, coefficient) in coefficients.withIndex().reversed()) {
                    total = total.multipliedBy(z!!, 60).adding(ComplexDecimal(BigDecimal(coefficient)), 60)
                    val size = z.magnitude(20)
                    scale += BigDecimal(abs(coefficient)) * (if (power == 0) BigDecimal(1) else size.power(power, 20))
                }
                val limit = scale * scale * BigDecimal(BigInt.ONE, -50)
                assertTrue(total.magnitudeSquared <= limit, "$text at $z: residual $total")
            }
            checked += 1
        }
        assertTrue(checked > rounds * 4 / 5)
    }

    @Test
    fun chosenUnknowns() {
        fun text(solved: Solved): List<String> {
            val values = solved as? Solved.Values ?: return emptyList()
            return values.values.mapNotNull { it.exact?.let { e -> "${values.variable} = ${e.plainText}" } }
        }

        val calculator = Calculator()
        assertEquals(listOf("a", "t", "u", "v"), calculator.unknowns("v=u+a*t"))
        assertEquals(listOf("x", "a", "b", "c"), calculator.unknowns("a*x+b=c"))
        assertTrue(calculator.unknowns("x^2=4").isEmpty())
        assertTrue(calculator.unknowns("x+y>3").isEmpty())
        assertTrue(calculator.unknowns("x+y=3\nx-y=1").isEmpty())

        val cases = listOf(
            Triple("v=u+a*t", "t", listOf("t = (v − u)/a")),
            Triple("v=u+a*t", "u", listOf("u = v − at")),
            Triple("v=u+a*t", "v", listOf("v = at + u")),
            Triple("F=m*a", "m", listOf("m = F/a")),
            Triple("a*x+b=c", "a", listOf("a = (c − b)/x")),
            Triple("y=m*x+b", "m", listOf("m = (y − b)/x")),
            Triple("y=x^2", "x", listOf("x = −√y", "x = √y")),
        )
        for ((input, letter, expected) in cases) {
            assertEquals(expected, text(Calculator().solve(input, variable = letter)), "$input for $letter")
        }

        assertEquals(Calculator().solve("x+1=3"), Calculator().solve("x+1=3", variable = "q"))
        assertThrows(CalculatorException::class.java) { Calculator().solve("y=x^2") }
    }
}
