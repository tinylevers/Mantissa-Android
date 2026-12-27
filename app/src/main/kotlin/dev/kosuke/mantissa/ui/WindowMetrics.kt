package dev.kosuke.mantissa.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Window width breakpoints matching iOS `WindowMetrics.swift` (`docs/ipad-design.md`):
 * - Compact: `< 640dp` (phone single-column)
 * - Regular: `640dp..899dp` (two-block keyboard, workspace above)
 * - Wide: `>= 900dp` (answer and graph side by side; `>= 1180dp x 600dp` adds persistent history column)
 */
enum class WindowClass {
    Compact,
    Regular,
    Wide,
}

data class WindowMetrics(
    val widthDp: Float,
    val heightDp: Float,
    val fontScale: Float = 1f,
) {
    val kind: WindowClass
        get() = when {
            widthDp < 640f -> WindowClass.Compact
            widthDp < 900f -> WindowClass.Regular
            else -> WindowClass.Wide
        }

    val isShortLandscape: Boolean
        get() = widthDp >= 600f && heightDp < 500f

    val contentScale: Float
        get() = if (kind == WindowClass.Compact || isShortLandscape) 1f else 1.25f

    val showsHistoryColumn: Boolean
        get() = widthDp >= 1180f && heightDp >= 600f && !isLargeText

    val keyRowHeight: Dp
        get() = if (kind == WindowClass.Compact) {
            54.dp
        } else {
            (heightDp * 0.085f).coerceIn(46f, 68f).dp
        }

    val landscapeKeyRowHeight: Dp
        get() = ((heightDp - 124f) / 4f).coerceIn(44f, 54f).dp

    val isLargeText: Boolean
        get() = fontScale >= 1.35f

    companion object {
        private const val GRAPH_HEIGHT = 320f
        private const val SMALLEST_GRAPH_HEIGHT = 190f

        /** The padding over and under the one-column workspace, and the space between the answer and the graph. */
        private const val AROUND_GRAPH = 14f + 16f + 14f

        /**
         * The height in dp of the graph in the one-column layout, as on iOS: what is left of the [visible] workspace under
         * the input and answer [above] it, so that the whole graph is seen without scrolling, within limits. When next to
         * nothing is left (a long answer, very large text) the graph is scrolled to in any case and has its full height,
         * though never more than can be seen at once.
         */
        fun graphHeight(visible: Float, above: Float): Float {
            if (visible <= 0f) return GRAPH_HEIGHT
            val room = visible - above - AROUND_GRAPH
            return if (room >= 120f) {
                room.coerceIn(SMALLEST_GRAPH_HEIGHT, GRAPH_HEIGHT)
            } else {
                visible.coerceIn(SMALLEST_GRAPH_HEIGHT, GRAPH_HEIGHT)
            }
        }
    }
}
