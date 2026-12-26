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

    private fun reason(text: String): ParseErrorReason? {
        var found: ParseErrorReason? = null
        val thread = Thread(null, {
            found = try {
                Parser.parse(text)
                null
            } catch (error: ParseException) {
                error.error.reason
            }
        }, "parse", 8L shl 20)
        thread.start()
        thread.join()
        return found
    }

    @Test
    fun bracketsFunctionsSignsAndExponentsAreFollowedOnlySoFar() {
        for (open in listOf("(", "sqrt(", "sin(", "-", "2^", "√-")) {
            val close = if (open.endsWith("(")) ")" else ""
            assertEquals(null, reason(open.repeat(15) + "2" + close.repeat(15)), open)
            assertEquals(ParseErrorReason.TooDeep, reason(open.repeat(500) + "2" + close.repeat(500)), open)
        }
    }

    @Test
    fun sumsProductsAndFactorialsStopAtAThousandOperators() {
        for (link in listOf("+1", "*1", "!")) {
            assertEquals(null, reason("1" + link.repeat(Parser.MAXIMUM_CHAIN)), link)
            assertEquals(ParseErrorReason.TooDeep, reason("1" + link.repeat(Parser.MAXIMUM_CHAIN + 1)), link)
        }
        assertEquals(null, reason("mean(" + List(100) { "1+1" }.joinToString(",") + ")"))
    }

    private fun depth(editor: MathEditor): Int =
        (0..100).first { limit -> editor.lines.none { it.nestsDeeperThan(limit) } }

    @Test
    fun noKeyNestsStructuresFurtherThanTheLimit() {
        val keys: List<Pair<String, (MathEditor) -> Unit>> = listOf(
            "root" to { it.insertRadical() },
            "power" to { it.insertPower() },
            "group" to { it.insert("(") },
            "logarithm" to { it.insertLogarithm() },
            "integral" to { it.insertCalculus(CalculusKind.Integral) },
            "fraction taking the one before it" to {
                if (it.isEmpty) it.insert("2")
                it.insertFraction()
                it.insert("3")
                it.moveRight()
            },
        )
        for ((name, press) in keys) {
            val editor = MathEditor()
            repeat(100) { press(editor) }
            assertEquals(MAX_EDITOR_NESTING, depth(editor), name)
            assertTrue(editor.isValid, name)
        }
    }

    @Test
    fun aFunctionTypedByNameStaysLettersWhereItCannotGo() {
        val editor = MathEditor()
        repeat(MAX_EDITOR_NESTING) { editor.insertGroup() }
        for (character in "sin(") editor.insert(character.toString())
        assertEquals(MAX_EDITOR_NESTING, depth(editor))
        assertTrue(editor.text.contains("s*i*n"), editor.text)
    }

    @Test
    fun theDeepestFormulaTheKeysGiveIsReadByTheParser() {
        val fractions = MathEditor()
        repeat(MAX_EDITOR_NESTING) {
            fractions.insert("2")
            fractions.insertFraction()
        }
        fractions.insert("2")
        val powers = MathEditor()
        powers.insert("x")
        repeat(MAX_EDITOR_NESTING) {
            powers.insertPower()
            powers.insert("x")
        }
        assertEquals(null, reason(fractions.text))
        assertEquals(null, reason(powers.text))
    }

    @Test
    fun aPastedFormulaThatWouldNestTooDeeplyChangesNothing() {
        val editor = MathEditor()
        repeat(15) { editor.insertRadical() }
        val before = editor.copy()
        assertFalse(editor.paste("sqrt(".repeat(10) + "2" + ")".repeat(10)))
        assertEquals(before, editor)
        assertTrue(editor.paste("sqrt(".repeat(3) + "2" + ")".repeat(3)))
    }
}
