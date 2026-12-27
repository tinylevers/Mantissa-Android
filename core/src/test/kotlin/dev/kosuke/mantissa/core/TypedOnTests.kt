package dev.kosuke.mantissa.core

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TypedOnTests {
    private fun typedOn(first: MathEditor.() -> Unit, more: MathEditor.() -> Unit): Boolean {
        val editor = MathEditor()
        editor.first()
        val earlier = editor.lines.map { it.toList() }
        editor.more()
        return TypedOn.isTypedOn(earlier, editor.lines)
    }

    private fun MathEditor.type(text: String) = text.forEach { insert(it.toString()) }

    @Test
    fun moreAtTheEnd() {
        assertTrue(typedOn({ type("8+7") }, { type("5") }))
        assertTrue(typedOn({ type("8+7") }, { type("×2") }))
        assertTrue(typedOn({ type("x") }, { insertPower(); type("2") }))
    }

    @Test
    fun moreInsideTheStructureThatEndsTheFormula() {
        assertTrue(typedOn({ insertRadical(); type("2") }, { type("5") }))
        assertTrue(typedOn({ type("sin(2") }, { type("5") }))
        assertTrue(typedOn({ type("1+sin(2"); insertPower(); type("2") }, { type("3") }))
        assertTrue(typedOn({ type("1"); insertFraction(); type("2") }, { type("5"); moveRight(); type("+1") }))
        assertTrue(typedOn({ type("2^") }, { }))
    }

    @Test
    fun theFractionKeyTakesTheNumberBeforeIt() {
        assertTrue(typedOn({ type("1+25") }, { insertFraction(); type("4") }))
    }

    @Test
    fun anotherEquationBelow() {
        assertTrue(typedOn({ type("x+y=3") }, { newLine(); type("x−y=1") }))
    }

    @Test
    fun anythingTakenAwayOrChangedBeforeTheEndIsAnotherFormula() {
        assertFalse(typedOn({ type("8+75") }, { backspace() }))
        assertFalse(typedOn({ type("8+75") }, { backspace(); type("9") }))
        assertFalse(typedOn({ type("5×3") }, { moveLeft(); moveLeft(); moveLeft(); type("2") }))
        assertFalse(
            typedOn({ type("1"); insertFraction(); type("2"); moveRight(); type("+1") }) {
                moveLeft(); moveLeft(); moveLeft(); type("0")
            },
        )
        assertFalse(typedOn({ type("x+y=3"); newLine(); type("x=1") }, { repeat(4) { backspace() } }))
    }
}
