package dev.kosuke.mantissa.accessibility

import android.content.res.Resources
import dev.kosuke.mantissa.R
import dev.kosuke.mantissa.core.PlotPoint
import dev.kosuke.mantissa.ui.graph.GraphModel
import java.util.Locale
import kotlin.math.abs

/**
 * Spoken graph summaries for TalkBack using localized string resources, describing curve/relation
 * counts, viewport range, scatter data point counts, and up to 8 notable points.
 */
object GraphAccessibility {
    private const val MAX_MARKED_POINTS = 8

    fun spokenSummary(model: GraphModel, resources: Resources): String =
        spokenSummary(model, AndroidSpeechResources(resources))

    fun spokenSummary(model: GraphModel, resources: SpeechResources): String {
        val curves = model.functions.size + model.content.relations.size
        val sentences = ArrayList<String>()

        sentences.add(
            if (curves == 1) {
                resources.get(R.string.graph_summary_one_curve)
            } else {
                resources.get(R.string.graph_summary_many_curves, curves)
            },
        )

        val viewport = model.viewport
        val xMin = formatNumber(viewport.xMin)
        val xMax = formatNumber(viewport.xMax)
        val yMin = formatNumber(viewport.yMin)
        val yMax = formatNumber(viewport.yMax)
        sentences.add(resources.get(R.string.graph_summary_range, xMin, xMax, yMin, yMax))

        val dataCount = model.content.points.size
        if (dataCount > 0) {
            sentences.add(
                if (dataCount == 1) {
                    resources.get(R.string.graph_summary_one_data_point)
                } else {
                    resources.get(R.string.graph_summary_many_data_points, dataCount)
                },
            )
        }

        // `points` reaches beyond the window, for panning; what is said is what is on screen.
        val shown = model.points.filter {
            it.x in viewport.xMin..viewport.xMax && it.y in viewport.yMin..viewport.yMax
        }
        for (marked in shown.take(MAX_MARKED_POINTS)) {
            val coords = formatPoint(marked.x, marked.y, resources)
            val sentenceId = when (marked.kind) {
                PlotPoint.Kind.Root -> R.string.graph_summary_root_at
                PlotPoint.Kind.XIntercept -> R.string.graph_summary_x_intercept_at
                PlotPoint.Kind.YIntercept -> R.string.graph_summary_y_intercept_at
                PlotPoint.Kind.Minimum -> R.string.graph_summary_minimum_at
                PlotPoint.Kind.Maximum -> R.string.graph_summary_maximum_at
                PlotPoint.Kind.Intersection -> R.string.graph_summary_intersection_at
            }
            sentences.add(resources.get(sentenceId, coords))
        }

        return sentences.joinToString(" ")
    }

    private fun formatPoint(x: Double, y: Double, resources: SpeechResources): String {
        val sx = formatNumber(x)
        val sy = formatNumber(y)
        return resources.get(R.string.graph_summary_point_coords, sx, sy)
    }

    /** Formats like C/Swift `%.4g` with trailing fractional zeros trimmed and `-0` normalized to `0`. */
    private fun formatNumber(value: Double): String {
        if (!value.isFinite()) return value.toString()
        // A root found numerically may be a hair off zero; the marker label on screen says 0 too.
        if (abs(value) < 1e-12) return "0"
        val raw = String.format(Locale.US, "%.4g", value)
        val expIndex = raw.indexOf('e').takeIf { it >= 0 } ?: raw.indexOf('E')
        val formatted = if (expIndex >= 0) {
            val mantissa = stripTrailingZeros(raw.substring(0, expIndex))
            mantissa + raw.substring(expIndex)
        } else {
            stripTrailingZeros(raw)
        }
        return if (formatted == "-0") "0" else formatted
    }

    private fun stripTrailingZeros(text: String): String {
        if (!text.contains('.')) return text
        var end = text.length
        while (end > 0 && text[end - 1] == '0') {
            end--
        }
        if (end > 0 && text[end - 1] == '.') {
            end--
        }
        val stripped = text.substring(0, end)
        return if (stripped.isEmpty() || stripped == "-") "0" else stripped
    }
}
