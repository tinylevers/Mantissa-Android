package dev.kosuke.mantissa.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.E
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/** Port of iOS `PlotTests.swift`: PlotFunctionTests, PlotViewportTests, and PlotAnalysisTests. */
class PlotTests {
    private fun functions(text: String, unit: AngleUnit = AngleUnit.Radians): List<PlotFunction> =
        Calculator(CalculatorSettings(angleUnit = unit)).plotFunctions(text)

    private fun function(text: String): PlotFunction {
        val fn = functions(text).firstOrNull()
        assertNotNull(fn, "$text should be plottable")
        return fn!!
    }

    private fun points(texts: List<String>, from: Double = -10.0, to: Double = 10.0): List<PlotPoint> =
        PlotAnalysis.points(texts.map { function(it) }, from = from, to = to)

    private fun near(points: List<PlotPoint>, kind: PlotPoint.Kind): List<Double> =
        points.filter { it.kind == kind }.map { it.x }

    @Test
    fun aValueThatUnderflowsToZeroHasNoRootsThere() {
        assertEquals(emptyList<Double>(), near(points(listOf("exp(-x^2)"), from = -45.0, to = 45.0), PlotPoint.Kind.Root))
        assertEquals(1, near(points(listOf("x-1"), from = -5.0, to = 5.0), PlotPoint.Kind.Root).size)
        // A zero on the last sample is still a root.
        assertEquals(listOf(5.0), near(points(listOf("x-5"), from = 0.0, to = 5.0), PlotPoint.Kind.Root))
    }

    // MARK: PlotFunctionTests

    @Test
    fun plottable() {
        val cases = listOf(
            "x²−4" to 1,
            "x" to 1,
            "y=2x+1" to 1,
            "y = 3" to 1,
            "2x+1=y" to 1,
            "sin(x)" to 1,
            "1/x" to 1,
            "y=x\ny=−x+4" to 2,
            "x²\nx+2" to 2,
            "2+2" to 0,
            "5" to 0,
            "x=3" to 2,
            "x²−4=0" to 1,
            "x²=4" to 2,
            "0=x−1" to 1,
            "x=y+1" to 1,
            "x²=a" to 0,
            "x+y=3" to 1,
            "x+y=3\nx−y=1" to 2,
            "2x+3y=6" to 1,
            "xy=1" to 1,
            "x²+y²=1" to 0,
            "x+y=3\nx=1" to 0,
            "a+x" to 0,
            "y=a" to 0,
            "" to 0,
            "x+" to 0,
            "y=x\n5" to 0,
            "x<3" to 0,
            "1/0" to 0,
            "√(−4)x" to 0,
            "√(4)x" to 1,
        )
        for ((text, count) in cases) {
            assertEquals(count, functions(text).size, text)
        }
    }

    @Test
    fun values() {
        val parabola = function("x²−4")
        assertEquals(5.0, parabola.evaluate(3.0))
        assertEquals(-4.0, parabola.evaluate(0.0))
        val sine = function("sin(x)")
        assertTrue(abs(sine.evaluate(PI / 6.0) - 0.5) < 1e-15)
        val root = function("√x")
        assertEquals(3.0, root.evaluate(9.0))
        assertTrue(root.evaluate(-1.0).isNaN())
        val cubeRoot = function("x^(1/3)")
        assertTrue(abs(cubeRoot.evaluate(-8.0) + 2.0) < 1e-12)
        val reciprocal = function("1/x")
        assertTrue(reciprocal.evaluate(0.0).isNaN())
        assertEquals(0.25, reciprocal.evaluate(4.0))
        val logarithm = function("ln(x)")
        assertTrue(logarithm.evaluate(-1.0).isNaN())
        assertTrue(abs(logarithm.evaluate(E) - 1.0) < 1e-15)
        val absolute = function("|x−1|")
        assertEquals(3.0, absolute.evaluate(-2.0))
        val factorial = function("x!")
        assertEquals(120.0, factorial.evaluate(5.0))
        assertTrue(factorial.evaluate(2.5).isNaN())
        assertEquals(1024.0, function("2^x").evaluate(10.0))
        assertTrue(abs(function("e^x").evaluate(1.0) - E) < 1e-15)
    }

    @Test
    fun degrees() {
        val sine = functions("sin(x)", unit = AngleUnit.Degrees).firstOrNull()
        assertNotNull(sine)
        assertTrue(abs(sine!!.evaluate(30.0) - 0.5) < 1e-12)
    }

