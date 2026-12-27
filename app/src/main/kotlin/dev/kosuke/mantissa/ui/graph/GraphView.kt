package dev.kosuke.mantissa.ui.graph

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.kosuke.mantissa.R
import dev.kosuke.mantissa.core.PlotAnalysis
import dev.kosuke.mantissa.core.PlotContent
import dev.kosuke.mantissa.core.PlotPoint
import dev.kosuke.mantissa.core.PlotRelation
import dev.kosuke.mantissa.core.PlotSampler
import dev.kosuke.mantissa.core.PlotViewport
import dev.kosuke.mantissa.core.contourLines
import dev.kosuke.mantissa.core.region
import dev.kosuke.mantissa.ui.theme.LocalMantissaPalette
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.pow

/**
 * Immutable graph state: plotted content, current viewport, fitted default viewport,
 * discovered notable points (roots, intercepts, extrema, intersections), and selected/traced point.
 */
data class GraphModel(
    val content: PlotContent,
    val viewport: PlotViewport,
    val fittedViewport: PlotViewport,
    val points: List<PlotPoint>,
    val selectedPoint: PlotPoint? = null,
    val tracedPoint: Pair<Double, Double>? = null,
    val aspectSize: Pair<Double, Double>? = null,
) {
    val functions get() = content.functions

    fun panned(dx: Double, dy: Double): GraphModel {
        if (!dx.isFinite() || !dy.isFinite()) return this
        val next = viewport.panned(dx, dy)
        if (!isValidViewport(next)) return this
        val nextPoints = computePoints(content, next)
        val retainedSelected = selectedPoint?.takeIf { it in nextPoints }
        return copy(
            viewport = next,
            points = nextPoints,
            selectedPoint = retainedSelected,
            tracedPoint = null,
        )
    }

    fun panByFraction(fx: Double, fy: Double): GraphModel {
        if (!fx.isFinite() || !fy.isFinite()) return this
        return panned(dx = fx * viewport.width, dy = fy * viewport.height)
    }

    fun zoomed(factor: Double, aboutX: Double, aboutY: Double): GraphModel {
        if (!(factor > 0.0 && factor.isFinite()) || !aboutX.isFinite() || !aboutY.isFinite()) return this
        val next = viewport.zoomed(factor, aboutX, aboutY)
        if (!isValidViewport(next)) return this
        val minSpanX = 1e-12 * maxOf(1.0, abs(aboutX))
        val minSpanY = 1e-12 * maxOf(1.0, abs(aboutY))
        if (next.width < minSpanX || next.height < minSpanY || next.width > 1e150 || next.height > 1e150) {
            return this
        }
        val nextPoints = computePoints(content, next)
        val retainedSelected = selectedPoint?.takeIf { it in nextPoints }
        return copy(
            viewport = next,
            points = nextPoints,
            selectedPoint = retainedSelected,
            tracedPoint = null,
        )
    }

    fun zoomAboutCenter(factor: Double): GraphModel {
        val cx = viewport.xMin + viewport.width * 0.5
        val cy = viewport.yMin + viewport.height * 0.5
        return zoomed(factor = factor, aboutX = cx, aboutY = cy)
    }

    fun resetView(): GraphModel {
        val nextPoints = computePoints(content, fittedViewport)
        return copy(
            viewport = fittedViewport,
            points = nextPoints,
            selectedPoint = null,
            tracedPoint = null,
        )
    }

    fun resized(width: Double, height: Double): GraphModel {
        if (!width.isFinite() || !height.isFinite() || width <= 0.0 || height <= 0.0) return this
        val newAspect = width to height
        if (aspectSize == newAspect) return this
        val isFirst = aspectSize == null
        return if (isFirst && content.relations.isNotEmpty()) {
            val nextViewport = viewport.matchingAspect(width, height)
            val nextFitted = fittedViewport.matchingAspect(width, height)
            val nextPoints = computePoints(content, nextViewport)
            copy(
                viewport = nextViewport,
                fittedViewport = nextFitted,
                points = nextPoints,
                aspectSize = newAspect,
            )
        } else {
            val nextFitted = if (content.relations.isNotEmpty()) {
                PlotViewport.fit(content).matchingAspect(width, height)
            } else {
                fittedViewport
            }
            // A window the user has not moved is fitted again, so that all of it is still seen.
            val nextViewport = if (viewport == fittedViewport) nextFitted else viewportAtSameScale(width, height)
            copy(
                viewport = nextViewport,
                fittedViewport = nextFitted,
                points = if (nextViewport == viewport) points else computePoints(content, nextViewport),
                aspectSize = newAspect,
            )
        }
    }

    /**
     * A window on curves in both unknowns has one scale for both axes. When the drawing changes size (the large graph,
     * rotation) a window the user has moved takes the new shape at that scale, so that a circle stays round.
     */
    private fun viewportAtSameScale(width: Double, height: Double): PlotViewport {
        val oldWidth = aspectSize?.first
        if (oldWidth == null || content.relations.isEmpty()) return viewport
        val perPoint = viewport.width / oldWidth
        val centreX = viewport.xMin + viewport.width * 0.5
        val centreY = viewport.yMin + viewport.height * 0.5
        val next = PlotViewport(
            xMin = centreX - perPoint * width * 0.5,
            xMax = centreX + perPoint * width * 0.5,
            yMin = centreY - perPoint * height * 0.5,
            yMax = centreY + perPoint * height * 0.5,
        )
        return if (isValidViewport(next)) next else viewport
    }

    fun selectingPoint(point: PlotPoint?): GraphModel = copy(selectedPoint = point, tracedPoint = null)

    /**
     * The point at [x] on the curve that passes nearest the height [nearY] (graph units). Nothing changes where no
     * function is defined.
     */
    fun tracing(x: Double, nearY: Double = 0.0): GraphModel {
        if (!x.isFinite() || !nearY.isFinite()) return this
        val y = functions.map { it.evaluate(x) }.filter { it.isFinite() }.minByOrNull { abs(it - nearY) } ?: return this
        return copy(selectedPoint = null, tracedPoint = x to y)
    }

    internal fun transformedViewportOnly(
        panDx: Double,
        panDy: Double,
        zoomFactor: Double,
        anchorFractionX: Double,
        anchorFractionY: Double,
    ): GraphModel {
        if (!isValidViewport(viewport)) return this
        var next = viewport
        if (panDx.isFinite() && panDy.isFinite() && (panDx != 0.0 || panDy != 0.0)) {
            val candidate = next.panned(panDx, panDy)
            if (isValidViewport(candidate)) {
                next = candidate
            }
        }
        if (zoomFactor != 1.0 && zoomFactor.isFinite() && zoomFactor > 0.0 &&
            anchorFractionX.isFinite() && anchorFractionY.isFinite()
        ) {
            val aboutX = next.xMin + anchorFractionX * next.width
            val aboutY = next.yMin + anchorFractionY * next.height
            if (aboutX.isFinite() && aboutY.isFinite()) {
                val candidate = next.zoomed(zoomFactor, aboutX, aboutY)
                val minSpanX = 1e-12 * maxOf(1.0, abs(aboutX))
                val minSpanY = 1e-12 * maxOf(1.0, abs(aboutY))
                if (isValidViewport(candidate) &&
                    candidate.width >= minSpanX &&
                    candidate.height >= minSpanY &&
                    candidate.width <= 1e150 &&
                    candidate.height <= 1e150
                ) {
                    next = candidate
                }
            }
        }
        return if (next == viewport) this else copy(viewport = next, tracedPoint = null)
    }

    internal fun refreshingPoints(): GraphModel {
        val nextPoints = computePoints(content, viewport)
        val retainedSelected = selectedPoint?.takeIf { it in nextPoints }
        return copy(points = nextPoints, selectedPoint = retainedSelected)
    }

    companion object {
        fun create(content: PlotContent, aspectSize: Pair<Double, Double>? = null): GraphModel {
            val validAspect = aspectSize?.takeIf {
                it.first.isFinite() && it.second.isFinite() && it.first > 0.0 && it.second > 0.0
            }
            var fitted = PlotViewport.fit(content)
            if (validAspect != null && content.relations.isNotEmpty()) {
                fitted = fitted.matchingAspect(validAspect.first, validAspect.second)
            }
            val points = computePoints(content, fitted)
            return GraphModel(
                content = content,
                viewport = fitted,
                fittedViewport = fitted,
                points = points,
                aspectSize = validAspect,
            )
        }

        internal fun isValidViewport(v: PlotViewport): Boolean =
            v.xMin.isFinite() &&
                v.xMax.isFinite() &&
                v.yMin.isFinite() &&
                v.yMax.isFinite() &&
                v.width.isFinite() &&
                v.height.isFinite() &&
                v.width > 0.0 &&
                v.height > 0.0

        private fun computePoints(content: PlotContent, viewport: PlotViewport): List<PlotPoint> {
            if (!isValidViewport(viewport)) return emptyList()
            val margin = viewport.width * 0.5
            if (!margin.isFinite()) return emptyList()
            val from = viewport.xMin - margin
            val to = viewport.xMax + margin
            if (!from.isFinite() || !to.isFinite() || from > to) return emptyList()
            val found = ArrayList<PlotPoint>()
            found.addAll(PlotAnalysis.points(content.functions, from = from, to = to))
            if (content.relations.isNotEmpty()) {
                val range = maxOf(
                    abs(from),
                    abs(to),
                    abs(viewport.yMin) + viewport.height,
                    abs(viewport.yMax) + viewport.height,
                )
                if (range.isFinite()) {
                    content.relations.forEachIndexed { index, relation ->
                        if (!relation.isRegion) {
                            found.addAll(
                                PlotAnalysis.intercepts(
                                    relation = relation,
                                    index = content.functions.size + index,
                                    within = range,
                                ),
                            )
                        }
                    }
                }
                found.addAll(
                    PlotAnalysis.crossings(
                        functions = content.functions,
                        relations = content.relations,
                        from = from,
                        to = to,
                    ),
                )
            }
            return found.sortedWith { a, b -> java.lang.Double.compare(a.x, b.x) }
        }
    }
}

