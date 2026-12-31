package dev.kosuke.mantissa.core

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/** A notable feature on a graph: root, axis intercept, local extremum, or intersection. */
data class PlotPoint(
    val kind: Kind,
    val x: Double,
    val y: Double,
    val functionIndex: Int,
) {
    enum class Kind {
        Root,
        XIntercept,
        YIntercept,
        Minimum,
        Maximum,
        Intersection,
    }
}

/**
 * Numerical root, intercept, local extremum, and intersection finder for plotted functions and relations.
 */
object PlotAnalysis {
    private val GOLDEN_RATIO: Double = (sqrt(5.0) - 1.0) / 2.0

    fun points(
        functions: List<PlotFunction>,
        from: Double,
        to: Double,
        samples: Int = 2000,
    ): List<PlotPoint> {
        if (!from.isFinite() || !to.isFinite() || from > to) return emptyList()
        val points = ArrayList<PlotPoint>()
        val sampled = functions.map { function -> samplesOf(function.evaluate, from = from, to = to, count = samples) }

        functions.forEachIndexed { index, function ->
            val f = function.evaluate
            val data = sampled[index]
            val steps = function.expression.hasSteps("x")
            val roots = rootsOf(f, data, function.bounded, steps = steps)
            for (root in roots) {
                points.add(PlotPoint(kind = PlotPoint.Kind.Root, x = root, y = 0.0, functionIndex = index))
            }

            for (extremum in extremaOf(function, data)) {
                // An extremum touching the x axis is a root without a sign change (such as x^2 at 0).
                if (extremum.touchesAxis && roots.none { abs(it - extremum.x) < 1e-6 }) {
                    points.add(PlotPoint(kind = PlotPoint.Kind.Root, x = extremum.x, y = 0.0, functionIndex = index))
                }
                points.add(
                    PlotPoint(
                        kind = if (extremum.isMaximum) PlotPoint.Kind.Maximum else PlotPoint.Kind.Minimum,
                        x = extremum.x,
                        y = extremum.y,
                        functionIndex = index,
                    ),
                )
            }

            if (from <= 0.0 && 0.0 <= to) {
                val y = f(0.0)
                if (y.isFinite() && roots.none { abs(it) < 1e-9 }) {
                    points.add(PlotPoint(kind = PlotPoint.Kind.YIntercept, x = 0.0, y = y, functionIndex = index))
                }
            }
        }

        if (functions.size > 1) {
            for (first in 0 until functions.size) {
                for (second in (first + 1) until functions.size) {
                    val f = functions[first].evaluate
                    val upper = functions[first].bounded
                    val lower = functions[second].bounded
                    // Two ways of writing one function differ only by rounding, which is no crossing.
                    val difference: RealFunction = { x ->
                        val a = upper(x)
                        val b = lower(x)
                        val rounding = Math.ulp(1.0) * (abs(a.value) + abs(b.value))
                        Bounded.settled(a.value - b.value, a.error + b.error + rounding).value
                    }
                    val data = samplesOf(difference, from = from, to = to, count = samples)
                    val steps = functions[first].expression.hasSteps("x") || functions[second].expression.hasSteps("x")
                    val apart = { x: Double -> Bounded(difference(x), upper(x).error + lower(x).error) }
                    for (x in rootsOf(difference, data, apart, steps = steps)) {
                        val y = f(x)
                        if (y.isFinite()) {
                            points.add(PlotPoint(kind = PlotPoint.Kind.Intersection, x = x, y = y, functionIndex = first))
                        }
                    }
                }
            }
        }
        return points.sortedWith { a, b -> java.lang.Double.compare(a.x, b.x) }
    }

    fun intercepts(
        relation: PlotRelation,
        index: Int,
        within: Double,
    ): List<PlotPoint> {
        if (!within.isFinite() || within < 0.0) return emptyList()
        val alongX: RealFunction = { x -> relation.evaluate(x, 0.0) }
        val alongY: RealFunction = { y -> relation.evaluate(0.0, y) }
        val points = ArrayList<PlotPoint>()
        for (x in rootsOf(alongX, samplesOf(alongX, from = -within, to = within, count = 2001))) {
            points.add(PlotPoint(kind = PlotPoint.Kind.XIntercept, x = x, y = 0.0, functionIndex = index))
        }
        for (y in rootsOf(alongY, samplesOf(alongY, from = -within, to = within, count = 2001))) {
            points.add(PlotPoint(kind = PlotPoint.Kind.YIntercept, x = 0.0, y = y, functionIndex = index))
        }
        return points
    }

