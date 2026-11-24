package dev.kosuke.mantissa.core

/** A short straight segment of a marching-squares contour in graph coordinates. */
data class PlotSegment(
    val x0: Double,
    val y0: Double,
    val x1: Double,
    val y1: Double,
)

/** Contiguous cells `firstColumn until endColumn` in a grid row satisfying a relation. */
data class PlotRun(
    val row: Int,
    val firstColumn: Int,
    val endColumn: Int,
)

private data class ContourEnd(
    val x: Double,
    val y: Double,
) {
    companion object {
        fun of(x: Double, y: Double): ContourEnd = ContourEnd(normalizeZero(x), normalizeZero(y))
    }
}

private fun normalizeZero(v: Double): Double = if (v == 0.0) 0.0 else v

/** Overflow-safe linear interpolation between finite [a] and [b] for `t` in `[0, 1]`. */
private fun lerp(a: Double, b: Double, t: Double): Double {
    val span = b - a
    return if (span.isFinite()) a + span * t else a * (1.0 - t) + b * t
}

/** Linear interpolation fraction for the zero crossing between [a] and [b], guarded against equal endpoints. */
private fun between(a: Double, b: Double): Double {
    if (a == b) return 0.5
    val denom = a - b
    if (denom == 0.0) return 0.5
    if (denom.isInfinite()) return (a * 0.5) / (a * 0.5 - b * 0.5)
    return a / denom
}

/**
 * Extracts marching-squares contour segments where [relation] equals zero over [viewport] on a `columns x rows` grid.
 * Cells with any non-finite corner are omitted.
 */
fun PlotSampler.contour(
    relation: PlotRelation,
    viewport: PlotViewport,
    columns: Int,
    rows: Int,
): List<PlotSegment> {
    if (!viewport.xMin.isFinite() || !viewport.xMax.isFinite() ||
        !viewport.yMin.isFinite() || !viewport.yMax.isFinite() ||
        viewport.xMin >= viewport.xMax || viewport.yMin >= viewport.yMax
    ) {
        return emptyList()
    }
    val cols = maxOf(columns, 1)
    val rowCount = maxOf(rows, 1)
    val colDenom = cols.toDouble()
    val rowDenom = rowCount.toDouble()
    val stride = cols + 1
    val values = DoubleArray(stride * (rowCount + 1)) { Double.NaN }
    for (row in 0..rowCount) {
        val y = lerp(viewport.yMin, viewport.yMax, row.toDouble() / rowDenom)
        for (column in 0..cols) {
            val x = lerp(viewport.xMin, viewport.xMax, column.toDouble() / colDenom)
            values[row * stride + column] = relation.evaluate(x, y)
        }
    }

    val segments = ArrayList<PlotSegment>()
    for (row in 0 until rowCount) {
        // Compute edge coordinates directly from each row/column index so adjacent cells match bit-for-bit.
        val y0 = lerp(viewport.yMin, viewport.yMax, row.toDouble() / rowDenom)
        val y1 = lerp(viewport.yMin, viewport.yMax, (row + 1).toDouble() / rowDenom)
        for (column in 0 until cols) {
            val bottomLeft = values[row * stride + column]
            val bottomRight = values[row * stride + column + 1]
            val topLeft = values[(row + 1) * stride + column]
            val topRight = values[(row + 1) * stride + column + 1]
            if (!bottomLeft.isFinite() || !bottomRight.isFinite() ||
                !topLeft.isFinite() || !topRight.isFinite()
            ) {
                continue
            }
            val x0 = lerp(viewport.xMin, viewport.xMax, column.toDouble() / colDenom)
            val x1 = lerp(viewport.xMin, viewport.xMax, (column + 1).toDouble() / colDenom)

            val mask =
                (if (bottomLeft >= 0.0) 1 else 0) or
                (if (bottomRight >= 0.0) 2 else 0) or
                (if (topRight >= 0.0) 4 else 0) or
                (if (topLeft >= 0.0) 8 else 0)
            if (mask == 0 || mask == 15) continue

            fun bottom(): Pair<Double, Double> = lerp(x0, x1, between(bottomLeft, bottomRight)) to y0
            fun right(): Pair<Double, Double> = x1 to lerp(y0, y1, between(bottomRight, topRight))
            fun top(): Pair<Double, Double> = lerp(x0, x1, between(topLeft, topRight)) to y1
            fun left(): Pair<Double, Double> = x0 to lerp(y0, y1, between(bottomLeft, topLeft))

            fun add(a: Pair<Double, Double>, b: Pair<Double, Double>) {
                segments.add(
                    PlotSegment(
                        x0 = normalizeZero(a.first),
                        y0 = normalizeZero(a.second),
                        x1 = normalizeZero(b.first),
                        y1 = normalizeZero(b.second),
                    ),
                )
            }

            when (mask) {
                1, 14 -> add(left(), bottom())
                2, 13 -> add(bottom(), right())
                3, 12 -> add(left(), right())
                4, 11 -> add(right(), top())
                6, 9 -> add(bottom(), top())
                7, 8 -> add(left(), top())
                else -> {
                    val centre = 0.25 * bottomLeft + 0.25 * bottomRight + 0.25 * topLeft + 0.25 * topRight >= 0.0
                    val diagonal = mask == 5
                    if (centre == diagonal) {
                        add(bottom(), right())
                        add(left(), top())
                    } else {
                        add(left(), bottom())
                        add(right(), top())
                    }
                }
            }
        }
    }
    return segments
}