/**
 * Interactive Compose Canvas graph view supporting pan, pinch-zoom, multi-curve color+dash
 * differentiation, marching-squares contours, shaded inequality runs, scatter data points,
 * and tappable notable point callouts.
 */
@Composable
fun GraphView(
    model: GraphModel,
    onModelChange: (GraphModel) -> Unit,
    modifier: Modifier = Modifier,
    isFullscreen: Boolean = false,
    spokenSummary: String? = null,
    onExpand: (() -> Unit)? = null,
    onCloseFullscreen: (() -> Unit)? = null,
) {
    val palette = LocalMantissaPalette.current
    val textMeasurer = rememberTextMeasurer()
    val currentModel by rememberUpdatedState(model)
    val currentOnModelChange by rememberUpdatedState(onModelChange)
    val gestureTracker = remember {
        object {
            var needsPointRefresh = false
        }
    }

    val pointKindLabels = mapOf(
        PlotPoint.Kind.Root to stringResource(R.string.graph_point_root),
        PlotPoint.Kind.XIntercept to stringResource(R.string.graph_point_x_intercept),
        PlotPoint.Kind.YIntercept to stringResource(R.string.graph_point_y_intercept),
        PlotPoint.Kind.Minimum to stringResource(R.string.graph_point_minimum),
        PlotPoint.Kind.Maximum to stringResource(R.string.graph_point_maximum),
        PlotPoint.Kind.Intersection to stringResource(R.string.graph_point_intersection),
    )

    val defaultGraphLabel = stringResource(R.string.graph_label)
    val zoomInLabel = stringResource(R.string.graph_action_zoom_in)
    val zoomOutLabel = stringResource(R.string.graph_action_zoom_out)
    val panLeftLabel = stringResource(R.string.graph_action_pan_left)
    val panRightLabel = stringResource(R.string.graph_action_pan_right)
    val panUpLabel = stringResource(R.string.graph_action_pan_up)
    val panDownLabel = stringResource(R.string.graph_action_pan_down)
    val resetLabel = stringResource(R.string.action_reset_view)
    val expandLabel = stringResource(R.string.action_expand_graph)
    val closeLabel = stringResource(R.string.action_close_graph)
    // The expand or close button and the reset button.
    val buttonCount = if (if (isFullscreen) onCloseFullscreen != null else onExpand != null) 2 else 1
    // Holding traces a curve y = f(x); a graph without one leaves the drag to panning.
    val hasTraceableCurve = model.functions.isNotEmpty()

    val shape = RoundedCornerShape(14.dp)
    val haptics = LocalHapticFeedback.current
    Box(
        modifier = modifier
            .clip(shape)
            .background(palette.answerCard)
            .border(width = 1.dp, color = palette.divider, shape = shape),
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .semantics {
                    contentDescription = spokenSummary ?: defaultGraphLabel
                    customActions = listOf(
                        CustomAccessibilityAction(zoomInLabel) {
                            currentOnModelChange(currentModel.zoomAboutCenter(1.5))
                            true
                        },
                        CustomAccessibilityAction(zoomOutLabel) {
                            currentOnModelChange(currentModel.zoomAboutCenter(1.0 / 1.5))
                            true
                        },
                        CustomAccessibilityAction(panLeftLabel) {
                            currentOnModelChange(currentModel.panByFraction(-0.25, 0.0))
                            true
                        },
                        CustomAccessibilityAction(panRightLabel) {
                            currentOnModelChange(currentModel.panByFraction(0.25, 0.0))
                            true
                        },
                        CustomAccessibilityAction(panUpLabel) {
                            currentOnModelChange(currentModel.panByFraction(0.0, 0.25))
                            true
                        },
                        CustomAccessibilityAction(panDownLabel) {
                            currentOnModelChange(currentModel.panByFraction(0.0, -0.25))
                            true
                        },
                    )
                }
                .onSizeChanged { intSize ->
                    if (intSize.width > 0 && intSize.height > 0) {
                        val next = currentModel.resized(intSize.width.toDouble(), intSize.height.toDouble())
                        if (next !== currentModel && next != currentModel) {
                            currentOnModelChange(next)
                        }
                    }
                }
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Final)
                            if (gestureTracker.needsPointRefresh && event.changes.none { it.pressed }) {
                                gestureTracker.needsPointRefresh = false
                                val refreshed = currentModel.refreshingPoints()
                                if (refreshed != currentModel) {
                                    currentOnModelChange(refreshed)
                                }
                            }
                        }
                    }
                }
                .pointerInput(Unit) {
                    detectTransformGestures { centroid, pan, zoom, _ ->
                        val m = currentModel
                        val w = size.width.toDouble()
                        val h = size.height.toDouble()
                        if (w <= 0.0 || h <= 0.0 || !GraphModel.isValidViewport(m.viewport)) {
                            return@detectTransformGestures
                        }
                        val dx = -pan.x.toDouble() / w * m.viewport.width
                        val dy = pan.y.toDouble() / h * m.viewport.height
                        val anchorFx = centroid.x.toDouble() / w
                        val anchorFy = (h - centroid.y.toDouble()) / h
                        val next = m.transformedViewportOnly(
                            panDx = dx,
                            panDy = dy,
                            zoomFactor = zoom.toDouble(),
                            anchorFractionX = anchorFx,
                            anchorFractionY = anchorFy,
                        )
                        if (next != m) {
                            gestureTracker.needsPointRefresh = true
                            currentOnModelChange(next)
                        }
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures { tapOffset ->
                        val m = currentModel
                        val w = size.width.toDouble()
                        val h = size.height.toDouble()
                        val v = m.viewport
                        if (w <= 0.0 || h <= 0.0 || !GraphModel.isValidViewport(v)) {
                            return@detectTapGestures
                        }
                        val reachPx = 28.dp.toPx()
                        var nearest: PlotPoint? = null
                        var bestDist = reachPx
                        for (pt in m.points) {
                            if (!pt.x.isFinite() || !pt.y.isFinite()) continue
                            val sx = ((pt.x - v.xMin) / v.width * w).toFloat()
                            val sy = (h - (pt.y - v.yMin) / v.height * h).toFloat()
                            val dist = hypot(sx - tapOffset.x, sy - tapOffset.y)
                            if (dist < bestDist) {
                                bestDist = dist
                                nearest = pt
                            }
                        }
                        if (nearest != null) {
                            currentOnModelChange(m.selectingPoint(nearest))
                            return@detectTapGestures
                        }

                        val gx = v.xMin + (tapOffset.x.toDouble() / w) * v.width
                        val gy = v.yMin + ((h - tapOffset.y.toDouble()) / h) * v.height
                        val traced = m.tracing(gx, gy)
                        val onCurve = traced.tracedPoint?.let { (_, y) ->
                            abs((h - (y - v.yMin) / v.height * h).toFloat() - tapOffset.y) < 40.dp.toPx()
                        } == true
                        if (traced !== m && onCurve) {
                            currentOnModelChange(traced)
                            return@detectTapGestures
                        }
                        if (m.selectedPoint != null || m.tracedPoint != null) {
                            currentOnModelChange(m.copy(selectedPoint = null, tracedPoint = null))
                        }
                    }
                }
                .pointerInput(hasTraceableCurve) {
                    // Hold, then drag: the point follows the finger along the curve and stays when the finger lifts.
                    // Last in the chain, so that it sees the events first and the drag does not also pan.
                    fun traceAt(position: Offset) {
                        val m = currentModel
                        val v = m.viewport
                        if (size.width <= 0 || size.height <= 0 || !GraphModel.isValidViewport(v)) return
                        val gx = v.xMin + position.x.toDouble() / size.width * v.width
                        val gy = v.yMin + (size.height - position.y.toDouble()) / size.height * v.height
                        val next = m.tracing(gx, gy)
                        if (next != m) currentOnModelChange(next)
                    }
                    if (!hasTraceableCurve) return@pointerInput
                    detectDragGesturesAfterLongPress(
                        onDragStart = { position ->
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            traceAt(position)
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            traceAt(change.position)
                        },
                    )
                },
        ) {
            val v = model.viewport
            if (!GraphModel.isValidViewport(v) || size.width <= 1f || size.height <= 1f) {
                return@Canvas
            }

            fun toScreen(x: Double, y: Double): Offset = Offset(
                x = ((x - v.xMin) / v.width * size.width.toDouble()).toFloat(),
                y = (size.height.toDouble() - (y - v.yMin) / v.height * size.height.toDouble()).toFloat(),
            )

            drawGridAndAxes(
                viewport = v,
                toScreen = ::toScreen,
                textMeasurer = textMeasurer,
                gridColor = palette.graphGrid,
                axisColor = palette.graphAxis,
                labelColor = palette.supportingText,
            )

            val curveColors = palette.curveColors.ifEmpty { listOf(palette.accent) }
            val cellPx = 4.dp.toPx()
            val columns = ceil(size.width / cellPx).toInt().coerceIn(1, 256)
            val rows = ceil(size.height / cellPx).toInt().coerceIn(1, 256)
            val firstRelationColorIndex = model.functions.size

            // Shaded inequality regions
            model.content.relations.forEachIndexed { index, relation ->
                if (relation.isRegion) {
                    val color = curveColors[(firstRelationColorIndex + index) % curveColors.size]
                    drawRelationRegion(
                        relation = relation,
                        viewport = v,
                        columns = columns,
                        rows = rows,
                        color = color,
                    )
                }
            }

            // Explicit functions with distinct color + dash pattern (solid, dashed, dotted, dash-dot)
            val dashPatterns = listOf<PathEffect?>(
                null,
                PathEffect.dashPathEffect(floatArrayOf(9.dp.toPx(), 6.dp.toPx()), 0f),
                PathEffect.dashPathEffect(floatArrayOf(1.dp.toPx(), 6.dp.toPx()), 0f),
                PathEffect.dashPathEffect(
                    floatArrayOf(10.dp.toPx(), 5.dp.toPx(), 1.dp.toPx(), 5.dp.toPx()),
                    0f,
                ),
            )
            val strokeWidth = 2.5.dp.toPx()
            val sampleCount = size.width.toInt().coerceIn(2, 2000)
            model.functions.forEachIndexed { index, function ->
                val color = curveColors[index % curveColors.size]
                val dash = dashPatterns[index % dashPatterns.size]
                val path = Path()
                for (segment in PlotSampler.segments(function, v, sampleCount)) {
                    var started = false
                    for (sample in segment) {
                        val pt = toScreen(sample.x, sample.y)
                        if (!pt.x.isFinite() || !pt.y.isFinite()) {
                            started = false
                            continue
                        }
                        if (!started) {
                            path.moveTo(pt.x, pt.y)
                            started = true
                        } else {
                            path.lineTo(pt.x, pt.y)
                        }
                    }
                }
                drawPath(
                    path = path,
                    color = color,
                    style = Stroke(
                        width = strokeWidth,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                        pathEffect = dash,
                    ),
                )
            }

            // Relation contours (solid for <=/>=/=, dashed for </>)
            val openBoundaryDash = PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 5.dp.toPx()), 0f)
            model.content.relations.forEachIndexed { index, relation ->
                val color = curveColors[(firstRelationColorIndex + index) % curveColors.size]
                val path = Path()
                for (polyline in PlotSampler.contourLines(relation, v, columns, rows)) {
                    var started = false
                    for (sample in polyline) {
                        val pt = toScreen(sample.x, sample.y)
                        if (!pt.x.isFinite() || !pt.y.isFinite()) {
                            started = false
                            continue
                        }
                        if (!started) {
                            path.moveTo(pt.x, pt.y)
                            started = true
                        } else {
                            path.lineTo(pt.x, pt.y)
                        }
                    }
                }
                drawPath(
                    path = path,
                    color = color,
                    style = Stroke(
                        width = strokeWidth,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                        pathEffect = if (relation.includesBoundary) null else openBoundaryDash,
                    ),
                )
            }

            // Scatter data points
            val dotRadius = 5.dp.toPx()
            val dotMargin = 8.dp.toPx()
            for (datum in model.content.points) {
                if (!datum.x.isFinite() || !datum.y.isFinite()) continue
                val spot = toScreen(datum.x, datum.y)
                if (spot.x <= -dotMargin || spot.x >= size.width + dotMargin ||
                    spot.y <= -dotMargin || spot.y >= size.height + dotMargin
                ) {
                    continue
                }
                drawCircle(
                    color = palette.primaryText.copy(alpha = 0.8f),
                    radius = dotRadius,
                    center = spot,
                )
                drawCircle(
                    color = palette.answerCard,
                    radius = dotRadius,
                    center = spot,
                    style = Stroke(width = 1.5.dp.toPx()),
                )
            }

            // Notable point markers
            val pointMargin = 10.dp.toPx()
            for (pt in model.points) {
                if (!pt.x.isFinite() || !pt.y.isFinite()) continue
                if (pt.x < v.xMin || pt.x > v.xMax) continue
                val center = toScreen(pt.x, pt.y)
                if (center.y <= -pointMargin || center.y >= size.height + pointMargin) continue
                val isSelected = pt == model.selectedPoint
                val color = curveColors[pt.functionIndex % curveColors.size]
                val radius = if (isSelected) 7.dp.toPx() else 4.5.dp.toPx()
                drawCircle(color = palette.answerCard, radius = radius, center = center)
                drawCircle(
                    color = color,
                    radius = radius,
                    center = center,
                    style = Stroke(width = if (isSelected) 3.dp.toPx() else 2.dp.toPx()),
                )
            }

            // Selected point callout chip
            model.selectedPoint?.let { selected ->
                if (selected.x.isFinite() && selected.y.isFinite()) {
                    val anchor = toScreen(selected.x, selected.y)
                    val labelName = pointKindLabels[selected.kind] ?: ""
                    val text = "$labelName (${formatGraphNumber(selected.x)}, ${formatGraphNumber(selected.y)})"
                    drawCalloutChip(
                        anchor = anchor,
                        buttonCount = buttonCount,
                        text = text,
                        anchorOffsetPx = 14.dp.toPx(),
                        textMeasurer = textMeasurer,
                        backgroundColor = palette.answerCard,
                        borderColor = palette.divider,
                        textColor = palette.primaryText,
                    )
                }
            }

            // Traced point guide line + dot + callout chip
            model.tracedPoint?.let { (tx, ty) ->
                if (tx.isFinite() && ty.isFinite()) {
                    var bestCurveIndex = 0
                    var bestDelta = Double.POSITIVE_INFINITY
                    model.functions.forEachIndexed { idx, fn ->
                        val fy = fn.evaluate(tx)
                        if (fy.isFinite()) {
                            val d = abs(fy - ty)
                            if (d < bestDelta) {
                                bestDelta = d
                                bestCurveIndex = idx
                            }
                        }
                    }
                    val color = curveColors[bestCurveIndex % curveColors.size]
                    val spot = toScreen(tx, ty)
                    drawLine(
                        color = color.copy(alpha = 0.5f),
                        start = Offset(spot.x, 0f),
                        end = Offset(spot.x, size.height),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()), 0f),
                    )
                    val traceRadius = 6.dp.toPx()
                    drawCircle(color = color, radius = traceRadius, center = spot)
                    drawCircle(
                        color = palette.answerCard,
                        radius = traceRadius,
                        center = spot,
                        style = Stroke(width = 2.dp.toPx()),
                    )
                    drawCalloutChip(
                        anchor = spot,
                        buttonCount = buttonCount,
                        text = "(${formatGraphNumber(tx)}, ${formatGraphNumber(ty)})",
                        anchorOffsetPx = 20.dp.toPx(),
                        textMeasurer = textMeasurer,
                        backgroundColor = palette.answerCard,
                        borderColor = color.copy(alpha = 0.6f),
                        textColor = palette.primaryText,
                    )
                }
            }
        }

        // Top-right overlay buttons with >= 48dp touch targets
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (!isFullscreen && onExpand != null) {
                GraphOverlayButton(
                    contentDescription = expandLabel,
                    onClick = onExpand,
                ) { iconColor ->
                    DrawExpandIcon(iconColor)
                }
            } else if (isFullscreen && onCloseFullscreen != null) {
                GraphOverlayButton(
                    contentDescription = closeLabel,
                    onClick = onCloseFullscreen,
                ) { iconColor ->
                    DrawCloseIcon(iconColor)
                }
            }
            GraphOverlayButton(
                contentDescription = resetLabel,
                onClick = { currentOnModelChange(currentModel.resetView()) },
            ) { iconColor ->
                DrawResetIcon(iconColor)
            }
        }
    }
}

