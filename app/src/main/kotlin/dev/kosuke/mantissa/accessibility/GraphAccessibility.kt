package dev.kosuke.mantissa.accessibility

import dev.kosuke.mantissa.core.PlotPoint
import dev.kosuke.mantissa.ui.graph.GraphModel
import java.util.Locale

/**
 * Spoken graph summaries for TalkBack in English and Japanese, describing curve/relation counts,
 * viewport range, scatter data point counts, and up to 8 notable points.
 */
object GraphAccessibility {
    private const val MAX_MARKED_POINTS = 8

    fun spokenSummary(model: GraphModel, locale: Locale = Locale.getDefault()): String {
        val ja = locale.language == Locale.JAPANESE.language
        val curves = model.functions.size + model.content.relations.size
        val sentences = ArrayList<String>()

        sentences.add(
            if (curves == 1) {
                if (ja) "曲線が 1 本のグラフ．" else "Graph with one curve."
            } else {
                if (ja) "曲線が $curves 本のグラフ．" else "Graph with $curves curves."
            },
        )

        val viewport = model.viewport
        val xMin = formatNumber(viewport.xMin)
        val xMax = formatNumber(viewport.xMax)
        val yMin = formatNumber(viewport.yMin)
        val yMax = formatNumber(viewport.yMax)
        sentences.add(
            if (ja) {
                "x は $xMin から $xMax，y は $yMin から $yMax を表示しています．"
            } else {
                "The graph shows x from $xMin to $xMax and y from $yMin to $yMax."
            },
        )

        val dataCount = model.content.points.size
        if (dataCount > 0) {
            sentences.add(
                if (dataCount == 1) {
                    if (ja) "データ点が 1 個あります．" else "It shows one data point."
                } else {
                    if (ja) "データ点が $dataCount 個あります．" else "It shows $dataCount data points."
                },
            )
        }

        for (marked in model.points.take(MAX_MARKED_POINTS)) {
            val coords = formatPoint(marked.x, marked.y, ja)
            val sentence = when (marked.kind) {
                PlotPoint.Kind.Root -> if (ja) "零点は $coords．" else "Root at $coords."
                PlotPoint.Kind.XIntercept -> if (ja) "x 切片は $coords．" else "x-intercept at $coords."
                PlotPoint.Kind.YIntercept -> if (ja) "y 切片は $coords．" else "y-intercept at $coords."
                PlotPoint.Kind.Minimum -> if (ja) "極小は $coords．" else "Minimum at $coords."
                PlotPoint.Kind.Maximum -> if (ja) "極大は $coords．" else "Maximum at $coords."
                PlotPoint.Kind.Intersection -> if (ja) "交点は $coords．" else "Intersection at $coords."
            }
            sentences.add(sentence)
        }

        return sentences.joinToString(" ")
    }

    private fun formatPoint(x: Double, y: Double, ja: Boolean): String {
        val sx = formatNumber(x)
        val sy = formatNumber(y)
        return if (ja) "($sx，$sy)" else "($sx, $sy)"
    }

    /** Formats like C/Swift `%.4g` with trailing fractional zeros trimmed and `-0` normalized to `0`. */
    private fun formatNumber(value: Double): String {
        if (!value.isFinite()) return value.toString()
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
