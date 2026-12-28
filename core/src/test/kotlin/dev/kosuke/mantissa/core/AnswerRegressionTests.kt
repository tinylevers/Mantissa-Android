package dev.kosuke.mantissa.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTimeoutPreemptively
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Duration

private fun mathError(input: String, expected: MathError) {
    val error = assertThrows(CalculatorException::class.java, { Calculator().evaluate(input) }, input)
    assertEquals(CalculatorError.Math(expected), error.error, input)
}

private fun exact(input: String): String = Calculator().evaluate(input).exact.toString()

/** Port of the iOS `CalculusRegressionTests` and the divergence cases of `LimitsAndSumsTests`: the same inputs, the same answers. */
class CalculusRegressionTests {
    @Test
    fun aPoleOfAShiftedSineOrCosineMakesTheIntegralDiverge() {
        for (input in listOf(
            "int(1/sin(x-4),x,2,6)", "int(1/sin(x-1),x,0,2)", "int(1/cos(x-1),x,0,3)", "int(cos(x-4)/sin(x-4),x,2,6)",
        )) {
            mathError(input, MathError.Undefined)
        }
    }

    @Test
    fun aDivergenceInsideTheIntervalIsFound() {
        for (input in listOf(
            "int(1/x^2,x,-∞,∞)", "int(1/x^3,x,-∞,∞)", "int(1/x^2,x,-1,∞)", "int(1/x^2,x,-∞,1)", "int(1/x^2,x,1,-1)",
            "int(1/(x-1)^2,x,0,∞)", "int(x/(x^2-1),x,-2,2)", "int(1/x^2+1/x^3,x,-1,1)", "int(tan(x),x,0,3)",
            "int(1/cos(x)^2,x,0,3)", "int(1/sin(x)^2,x,-1,1)", "int(1/sin(x)^2,x,1,4)", "int(cos(x)/sin(x),x,-1,1)",
            "int(cos(x)/sin(x)^2,x,-1,1)", "int(e^x/(e^x-1)^2,x,-1,1)", "int(1/(x*ln(x)),x,1/2,2)",
            "int(1/(x*ln(x)^2),x,1/2,2)",
        )) {
            mathError(input, MathError.Undefined)
        }
    }

    @Test
    fun aFiniteAreaNextToSuchAPointIsStillGiven() {
        for ((input, expected) in listOf(
            "int(1/x^(2/3),x,-1,1)" to "6", "int(x^(-1/3),x,-1,8)" to "9/2", "int(1/x^2,x,∞,1)" to "-1",
            "int(1/(x-1)^2,x,2,∞)" to "1", "int((e^x-1)/(e^x-x),x,0,1)" to "ln(abs(-1 + e))",
            "int((e^x-1)/(e^x-x)^2,x,0,∞)" to "1", "int(tan(x),x,-1,1)" to "0",
        )) {
            assertEquals(expected, exact(input), input)
        }
    }

    @Test
    fun throughAPoleKnownOnlyAsADecimalThereIsNoAnswer() {
        // x + e^x is zero near −0.567.
        mathError("int((1+e^x)/(x+e^x),x,-1,0)", MathError.Unsupported)
        mathError("int((1+e^x)/(x+e^x),x,-2,1)", MathError.Unsupported)
    }

    @Test
    fun theLogarithmOfAQuadraticWithRealRootsIsOfItsAbsoluteValue() {
        assertEquals("ln(abs(x^2 - 2))/2", exact("int(x/(x^2-2))"))
        assertNotNull(Calculator().evaluate("int((x+2)/(x^2+3x-1),x,-2,-1)").approximation)
    }

    @Test
    fun aLimitThatComesInSlowlyIsFollowed() {
        for ((input, expected) in listOf(
            "int(1/x^(3/2),x,1,∞)" to "2", "int(x^(-4/3),x,1,∞)" to "3", "lim(x^(-1/2),x,∞)" to "0",
            "lim(ln(x)/x^(1/6),x,∞)" to "0", "lim(e^(1/x),x,0,1)" to "∞",
            "lim(√(x+√x)-√x,x,∞)" to "1/2", "lim(x^(1/6)*ln(x),x,0,1)" to "0",
        )) {
            assertEquals(expected, exact(input), input)
        }
    }

