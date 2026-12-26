package dev.kosuke.mantissa

import dev.kosuke.mantissa.core.MathNode
import dev.kosuke.mantissa.ui.math.DIGIT_GROUP
import dev.kosuke.mantissa.ui.math.LONGEST_PLAIN_RUN
import dev.kosuke.mantissa.ui.math.digitBoundary
import dev.kosuke.mantissa.ui.math.digitGroups
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class DigitGroupsTests {
    private fun symbols(text: String): List<MathNode> = text.map { MathNode.Symbol(it.toString()) }

    private fun digits(count: Int): List<MathNode> = symbols("7".repeat(count))

    /** How many separate pieces a line of [size] digit nodes is drawn as. */
    private fun pieces(size: Int, groups: Map<Int, Int>): Int = size - groups.entries.sumOf { (from, to) -> to - from - 1 }

    @Test
    fun anOrdinaryEditableLineKeepsOneNodePerDigit() {
        assertEquals(emptyMap<Int, Int>(), digitGroups(digits(LONGEST_PLAIN_RUN), editable = true, caret = 3))
    }

    @Test
    fun aVeryLongEditableNumberIsDrawnInGroups() {
        val groups = digitGroups(digits(9_131), editable = true, caret = 9_131)

        assertEquals(143, pieces(9_131, groups))
        assertTrue(groups.all { (from, to) -> from % DIGIT_GROUP == 0 && to - from <= DIGIT_GROUP })
    }

    @Test
    fun theCaretSplitsOnlyItsOwnGroup() {
        val without = digitGroups(digits(1_000), editable = true, caret = null)
        val with = digitGroups(digits(1_000), editable = true, caret = 200)

        assertEquals(200, with[192])
        assertEquals(256, with[200])
        assertEquals(without - 192, with - 192 - 200)
    }

    @Test
    fun aLineThatCannotBeEditedGroupsEveryRunBetweenOtherSymbols() {
        assertEquals(mapOf(0 to 3, 4 to 6), digitGroups(symbols("123+45+6"), editable = false, caret = null))
    }

    @Test
    fun aTapLandsOnTheNearestDigitBoundary() {
        assertEquals(0, digitBoundary(-5f, 640, 64))
        assertEquals(1, digitBoundary(11f, 640, 64))
        assertEquals(32, digitBoundary(320f, 640, 64))
        assertEquals(64, digitBoundary(900f, 640, 64))
        assertEquals(0, digitBoundary(10f, 0, 64))
    }
}