    fun crossings(
        functions: List<PlotFunction>,
        relations: List<PlotRelation>,
        from: Double,
        to: Double,
        samples: Int = 2000,
    ): List<PlotPoint> {
        if (!from.isFinite() || !to.isFinite() || from > to) return emptyList()
        val points = ArrayList<PlotPoint>()
        functions.forEachIndexed { functionIndex, function ->
            for (relation in relations) {
                if (relation.isRegion) continue
                val along: RealFunction = { x -> relation.bounded(Bounded.exact(x), function.bounded(x)).value }
                for (x in rootsOf(along, samplesOf(along, from = from, to = to, count = samples))) {
                    val y = function.evaluate(x)
                    if (y.isFinite()) {
                        points.add(
                            PlotPoint(
                                kind = PlotPoint.Kind.Intersection,
                                x = x,
                                y = y,
                                functionIndex = functionIndex,
                            ),
                        )
                    }
                }
            }
        }
        return points
    }

    private data class Sample(
        val x: Double,
        val y: Double,
    )

    private fun lerp(a: Double, b: Double, t: Double): Double {
        val span = b - a
        return if (span.isFinite()) a + span * t else a * (1.0 - t) + b * t
    }

    private fun samplesOf(f: RealFunction, from: Double, to: Double, count: Int): List<Sample> {
        val sampleCount = maxOf(count, 2)
        val denominator = (sampleCount - 1).toDouble()
        return List(sampleCount) { index ->
            val x = lerp(from, to, index.toDouble() / denominator)
            Sample(x = x, y = f(x))
        }
    }

    /**
     * Whether the zero at [x] is no one point, being zero beside it too: a value too small to hold, which has no rounding
     * bound (`e^(−1/x)` just right of 0), or a level stretch of a step function (`floor x − 2`).
     */
    private fun isStretch(bounded: (Double) -> Bounded, x: Double, step: Double, steps: Boolean): Boolean {
        // A value that rounding brought to zero keeps a bound on its error; one that underflowed has none.
        fun isNothing(at: Double) = bounded(at).let { it.value == 0.0 && (steps || it.error == 0.0) }
        return isNothing(x) && (isNothing(x - step) || isNothing(x + step))
    }

    /** [bounded] is the function again with its error bounds, where it is a curve of the graph. */
    private fun rootsOf(
        f: RealFunction,
        data: List<Sample>,
        bounded: ((Double) -> Bounded)? = null,
        steps: Boolean = false,
    ): List<Double> {
        val step = if (data.size < 2) 0.0 else (data[1].x - data[0].x) * 1e-4
        fun hasNoPoint(x: Double) = bounded != null && isStretch(bounded, x, step, steps)
        val roots = ArrayList(zeroSampleRoots(data).filterNot { hasNoPoint(it) })
        fun add(x: Double) {
            if (roots.none { abs(it - x) < 1e-9 * maxOf(1.0, abs(x)) }) {
                roots.add(x)
            }
        }
        for (index in 0 until data.size - 1) {
            val p = data[index]
            val q = data[index + 1]
            if (!p.y.isFinite() || !q.y.isFinite() || !changesSign(p.y, q.y)) continue

            var low = p.x
            var high = q.x
            var lowValue = p.y
            for (iteration in 0 until 200) {
                val middle = lerp(low, high, 0.5)
                val value = f(middle)
                if (!value.isFinite()) break
                if (value == 0.0) {
                    low = middle
                    high = middle
                    break
                }
                if ((value < 0.0) == (lowValue < 0.0)) {
                    low = middle
                    lowValue = value
                } else {
                    high = middle
                }
                if (high - low <= 1e-15 * maxOf(1.0, abs(low))) break
            }
            val x = lerp(low, high, 0.5)
            val y = f(x)
            // Reject poles where sign changes across an asymptote without values shrinking toward zero. Small is meant
            // next to the values on either side: Γ is 10⁻⁵⁰ between its poles far to the left, and has no root there.
            if (y.isFinite() && abs(y) <= 1e-6 * maxOf(abs(p.y), abs(q.y)) && !hasNoPoint(x)) {
                add(x)
            }
        }
        return roots
    }

    private fun changesSign(a: Double, b: Double): Boolean = (a < 0.0 && b > 0.0) || (a > 0.0 && b < 0.0)

    /**
     * The roots that samples land on. One sample that is zero is a root. A run of them is a function that is zero over a
     * stretch (`max(x, 0)`, `floor x`, a value that underflows), where there is no one point to mark; only a short run that
     * the function crosses, as rounding makes around a root of high order, is one root in its middle.
     */
    private fun zeroSampleRoots(data: List<Sample>): List<Double> {
        val longestCrossing = data.size / 50
        val roots = ArrayList<Double>()
        var index = 0
        while (index < data.size) {
            if (data[index].y != 0.0) {
                index += 1
                continue
            }
            var end = index
            while (end + 1 < data.size && data[end + 1].y == 0.0) end += 1
            if (end == index) {
                roots.add(data[index].x)
            } else if (end - index < longestCrossing && index > 0 && end + 1 < data.size &&
                changesSign(data[index - 1].y, data[end + 1].y)
            ) {
                roots.add((data[index].x + data[end].x) / 2.0)
            }
            index = end + 1
        }
        return roots
    }