    @Test
    fun agreesWithExactEvaluation() {
        val generator = SyntaxGenerator(seed = 515UL, includesUnknown = true)
        val builder = Builder(angleUnit = AngleUnit.Radians)
        var compared = 0
        val failures = mutableListOf<String>()
        val xs = listOf(-3.7, -1.0, -0.5, 0.3, 1.0, 2.5, 7.1)
        for (i in 0 until 1500) {
            val expression = try {
                builder.build(generator.make(depth = 3))
            } catch (_: MathException) {
                continue
            }
            if (expression.freeSymbols != setOf("x")) continue
            val compiled = PlotFunction(expression)
            for (x in xs) {
                val value = compiled.evaluate(x)
                val exact = try {
                    expression.approximation(30, mapOf("x" to BigDecimal.parse(x.toString())!!))
                } catch (_: MathException) {
                    null
                }
                if (exact == null) {
                    if (value.isFinite() && abs(value) < 1e8) {
                        failures.add("$expression at $x: exact undefined, Double $value")
                    }
                    continue
                }
                val reference = exact.doubleValue
                if (abs(reference) >= 1e8 || !(value.isFinite() || reference.isFinite())) continue
                compared++
                if (!(abs(value - reference) <= 1e-7 * max(1.0, abs(reference)))) {
                    failures.add("$expression at $x: Double $value, exact $reference")
                }
            }
        }
        assertTrue(compared > 1000, "only $compared comparisons")
        assertTrue(failures.isEmpty(), "${failures.size} failures; first: ${failures.take(5)}")
    }

    // MARK: PlotViewportTests

    @Test
    fun fit() {
        val parabola = PlotViewport.fit(listOf(function("x²−4")))
        assertTrue(parabola.xMin < -2 && parabola.xMax > 2 && parabola.width < 12)
        assertTrue(parabola.yMin < -4 && parabola.yMax > 0 && parabola.yMax < 30)

        val simple = PlotViewport.fit(listOf(function("x²")))
        assertTrue(simple.xMin < 0 && simple.xMax > 0 && simple.yMin < 0 && simple.yMax > 8)

        val constant = PlotViewport.fit(listOf(function("y=3")))
        assertTrue(constant.yMin < 3 && constant.yMax > 3 && constant.height >= 4)

        val sine = PlotViewport.fit(listOf(function("sin(x)")))
        assertTrue(sine.xMin < -3.14 && sine.xMax > 3.14 && sine.width < 14)
        assertTrue(sine.yMin < -1 && sine.yMax > 1 && sine.height < 6)

        val far = PlotViewport.fit(listOf(function("y=1000+x")))
        assertTrue(far.yMin > 900 && far.yMax < 1100)

        val pole = PlotViewport.fit(listOf(function("1/x")))
        assertTrue(pole.xMin == -10.0 && pole.xMax == 10.0 && pole.height < 1e4 && pole.height >= 4)

        val pair = PlotViewport.fit(listOf(function("x²"), function("x+2")))
        assertTrue(pair.xMin < -1 && pair.xMax > 2)
    }

    @Test
    fun panAndZoom() {
        val view = PlotViewport(xMin = -10.0, xMax = 10.0, yMin = -5.0, yMax = 5.0)
        val panned = view.panned(dx = 3.0, dy = -1.0)
        assertEquals(PlotViewport(xMin = -7.0, xMax = 13.0, yMin = -6.0, yMax = 4.0), panned)
        val zoomed = view.zoomed(factor = 2.0, aboutX = 4.0, aboutY = 1.0)
        assertEquals(10.0, zoomed.width)
        assertEquals(5.0, zoomed.height)
        assertEquals((4.0 - view.xMin) / view.width, (4.0 - zoomed.xMin) / zoomed.width)
        assertEquals((1.0 - view.yMin) / view.height, (1.0 - zoomed.yMin) / zoomed.height)
    }