    @Test
    fun oneThatStillCreepsIsNotSaidToHaveNoLimit() {
        for (input in listOf("lim(1/ln(x),x,∞)", "lim(ln(ln(x)),x,∞)", "lim((1+1/x)^(x^2)*e^(-x),x,∞)")) {
            mathError(input, MathError.Unsupported)
        }
    }
}

/**
 * Port of the iOS `LostSolutionTests`. Each of these once came out as no solution, every solution, or only some of them.
 */
class LostSolutionTests {
    private fun answer(text: String, unit: AngleUnit = AngleUnit.Radians): List<String> =
        when (val solved = Calculator(CalculatorSettings(angleUnit = unit)).solve(text)) {
            is Solved.Values -> solved.values.map { value ->
                value.exact?.toString() ?: ("≈" + value.approximation!!.real.roundedToSignificantDigits(6).toString())
            }
            is Solved.Periodic -> solved.families.map { "${it.offset} + ${it.period} n" }
            is Solved.Intervals -> solved.intervals.map { interval ->
                listOf(interval.lower, interval.upper).joinToString(" … ") { bound ->
                    bound?.value?.approximation?.real?.roundedToSignificantDigits(6)?.toString() ?: "∞"
                }
            }
            is Solved.None -> emptyList()
            else -> throw AssertionError("$text gave another kind of answer: $solved")
        }

    @Test
    fun trigonometricEquationsWithoutAPolynomialInOneFunction() {
        for ((input, expected) in listOf(
            "sin(3x)=cos(x)" to listOf("π/8 + π/2 n", "π/4 + π n"),
            "sin(x-4)=0" to listOf("4 - π + π n"),
            "sin(x-1)=1/2" to listOf("1 + π/6 + 2π n", "1 + 5π/6 + 2π n"),
            "(1/tan(x))^2+1/tan(x)=2" to listOf("π/4 + π n", "π - atan(1/2) + π n"),
        )) {
            assertEquals(expected, answer(input), input)
        }
    }

    @Test
    fun aShiftedAngleInDegreesStaysAsWritten() {
        assertEquals(listOf("30 + 180 n"), answer("sin(x-30)=0", AngleUnit.Degrees))
        assertEquals(listOf("15 + 360 n", "255 + 360 n"), answer("cos(x+45)=1/2", AngleUnit.Degrees))
    }

    @Test
    fun sineOfThreeXAgainstCosineIsNeitherEverywhereNorNowhere() {
        for (input in listOf("sin(3x)>=cos(x)", "sin(3x)>cos(x)", "sin(3x)<cos(x)")) {
            val solved = Calculator().solve(input)
            assertTrue(solved is Solved.PeriodicIntervals, "$input gave $solved")
        }
    }

    @Test
    fun aQuadraticInALogarithmHasBothItsRoots() {
        for ((input, expected) in listOf(
            "ln(x)^2+5ln(x)-1=0" to listOf("e^(-√29/2)/e^(5/2)", "e^(√29/2)/e^(5/2)"),
            "ln(x)^2+8ln(x)+1=0" to listOf("e^(-√15)/e^4", "e^(√15)/e^4"),
            "ln(x)^2-3ln(x)+2=0" to listOf("e", "e^2"),
            "ln(x)^2+3=0" to emptyList(),
            "e^(3x+1)=-1" to emptyList(),
        )) {
            assertEquals(expected, answer(input), input)
        }
    }

    @Test
    fun aRootCloseToWhereAFunctionStartsOrFarFromTheOriginIsFound() {
        assertEquals(listOf("≈0.000109673", "≈0.998999"), answer("x*ln(x)=-0.001"))
        // −200 itself is not a root (e^−200 is left over), so it is given as a decimal.
        assertEquals(listOf("≈-200", "≈5.32459"), answer("e^x=x+200"))
        assertEquals(listOf("1.001 … 9118.01"), answer("ln(x)>x/1000"))
    }