@Composable
private fun GraphOverlayButton(
    contentDescription: String,
    onClick: () -> Unit,
    icon: DrawScope.(Color) -> Unit,
) {
    val palette = LocalMantissaPalette.current
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(48.dp)
            .semantics { this.contentDescription = contentDescription },
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(palette.answerCard.copy(alpha = 0.9f))
                .border(1.dp, palette.divider, CircleShape),
        ) {
            Canvas(modifier = Modifier.size(16.dp)) {
                icon(palette.primaryText)
            }
        }
    }
}

private fun DrawScope.DrawResetIcon(color: Color) {
    val stroke = 1.8.dp.toPx()
    val pad = size.minDimension * 0.14f
    val arcSize = size.minDimension - pad * 2f
    drawArc(
        color = color,
        startAngle = -55f,
        sweepAngle = -275f,
        useCenter = false,
        topLeft = Offset(pad, pad),
        size = Size(arcSize, arcSize),
        style = Stroke(width = stroke, cap = StrokeCap.Round),
    )
    val tipX = size.width * 0.30f
    val tipY = size.height * 0.24f
    val arrow = size.minDimension * 0.22f
    val path = Path().apply {
        moveTo(tipX - arrow * 0.2f, tipY - arrow * 0.9f)
        lineTo(tipX, tipY)
        lineTo(tipX + arrow * 0.95f, tipY + arrow * 0.1f)
    }
    drawPath(
        path = path,
        color = color,
        style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
    )
}