    @Test
    fun segments() {
        val view = PlotViewport(xMin = -5.0, xMax = 5.0, yMin = -5.0, yMax = 5.0)
        val quadSegs = PlotSampler.segments(function("x²"), view, count = 500)
        assertEquals(1, quadSegs.size)
        assertEquals(500, quadSegs[0].size)

        assertEquals(2, PlotSampler.segments(function("1/x"), view, count = 500).size)

        val root = PlotSampler.segments(function("√x"), view, count = 500)
        assertEquals(1, root.size)
        assertTrue(root[0].all { it.x >= 0.0 })

        assertEquals(5, PlotSampler.segments(function("tan(x)"), view, count = 1000).size)

        val logarithm = PlotSampler.segments(function("ln(x)"), view, count = 500)
        assertEquals(1, logarithm.size)
        assertTrue(logarithm[0].all { it.x > 0.0 })

        val steep = PlotSampler.segments(function("y=1e300*x"), view, count = 100)
        assertTrue(steep.all { seg -> seg.all { abs(it.y) < 1e4 } })
    }

    // MARK: PlotAnalysisTests

    @Test
    fun parabolaAnalysis() {
        val found = points(listOf("x²−4"))
        val roots = near(found, PlotPoint.Kind.Root)
        assertEquals(2, roots.size)
        assertTrue(abs(roots[0] + 2.0) < 1e-9 && abs(roots[1] - 2.0) < 1e-9)
        val intercept = found.firstOrNull { it.kind == PlotPoint.Kind.YIntercept }
        assertNotNull(intercept)
        assertEquals(0.0, intercept!!.x)
        assertEquals(-4.0, intercept.y)
        val minimum = found.firstOrNull { it.kind == PlotPoint.Kind.Minimum }
        assertNotNull(minimum)
        assertTrue(abs(minimum!!.x) < 1e-6 && abs(minimum.y + 4.0) < 1e-9)
        assertTrue(found.none { it.kind == PlotPoint.Kind.Maximum })
    }

    @Test
    fun cubicAnalysis() {
        val found = points(listOf("x³−3x"))
        val maximum = found.firstOrNull { it.kind == PlotPoint.Kind.Maximum }
        val minimum = found.firstOrNull { it.kind == PlotPoint.Kind.Minimum }
        assertNotNull(maximum)
        assertNotNull(minimum)
        assertTrue(abs(maximum!!.x + 1.0) < 1e-6 && abs(maximum.y - 2.0) < 1e-9)
        assertTrue(abs(minimum!!.x - 1.0) < 1e-6 && abs(minimum.y + 2.0) < 1e-9)
        val roots = near(found, PlotPoint.Kind.Root)
        assertEquals(3, roots.size)
        assertTrue(abs(roots[0] + sqrt(3.0)) < 1e-9 && abs(roots[1]) < 1e-9 && abs(roots[2] - sqrt(3.0)) < 1e-9)
    }

    @Test
    fun doubleRoot() {
        assertEquals(1, near(points(listOf("x²")), PlotPoint.Kind.Root).size)
        val shifted = near(points(listOf("(x−1)^2")), PlotPoint.Kind.Root)
        assertEquals(1, shifted.size)
        assertTrue(abs(shifted[0] - 1.0) < 1e-6)
    }

    @Test
    fun sineAnalysis() {
        val found = points(listOf("sin(x)"), from = -7.0, to = 7.0)
        val roots = near(found, PlotPoint.Kind.Root)
        assertEquals(5, roots.size)
        val expected = listOf(-2 * PI, -PI, 0.0, PI, 2 * PI)
        roots.zip(expected).forEach { (r, e) -> assertTrue(abs(r - e) < 1e-9) }
        assertEquals(2, near(found, PlotPoint.Kind.Maximum).size)
        assertEquals(2, near(found, PlotPoint.Kind.Minimum).size)
        assertTrue(abs(near(found, PlotPoint.Kind.Maximum)[0] + 3 * PI / 2) < 1e-6)
    }

    @Test
    fun polesAnalysis() {
        val inv = points(listOf("1/x"))
        assertTrue(near(inv, PlotPoint.Kind.Root).isEmpty())
        assertTrue(inv.isEmpty())

        val tangent = points(listOf("tan(x)"), from = -4.0, to = 4.0)
        assertEquals(3, near(tangent, PlotPoint.Kind.Root).size)
        assertTrue(near(tangent, PlotPoint.Kind.Maximum).isEmpty() && near(tangent, PlotPoint.Kind.Minimum).isEmpty())

        val steady = points(listOf("1/(x²−1)"))
        assertTrue(near(steady, PlotPoint.Kind.Root).isEmpty())
        val maxima = near(steady, PlotPoint.Kind.Maximum)
        assertEquals(1, maxima.size)
        assertTrue(abs(maxima[0]) < 1e-6)
    }