    @Test
    fun aTermThatIsNotRealAtTheRootIsNotZeroThere() {
        assertEquals(emptyList<String>(), answer("√(x-2)-√(5/2-4x)=0"))
    }

    @Test
    fun anEquationThatRepeatsForEverIsNotAnsweredWithTheRootsOfOneStretch() {
        for (input in listOf("sin(x)^3+sin(x)=1", "x*sin(x)=1", "tan(2x-90)^2+tan(2x-90)=2")) {
            val error = assertThrows(CalculatorException::class.java, {
                Calculator(CalculatorSettings(angleUnit = AngleUnit.Degrees)).solve(input)
            }, input)
            assertEquals(CalculatorError.Unsupported(CalculatorError.UnsupportedKind.Equation), error.error, input)
        }
    }

    @Test
    fun anUnknownShapeOfAnIncompleteGammaOrBetaDoesNotSearchForEver() {
        for (input in listOf(
            "gammaincinv(x,1/2)=x+1", "gammainc(x,x)=1/2", "gammainc(x,x+5)=1/10", "betainc(1/2,x,x+1)=1/3",
        )) {
            assertTimeoutPreemptively(Duration.ofSeconds(10), { runCatching { Calculator().solve(input) } }, input)
        }
        // With a shape that is a number the search still goes far out.
        assertEquals("≈10000", answer("gammainc(2,x)=x/10^4").last())
    }

    @Test
    fun aFractionThatIsOnlyNearARootIsNotGivenAsExact() {
        assertEquals(listOf("2", "4"), answer("2^x=x^2").takeLast(2))
        for (input in listOf("e^x=x+200", "e^x=x+1000")) {
            val solved = Calculator().solve(input) as Solved.Values
            assertEquals(null, solved.values.first().exact, input)
        }
    }

    @Test
    fun solutionsBesideEveryPoleOfGammaAreNotListedInPart() {
        for (input in listOf("gamma(x)=1", "gamma(x)=1000000", "gamma(x)=x^3", "1/gamma(x)=x/10", "gamma(3-x)=2")) {
            val error = assertThrows(CalculatorException::class.java, { Calculator().solve(input) }, input)
            assertEquals(CalculatorError.Unsupported(CalculatorError.UnsupportedKind.Equation), error.error, input)
        }
        // Where no value of Γ meets the equation far out, the solutions are few and still listed.
        assertEquals("1", answer("gamma(x)^2=x").first())
        assertEquals(listOf("5"), answer("gamma(x)*ln(x)=24ln(5)"))
    }

    @Test
    fun theReciprocalOfGammaIsZeroAtEveryPole() {
        val roots = PlotAnalysis.points(Calculator().plotFunctions("1/gamma(x)"), from = -20.0, to = 20.0)
            .filter { it.kind == PlotPoint.Kind.Root }
            .map { it.x }
        assertEquals((-20..0).map { it.toDouble() }, roots.sorted().map { Math.round(it).toDouble() })
    }

    @Test
    fun aRootWhereTheCurveOnlyTouchesTheAxisIsFoundExactly() {
        assertEquals(listOf("0"), answer("e^x=x+1"))
        assertEquals(listOf("1"), answer("ln(x)=x-1"))
        assertEquals(listOf("1"), answer("e^x=e*x"))
    }

    @Test
    fun aSideThatCannotBeComputedIsNotLeftOutOfALimit() {
        for (input in listOf("lim(sin(e^(1/x)),x,0)", "lim(atan(e^(e^(1/x))),x,0)")) {
            mathError(input, MathError.Unsupported)
        }
    }

    @Test
    fun aSlowLimitIsFollowedAsCloselyAtAnIrrationalPointButNotWithSpecialFunctions() {
        assertEquals("-∞", exact("lim(ln(abs(x-√2))/10,x,√2)"))
        assertEquals("-∞", exact("lim(ln(abs(x-π))/10,x,π)"))
        assertTimeoutPreemptively(Duration.ofSeconds(30)) {
            mathError("lim(erf(x)+x^(-1/6),x,∞)", MathError.Unsupported)
        }
    }