private fun DrawScope.DrawExpandIcon(color: Color) {
    val stroke = 1.8.dp.toPx()
    val lo = size.minDimension * 0.15f
    val hi = size.minDimension * 0.85f
    val leg = size.minDimension * 0.30f
    val path = Path().apply {
        // Top-right corner
        moveTo(hi - leg, lo)
        lineTo(hi, lo)
        lineTo(hi, lo + leg)
        moveTo(hi, lo)
        lineTo(size.width * 0.56f, size.height * 0.44f)
        // Bottom-left corner
        moveTo(lo + leg, hi)
        lineTo(lo, hi)
        lineTo(lo, hi - leg)
        moveTo(lo, hi)
        lineTo(size.width * 0.44f, size.height * 0.56f)
    }
    drawPath(
        path = path,
        color = color,
        style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
    )
}

private fun DrawScope.DrawCloseIcon(color: Color) {
    val stroke = 1.8.dp.toPx()
    val lo = size.minDimension * 0.20f
    val hi = size.minDimension * 0.80f
    drawLine(color = color, start = Offset(lo, lo), end = Offset(hi, hi), strokeWidth = stroke, cap = StrokeCap.Round)
    drawLine(color = color, start = Offset(hi, lo), end = Offset(lo, hi), strokeWidth = stroke, cap = StrokeCap.Round)
}