    @Test
    fun intersectionsAndSimpleCases() {
        val found = points(listOf("x²", "x+2"))
        val crossings = found.filter { it.kind == PlotPoint.Kind.Intersection }
        assertEquals(2, crossings.size)
        assertTrue(abs(crossings[0].x + 1.0) < 1e-9 && abs(crossings[0].y - 1.0) < 1e-9)
        assertTrue(abs(crossings[1].x - 2.0) < 1e-9 && abs(crossings[1].y - 4.0) < 1e-9)
        assertTrue(points(listOf("x²", "y=−1")).none { it.kind == PlotPoint.Kind.Intersection })

        val constant = points(listOf("y=3"))
        assertTrue(near(constant, PlotPoint.Kind.Root).isEmpty())
        assertTrue(constant.none { it.kind == PlotPoint.Kind.Minimum || it.kind == PlotPoint.Kind.Maximum })
        assertTrue(constant.any { it.kind == PlotPoint.Kind.YIntercept && it.y == 3.0 })

        val line = points(listOf("2x+1"))
        val lineRoots = near(line, PlotPoint.Kind.Root)
        assertEquals(1, lineRoots.size)
        assertTrue(abs(lineRoots[0] + 0.5) < 1e-12)

        val absolute = points(listOf("|x|−2"))
        assertEquals(2, near(absolute, PlotPoint.Kind.Root).size)
        val absMin = absolute.firstOrNull { it.kind == PlotPoint.Kind.Minimum }
        assertNotNull(absMin)
        assertTrue(abs(absMin!!.y + 2.0) < 1e-9)

        assertTrue(points(listOf("x²+1"), from = 1.0, to = 5.0).none { it.kind == PlotPoint.Kind.YIntercept })
        assertTrue(points(listOf("x²+1"), from = -1.0, to = 5.0).any { it.kind == PlotPoint.Kind.YIntercept })
    }

    @Test
    fun overflowGuardsAndGammaReflection() {
        // Huge viewport span must never emit NaN/Infinity coordinates in segments, contours, or analysis.
        val hugeReg = Calculator().plotContent("polyreg([[-8*10^307, 5], [8*10^307, 5]], 1)")
        val hugeVp = PlotViewport.fit(hugeReg)
        val segs = PlotSampler.segments(hugeReg.functions[0], hugeVp, count = 10)
        assertTrue(segs.all { seg -> seg.all { it.x.isFinite() && it.y.isFinite() } })

        val rel = Calculator().plotContent("2y=0").relations[0]
        val hugeContour = PlotSampler.contour(rel, PlotViewport(-1e308, 1e308, -1.0, 1.0), columns = 4, rows = 4)
        assertTrue(hugeContour.all { it.x0.isFinite() && it.y0.isFinite() && it.x1.isFinite() && it.y1.isFinite() })

        // Large-magnitude bisection midpoint must not overflow (low + high) / 2.
        val largeFn = function("x - 1.2*10^308")
        val largeRoots = PlotAnalysis.points(listOf(largeFn), from = 1e308, to = 1.5e308, samples = 200)
            .filter { it.kind == PlotPoint.Kind.Root }
        assertEquals(1, largeRoots.size)
        assertTrue(abs(largeRoots[0].x - 1.2e308) / 1.2e308 < 1e-12)

        // fitPoints and matchingAspect stay finite near Double.MAX_VALUE.
        val fittedPts = PlotViewport.fitPoints(listOf(PlotDataPoint(-1e308, 0.0), PlotDataPoint(1e308, 1.0)))
        assertTrue(fittedPts.xMin.isFinite() && fittedPts.xMax.isFinite() && fittedPts.yMin.isFinite() && fittedPts.yMax.isFinite())
        val aspect = PlotViewport(1e308, 1.5e308, -1.0, 1.0).matchingAspect(400.0, 300.0)
        assertTrue(aspect.xMin.isFinite() && aspect.xMax.isFinite() && aspect.yMin.isFinite() && aspect.yMax.isFinite())

        // tgamma accuracy near IEEE-754 upper limit and log-space negative reflection.
        val gammaFn = function("gamma(x)")
        val gPos = gammaFn.evaluate(171.61)
        assertTrue(gPos.isFinite() && abs(gPos - 1.66958135463137e308) / 1.66958135463137e308 < 1e-11)
        val gNeg = gammaFn.evaluate(-170.9999999999)
        assertTrue(gNeg.isFinite() && gNeg < 0.0 && abs(gNeg + 8.0589e-300) / 8.0589e-300 < 1e-3)
    }
}