    @Test
    fun aSystemWhoseExpressionsGrowOutOfProportionIsGivenUpOn() {
        assertTimeoutPreemptively(Duration.ofSeconds(60)) {
            for (system in listOf(
                "√7*x+√7*y+e*z=√5, √2*x+√3*y+i*z=-1, -1*x+1*y+-1*z=a, 1/3*x^2+1*y+π*z=e",
                "e*x+10^8*y+√3*z+1/3*w=π, √5*x+1*y+1*z+-1*w^2=π, e*x+√7*y+√5*z+√5*w=a, -1*x+e*y+-1*z+1*w=10^8, " +
                    "π*x+e*y+10^8*z+1/3*w^2=2",
                "e*x+π*y+√3*z=√2, i*x+π*y+1*z^2=π, 1/3*x+√5*y+2*z=2",
                "1*x^2+e*y^2+π*z=√3, √7*x+√3*y+√7*z=i, i*x+i*y+e*z=-1",
            )) {
                val error = assertThrows(CalculatorException::class.java, { Calculator().solve(system) }, system)
                assertEquals(CalculatorError.Unsupported(CalculatorError.UnsupportedKind.System), error.error, system)
            }
        }
    }

    @Test
    fun cumulativeDistributionsAtTheLargestCountsFinishQuickly() {
        assertTimeoutPreemptively(Duration.ofSeconds(30)) {
            for (input in listOf(
                "binomcdf(2000,0.123456789,1999)", "poissoncdf(3,10000)", "poissoncdf(1/3,2000)", "binominv(2000,1/3,0.99)",
            )) {
                Calculator().evaluate(input)
            }
        }
        // p = 7/10: 0.3³ + 3·0.7·0.3² = 27/125 · 1/8, and the ends of the range.
        assertEquals("27/125", exact("binomcdf(3,0.7,1)"))
        assertEquals("1", exact("binomcdf(3,1,3)"))
        assertEquals("0", exact("binomcdf(3,1,2)"))
        assertEquals("1", exact("binomcdf(3,0,0)"))
        assertEquals("5/(2e)", exact("poissoncdf(1,2)"))
    }

    /** A matrix of square roots of different primes, the worst case for elimination. */
    private fun roots(size: Int): String {
        val primes = generateSequence(2) { it + 1 }
            .filter { n -> (2 until n).none { n % it == 0 } }
            .take(size * size)
            .toList()
        return primes.chunked(size).joinToString(",", "[", "]") { row -> row.joinToString(",", "[", "]") { "sqrt($it)" } }
    }

    @Test
    fun matrixWorkThatGrowsOutOfProportionIsGivenUpOn() {
        assertTimeoutPreemptively(Duration.ofSeconds(60)) {
            val calculator = Calculator()
            val tooLarge = CalculatorError.Math(MathError.Overflow)
            for (input in listOf("det(${roots(10)})", "rref(${roots(5)})", "inv(${roots(4)})", "${roots(5)}^10")) {
                val error = assertThrows(CalculatorException::class.java, { calculator.compute(input) }, input)
                assertEquals(tooLarge, error.error, input)
            }
            for (size in 4..6) {
                val unknowns = "xyzwvu".take(size)
                val system = "abcdefghij".take(size).indices.joinToString(", ") { row ->
                    unknowns.indices.joinToString("+") { "sqrt(${2 * (row * size + it) + 3})*${unknowns[it]}" } + "=1"
                }
                val error = assertThrows(CalculatorException::class.java, { calculator.solve(system) }, system)
                assertEquals(tooLarge, error.error, system)
            }
            // What stays small is still worked out.
            calculator.compute("inv(${roots(3)})")
            calculator.compute("rref(${roots(3)})")
            // Expanded without dividing, so the answer is a plain sum of roots.
            assertEquals("1 + √210 - √6 - √14 - √35", exact("det([[sqrt(2),1,0,0],[1,sqrt(3),1,0],[0,1,sqrt(5),1],[0,0,1,sqrt(7)]])"))
        }
    }
}
