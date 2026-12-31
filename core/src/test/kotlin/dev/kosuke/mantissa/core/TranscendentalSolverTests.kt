package dev.kosuke.mantissa.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Port of iOS `TranscendentalSolverTests.swift` + `PrimePowerLogarithmTests.equations`. */
class TranscendentalSolverTests {
    private fun solutions(text: String): List<String> = when (val s = Calculator().solve(text)) {
        is Solved.Values -> s.values.map { value ->
            value.exact?.toString() ?: ("≈" + value.approximation!!.real.roundedToSignificantDigits(6).toString())
        }
        is Solved.None -> emptyList()
        else -> throw AssertionError("$text did not give values: $s")
    }

    private fun families(text: String, unit: AngleUnit = AngleUnit.Radians): List<String> =
        when (val s = Calculator(CalculatorSettings(angleUnit = unit)).solve(text)) {
            is Solved.Periodic -> s.families.map { "${it.offset} + ${it.period}n" }
            is Solved.None -> emptyList()
            else -> throw AssertionError("$text did not give families: $s")
        }

    private fun decimals(text: String): List<String> {
        val solved = Calculator().solve(text) as Solved.Values
        return solved.values.map { value ->
            value.exact?.toString() ?: ("≈" + value.approximation!!.real.roundedToSignificantDigits(8).toString())
        }
    }

    @Test
    fun radicalsAndAbsoluteValues() {
        val radicalCases = listOf(
            "√x=2" to listOf("4"),
            "√(x+1)=x-1" to listOf("3"),
            "√x=-2" to emptyList(),
            "√(2x+3)=x" to listOf("3"),
            "√(x+3)+√(x-2)=5" to listOf("6"),
            "∛x=2" to listOf("8"),
            "∛(x-1)=-2" to listOf("-7"),
            "√x+√(x+7)=7" to listOf("9"),
            "x^(3/2)=8" to listOf("4"),
            "1/√x=2" to listOf("1/4"),
            "x-√x=2" to listOf("4"),
            "√x=x" to listOf("0", "1"),
            "√(x²-4)=0" to listOf("-2", "2"),
            "√x=√(x-1)" to emptyList(),
            "√x+1=0" to emptyList(),
            "√(x+5)=x+3" to listOf("-1"),
            "2√x=x" to listOf("0", "4"),
            "√(3x+1)-√(x-1)=2" to listOf("1", "5"),
        )
        for ((input, expected) in radicalCases) {
            assertEquals(expected, solutions(input), input)
        }

        val absCases = listOf(
            "|x|=3" to listOf("-3", "3"),
            "|x-1|=3" to listOf("-2", "4"),
            "|2x+1|=5" to listOf("-3", "2"),
            "|x|=-1" to emptyList(),
            "|x|=x-2" to emptyList(),
            "|x-1|+|x+2|=5" to listOf("-3", "2"),
            "|x²-4|=3" to listOf("-√7", "-1", "1", "√7"),
            "||x|-1|=2" to listOf("-3", "3"),
            "|x-2|=|x+2|" to listOf("0"),
            "|x|=2x-3" to listOf("3"),
            "|3x-2|=x" to listOf("1/2", "1"),
            "|x+1|-|x-1|=1" to listOf("1/2"),
        )
        for ((input, expected) in absCases) {
            assertEquals(expected, solutions(input), input)
        }
    }

