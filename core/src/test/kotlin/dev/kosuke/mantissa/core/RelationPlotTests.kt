package dev.kosuke.mantissa.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs
import kotlin.math.sqrt

/** Port of iOS `RelationPlotTests.swift`: RelationPlotTests and RelationWindowTests. */
class RelationPlotTests {
    private fun content(text: String): PlotContent = Calculator().plotContent(text)

    @Test
    fun routing() {
        assertEquals(1, content("y=x^2").functions.size)
        assertTrue(content("y=x^2").relations.isEmpty())
        assertEquals(1, content("x^2+y^2=25").relations.size)
        assertTrue(content("x^2+y^2=25").functions.isEmpty())
        assertEquals(1, content("x^2/4+y^2/9=1").relations.size)
        assertEquals(1, content("x=y^2").relations.size)

        assertEquals(listOf(PlotRelation.Kind.Greater), content("y>x").relations.map { it.kind })
        assertEquals(listOf(PlotRelation.Kind.LessOrEqual), content("y<=x^2").relations.map { it.kind })
        assertEquals(listOf(PlotRelation.Kind.GreaterOrEqual), content("x^2>=4").relations.map { it.kind })
        assertEquals(listOf(PlotRelation.Kind.Less), content("x^2+y^2<4").relations.map { it.kind })

        val mixed = content("y=x\nx^2+y^2=25")
        assertEquals(1, mixed.functions.size)
        assertEquals(1, mixed.relations.size)
        val bands = content("x+y<3\nx-y>1")
        assertTrue(bands.functions.isEmpty())
        assertEquals(listOf(PlotRelation.Kind.Less, PlotRelation.Kind.Greater), bands.relations.map { it.kind })

        for (text in listOf("2+3", "x^2+y^2=a", "x≠1", "y>", "1<x<5", "x+y+z=1", "(1")) {
            assertTrue(content(text).isEmpty, text)
        }
    }

    @Test
    fun boundaries() {
        assertTrue(content("y<=x").relations[0].includesBoundary)
        assertTrue(content("y>=x").relations[0].includesBoundary)
        assertFalse(content("y<x").relations[0].includesBoundary)
        assertFalse(content("y>x").relations[0].includesBoundary)
        assertTrue(content("y>x").relations[0].isRegion)
        assertFalse(content("x^2+y^2=1").relations[0].isRegion)
    }

    @Test
    fun circle() {
        val relation = content("x^2+y^2=25").relations.firstOrNull()
        assertNotNull(relation)
        val window = PlotViewport(xMin = -8.0, xMax = 8.0, yMin = -8.0, yMax = 8.0)
        val segments = PlotSampler.contour(relation!!, window, columns = 80, rows = 80)
        assertTrue(segments.size > 150)
        for (segment in segments) {
            for ((x, y) in listOf(segment.x0 to segment.y0, segment.x1 to segment.y1)) {
                assertTrue(abs(x * x + y * y - 25.0) < 0.05, "($x, $y)")
            }
        }
        val xs = segments.flatMap { listOf(it.x0, it.x1) }
        val ys = segments.flatMap { listOf(it.y0, it.y1) }
        assertTrue(abs(xs.min() + 5.0) < 0.01 && abs(xs.max() - 5.0) < 0.01)
        assertTrue(abs(ys.min() + 5.0) < 0.01 && abs(ys.max() - 5.0) < 0.01)
    }

    @Test
    fun lines() {
        val circle = content("x^2+y^2=24").relations.firstOrNull()
        assertNotNull(circle)
        val window = PlotViewport(xMin = -8.0, xMax = 8.0, yMin = -8.0, yMax = 8.0)
        val closed = PlotSampler.contourLines(circle!!, window, columns = 80, rows = 80)
        assertEquals(1, closed.size)
        val segments = PlotSampler.contour(circle, window, columns = 80, rows = 80)
        assertEquals(segments.size + 1, closed[0].size)
        assertEquals(closed[0].first(), closed[0].last())

        val ends = segments.map { listOf(it.x0, it.y0, it.x1, it.y1) }.toSet()
        for ((a, b) in closed[0].zipWithNext()) {
            assertTrue(
                ends.contains(listOf(a.x, a.y, b.x, b.y)) || ends.contains(listOf(b.x, b.y, a.x, a.y)),
            )
        }

        val cross = content("x^2-y^2=0").relations.firstOrNull()
        assertNotNull(cross)
        val crossing = PlotViewport(xMin = -5.0, xMax = 5.0, yMin = -5.0, yMax = 5.0)
        val lines = PlotSampler.contourLines(cross!!, crossing, columns = 61, rows = 61)
        val total = PlotSampler.contour(cross, crossing, columns = 61, rows = 61).size
        assertEquals(total, lines.sumOf { it.size - 1 })
    }

