package dev.kosuke.mantissa.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Port of iOS `MatrixEditorTests.swift`. */
class MatrixEditorTests {
    private fun matrix(text: String): List<List<String>> {
        val result = Calculator().compute(text) as? Computation.MatrixValue ?: return emptyList()
        return result.matrix.rows.map { row -> row.map { it.toString() } }
    }

    private fun typedTwoByTwo(): MathEditor {
        val editor = MathEditor()
        editor.insertMatrix(rows = 2, columns = 2)
        editor.type("1")
        editor.insert(",")
        editor.type("2")
        editor.newLine()
        editor.type("3")
        editor.insert(",")
        editor.type("4")
        return editor
    }

    @Test
    fun typing() {
        val editor = typedTwoByTwo()
        assertTrue(editor.isValid)
        assertEquals(1, editor.lines.size)
        assertEquals("[[1,2],[3,4]]", editor.text)
        assertEquals(listOf(listOf("1", "2"), listOf("3", "4")), matrix(editor.text))
        assertTrue(editor.isInMatrix)
    }

    @Test
    fun unfinished() {
        val editor = MathEditor()
        editor.insertMatrix(rows = 2, columns = 2)
        editor.type("1")
        assertThrows(Exception::class.java) { Calculator().compute(editor.text) }
    }

    @Test
    fun moving() {
        val editor = MathEditor()
        editor.insertMatrix(rows = 2, columns = 3)
        val slots = mutableListOf<Int>()
        for (i in 0 until 20) {
            editor.cursor.path.lastOrNull()?.let { slots.add(it.slot) }
            val before = editor.cursor
            editor.moveRight()
            assertTrue(editor.isValid)
            if (editor.cursor == before) break
        }
        assertEquals(listOf(0, 1, 2, 3, 4, 5), slots.take(6))
        assertTrue(editor.cursor.path.isEmpty())
        assertFalse(editor.isInMatrix)
        editor.moveLeft()
        assertEquals(5, editor.cursor.path.lastOrNull()?.slot)
    }

    @Test
    fun commaAndReturn() {
        val editor = MathEditor()
        editor.insertMatrix(rows = 1, columns = 3)
        editor.insert(",")
        editor.insert(",")
        editor.insert(",")
        editor.insert("5")
        editor.newLine()
        assertEquals(1, editor.lines.size)
        assertEquals("[[,,5]]", editor.text)
        editor.moveRight()
        editor.insert(",")
        editor.newLine()
        assertEquals(2, editor.lines.size)
    }

    @Test
    fun returnInData() {
        var editor = MathEditor()
        editor.insertMatrix(rows = 1, columns = 1)
        for (v in listOf("3", "5", "7")) {
            editor.type(v)
            editor.newLine()
        }
        editor.newLine()
        assertEquals("[[3],[5],[7],[]]", editor.text)
        assertEquals(1, editor.lines.size)

        editor = MathEditor()
        editor.insertMatrix(rows = 1, columns = 2)
        for ((x, y) in listOf("1" to "2", "3" to "4")) {
            editor.insert(x)
            editor.insert(",")
            editor.insert(y)
            editor.newLine()
        }
        assertEquals("[[1,2],[3,4],[,]]", editor.text)

        editor = MathEditor()
        editor.insertMatrix(rows = Matrix.MAX_ROWS, columns = 1)
        editor.insert("1")
        repeat(Matrix.MAX_ROWS) { editor.moveToNextCell() }
        editor.insert("9")
        editor.newLine()
        val rows = (editor.lines[0].firstOrNull() as? MathNode.Matrix)?.rows ?: 0
        assertEquals(Matrix.MAX_ROWS, rows)
    }

    @Test
    fun tabbing() {
        val editor = MathEditor()
        assertFalse(editor.moveToNextCell())
        editor.insertMatrix(rows = 2, columns = 2)
        editor.type("1")
        editor.insertFraction()
        editor.type("2")
        assertTrue(editor.cursor.path.size > 1)
        assertTrue(editor.moveToNextCell())
        assertTrue(editor.isValid)
        assertEquals(1, editor.cursor.path.lastOrNull()?.slot)
        assertEquals(1, editor.cursor.path.size)
        editor.type("5")
        editor.moveToNextCell()
        editor.moveToNextCell()
        assertEquals(3, editor.cursor.path.lastOrNull()?.slot)
        assertTrue(editor.moveToNextCell())
        assertEquals(3, editor.cursor.path.lastOrNull()?.slot)
        editor.type("9")
        repeat(3) { editor.moveToPreviousCell() }
        assertEquals(0, editor.cursor.path.lastOrNull()?.slot)
        assertTrue(editor.moveToPreviousCell())
        assertEquals(0, editor.cursor.path.lastOrNull()?.slot)
        assertTrue(editor.isValid)
        assertTrue(editor.text.startsWith("[["))
        assertTrue(editor.text.endsWith(",5],[,9]]"))
    }