/**
 * Joins marching-squares contour segments end-to-end into continuous polylines for dashed/solid rendering.
 */
fun PlotSampler.contourLines(
    relation: PlotRelation,
    viewport: PlotViewport,
    columns: Int,
    rows: Int,
): List<List<PlotSample>> {
    val segments = contour(relation, viewport, columns, rows)
    val touching = HashMap<ContourEnd, MutableList<Int>>()
    for ((index, segment) in segments.withIndex()) {
        touching.getOrPut(ContourEnd.of(segment.x0, segment.y0)) { ArrayList() }.add(index)
        touching.getOrPut(ContourEnd.of(segment.x1, segment.y1)) { ArrayList() }.add(index)
    }
    val used = BooleanArray(segments.size)

    fun next(end: ContourEnd, after: Int): Int? =
        touching[end]?.firstOrNull { it != after && !used[it] }

    val lines = ArrayList<List<PlotSample>>()
    for (start in segments.indices) {
        if (used[start]) continue
        used[start] = true
        val first = segments[start]
        val line = ArrayList<PlotSample>()
        line.add(PlotSample(first.x0, first.y0))
        line.add(PlotSample(first.x1, first.y1))

        // Forward from the end of the first segment.
        var index = start
        while (true) {
            val tail = line.last()
            val following = next(ContourEnd.of(tail.x, tail.y), index) ?: break
            used[following] = true
            val segment = segments[following]
            line.add(
                if (segment.x0 == tail.x && segment.y0 == tail.y) {
                    PlotSample(segment.x1, segment.y1)
                } else {
                    PlotSample(segment.x0, segment.y0)
                },
            )
            index = following
        }

        // Backward from the start of the first segment.
        index = start
        val front = ArrayList<PlotSample>()
        var head = line.first()
        while (true) {
            val preceding = next(ContourEnd.of(head.x, head.y), index) ?: break
            used[preceding] = true
            val segment = segments[preceding]
            head = if (segment.x0 == head.x && segment.y0 == head.y) {
                PlotSample(segment.x1, segment.y1)
            } else {
                PlotSample(segment.x0, segment.y0)
            }
            front.add(head)
            index = preceding
        }

        if (front.isEmpty()) {
            lines.add(line)
        } else {
            front.reverse()
            front.addAll(line)
            lines.add(front)
        }
    }
    return lines
}

/**
 * Samples a `columns x rows` grid over [viewport] and returns contiguous horizontal [PlotRun]s satisfying [relation].
 */
fun PlotSampler.region(
    relation: PlotRelation,
    viewport: PlotViewport,
    columns: Int,
    rows: Int,
): List<PlotRun> {
    if (!viewport.xMin.isFinite() || !viewport.xMax.isFinite() ||
        !viewport.yMin.isFinite() || !viewport.yMax.isFinite() ||
        viewport.xMin >= viewport.xMax || viewport.yMin >= viewport.yMax
    ) {
        return emptyList()
    }
    val cols = maxOf(columns, 1)
    val rowCount = maxOf(rows, 1)
    val colDenom = cols.toDouble()
    val rowDenom = rowCount.toDouble()
    val runs = ArrayList<PlotRun>()
    for (row in 0 until rowCount) {
        val y = lerp(viewport.yMin, viewport.yMax, (row.toDouble() + 0.5) / rowDenom)
        var start: Int? = null
        for (column in 0 until cols) {
            val x = lerp(viewport.xMin, viewport.xMax, (column.toDouble() + 0.5) / colDenom)
            val value = relation.evaluate(x, y)
            if (value.isFinite() && relation.holds(value)) {
                if (start == null) start = column
            } else if (start != null) {
                runs.add(PlotRun(row = row, firstColumn = start, endColumn = column))
                start = null
            }
        }
        if (start != null) {
            runs.add(PlotRun(row = row, firstColumn = start, endColumn = cols))
        }
    }
    return runs
}