    @Test
    fun ellipse() {
        val relation = content("x^2/4+y^2/9=1").relations.firstOrNull()
        assertNotNull(relation)
        val window = PlotViewport(xMin = -4.0, xMax = 4.0, yMin = -4.0, yMax = 4.0)
        val segments = PlotSampler.contour(relation!!, window, columns = 100, rows = 100)
        for (segment in segments) {
            assertTrue(abs(segment.x0 * segment.x0 / 4.0 + segment.y0 * segment.y0 / 9.0 - 1.0) < 0.02)
        }
        val ys = segments.flatMap { listOf(it.y0, it.y1) }
        assertTrue(abs(ys.max() - 3.0) < 0.01)
    }

    @Test
    fun crossing() {
        val relation = content("x^2-y^2=0").relations.firstOrNull()
        assertNotNull(relation)
        for (count in listOf(60, 61)) {
            val window = PlotViewport(xMin = -5.0, xMax = 5.0, yMin = -5.0, yMax = 5.0)
            val segments = PlotSampler.contour(relation!!, window, columns = count, rows = count)
            for (segment in segments) {
                assertTrue(abs(abs(segment.x0) - abs(segment.y0)) < 0.2, "(${segment.x0}, ${segment.y0})")
            }
            for ((x, y) in listOf(3.0 to 3.0, 3.0 to -3.0, -3.0 to 3.0, -3.0 to -3.0)) {
                assertTrue(
                    segments.any { abs((it.x0 + it.x1) / 2.0 - x) < 0.5 && abs((it.y0 + it.y1) / 2.0 - y) < 0.5 },
                    "no segment near ($x, $y) with $count cells",
                )
            }
        }
    }

    @Test
    fun regionAndBand() {
        val relation = content("y>x^2").relations.firstOrNull()
        assertNotNull(relation)
        val window = PlotViewport(xMin = -3.0, xMax = 3.0, yMin = -1.0, yMax = 9.0)
        val columns = 60
        val rows = 50
        val runs = PlotSampler.region(relation!!, window, columns = columns, rows = rows)
        val covered = HashSet<Int>()
        for (run in runs) {
            for (c in run.firstColumn until run.endColumn) covered.add(run.row * columns + c)
        }
        val expected = HashSet<Int>()
        for (row in 0 until rows) {
            for (col in 0 until columns) {
                val x = -3.0 + (col + 0.5) * 6.0 / columns
                val y = -1.0 + (row + 0.5) * 10.0 / rows
                if (y > x * x) expected.add(row * columns + col)
            }
        }
        assertEquals(expected, covered)
        assertTrue(covered.size > 500)
        for ((a, b) in runs.zipWithNext()) {
            if (a.row == b.row) assertTrue(a.endColumn < b.firstColumn)
        }

        val bandRel = content("x^2>=4").relations.firstOrNull()
        assertNotNull(bandRel)
        val bandWindow = PlotViewport(xMin = -5.0, xMax = 5.0, yMin = -5.0, yMax = 5.0)
        val bandRuns = PlotSampler.region(bandRel!!, bandWindow, columns = 100, rows = 10)
        assertEquals(20, bandRuns.size)
        assertTrue(bandRuns.all { (it.firstColumn == 0 && it.endColumn == 30) || (it.firstColumn == 70 && it.endColumn == 100) })
    }