    @Test
    fun exponentialsAndLogarithms() {
        val expCases = listOf(
            "2^x=8" to listOf("3"),
            "2^x=5" to listOf("log(5, 2)"),
            "3^x=1/9" to listOf("-2"),
            "e^x=5" to listOf("ln(5)"),
            "e^(2x)=5" to listOf("ln(5)/2"),
            "4^x-3*2^x+2=0" to listOf("0", "1"),
            "2^(x+1)=8" to listOf("2"),
            "2^x=-1" to emptyList(),
            "9^x=3" to listOf("1/2"),
            "5^(2x-1)=125" to listOf("2"),
            "2^x+2^(-x)=5/2" to listOf("-1", "1"),
            "10^x=1000" to listOf("3"),
            "2^(3x)=4" to listOf("2/3"),
            "e^x=1" to listOf("0"),
            "3*2^x=12" to listOf("2"),
            "2^x=3^2" to listOf("log(9, 2)"),
        )
        for ((input, expected) in expCases) {
            assertEquals(expected, solutions(input), input)
        }

        val logCases = listOf(
            "ln(x)=3" to listOf("e^3"),
            "log(x)=2" to listOf("100"),
            "log(x,2)=3" to listOf("8"),
            "ln(x)+ln(x-2)=ln(3)" to listOf("3"),
            "log(x)+log(x-3)=1" to listOf("5"),
            "2ln(x)=ln(x+6)" to listOf("3"),
            "ln(x²)=4" to listOf("-e^2", "e^2"),
            "ln(x)=0" to listOf("1"),
            "ln(x+1)=-1" to listOf("-1 + 1/e"),
            "log(x,5)=-1" to listOf("1/5"),
            "ln(x)-ln(x-1)=ln(2)" to listOf("2"),
            "log(2x+1)=1" to listOf("9/2"),
            "ln(x)=-5" to listOf("1/e^5"),
            "log(x,2)+log(x,4)=3" to listOf("4"),
            "ln(x)+ln(x+2)=ln(8)" to listOf("2"),
        )
        for ((input, expected) in logCases) {
            assertEquals(expected, solutions(input), input)
        }
    }

    @Test
    fun trigonometricEquations() {
        val radCases = listOf(
            "sin(x)=1/2" to listOf("π/6 + 2πn", "5π/6 + 2πn"),
            "sin(x)=0" to listOf("0 + πn"),
            "cos(x)=0" to listOf("π/2 + πn"),
            "cos(x)=1/2" to listOf("π/3 + 2πn", "5π/3 + 2πn"),
            "sin(x)=-1/2" to listOf("7π/6 + 2πn", "11π/6 + 2πn"),
            "sin(x)=1" to listOf("π/2 + 2πn"),
            "cos(x)=-1" to listOf("π + 2πn"),
            "tan(x)=1" to listOf("π/4 + πn"),
            "tan(x)=√3" to listOf("π/3 + πn"),
            "sin(x)=cos(x)" to listOf("π/4 + πn"),
            "2sin(x)²-sin(x)-1=0" to listOf("π/2 + 2πn", "7π/6 + 2πn", "11π/6 + 2πn"),
            "sin(2x)=1/2" to listOf("π/12 + πn", "5π/12 + πn"),
            "sin(x)=2" to emptyList(),
            "cos(x)=-2" to emptyList(),
            "sin(x)+cos(x)=1" to listOf("0 + 2πn", "π/2 + 2πn"),
            "sin(x)+cos(x)=√2" to listOf("π/4 + 2πn"),
            "sin(2x)=sin(x)" to listOf("0 + πn", "π/3 + 2πn", "5π/3 + 2πn"),
            "cos(2x)=0" to listOf("π/4 + π/2n"),
            "2cos(x)²=1" to listOf("π/4 + π/2n"),
            "sin(x)²=1" to listOf("π/2 + πn"),
            "tan(x)²=3" to listOf("π/3 + πn", "2π/3 + πn"),
        )
        for ((input, expected) in radCases) {
            assertEquals(expected, families(input), input)
        }

        val degCases = listOf(
            "sin(x)=1/2" to listOf("30 + 360n", "150 + 360n"),
            "tan(x)=1" to listOf("45 + 180n"),
            "cos(2x)=0" to listOf("45 + 90n"),
            "cos(x)=-1/2" to listOf("120 + 360n", "240 + 360n"),
            "sin(x)=0" to listOf("0 + 180n"),
        )
        for ((input, expected) in degCases) {
            assertEquals(expected, families(input, AngleUnit.Degrees), input)
        }

        val inv = (Calculator().solve("sin(x)=1/3") as Solved.Periodic).families
        assertEquals(listOf("asin(1/3)", "π - asin(1/3)"), inv.map { it.offset.toString() })
        assertEquals(requireDecimal("0.33983691"), inv[0].offsetApproximation?.roundedToSignificantDigits(8))
        assertEquals(requireDecimal("6.2831853"), inv[1].periodApproximation?.roundedToSignificantDigits(8))
    }