    private data class Extremum(
        val x: Double,
        val y: Double,
        val isMaximum: Boolean,
        /** Zero as far as the values around it go: not merely small, as `10⁻¹⁰ cos x` is everywhere. */
        val touchesAxis: Boolean,
    )

    private fun extremaOf(function: PlotFunction, data: List<Sample>): List<Extremum> {
        val f = function.evaluate
        // Whether the peak differs from the value at x by more than rounding can account for. A curve that is level
        // (sin²x + cos²x) goes up and down by a unit in the last place all along, and none of that is an extremum.
        fun standsOut(peak: Bounded, x: Double): Boolean {
            val side = function.bounded(x)
            return abs(peak.value - side.value) > peak.error + side.error
        }
        val found = ArrayList<Extremum>()
        if (data.size < 3) return found
        var previousSign = 0.0
        var previousStart = 0
        for (index in 0 until data.size - 1) {
            val a = data[index]
            val b = data[index + 1]
            if (!a.y.isFinite() || !b.y.isFinite()) {
                previousSign = 0.0
                continue
            }
            val slope = b.y - a.y
            if (slope == 0.0) continue
            val sign = if (slope > 0.0) 1.0 else -1.0
            try {
                if (previousSign == 0.0 || sign == previousSign) continue

                // Several samples of zero between the fall and the rise are a value that underflows, or a function
                // that is zero over a stretch: there is no one point to mark.
                if (index - previousStart >= 2 && data[previousStart + 1].y == 0.0 && a.y == 0.0) continue

                val isMaximum = previousSign > 0.0
                val low = data[previousStart].x
                val high = b.x
                var x = goldenSection(f, from = low, to = high, maximizing = isMaximum)
                // The section stops some 1e-8 short of the turn of a flat curve: a round number that is at least as far
                // along is the turn (0 for x² − 4, not 1.49e-8).
                val rounded = Math.round(x * 1e6) / 1e6
                if (abs(x - rounded) < 1e-7 * max(1.0, abs(x)) &&
                    (if (isMaximum) f(rounded) >= f(x) else f(rounded) <= f(x))
                ) {
                    x = rounded
                }
                val y = f(x)
                if (!y.isFinite() || abs(y) >= 1e12) continue
                val peak = function.bounded(x)
                if (!standsOut(peak, low) || !standsOut(peak, high)) continue

                // Confirm steadiness in a tiny neighbourhood so poles are not mistaken for extrema.
                val halfSpan = if ((high - low).isFinite()) (high - low) * 0.5 else (high * 0.5 - low * 0.5)
                val step = halfSpan * 2e-4
                // A turn lies inside the samples around it: a search that ran to one of them met a jump, not a turn.
                if (x - low <= step || high - x <= step) continue
                if (isStretch(function.bounded, x, step, steps = false)) continue
                val left = f(x - step)
                val right = f(x + step)
                val tolerance = 1e-3 * maxOf(1.0, abs(y))
                if (!left.isFinite() || !right.isFinite() ||
                    abs(left - y) > tolerance || abs(right - y) > tolerance
                ) {
                    continue
                }
                if (found.any { abs(it.x - x) < 1e-7 * maxOf(1.0, abs(x)) }) continue
                val touchesAxis = abs(y) < 1e-9 && abs(y) <= 1e-6 * maxOf(abs(f(low)), abs(f(high)))
                found.add(Extremum(x = x, y = y, isMaximum = isMaximum, touchesAxis = touchesAxis))
            } finally {
                previousSign = sign
                previousStart = index
            }
        }
        return found
    }

    private fun goldenSection(f: RealFunction, from: Double, to: Double, maximizing: Boolean): Double {
        var low = from
        var high = to
        val sign = if (maximizing) -1.0 else 1.0
        var c = lerp(high, low, GOLDEN_RATIO)
        var d = lerp(low, high, GOLDEN_RATIO)
        var fc = sign * f(c)
        var fd = sign * f(d)
        for (iteration in 0 until 200) {
            if (high - low <= 1e-14 * maxOf(1.0, abs(low))) break
            if (fc < fd) {
                high = d
                d = c
                fd = fc
                c = lerp(high, low, GOLDEN_RATIO)
                fc = sign * f(c)
            } else {
                low = c
                c = d
                fc = fd
                d = lerp(low, high, GOLDEN_RATIO)
                fd = sign * f(d)
            }
        }
        return lerp(low, high, 0.5)
    }
}