    @Test
    fun commaInAFunction() {
        val editor = MathEditor()
        editor.insertMatrix(rows = 1, columns = 2)
        editor.insertFunction("max")
        editor.type("1")
        editor.insert(",")
        editor.type("3")
        editor.insert(")")
        editor.insert(",")
        editor.type("0")
        assertEquals("[[max(1,3),0]]", editor.text)
        assertEquals(listOf(listOf("3", "0")), matrix(editor.text))
    }

    @Test
    fun adding() {
        val editor = typedTwoByTwo()
        editor.moveLeft()
        editor.moveLeft()
        assertEquals(2, editor.cursor.path.lastOrNull()?.slot)
        assertTrue(editor.changeMatrix(MatrixChange.AddColumn))
        assertTrue(editor.isValid)
        assertEquals(3, editor.cursor.path.lastOrNull()?.slot)
        editor.type("9")
        assertEquals("[[1,,2],[39,,4]]", editor.text)
        editor.moveRight()
        editor.type("7")
        assertEquals("[[1,,2],[39,7,4]]", editor.text)
        assertTrue(editor.changeMatrix(MatrixChange.AddRow))
        assertTrue(editor.isValid)
        assertEquals("[[1,,2],[39,7,4],[,,]]", editor.text)
        assertEquals(4, editor.cursor.path.lastOrNull()?.slot)
    }

    @Test
    fun removing() {
        val editor = MathEditor()
        editor.insertMatrix(rows = 3, columns = 2)
        "123456".forEachIndexed { index, digit ->
            editor.type(digit.toString())
            if (index < 5) editor.moveRight()
        }
        assertEquals("[[1,2],[3,4],[5,6]]", editor.text)
        assertTrue(editor.changeMatrix(MatrixChange.RemoveRow))
        assertTrue(editor.isValid)
        assertEquals("[[1,2],[3,4]]", editor.text)
        assertEquals(3, editor.cursor.path.lastOrNull()?.slot)
        assertTrue(editor.changeMatrix(MatrixChange.RemoveColumn))
        assertTrue(editor.isValid)
        assertEquals("[[1],[3]]", editor.text)
        assertFalse(editor.changeMatrix(MatrixChange.RemoveColumn))
        assertTrue(editor.changeMatrix(MatrixChange.RemoveRow))
        assertFalse(editor.changeMatrix(MatrixChange.RemoveRow))
        assertEquals("[[1]]", editor.text)
    }

    @Test
    fun limits() {
        val editor = MathEditor()
        editor.insertMatrix(rows = 999, columns = 99)
        val node = editor.lines[0].firstOrNull() as? MathNode.Matrix
        assertTrue(node != null)
        assertEquals(Matrix.MAX_ROWS, node!!.rows)
        assertEquals(Matrix.MAX_COLUMNS, node.columns)
        assertFalse(editor.changeMatrix(MatrixChange.AddRow))
        assertFalse(editor.changeMatrix(MatrixChange.AddColumn))
        assertTrue(editor.isValid)
    }

    @Test
    fun innermost() {
        val editor = MathEditor()
        assertFalse(editor.changeMatrix(MatrixChange.AddRow))
        editor.insertMatrix(rows = 1, columns = 1)
        editor.insertFraction()
        editor.type("5")
        assertTrue(editor.isInMatrix)
        assertTrue(editor.changeMatrix(MatrixChange.AddRow))
        assertTrue(editor.isValid)
        val node = editor.lines[0].firstOrNull() as? MathNode.Matrix
        assertEquals(2, node?.rows)
    }

    @Test
    fun deleting() {
        val empty = MathEditor()
        empty.insertMatrix(rows = 2, columns = 2)
        empty.backspace()
        assertEquals(listOf(emptyList<MathNode>()), empty.lines)
        assertTrue(empty.isValid)

        val editor = typedTwoByTwo()
        editor.moveLeft()
        editor.backspace()
        assertTrue(editor.isValid)
        assertEquals("[[1,2],[3,4]]", editor.text)
        assertEquals(2, editor.cursor.path.lastOrNull()?.slot)
    }

    @Test
    fun typesetting() {
        val result = Calculator().compute("[[1,2],[3,4]]^(-1)") as? Computation.MatrixValue
        assertTrue(result != null)
        val nodes = Typesetter.nodes(result!!.matrix)
        assertEquals(listOf(listOf("-2", "1"), listOf("3/2", "-1/2")), matrix(nodes.parserText))
        assertEquals("[[−2, 1], [3/2, −1/2]]", nodes.plainText)
    }

    @Test
    fun pasting() {
        val editor = MathEditor()
        assertTrue(editor.paste("[[1,2],[3,4]]*2"))
        assertTrue(editor.isValid)
        val node = editor.lines[0].firstOrNull() as? MathNode.Matrix
        assertTrue(node != null)
        assertEquals(2, node!!.rows)
        assertEquals(2, node.columns)
        assertEquals(4, node.cells.size)
        assertEquals(listOf(listOf("2", "4"), listOf("6", "8")), matrix(editor.text))
    }
}
