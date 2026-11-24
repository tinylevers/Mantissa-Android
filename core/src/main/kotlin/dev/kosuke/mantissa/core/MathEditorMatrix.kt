package dev.kosuke.mantissa.core

/**
 * Matrix editing operations on [MathEditor]: insertion, row/column mutation, and cell navigation.
 */
enum class MatrixChange {
    AddRow,
    AddColumn,
    RemoveRow,
    RemoveColumn,
}

private data class EnclosingMatrix(
    val position: Int,
    val rows: Int,
    val columns: Int,
    val row: Int,
    val column: Int,
)

private val MathEditor.enclosingMatrix: EnclosingMatrix?
    get() {
        var sequence = lines[cursor.line]
        var found: EnclosingMatrix? = null
        for ((position, step) in cursor.path.withIndex()) {
            val node = sequence[step.index]
            if (node is MathNode.Matrix) {
                found = EnclosingMatrix(
                    position = position,
                    rows = node.rows,
                    columns = node.columns,
                    row = step.slot / node.columns,
                    column = step.slot % node.columns,
                )
            }
            sequence = node.slot(step.slot)
        }
        return found
    }

private val MathEditor.cellOfMatrix: Triple<Int, Int, Int>?
    get() {
        val step = cursor.path.lastOrNull() ?: return null
        val matrix = container as? MathNode.Matrix ?: return null
        return Triple(matrix.rows, matrix.columns, step.slot)
    }

fun MathEditor.insertMatrix(rows: Int, columns: Int) {
    val clampedRows = rows.coerceIn(1, Matrix.MAX_ROWS)
    val clampedColumns = columns.coerceIn(1, Matrix.MAX_COLUMNS)
    insertStructure(
        MathNode.Matrix(
            rows = clampedRows,
            columns = clampedColumns,
            cells = List(clampedRows * clampedColumns) { emptyList() },
        ),
    )
}

val MathEditor.isInMatrix: Boolean
    get() = enclosingMatrix != null

fun MathEditor.changeMatrix(change: MatrixChange): Boolean {
    val enclosing = enclosingMatrix ?: return false
    val (position, rows, columns, row, column) = enclosing
    val step = cursor.path[position]
    val parent = cursor.path.subList(0, position)
    val matrix = MathEditor.sequence(lines[cursor.line], parent)[step.index] as? MathNode.Matrix ?: return false
    val cells = matrix.cells.toMutableList()

    var newRows = rows
    var newColumns = columns
    var slot = step.slot
    var leavesCell = false
    when (change) {
        MatrixChange.AddRow -> {
            if (rows >= Matrix.MAX_ROWS) return false
            cells.addAll((row + 1) * columns, List(columns) { emptyList() })
            newRows += 1
        }
        MatrixChange.AddColumn -> {
            if (columns >= Matrix.MAX_COLUMNS) return false
            for (line in rows - 1 downTo 0) {
                cells.add(line * columns + column + 1, emptyList())
            }
            newColumns += 1
            slot = row * newColumns + column
        }
        MatrixChange.RemoveRow -> {
            if (rows <= 1) return false
            cells.subList(row * columns, (row + 1) * columns).clear()
            newRows -= 1
            slot = minOf(row, newRows - 1) * columns + column
            leavesCell = true
        }
        MatrixChange.RemoveColumn -> {
            if (columns <= 1) return false
            for (line in rows - 1 downTo 0) {
                cells.removeAt(line * columns + column)
            }
            newColumns -= 1
            slot = row * newColumns + minOf(column, newColumns - 1)
            leavesCell = true
        }
    }

    val changed = MathNode.Matrix(rows = newRows, columns = newColumns, cells = cells.toList())
    val (updatedLine, _) = MathEditor.update(lines[cursor.line], parent) { sequence ->
        sequence[step.index] = changed
    }
    val updatedLines = lines.toMutableList()
    updatedLines[cursor.line] = updatedLine
    lines = updatedLines.toList()

    val newPath = if (leavesCell) {
        cursor.path.subList(0, position + 1).toMutableList()
    } else {
        cursor.path.toMutableList()
    }
    newPath[position] = newPath[position].copy(slot = slot)
    cursor = cursor.copy(
        path = newPath.toList(),
        offset = if (leavesCell) 0 else cursor.offset,
    )
    return true
}

internal fun MathEditor.goToNextCell(): Boolean {
    val (rows, columns, slot) = cellOfMatrix ?: return false
    if (slot + 1 < rows * columns) {
        val newPath = cursor.path.toMutableList()
        newPath[newPath.lastIndex] = newPath.last().copy(slot = slot + 1)
        cursor = cursor.copy(path = newPath.toList(), offset = 0)
    }
    return true
}

fun MathEditor.moveToNextCell(): Boolean = moveToCell(delta = 1)

fun MathEditor.moveToPreviousCell(): Boolean = moveToCell(delta = -1)

private fun MathEditor.moveToCell(delta: Int): Boolean {
    val enclosing = enclosingMatrix ?: return false
    val slot = cursor.path[enclosing.position].slot + delta
    if (slot !in 0 until enclosing.rows * enclosing.columns) return true
    val newPath = cursor.path.subList(0, enclosing.position + 1).toMutableList()
    newPath[enclosing.position] = newPath[enclosing.position].copy(slot = slot)
    cursor = cursor.copy(path = newPath.toList(), offset = 0)
    return true
}

internal fun MathEditor.goToNextRow(): Boolean {
    val (rows, columns, slot) = cellOfMatrix ?: return false
    val row = slot / columns
    if (row + 1 < rows) {
        val newPath = cursor.path.toMutableList()
        newPath[newPath.lastIndex] = newPath.last().copy(slot = (row + 1) * columns)
        cursor = cursor.copy(path = newPath.toList(), offset = 0)
    } else if (columns <= 2 && currentSequence.isNotEmpty() && changeMatrix(MatrixChange.AddRow)) {
        val newPath = cursor.path.toMutableList()
        newPath[newPath.lastIndex] = newPath.last().copy(slot = (row + 1) * columns)
        cursor = cursor.copy(path = newPath.toList(), offset = 0)
    }
    return true
}