private fun DrawScope.drawRelationRegion(
    relation: PlotRelation,
    viewport: PlotViewport,
    columns: Int,
    rows: Int,
    color: Color,
) {
    val cellW = size.width / columns.toFloat()
    val cellH = size.height / rows.toFloat()
    val path = Path()
    for (run in PlotSampler.region(relation, viewport, columns, rows)) {
        val left = run.firstColumn * cellW
        val top = size.height - (run.row + 1) * cellH
        val width = (run.endColumn - run.firstColumn) * cellW
        path.addRect(Rect(left = left, top = top, right = left + width, bottom = top + cellH + 0.5f))
    }
    drawPath(path = path, color = color.copy(alpha = 0.2f))
}

private fun DrawScope.drawGridAndAxes(
    viewport: PlotViewport,
    toScreen: (Double, Double) -> Offset,
    textMeasurer: TextMeasurer,
    gridColor: Color,
    axisColor: Color,
    labelColor: Color,
) {
    val gridWidth = 1.dp.toPx()
    val axisWidth = 1.5.dp.toPx()
    val labelStyle = TextStyle(
        color = labelColor,
        fontSize = 11.sp,
        fontWeight = FontWeight.Normal,
    )
    val origin = toScreen(0.0, 0.0)
    val edgeMarginX = 20.dp.toPx()
    val edgeMarginY = 12.dp.toPx()

    val xStep = niceTickStep(viewport.width)
    if (xStep > 0.0 && xStep.isFinite()) {
        val startIdx = ceil(viewport.xMin / xStep)
        for (i in 0..64) {
            val x = (startIdx + i) * xStep
            if (x > viewport.xMax + xStep * 1e-9) break
            val point = toScreen(x, 0.0)
            if (!point.x.isFinite()) continue
            val isAxis = abs(x) < xStep * 1e-9
            drawLine(
                color = if (isAxis) axisColor else gridColor,
                start = Offset(point.x, 0f),
                end = Offset(point.x, size.height),
                strokeWidth = if (isAxis) axisWidth else gridWidth,
            )
            if (!isAxis && point.x > edgeMarginX && point.x < size.width - edgeMarginX) {
                val measured = textMeasurer.measure(
                    text = formatGraphNumber(x, step = xStep),
                    style = labelStyle,
                    maxLines = 1,
                    softWrap = false,
                )
                val labelTop = (origin.y + 6.dp.toPx())
                    .coerceIn(4.dp.toPx(), (size.height - measured.size.height - 4.dp.toPx()).coerceAtLeast(4.dp.toPx()))
                val labelLeft = (point.x - measured.size.width * 0.5f)
                    .coerceIn(2.dp.toPx(), (size.width - measured.size.width - 2.dp.toPx()).coerceAtLeast(2.dp.toPx()))
                drawText(
                    textLayoutResult = measured,
                    topLeft = Offset(labelLeft, labelTop),
                )
            }
        }
    }

    val yStep = niceTickStep(viewport.height)
    if (yStep > 0.0 && yStep.isFinite()) {
        val startIdx = ceil(viewport.yMin / yStep)
        for (i in 0..64) {
            val y = (startIdx + i) * yStep
            if (y > viewport.yMax + yStep * 1e-9) break
            val point = toScreen(0.0, y)
            if (!point.y.isFinite()) continue
            val isAxis = abs(y) < yStep * 1e-9
            drawLine(
                color = if (isAxis) axisColor else gridColor,
                start = Offset(0f, point.y),
                end = Offset(size.width, point.y),
                strokeWidth = if (isAxis) axisWidth else gridWidth,
            )
            if (!isAxis && point.y > edgeMarginY && point.y < size.height - edgeMarginY) {
                val measured = textMeasurer.measure(
                    text = formatGraphNumber(y, step = yStep),
                    style = labelStyle,
                    maxLines = 1,
                    softWrap = false,
                )
                val maxLeft = (size.width - measured.size.width - 4.dp.toPx()).coerceAtLeast(4.dp.toPx())
                val minLeft = 4.dp.toPx()
                val desiredLeft = origin.x - 8.dp.toPx() - measured.size.width
                val labelLeft = desiredLeft.coerceIn(minLeft, maxLeft)
                val labelTop = (point.y - measured.size.height * 0.5f)
                    .coerceIn(2.dp.toPx(), (size.height - measured.size.height - 2.dp.toPx()).coerceAtLeast(2.dp.toPx()))
                drawText(
                    textLayoutResult = measured,
                    topLeft = Offset(labelLeft, labelTop),
                )
            }
        }
    }
}

