package dev.kosuke.mantissa.ui.math

import dev.kosuke.mantissa.core.MathNode
import kotlin.math.roundToInt

/** Most digits drawn as one text. */
internal const val DIGIT_GROUP = 64

/** An editable line keeps one node per digit in runs up to this long. */
internal const val LONGEST_PLAIN_RUN = 200

/**
 * The digits to draw together, as the start index of each group mapped to its end.
 *
 * A factorial has thousands of digits, and one text each takes seconds to lay out. A line that cannot be
 * edited groups every run; an editable one only a very long run. Groups break at fixed places in the run,
 * so typing does not regroup what comes before, and at [caret], which is drawn between groups.
 */
internal fun digitGroups(nodes: List<MathNode>, editable: Boolean, caret: Int?): Map<Int, Int> {
    val groups = HashMap<Int, Int>()
    var start = 0
    while (start < nodes.size) {
        var end = start
        while (end < nodes.size && nodes[end].isDigit()) end += 1
        if (end == start) {
            start += 1
            continue
        }
        if (!editable || end - start > LONGEST_PLAIN_RUN) {
            var from = start
            while (from < end) {
                var to = minOf(end, from + DIGIT_GROUP - (from - start) % DIGIT_GROUP)
                if (caret != null && caret > from && caret < to) to = caret
                if (to - from > 1) groups[from] = to
                from = to
            }
        }
        start = end
    }
    return groups
}

/** The digit boundary nearest to [x] in a group of [count] equally wide digits that is [width] wide. */
internal fun digitBoundary(x: Float, width: Int, count: Int): Int =
    if (width <= 0) 0 else (x / width * count).roundToInt().coerceIn(0, count)

private fun MathNode.isDigit(): Boolean = this is MathNode.Symbol && text.length == 1 && text[0] in '0'..'9'
