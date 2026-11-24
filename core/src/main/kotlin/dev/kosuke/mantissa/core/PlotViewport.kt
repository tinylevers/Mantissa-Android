package dev.kosuke.mantissa.core

import kotlin.math.abs

/** The rectangular window of the coordinate plane shown in a graph. */
data class PlotViewport(
    val xMin: Double,
    val xMax: Double,
    val yMin: Double,
    val yMax: Double,
) {
    val width: Double
        get() = xMax - xMin

    val height: Double
        get() = yMax - yMin

    fun panned(dx: Double, dy: Double): PlotViewport =
        PlotViewport(xMin = xMin + dx, xMax = xMax + dx, yMin = yMin + dy, yMax = yMax + dy)

    fun zoomed(factor: Double, aboutX: Double, aboutY: Double): PlotViewport {
        if (!(factor > 0.0 && factor.isFinite()) || !aboutX.isFinite() || !aboutY.isFinite()) return this
        val scale = 1.0 / factor
        val nxMin = aboutX + (xMin - aboutX) * scale
        val nxMax = aboutX + (xMax - aboutX) * scale
        val nyMin = aboutY + (yMin - aboutY) * scale
        val nyMax = aboutY + (yMax - aboutY) * scale
        if (!nxMin.isFinite() || !nxMax.isFinite() || !nyMin.isFinite() || !nyMax.isFinite()) return this
        return PlotViewport(xMin = nxMin, xMax = nxMax, yMin = nyMin, yMax = nyMax)
    }

    fun matchingAspect(width: Double, height: Double): PlotViewport {
        if (!(width > 0.0 && height > 0.0 && width.isFinite() && height.isFinite())) return this
        val currentWidth = this.width
        val currentHeight = this.height
        if (!currentWidth.isFinite() || !currentHeight.isFinite() || currentWidth < 0.0 || currentHeight < 0.0) {
            return this
        }
        val perPoint = maxOf(currentWidth / width, currentHeight / height)
        val centreX = xMin + currentWidth * 0.5
        val centreY = yMin + currentHeight * 0.5
        val halfW = perPoint * width * 0.5
        val halfH = perPoint * height * 0.5
        val nxMin = centreX - halfW
        val nxMax = centreX + halfW
        val nyMin = centreY - halfH
        val nyMax = centreY + halfH
        if (!nxMin.isFinite() || !nxMax.isFinite() || !nyMin.isFinite() || !nyMax.isFinite()) return this
        return PlotViewport(xMin = nxMin, xMax = nxMax, yMin = nyMin, yMax = nyMax)
    }

    companion object {
        fun fit(content: PlotContent): PlotViewport {
            if (content.points.isNotEmpty()) return fitPoints(content.points)
            if (content.relations.isEmpty()) return fit(content.functions)
            var extent = 0.0
            content.relations.forEachIndexed { index, relation ->
                // Only keep the intercepts nearest the origin so periodic relations stay framed near 0.
                val points = PlotAnalysis.intercepts(relation, index = index, within = 100.0)
                for (kind in listOf(PlotPoint.Kind.XIntercept, PlotPoint.Kind.YIntercept)) {
                    val nearest = points
                        .filter { it.kind == kind }
                        .map { maxOf(abs(it.x), abs(it.y)) }
                        .filter { it.isFinite() }
                        .sortedWith { a, b -> java.lang.Double.compare(a, b) }
                        .take(4)
                    val maxNearest = nearest.maxOrNull() ?: 0.0
                    extent = maxOf(extent, maxNearest)
                }
            }
            val scaled = extent * 1.6
            val half = if (extent > 1e-6) (if (scaled.isFinite()) scaled else extent) else 10.0
            val relationsWindow = PlotViewport(xMin = -half, xMax = half, yMin = -half, yMax = half)
            if (content.functions.isEmpty()) return relationsWindow
            val functionsWindow = fit(content.functions)
            return PlotViewport(
                xMin = minOf(functionsWindow.xMin, relationsWindow.xMin),
                xMax = maxOf(functionsWindow.xMax, relationsWindow.xMax),
                yMin = minOf(functionsWindow.yMin, relationsWindow.yMin),
                yMax = maxOf(functionsWindow.yMax, relationsWindow.yMax),
            )
        }

        fun fitPoints(points: List<PlotDataPoint>): PlotViewport {
            val finitePoints = points.filter { it.x.isFinite() && it.y.isFinite() }
            val first = finitePoints.firstOrNull()
                ?: return PlotViewport(xMin = -10.0, xMax = 10.0, yMin = -10.0, yMax = 10.0)
            var xMin = first.x
            var xMax = first.x
            var yMin = first.y
            var yMax = first.y
            for (point in finitePoints) {
                xMin = minOf(xMin, point.x)
                xMax = maxOf(xMax, point.x)
                yMin = minOf(yMin, point.y)
                yMax = maxOf(yMax, point.y)
            }
            fun padded(low: Double, high: Double): Pair<Double, Double> {
                val halfSpan = high * 0.5 - low * 0.5
                if (halfSpan < 5e-10) {
                    val lo = low - 1.0
                    val hi = high + 1.0
                    return (if (lo.isFinite()) lo else low) to (if (hi.isFinite()) hi else high)
                }
                val span = high - low
                val pad = if (span.isFinite()) span * 0.1 else halfSpan * 0.2
                val lo = low - pad
                val hi = high + pad
                return (if (lo.isFinite()) lo else low) to (if (hi.isFinite()) hi else high)
            }
            val (x0, x1) = padded(xMin, xMax)
            val (y0, y1) = padded(yMin, yMax)
            return PlotViewport(xMin = x0, xMax = x1, yMin = y0, yMax = y1)
        }

        fun fit(functions: List<PlotFunction>): PlotViewport {
            val nearest = PlotAnalysis.points(functions, from = -30.0, to = 30.0, samples = 1200)
                .map { it.x }
                .filter { it.isFinite() }
                .sortedWith { a, b -> java.lang.Double.compare(abs(a), abs(b)) }
                .take(5)
            var xMin = -10.0
            var xMax = 10.0
            if (nearest.isNotEmpty()) {
                val xs = nearest + 0.0
                val low = xs.min()
                val high = xs.max()
                val pad = (high - low) * 0.3
                xMin = low - pad
                xMax = high + pad
                if (xMax - xMin < 6.0) {
                    val middle = (xMin + xMax) / 2.0
                    xMin = middle - 3.0
                    xMax = middle + 3.0
                }
            }

            val values = ArrayList<Double>()
            for (function in functions) {
                for (index in 0..600) {
                    val y = function.evaluate(xMin + (xMax - xMin) * index.toDouble() / 600.0)
                    if (y.isFinite() && abs(y) < 1e9) values.add(y)
                }
            }
            if (values.size < 2) return PlotViewport(xMin = xMin, xMax = xMax, yMin = -10.0, yMax = 10.0)
            values.sortWith { a, b -> java.lang.Double.compare(a, b) }
            var low = values[((values.size - 1).toDouble() * 0.03).toInt()]
            var high = values[((values.size - 1).toDouble() * 0.97).toInt()]
            if (high - low < 1e-9) {
                val level = (low + high) / 2.0
                val half = maxOf(1.0, abs(level))
                low = level - half
                high = level + half
            }
            val span = high - low
            // Include the x axis unless the curve sits far from it.
            if (low > 0.0 && low < 2.0 * span) low = -span * 0.1
            if (high < 0.0 && -high < 2.0 * span) high = span * 0.1
            val pad = (high - low) * 0.15
            var yMin = low - pad
            var yMax = high + pad
            if (yMax - yMin < 4.0) {
                val middle = (yMax + yMin) / 2.0
                yMin = middle - 2.0
                yMax = middle + 2.0
            }
            return PlotViewport(xMin = xMin, xMax = xMax, yMin = yMin, yMax = yMax)
        }
    }
}