    @Test
    fun numericalSolutionsAndRobustness() {
        val numericCases = listOf(
            "e^x=x+2" to listOf("≈-1.8414057", "≈1.1461932"),
            "x=cos(x)" to listOf("≈0.73908513"),
            "ln(x)=x-2" to listOf("≈0.15859434", "≈3.1461932"),
            "2^x=x²" to listOf("≈-0.7666647", "2", "4"),
            "sin(x)=x/2" to listOf("≈-1.8954943", "0", "≈1.8954943"),
            "x^x=2" to listOf("≈1.5596105"),
            "x+ln(x)=0" to listOf("≈0.56714329"),
        )
        for ((input, expected) in numericCases) {
            assertEquals(expected, decimals(input), input)
        }

        val ex = assertThrows(CalculatorException::class.java) { Calculator().solve("e^x=-x²-1") }
        assertEquals(CalculatorError.Unsupported(CalculatorError.UnsupportedKind.Equation), ex.error)

        for (input in listOf("abs(i!)+ln(y)=0", "abs(i!)+ln(y)>=0", "abs(y+e!)=6", "sign(y+e!)=6", "abs(i!)+y!>=0")) {
            try {
                Calculator().solve(input)
            } catch (_: CalculatorException) {
            }
        }

        val hugeIntervals = (Calculator().solve("x<e^1000000") as Solved.Intervals).intervals
        assertTrue(hugeIntervals.size == 1 && hugeIntervals[0].lower == null && hugeIntervals[0].upper?.isClosed == false)

        assertThrows(CalculatorException::class.java) { Calculator().solve("x>2^(10^2000)") }

        val startNanos = System.nanoTime()
        for (input in listOf("exp(3628800*(y-e))=y/7", "exp(((y-e)*10!))<=(y/7)")) {
            try {
                Calculator().solve(input)
            } catch (_: CalculatorException) {
            }
        }
        try {
            Calculator().evaluate("0^(ln(10)^(π^10))")
        } catch (_: CalculatorException) {
        }
        assertEquals("floor(2^3628800)", Calculator().evaluate("floor(2^3628800)").exact.toString())
        for (input in listOf("n=100!", "n>100!", "x^2=100!", "n≠floor(7^e)!")) {
            try {
                Calculator().solve(input)
            } catch (_: CalculatorException) {
            }
        }
        val elapsedSeconds = (System.nanoTime() - startNanos) / 1_000_000_000.0
        assertTrue(elapsedSeconds < 20.0, "Robustness tests took too long: ${elapsedSeconds}s")
    }

    @Test
    fun anIdentityIsTrueOfEveryX() {
        val everywhere = Solved.Everything(variable = "x", excluding = emptyList())
        for (input in listOf(
            "sin(x)^2+cos(x)^2=1",
            "cos(x)^2=1-sin(x)^2",
            "cos(2x)=1-2sin(x)^2",
            "sin(2x)=2sin(x)cos(x)",
            "2sin(x)cos(x)-sin(2x)=0",
            "(sin(x)+cos(x))^2=1+2sin(x)cos(x)",
            "sin(x)^4-cos(x)^4=1-2cos(x)^2",
            "sin(x)*(sin(x)^2+cos(x)^2)+cos(x)=sin(x)+cos(x)",
            "sin(2x)-2sin(x)cos(x)>=0",
            "sin(x)^2+cos(x)^2>=1",
        )) {
            assertEquals(everywhere, Calculator().solve(input), input)
        }
        for (input in listOf(
            "sin(x)^2+cos(x)^2=2",
            "sin(x)^2+cos(x)^2=0",
            "sin(2x)-2sin(x)cos(x)>0",
            "sin(x)^2+cos(x)^2>1",
            "tan(x)cos(x)>sin(x)",
        )) {
            assertEquals(Solved.None(variable = "x"), Calculator().solve(input), input)
        }
        // With a tangent it is every x but whole families of them, for which there is no form.
        for (input in listOf("tan(x)cos(x)=sin(x)", "1+tan(x)^2=1/cos(x)^2")) {
            val error = assertThrows(CalculatorException::class.java) { Calculator().solve(input) }
            assertEquals(CalculatorError.Unsupported(CalculatorError.UnsupportedKind.Equation), error.error, input)
        }
    }

    private fun assertUnsupported(input: String) {
        val error = assertThrows(CalculatorException::class.java) { Calculator().solve(input) }
        assertEquals(CalculatorError.Unsupported(CalculatorError.UnsupportedKind.Equation), error.error, input)
    }

