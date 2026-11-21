package dev.kosuke.mantissa.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CalculatorTests {
    private fun exact(text: String, unit: AngleUnit = AngleUnit.Degrees): String =
        Calculator(CalculatorSettings(angleUnit = unit)).evaluate(text).exact.toString()

    private fun fails(text: String): CalculatorError? = try {
        Calculator().evaluate(text)
        null
    } catch (e: CalculatorException) {
        e.error
    }

    @Test
    fun arithmetic() {
        val cases = listOf(
            "1+2*3" to "7", "(1+2)*3" to "9", "2^10" to "1024", "2^-2" to "1/4", "-2^2" to "-4",
            "2^3^2" to "512", "1/3+1/6" to "1/2", "0.1+0.2" to "3/10", "12/8" to "3/2", "(2/3)^2" to "4/9",
            "(−2)^3" to "-8", "10^-3" to "1/1000", "1/(1+1/(1+1/2))" to "3/5", "(2+3)(4+5)" to "45",
            "3(4)" to "12", "1.5E3" to "1500", "0.1^2" to "1/100", "-3-(-2)" to "-1", "6/4/3" to "1/2",
            "2^0" to "1", "0^3" to "0", "7-7" to "0",
        )
        for ((input, expected) in cases) {
            assertEquals(expected, exact(input), input)
        }
    }

    @Test
    fun roots() {
        val cases = listOf(
            "sqrt(12)" to "2√3", "√12" to "2√3", "√2*√3" to "√6", "√2+√8" to "3√2", "1/√2" to "√2/2",
            "(1+√2)(1-√2)" to "-1", "(√3)^2" to "3", "∛8" to "2", "root(27,3)" to "3", "8^(1/3)" to "2",
            "1/√3" to "√3/3", "√(8/9)" to "2√2/3", "√(1/2)" to "√2/2", "2^(5/4)" to "2·2^(1/4)",
            "(-8)^(1/3)" to "-2", "(-8)^(2/3)" to "4", "√(2+7)" to "3", "sqrt(16)+sqrt(9)" to "7",
            "√50" to "5√2", "√(3)*√(12)" to "6", "√0" to "0", "∜16" to "2", "√2√2" to "2", "2√3+√3" to "3√3",
        )
        for ((input, expected) in cases) {
            assertEquals(expected, exact(input), input)
        }
    }

    @Test
    fun rationalising() {
        val cases = listOf(
            "1/(1+√2)" to "-1 + √2", "(√2+1)/(√2-1)" to "3 + 2√2", "(1+√3)^2" to "4 + 2√3",
            "(√2+√3)^2" to "5 + 2√6", "1/(√3-√2)" to "√2 + √3", "(2+√3)(2-√3)" to "1",
            "1/(2+2√2)" to "(-1 + √2)/2",
        )
        for ((input, expected) in cases) {
            assertEquals(expected, exact(input), input)
        }
    }

    @Test
    fun degrees() {
        val cases = listOf(
            "sin(30)" to "1/2", "cos(60)" to "1/2", "tan(45)" to "1", "sin(45)" to "√2/2",
            "cos(30)" to "√3/2", "sin(90)" to "1", "cos(90)" to "0", "cos(180)" to "-1",
            "sin(210)" to "-1/2", "sin(-30)" to "-1/2", "tan(15)" to "2 - √3", "tan(75)" to "2 + √3",
            "tan(135)" to "-1", "sin(15)" to "(√6 - √2)/4", "cos(75)" to "(√6 - √2)/4",
            "asin(0.5)" to "30", "acos(-0.5)" to "120", "atan(1)" to "45", "atan(√3)" to "60",
            "asin(-1)" to "-90", "acos(1)" to "0", "sin(30°)" to "1/2", "sin(0)" to "0", "cos(0)" to "1",
            "sin(360)" to "0", "sin(390)" to "1/2",
        )
        for ((input, expected) in cases) {
            assertEquals(expected, exact(input), input)
        }
    }

    @Test
    fun radians() {
        val cases = listOf(
            "sin(π/6)" to "1/2", "cos(π)" to "-1", "sin(π)" to "0", "tan(π/4)" to "1",
            "cos(π/3)" to "1/2", "sin(30°)" to "1/2", "asin(1/2)" to "π/6", "acos(-1/2)" to "2π/3",
            "atan(1)" to "π/4", "sin(2π)" to "0", "cos(7π/6)" to "-√3/2",
        )
        for ((input, expected) in cases) {
            assertEquals(expected, exact(input, AngleUnit.Radians), "$input in radians")
        }
    }

    @Test
    fun piInDegreeMode() {
        assertEquals("1/2", exact("sin(π/6)", AngleUnit.Degrees))
        assertEquals("-1", exact("cos(π)", AngleUnit.Degrees))
        assertEquals("sin(π/180)", exact("sin(1)", AngleUnit.Degrees))
    }

    @Test
    fun logarithms() {
        val cases = listOf(
            "ln(e)" to "1", "log(1000)" to "3", "log(8,2)" to "3", "log(8,4)" to "3/2",
            "log(1/8,2)" to "-3", "ln(e^3)" to "3", "e^(ln(5))" to "5", "exp(1)" to "e",
            "ln(1)" to "0", "log(1)" to "0", "ln(10)" to "ln(10)", "log(5,3)" to "log(5, 3)",
            "π/6" to "π/6", "2π" to "2π", "π*π" to "π^2", "π/π" to "1", "e^2*e^3" to "e^5",
            "ln(√e)" to "1/2",
        )
        for ((input, expected) in cases) {
            assertEquals(expected, exact(input), input)
        }
    }

    @Test
    fun integerFunctions() {
        val cases = listOf(
            "5!" to "120", "0!" to "1", "10!" to "3628800", "20!/18!" to "380",
            "nCr(5,2)" to "10", "nPr(5,2)" to "20", "nCr(10,0)" to "1", "gcd(12,18)" to "6",
            "lcm(4,6)" to "12", "floor(2.7)" to "2", "ceil(2.1)" to "3", "round(2.5)" to "3",
            "round(-2.5)" to "-3", "floor(-2.5)" to "-3", "abs(-3)" to "3", "|−5|" to "5",
            "floor(√2)" to "1", "ceil(π)" to "4", "50%" to "1/2", "200*10%" to "20",
        )
        for ((input, expected) in cases) {
            assertEquals(expected, exact(input), input)
        }
    }

    @Test
    fun symbolic() {
        val cases = listOf(
            "2x+3x" to "5x", "x+x" to "2x", "x*x" to "x^2", "2x*3x" to "6x^2",
            "(x+1)*2" to "2x + 2", "x/x" to "1", "x^2*x^3" to "x^5", "x - x" to "0",
            "2(x+3)" to "2x + 6", "x^2 - 3x + 2" to "x^2 - 3x + 2", "xy" to "xy", "yx" to "xy",
            "x²" to "x^2", "(x+1)/(x+1)" to "1", "√x*√x" to "x", "x/2" to "x/2", "x*2" to "2x",
            "(2x)^2" to "4x^2", "(x^2)^3" to "x^6", "1/x*x" to "1", "2^(x+1)" to "2·2^x",
            "e^(ln(x))" to "x", "x+y+x" to "2x + y", "(2x+2)^2" to "4(x + 1)^2", "sin 2x" to "x sin(π/90)",
        )
        for ((input, expected) in cases) {
            assertEquals(expected, exact(input), input)
        }
    }

    @Test
    fun canonicalEquality() {
        val pairs = listOf(
            "x+y" to "y+x", "2(x+1)" to "2x+2", "x*y*z" to "z*y*x", "(x+1)+(y+2)" to "x+y+3",
            "2x/2" to "x", "3/6" to "1/2", "√8" to "2√2", "x^2*x" to "x*x^2", "(x*y)^2" to "x^2*y^2",
            "x-y" to "-y+x", "(a+b)*3" to "3a+3b", "2/(4x)" to "1/(2x)",
        )
        for ((left, right) in pairs) {
            assertEquals(exact(left), exact(right), "$left vs $right")
        }
    }

    @Test
    fun unicodeInput() {
        assertEquals("24", exact("１２＋３×４"))
        assertEquals("1/3", exact("１÷３"))
        assertEquals("1", exact("2−1"))
        assertEquals("2", exact("８÷（２＋２）"))
        assertEquals("4", exact("√（１６）"))
        assertEquals("9", exact("[1+2]*{3}"))
    }

    @Test
    fun approximations() {
        val calculator = Calculator()
        assertEquals(
            requireDecimal("1.4142135623730950488016887242096980785696718753769"),
            calculator.evaluate("√2").approximation,
        )
        assertEquals(BigDecimal.pi(), calculator.evaluate("π").approximation)
        assertEquals(
            requireDecimal("0.84147098480789650665"),
            calculator.evaluate("sin(1)").approximation!!.roundedToSignificantDigits(20),
        )
        assertEquals(
            requireDecimal("0.017452406437283512819"),
            calculator.evaluate("sin(1°)").approximation!!.roundedToSignificantDigits(20),
        )
        assertEquals(
            requireDecimal("0.3333333333"),
            calculator.evaluate("1/3").approximation!!.roundedToSignificantDigits(10),
        )
        assertEquals(
            requireDecimal("9.332621544e157"),
            calculator.evaluate("100!").approximation!!.roundedToSignificantDigits(10),
        )
        assertNull(calculator.evaluate("2x+1").approximation)

        val short = Calculator(CalculatorSettings(precision = 8)).evaluate("√2").approximation
        assertEquals(requireDecimal("1.4142136"), short)
    }

    @Test
    fun cancellationIsZero() {
        for (text in listOf("sin(1°)^2+cos(1°)^2-1", "sin(1)^2+cos(1)^2-1")) {
            assertEquals(BigDecimal(0), Calculator().evaluate(text).approximation, text)
        }
    }

    @Test
    fun errors() {
        assertEquals(CalculatorError.Math(MathError.DivisionByZero), fails("1/0"))
        assertEquals(CalculatorError.Math(MathError.NoValue), fails("0^0"))
        assertEquals(CalculatorError.Math(MathError.DivisionByZero), fails("0^-1"))
        assertEquals(CalculatorError.Math(MathError.NoValue), fails("ln(0)"))
        assertEquals(CalculatorError.Math(MathError.Domain), fails("ln(-1)"))
        assertEquals(CalculatorError.Math(MathError.Domain), fails("asin(2)"))
        assertEquals(CalculatorError.Math(MathError.Domain), fails("acos(-1.5)"))
        assertEquals(CalculatorError.Math(MathError.NoValue), fails("tan(90°)"))
        assertEquals(CalculatorError.Math(MathError.NoValue), fails("tan(π/2)"))
        assertEquals(CalculatorError.Math(MathError.Domain), fails("(-3)!"))
        assertEquals(CalculatorError.Math(MathError.Domain), fails("2.5!"))
        assertEquals(CalculatorError.Math(MathError.Domain), fails("nCr(3,5)"))
        assertEquals(CalculatorError.Unsupported(CalculatorError.UnsupportedKind.Equation), fails("x=3"))
        assertEquals(CalculatorError.Unsupported(CalculatorError.UnsupportedKind.System), fails("x+1=2, x-1=0"))
        assertEquals(CalculatorError.Unsupported(CalculatorError.UnsupportedKind.Equation), fails("1<x"))
        assertEquals(CalculatorError.Parse(ParseError(ParseErrorReason.UnexpectedToken("3"), 2)), fails("2 3"))
        assertEquals(CalculatorError.Parse(ParseError(ParseErrorReason.MissingClosingParenthesis, 4)), fails("(1+2"))
        assertEquals(CalculatorError.Parse(ParseError(ParseErrorReason.UnexpectedEnd, 2)), fails("1+"))
        assertEquals(CalculatorError.Parse(ParseError(ParseErrorReason.Empty, 0)), fails(""))
        assertEquals(CalculatorError.Parse(ParseError(ParseErrorReason.UnexpectedToken("×"), 4)), fails("1 + * 2"))
        assertEquals(CalculatorError.Parse(ParseError(ParseErrorReason.UnexpectedCharacter('$'), 2)), fails("1 $ 2"))
        assertEquals(
            CalculatorError.Parse(ParseError(ParseErrorReason.WrongArgumentCount("log", "1 or 2"), 0)),
            fails("log(1,2,3)"),
        )
        assertEquals(
            CalculatorError.Parse(ParseError(ParseErrorReason.WrongArgumentCount("root", "2"), 0)),
            fails("root(8)"),
        )
        assertEquals(CalculatorError.Parse(ParseError(ParseErrorReason.MissingClosingBar, 2)), fails("|3"))
    }

    @Test
    fun nonRealResult() {
        val result = Calculator().evaluate("√(-4)")
        assertEquals("2i", result.exact.toString())
        assertNull(result.approximation)
        assertEquals(ComplexDecimal(BigDecimal(0), BigDecimal(2)), result.complexApproximation)
        assertNull(result.approximationError)
    }

    @Test
    fun hugeNumbers() {
        assertEquals("2^100000", exact("2^100000"))
        assertEquals("1267650600228229401496703205376", exact("2^100"))
        val approx = Calculator().evaluate("2^100000").approximation!!
        assertEquals(requireDecimal("9.990020930e30102"), approx.roundedToSignificantDigits(10))
        assertEquals(CalculatorError.Math(MathError.Overflow), fails("100000!"))
    }

    @Test
    fun astronomicalValues() {
        val startNanos = System.nanoTime()
        assertEquals(
            requireDecimal("1.5707963"),
            Calculator().evaluate("atan(cosh(sinh(20)))").approximation?.roundedToSignificantDigits(8),
        )
        assertEquals(
            requireDecimal("242583000"),
            Calculator().evaluate("ln(cosh(sinh(20)))").approximation?.roundedToSignificantDigits(6),
        )
        assertEquals(MathError.Overflow, Calculator().evaluate("tanh(cosh(sinh(20)))").approximationError)
        assertEquals(MathError.Overflow, Calculator().evaluate("sin(cosh(sinh(20)))").approximationError)
        val elapsedSeconds = (System.nanoTime() - startNanos) / 1_000_000_000.0
        assertTrue(elapsedSeconds < 30.0, "Took too long: ${elapsedSeconds}s")
    }

    @Test
    fun reciprocalTrigonometry() {
        val radCases = listOf(
            "cot(π/4)" to "1", "cot(π/2)" to "0", "sec(π/3)" to "2", "csc(π/6)" to "2",
            "sec(0)" to "1", "csc(π/2)" to "1", "cot(π/6)" to "√3", "sec(π/4)" to "√2",
            "csc(π/4)" to "√2", "cot(x)" to "cos(x)/sin(x)", "sec(x)" to "1/cos(x)", "csc(x)" to "1/sin(x)",
        )
        for ((input, expected) in radCases) {
            assertEquals(expected, exact(input, AngleUnit.Radians), input)
        }
        assertEquals("1", exact("cot(45)", AngleUnit.Degrees))
        assertEquals("2", exact("sec(60)", AngleUnit.Degrees))
        assertEquals("2", exact("csc(30)", AngleUnit.Degrees))
        assertEquals(CalculatorError.Math(MathError.DivisionByZero), fails("cot(0)"))
        assertEquals(CalculatorError.Math(MathError.DivisionByZero), fails("sec(π/2)"))
        assertEquals(CalculatorError.Math(MathError.DivisionByZero), fails("csc(π)"))
    }

    @Test
    fun displayOrderStrictWeakOrderingAndTinyRounding() {
        assertEquals("yx^2 + xy^2 + xy^2sin(x)", exact("x*y^2 + x^2*y + sin(x)*x*y^2", AngleUnit.Radians))
        val largeMixedSum = (2..40).joinToString(" + ") { k ->
            "a^$k*b^${85 - k} + sin(1)*a^$k*b^${85 - k} + a^${k + 40}*c^${45 - k}"
        }
        assertTrue(exact(largeMixedSum).isNotEmpty())

        val startNanos = System.nanoTime()
        assertEquals("0", exact("round(e^(-1000000))"))
        assertEquals("0", exact("round(2^(-50000000))"))
        assertEquals(BigDecimal(0), Calculator().evaluate("floor(2^(-50000000))").approximation)
        assertEquals(BigDecimal(1), Calculator().evaluate("ceil(2^(-50000000))").approximation)
        assertEquals(BigDecimal(-1), Calculator().evaluate("floor(-2^(-50000000))").approximation)
        assertEquals(BigDecimal(0), Calculator().evaluate("ceil(-2^(-50000000))").approximation)
        val elapsedSeconds = (System.nanoTime() - startNanos) / 1_000_000_000.0
        assertTrue(elapsedSeconds < 2.0, "Tiny rounding took too long: ${elapsedSeconds}s")
    }
}