/**
 * Draws the label of the point at [anchor]: above it, or below it when above there is no room or the [buttonCount]
 * buttons in the top right corner would lie over it.
 */
private fun DrawScope.drawCalloutChip(
    anchor: Offset,
    buttonCount: Int,
    text: String,
    anchorOffsetPx: Float,
    textMeasurer: TextMeasurer,
    backgroundColor: Color,
    borderColor: Color,
    textColor: Color,
) {
    val style = TextStyle(
        color = textColor,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
    )
    val measured = textMeasurer.measure(
        text = text,
        style = style,
        maxLines = 1,
        softWrap = false,
    )
    val hPad = 8.dp.toPx()
    val vPad = 5.dp.toPx()
    val boxW = measured.size.width + hPad * 2f
    val boxH = measured.size.height + vPad * 2f
    val margin = 4.dp.toPx()
    val originX = (anchor.x - boxW * 0.5f).coerceIn(margin, (size.width - boxW - margin).coerceAtLeast(margin))
    // A button is 48 dp to the touch with a circle of 34 dp in it, 2 dp between two and 4 dp round them.
    val buttonsBottom = 46.dp.toPx()
    val buttonsStart = size.width - (4.dp + 48.dp * buttonCount + 2.dp * (buttonCount - 1)).toPx()
    var originY = anchor.y - boxH - anchorOffsetPx
    if (originY < margin || (originY < buttonsBottom && originX + boxW > buttonsStart)) {
        originY = anchor.y + anchorOffsetPx
        if (originX + boxW > buttonsStart) originY = originY.coerceAtLeast(buttonsBottom)
    }
    originY = originY.coerceIn(margin, (size.height - boxH - margin).coerceAtLeast(margin))
    val corner = CornerRadius(8.dp.toPx(), 8.dp.toPx())
    drawRoundRect(
        color = backgroundColor,
        topLeft = Offset(originX, originY),
        size = Size(boxW, boxH),
        cornerRadius = corner,
    )
    drawRoundRect(
        color = borderColor,
        topLeft = Offset(originX, originY),
        size = Size(boxW, boxH),
        cornerRadius = corner,
        style = Stroke(width = 1.dp.toPx()),
    )
    drawText(
        textLayoutResult = measured,
        topLeft = Offset(originX + hPad, originY + vPad),
    )
}