    @Test
    fun aValueTooSmallToWorkOutIsNeitherARootNorLeftOutOfAList() {
        for (input in listOf(
            "e^(-1/x)=0",
            "e^(-1/x)>0",
            "e^(-1/x)<=0",
            "e^(-1/x)=10^(-1000)",
            "e^(-1/(x-1))=0",
            "2^(-1/x)=0",
            "exp(3628800*(y-e))=y/7",
            "exp(((y-e)*10!))<=(y/7)",
            "exp(10000*(x-3))=x/7",
        )) {
            assertUnsupported(input)
        }
    }

    @Test
    fun aCurveThatOnlyComesCloseToTheAxisHasNoRootThere() {
        for (input in listOf("e^(-1/x^2)=0", "e^x+10^(-50)=x+1", "e^x+10^(-20)=x+1")) {
            assertUnsupported(input)
        }
    }

    @Test
    fun aRootWhereTheCurveOnlyTouchesTheAxisNeedNotBeAFraction() {
        assertEquals(listOf("≈1.4142136"), decimals("e^(x-√2)=x-√2+1"))
        assertEquals(listOf("≈3.1415927"), decimals("ln(x/π)=x/π-1"))
        assertEquals(listOf("≈1.442695"), decimals("2^x=x*e*ln(2)"))
        assertEquals(listOf("≈-1.4142136e-10", "≈1.4142136e-10"), decimals("e^x=x+1+10^(-20)"))
    }

    @Test
    fun twoRootsCloseTogetherAreBothListed() {
        assertEquals(listOf("≈-8.1649658e-21", "≈8.1649658e-21"), decimals("cos(x)+10^(-40)=1+x^2"))
    }

    @Test
    fun aLargeExponentDoesNotHideARoot() {
        assertEquals(listOf("≈3.5531712e-434", "≈0.99805214"), decimals("exp(1000(x-1))=x/7"))
        assertEquals(listOf("≈5.0759589e-429", "≈993.08531"), decimals("e^(x-1000)=x/10^6"))
        assertEquals(listOf("≈6.5328453e-301", "≈0.99718858"), decimals("2^(1000(x-1))=x/7"))
        assertEquals(listOf("≈7e-400", "≈0.99788496"), decimals("10^(400(x-1))=x/7"))
    }

    // Leading order gives each of these: the value over the slope at 0.
    @Test
    fun aRootNextToZeroHasItsOwnDigits() {
        assertEquals(listOf("≈5e-101"), decimals("x+x^3+sin(x)=10^(-100)"))
        assertEquals(listOf("≈5e-81"), decimals("ln(1+x)+x=10^(-80)"))
        assertEquals(listOf("≈5e-91", "≈1.6175453"), decimals("sin(x)+x=x^2+10^(-90)"))
        assertEquals(listOf("≈4.698411e-501"), decimals("erf(x)+x=10^(-500)"))
        assertEquals(listOf("≈5e-401"), decimals("x+sin(x)=10^(-400)"))
        assertEquals(listOf("≈1e-800"), decimals("x*e^x=10^(-800)"))
        assertEquals(listOf("≈-1.8954943", "0", "≈1.8954943"), decimals("sin(x)=x/2"))
    }

    @Test
    fun aRootNextToZeroWhoseDigitsCannotBeToldIsNotGiven() {
        for (input in listOf("cosh(x)=1+10^(-70)", "cos(x)+10^(-80)=1+x^2", "gamma(x+1)-1+x=10^(-300)")) {
            assertUnsupported(input)
        }
    }

    @Test
    fun aStepFunctionOfTheUnknownIsNotSolvedByOnePointOfAStep() {
        for (input in listOf(
            "floor(x)=0", "floor(x)=2", "ceil(x)=1", "round(x)=3", "floor(x^2)=4", "floor(e^x)=3", "x=floor(x)",
            "mod(x,2)=0", "floor(log(x))=2", "floor(x)<2", "floor(x)!=6", "-floor(x)-cos(x)=7x/3",
        )) {
            assertUnsupported(input)
        }
        assertEquals(listOf("2"), decimals("x*floor(5/2)=4"))
    }
}