    @Test
    fun undefinedAndIntercepts() {
        val relation = content("x=sqrt(y)").relations.firstOrNull()
        assertNotNull(relation)
        val window = PlotViewport(xMin = -4.0, xMax = 4.0, yMin = -3.0, yMax = 9.0)
        val segments = PlotSampler.contour(relation!!, window, columns = 80, rows = 120)
        assertTrue(segments.size > 40)
        for (segment in segments) {
            assertTrue(segment.y0 >= -0.1 && segment.y1 >= -0.1)
            if (segment.y0 > 0.5) {
                assertTrue(abs(segment.x0 - sqrt(segment.y0)) < 0.05)
            }
        }

        val circle = content("x^2+y^2=25").relations.firstOrNull()
        assertNotNull(circle)
        val pts = PlotAnalysis.intercepts(circle!!, index = 2, within = 20.0)
        val roots = pts.filter { it.kind == PlotPoint.Kind.XIntercept }.map { it.x }.sorted()
        val heights = pts.filter { it.kind == PlotPoint.Kind.YIntercept }.map { it.y }.sorted()
        assertTrue(roots.size == 2 && abs(roots[0] + 5.0) < 1e-9 && abs(roots[1] - 5.0) < 1e-9)
        assertTrue(heights.size == 2 && abs(heights[0] + 5.0) < 1e-9 && abs(heights[1] - 5.0) < 1e-9)
        assertTrue(pts.all { it.functionIndex == 2 })
    }

    @Test
    fun windowsCrossingsAndSameDrawing() {
        val window = PlotViewport(-5.0, 5.0, -5.0, 5.0).matchingAspect(width = 400.0, height = 300.0)
        assertTrue(abs(window.width / 400.0 - window.height / 300.0) < 1e-12)
        assertEquals(-5.0, window.yMin)
        assertEquals(5.0, window.yMax)
        assertTrue(abs(window.xMin + 20.0 / 3.0) < 1e-12 && abs(window.xMax - 20.0 / 3.0) < 1e-12)

        val tall = PlotViewport(-5.0, 5.0, -5.0, 5.0).matchingAspect(width = 300.0, height = 400.0)
        assertTrue(abs(tall.width / 300.0 - tall.height / 400.0) < 1e-12)
        assertEquals(-5.0, tall.xMin)
        assertEquals(5.0, tall.xMax)
        assertTrue(abs(tall.yMin + 20.0 / 3.0) < 1e-12 && abs(tall.yMax - 20.0 / 3.0) < 1e-12)

        val circle = PlotViewport.fit(content("x^2+y^2=25"))
        assertTrue(circle.xMin < -5 && circle.xMax > 5 && circle.yMin < -5 && circle.yMax > 5 && circle.xMax < 15)
        assertEquals(PlotViewport(-10.0, 10.0, -10.0, 10.0), PlotViewport.fit(content("y>x")))
        val fn = content("y=x^2-4")
        assertEquals(PlotViewport.fit(fn.functions), PlotViewport.fit(fn))
        val both = PlotViewport.fit(content("y=x\nx^2+y^2=100"))
        assertTrue(both.xMin < -10 && both.xMax > 10)

        val periodic = PlotViewport.fit(content("sin(x)>1/2"))
        assertTrue(periodic.xMax < 20 && periodic.xMin > -20 && periodic.xMax > 5 && periodic.xMin < -5)

        val drawn = content("y=x\nx^2+y^2=18")
        val pts = PlotAnalysis.crossings(drawn.functions, drawn.relations, from = -10.0, to = 10.0)
        assertEquals(2, pts.size)
        val xs = pts.map { it.x }.sorted()
        assertTrue(abs(xs[0] + 3.0) < 1e-9 && abs(xs[1] - 3.0) < 1e-9)
        assertTrue(pts.all { abs(it.y - it.x) < 1e-9 && it.kind == PlotPoint.Kind.Intersection })

        assertTrue(content("x^2+y^2=25").drawsSameAs(content("x^2+y^2=25")))
        assertFalse(content("x^2+y^2=25").drawsSameAs(content("x^2+y^2<25")))
        assertFalse(content("x^2+y^2=25").drawsSameAs(content("x^2+y^2=16")))
        assertTrue(content("y=x^2").drawsSameAs(content("y=x^2")))
        assertFalse(content("y=x^2").drawsSameAs(content("y=x^2\ny=x")))

        val regionDrawn = content("y=x\nx^2+y^2<18")
        assertTrue(PlotAnalysis.crossings(regionDrawn.functions, regionDrawn.relations, from = -10.0, to = 10.0).isEmpty())
    }
}