private fun niceTickStep(range: Double): Double {
    if (!range.isFinite() || range <= 0.0) return 1.0
    val rough = range / 6.0
    if (!rough.isFinite() || rough <= 0.0) return 1.0
    val power = 10.0.pow(floor(log10(rough)))
    if (!power.isFinite() || power <= 0.0) return 1.0
    val fraction = rough / power
    val nice = when {
        fraction < 1.5 -> 1.0
        fraction < 3.5 -> 2.0
        fraction < 7.5 -> 5.0
        else -> 10.0
    }
    return nice * power
}

private fun formatGraphNumber(value: Double, step: Double? = null): String {
    if (!value.isFinite()) return ""
    val scale = maxOf(1.0, abs(step ?: 1.0))
    if (abs(value) < 1e-12 * scale) return "0"
    var raw = String.format(Locale.US, "%.5g", value)
    val expIndex = raw.indexOf('e').takeIf { it >= 0 } ?: raw.indexOf('E')
    if (expIndex >= 0) {
        val mantissa = stripTrailingZeros(raw.substring(0, expIndex))
        val expInt = raw.substring(expIndex + 1).toIntOrNull()
        raw = if (expInt != null) {
            "${mantissa}×10^$expInt"
        } else {
            mantissa + raw.substring(expIndex)
        }
    } else {
        raw = stripTrailingZeros(raw)
    }
    return raw.replace('-', '−')
}

private fun stripTrailingZeros(number: String): String {
    if (!number.contains('.')) return number
    var end = number.length
    while (end > 0 && number[end - 1] == '0') {
        end--
    }
    if (end > 0 && number[end - 1] == '.') {
        end--
    }
    val stripped = number.substring(0, end)
    return if (stripped == "-0" || stripped.isEmpty()) "0" else stripped
}
