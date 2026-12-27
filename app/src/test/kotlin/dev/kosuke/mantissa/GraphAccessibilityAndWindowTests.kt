package dev.kosuke.mantissa

import dev.kosuke.mantissa.accessibility.GraphAccessibility
import dev.kosuke.mantissa.core.Calculator
import dev.kosuke.mantissa.core.plotContent
import dev.kosuke.mantissa.ui.WindowClass
import dev.kosuke.mantissa.ui.WindowMetrics
import dev.kosuke.mantissa.ui.graph.GraphModel
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.Locale

class GraphAccessibilityAndWindowTests {
    private fun graph(text: String): GraphModel =
        GraphModel.create(Calculator().plotContent(text))

    @Test
    fun aCircleStaysRoundWhenTheGraphChangesSize() {
        fun GraphModel.isRound(width: Double, height: Double) =
            assertEquals(viewport.width / width, viewport.height / height, 1e-9)

        // A window that has not been moved is fitted again, so the whole circle stays in it.
        val card = graph("x^2+y^2=25").resized(900.0, 600.0)
        for ((width, height) in listOf(900.0 to 1800.0, 900.0 to 300.0)) {
            val other = card.resized(width, height)
            other.isRound(width, height)
            assertTrue(other.viewport.xMin < -5 && other.viewport.xMax > 5)
            assertTrue(other.viewport.yMin < -5 && other.viewport.yMax > 5)
        }
        assertEquals(card.viewport, card.resized(900.0, 1800.0).resized(900.0, 600.0).viewport)

        // One that has been moved keeps its centre and scale.
        val moved = card.panByFraction(0.25, 0.0)
        val large = moved.resized(900.0, 1800.0)
        large.isRound(900.0, 1800.0)
        assertEquals(moved.viewport.width, large.viewport.width, 1e-9)
        assertEquals(moved.viewport.xMin, large.viewport.xMin, 1e-9)

        val function = graph("x^2").resized(900.0, 600.0)
        assertEquals(function.viewport, function.resized(900.0, 1800.0).viewport)
    }

    @Test
    fun theGraphTakesTheRoomLeftUnderTheAnswer() {
        assertEquals(256f, WindowMetrics.graphHeight(visible = 500f, above = 200f))
        assertEquals(320f, WindowMetrics.graphHeight(visible = 700f, above = 100f))
        assertEquals(190f, WindowMetrics.graphHeight(visible = 400f, above = 200f))
        // Nothing is left: the graph is scrolled to, at its full height or as much as can be seen.
        assertEquals(320f, WindowMetrics.graphHeight(visible = 400f, above = 300f))
        assertEquals(220f, WindowMetrics.graphHeight(visible = 220f, above = 200f))
        assertEquals(320f, WindowMetrics.graphHeight(visible = 0f, above = 0f))
    }

    @Test
    fun theSummarySaysOnlyThePointsOnScreen() {
        // The root at 14 and the minimum at (8, −36) are outside the window.
        val parabola = graph("(x-2)(x-14)")
        val viewport = parabola.viewport.copy(xMin = -1.0, xMax = 4.0, yMin = -5.0, yMax = 40.0)
        val summary = GraphAccessibility.spokenSummary(
            parabola.copy(viewport = viewport),
            XmlSpeechResources(Locale.ENGLISH),
        )
        assertTrue(summary.contains("(2, 0)"), summary)
        assertTrue(summary.contains("(0, 28)"), summary)
        assertFalse(summary.contains("(14, 0)"), summary)
        assertFalse(summary.contains("Minimum"), summary)
    }

    @Test
    fun graphSummaryInEnglishAndJapanese() {
        val en = XmlSpeechResources(Locale.ENGLISH)
        val ja = XmlSpeechResources(Locale.JAPANESE)
        val eqSummary = GraphAccessibility.spokenSummary(graph("x^2-5x+6=0"), en)
        assertTrue(eqSummary.startsWith("Graph with one curve."), eqSummary)
        assertTrue(eqSummary.contains("The graph shows x from"), eqSummary)

        val parabola = GraphAccessibility.spokenSummary(graph("x^2-5x+6"), en)
        assertTrue(parabola.contains("(2, 0)"), parabola)
        assertTrue(parabola.contains("(3, 0)"), parabola)
        assertTrue(parabola.contains("(0, 6)"), parabola)
        assertTrue(parabola.contains("Minimum at (2.5, -0.25)"), parabola)

        val pair = GraphAccessibility.spokenSummary(graph("y=x\ny=-x+4"), en)
        assertTrue(pair.startsWith("Graph with 2 curves."), pair)

        val reg = GraphAccessibility.spokenSummary(graph("linreg([[1,2],[2,4],[3,5],[4,4],[5,5]])"), en)
        assertTrue(reg.contains("It shows 5 data points."), reg)

        val jaSummary = GraphAccessibility.spokenSummary(graph("x^2-5x+6"), ja)
        assertTrue(jaSummary.startsWith("曲線が 1 本のグラフ．"), jaSummary)
        assertTrue(jaSummary.contains("極小は (2.5，-0.25)"), jaSummary)
    }

    @Test
    fun aRootThatIsAHairOffZeroIsSpokenAsZero() {
        val summary = GraphAccessibility.spokenSummary(
            graph("1/(x-1)+1/(x+1)"),
            XmlSpeechResources(Locale.ENGLISH),
        )
        assertTrue(summary.contains("(0, 0)"), summary)
        assertFalse(summary.contains("e-"), summary)
    }

    @Test
    fun windowMetricsBreakpointsAndLargeTextFallback() {
        val phone = WindowMetrics(widthDp = 412f, heightDp = 915f)
        assertEquals(WindowClass.Compact, phone.kind)
        assertEquals(1f, phone.contentScale)
        assertFalse(phone.showsHistoryColumn)

        val tabletPortrait = WindowMetrics(widthDp = 768f, heightDp = 1024f)
        assertEquals(WindowClass.Regular, tabletPortrait.kind)
        assertEquals(1.25f, tabletPortrait.contentScale)
        assertFalse(tabletPortrait.showsHistoryColumn)

        val tabletLandscape = WindowMetrics(widthDp = 1000f, heightDp = 700f)
        assertEquals(WindowClass.Wide, tabletLandscape.kind)
        assertFalse(tabletLandscape.showsHistoryColumn)

        val wideDesktop = WindowMetrics(widthDp = 1280f, heightDp = 800f)
        assertEquals(WindowClass.Wide, wideDesktop.kind)
        assertTrue(wideDesktop.showsHistoryColumn)

        // Accessibility large font drops the history column so content never hides behind keyboard.
        val wideLargeText = WindowMetrics(widthDp = 1280f, heightDp = 800f, fontScale = 1.5f)
        assertTrue(wideLargeText.isLargeText)
        assertFalse(wideLargeText.showsHistoryColumn)

        // Short landscape phones use side-by-side layout so workspace is never crushed by keyboard.
        val phoneLandscape = WindowMetrics(widthDp = 914f, heightDp = 411f)
        assertTrue(phoneLandscape.isShortLandscape)
        assertEquals(1f, phoneLandscape.contentScale)
        assertFalse(phoneLandscape.showsHistoryColumn)
        assertTrue(phoneLandscape.landscapeKeyRowHeight.value in 44f..54f)

        assertFalse(phone.isShortLandscape)
        assertFalse(tabletPortrait.isShortLandscape)
        assertFalse(tabletLandscape.isShortLandscape)
        assertFalse(wideDesktop.isShortLandscape)
    }
}