/** A sampled point `(x, y)` on a curve in graph coordinates. */
data class PlotSample(
    val x: Double,
    val y: Double,
)

/** Curve, contour, and shaded-region sampling over a [PlotViewport]. */
object PlotSampler {
    private fun lerp(a: Double, b: Double, t: Double): Double {
        val span = b - a
        return if (span.isFinite()) a + span * t else a * (1.0 - t) + b * t
    }

    fun segments(function: PlotFunction, viewport: PlotViewport, count: Int): List<List<PlotSample>> {
        if (!viewport.xMin.isFinite() || !viewport.xMax.isFinite() ||
            !viewport.yMin.isFinite() || !viewport.yMax.isFinite() ||
            viewport.xMin >= viewport.xMax || viewport.yMin >= viewport.yMax
        ) {
            return emptyList()
        }
        val sampleCount = maxOf(count, 2)
        val height = viewport.height
        val lower = viewport.yMin - 20.0 * height
        val upper = viewport.yMax + 20.0 * height
        val segments = ArrayList<List<PlotSample>>()
        var current = ArrayList<PlotSample>()
        var previous: Double? = null
        val denominator = (sampleCount - 1).toDouble()

        for (index in 0 until sampleCount) {
            val x = lerp(viewport.xMin, viewport.xMax, index.toDouble() / denominator)
            val y = function.evaluate(x)
            if (!y.isFinite()) {
                if (current.isNotEmpty()) segments.add(current)
                current = ArrayList()
                previous = null
                continue
            }
            if (previous != null && abs(y - previous) > 3.0 * height) {
                if (current.isNotEmpty()) segments.add(current)
                current = ArrayList()
            }
            current.add(PlotSample(x = x, y = minOf(maxOf(y, lower), upper)))
            previous = y
        }
        if (current.isNotEmpty()) segments.add(current)
        return segments.filter { it.size > 1 }
    }
}
