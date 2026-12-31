package dev.kosuke.mantissa.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs

/** Port of iOS `PlotFlatTests.swift`: graphs that are zero, or level, have no rows of false roots and extrema. */
class PlotFlatTests {
    private fun points(text: String, from: Double = -6.0, to: Double = 6.0): List<PlotPoint> =
        PlotAnalysis.points(Calculator().plotFunctions(text), from = from, to = to)

    private fun roots(text: String, from: Double = -6.0, to: Double = 6.0): List<Double> =
        points(text, from, to).filter { it.kind == PlotPoint.Kind.Root }.map { it.x }

    private val windows = listOf(-6.0 to 6.0, -60.0 to 60.0)

    private fun assertOnlyTheYIntercept(text: String) {
        for ((from, to) in windows) {
            val found = points(text, from, to)
            assertTrue(found.all { it.kind == PlotPoint.Kind.YIntercept }, "$text: ${found.size} points")
        }
    }

    @Test
    fun aStretchOfZeroHasNoRoots() {
        for (text in listOf("max(x,0)", "x-abs(x)", "floor(x)", "round(x/4)", "sign(x)+1")) {
            assertEquals(emptyList<Double>(), roots(text), text)
        }
        assertEquals(emptyList<Double>(), roots("exp(-x^2)", -60.0, 60.0))
    }

    @Test
    fun anIdentityIsTheAxis() {
        for (text in listOf("sin(x)^2+cos(x)^2-1", "(x+1)^2-x^2-2x-1", "(x^2-1)/(x-1)-x-1")) {
            assertOnlyTheYIntercept(text)
            val function = Calculator().plotFunctions(text).single()
            for ((from, to) in windows) {
                for (step in 0..997) {
                    val x = from + (to - from) * step / 997
                    val y = function.evaluate(x)
                    assertTrue(y == 0.0 || y.isNaN(), "$text at $x: $y")
                }
            }
        }
    }

    /** Near a root of very high order the value underflows to zero, and no point of that stretch is the root. */
    @Test
    fun anUnderflowingStretchHasNoRootAtAnArbitraryPoint() {
        for (text in listOf("(x+1)^300", "(x-2)^400", "max(abs(x)-1,0)")) {
            for ((from, to) in windows) {
                val found = points(text, from, to).filter { it.kind != PlotPoint.Kind.YIntercept }
                assertEquals(emptyList<PlotPoint>(), found, "$text from $from to $to")
            }
        }
    }

    @Test
    fun aFlatTurnAtARoundNumberIsMarkedThere() {
        val turns = points("x^2-4").filter { it.kind == PlotPoint.Kind.Minimum }.map { it.x }
        assertEquals(listOf(0.0), turns)
    }

    @Test
    fun aProductOfPowersOfEDoesNotOverflowPartWay() {
        val value = Calculator().plotFunctions("e^(1000(x-1))").single().bounded(1.001).value
        assertEquals(Math.E, value, 1e-9)
    }

    @Test
    fun theEdgeOfAnUnderflowIsNotMarked() {
        for (window in listOf(6.0, 100.0)) {
            for (text in listOf("e^(-1/x)", "e^(-1/x^2)", "e^(-1/abs(x))")) {
                val marked = points(text, -window, window).filter { it.kind != PlotPoint.Kind.YIntercept }
                assertEquals(emptyList<PlotPoint>(), marked, "$text within $window")
            }
            val turn = points("x*e^(-1/x)", -window, window).single()
            assertEquals(PlotPoint.Kind.Maximum, turn.kind)
            assertEquals(-1.0, turn.x, 1e-6)
        }
    }

    @Test
    fun aStepAwayFromZeroHasNoRoots() {
        for (text in listOf("floor(x)-2", "floor(100x)-7", "floor(x^2)-4", "floor(x)", "round(x/4)")) {
            assertEquals(emptyList<Double>(), roots(text), text)
        }
    }

    @Test
    fun aLargePowerIsNotUndefinedWhereOneFactorIsOutOfRange() {
        for ((text, x, expected) in listOf(
            Triple("2^(1000(x-1))", 1.001, 2.0),
            Triple("10^(400(x-1))", 1.0, 1.0),
            Triple("-3*e^(x-1000)", 1000.0, -3.0),
            Triple("e^(1000x)*2^(-1000)", 0.0, 9.332636185032189e-302),
        )) {
            val value = Calculator().plotFunctions(text).single().bounded(x).value
            assertEquals(expected, value, 1e-9 * kotlin.math.abs(expected), text)
        }
    }

    @Test
    fun aLevelCurveHasNoExtrema() {
        for (text in listOf(
            "sin(x)^2+cos(x)^2",
            "(x+1)^2-x^2-2x",
            "(x^2-1)/(x-1)-x",
            "cosh(x)^2-sinh(x)^2",
            "sign(x)+1",
            "x/abs(x)",
        )) {
            assertOnlyTheYIntercept(text)
        }
    }

    @Test
    fun gammaBetweenItsPolesHasNoRoots() {
        assertEquals(emptyList<Double>(), roots("gamma(x)", -60.0, 60.0))
        assertEquals(emptyList<Double>(), roots("gamma(x)"))
    }

    @Test
    fun aCurveOfSmallValuesHasExtremaThatAreNotRoots() {
        val found = points("cos(x)/10^10")
        assertEquals(4, found.count { it.kind == PlotPoint.Kind.Root })
        assertEquals(3, found.count { it.kind == PlotPoint.Kind.Maximum || it.kind == PlotPoint.Kind.Minimum })
        assertEquals(emptyList<Double>(), roots("x^2+1/10^10"))
    }

    @Test
    fun trueRootsAreStillFound() {
        for (text in listOf("x^2", "(x-1)^2", "x^2-2x+1", "abs(x-1)", "x^4", "x^20", "cos(x)-1")) {
            assertEquals(1, roots(text).size, "$text: ${roots(text)}")
        }
        assertEquals(2, roots("x^2-2").size)
        assertEquals(3, roots("sin(x)").size)
        assertEquals(3, roots("tan(x)").size)
        // Small values are not zero; only a cancellation is.
        val small = roots("(x-1)/10^30")
        assertTrue(small.size == 1 && abs(small[0] - 1) < 1e-12, "$small")
        // A root of high order, which rounding surrounds with zeros when the view is very narrow.
        for (text in listOf("x^3-3x^2+3x-1", "x^5-5x^4+10x^3-10x^2+5x-1")) {
            val found = roots(text)
            assertTrue(found.size == 1 && abs(found[0] - 1) < 1e-2, "$text: $found")
        }
        assertTrue(roots("x^3-3x^2+3x-1", 1 - 1e-5, 1 + 1e-5).size <= 1)
    }

    @Test
    fun twoWaysOfWritingOneFunctionDoNotCross() {
        assertTrue(points("y=(x+1)^2\ny=x^2+2x+1").none { it.kind == PlotPoint.Kind.Intersection })
        assertTrue(points("y=abs(x)\ny=x").none { it.kind == PlotPoint.Kind.Intersection })
    }

    @Test
    fun aCurveOfAnIdentityHasNoRowOfPoints() {
        val content = Calculator().plotContent("(x+y)^2=x^2+2x*y+y^2")
        content.relations.forEachIndexed { index, relation ->
            assertEquals(emptyList<PlotPoint>(), PlotAnalysis.intercepts(relation, index = index, within = 6.0))
        }
    }
}
