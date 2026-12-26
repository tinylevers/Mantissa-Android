package dev.kosuke.mantissa.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class LimitsTests {
    private fun nested(levels: Int): List<MathNode> =
        (1..levels).fold(listOf<MathNode>(MathNode.Symbol("x"))) { inner, _ -> listOf(MathNode.Group(inner)) }

    @Test
    fun nestingDepthCountsStructuresNotSymbols() {
        assertFalse(nested(0).nestsDeeperThan(0))
        assertTrue(nested(1).nestsDeeperThan(0))
        assertFalse(nested(MAX_EDITOR_NESTING).nestsDeeperThan(MAX_EDITOR_NESTING))
        assertTrue(nested(MAX_EDITOR_NESTING + 1).nestsDeeperThan(MAX_EDITOR_NESTING))
        assertTrue(nested(5_000).nestsDeeperThan(MAX_EDITOR_NESTING))
    }

    @Test
    fun pasteRefusesWhatTheEditorCannotDraw() {
        assertTrue(MathEditor().paste("sin(".repeat(20) + "x" + ")".repeat(20)))
        for (text in listOf(
            "sin(".repeat(200) + "x" + ")".repeat(200),
            "3" + "!".repeat(200),
            "(".repeat(50_000),
            "1+".repeat(20_000) + "1",
        )) {
            val editor = MathEditor()
            assertFalse(editor.paste(text), text.take(20))
            assertTrue(editor.isEmpty)
        }
    }
}
