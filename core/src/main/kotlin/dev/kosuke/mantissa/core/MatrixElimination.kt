package dev.kosuke.mantissa.core

/** Determinant, inverse, rank, and reduced row echelon form via Gauss-Jordan elimination and cofactors. */

private const val COFACTOR_LIMIT = 6
private const val ADJUGATE_LIMIT = 4

fun Matrix.determinant(): Expr = boundedMatrixWork { expandedDeterminant() }

private fun Matrix.expandedDeterminant(): Expr {
    if (!isSquare) throw MathException(MathError.DimensionMismatch)
    val size = rowCount
    // Entries that are not fractions are expanded by cofactors, which divides by none of them.
    val expandsByCofactors = size <= COFACTOR_LIMIT && entries.any { it.rational == null }
    if (size <= 3 || freeSymbols.isNotEmpty() || expandsByCofactors) {
        if (size > COFACTOR_LIMIT) throw MathException(MathError.Unsupported)
        return cofactors(rows)
    }

    val working = rows.map { it.toMutableList() }.toMutableList()
    var result: Expr = Expr.ONE
    var sign = 1
    for (column in 0 until size) {
        val found = (column until size).firstOrNull { !working[it][column].isZeroEntry } ?: return Expr.ZERO
        if (found != column) {
            val tmp = working[found]
            working[found] = working[column]
            working[column] = tmp
            sign = -sign
        }
        val pivot = working[column][column]
        result = (result * pivot).expanded()
        for (other in (column + 1) until size) {
            if (working[other][column].isZeroEntry) continue
            val factor = working[other][column].dividedBy(pivot)
            for (k in column until size) {
                working[other][k] = (working[other][k] - factor * working[column][k]).expanded()
            }
        }
        if (result.nodeCount > Matrix.WEIGHT_LIMIT) throw MathException(MathError.Overflow)
    }
    return if (sign == 1) result else (-result).expanded()
}

private fun cofactors(rows: List<List<Expr>>): Expr {
    val size = rows.size
    if (size == 1) return rows[0][0]
    if (size == 2) return (rows[0][0] * rows[1][1] - rows[0][1] * rows[1][0]).expanded()
    val along = rows.indices.maxByOrNull { rowIndex -> rows[rowIndex].count { it.isZero } } ?: 0
    val terms = ArrayList<Expr>()
    for (column in 0 until size) {
        val entry = rows[along][column]
        if (entry.isZero) continue
        val term = entry * cofactors(minor(rows, removingRow = along, column = column))
        terms.add(if ((along + column) % 2 == 0) term else -term)
    }
    return makeSum(terms).expanded()
}

private fun minor(rows: List<List<Expr>>, removingRow: Int, column: Int): List<List<Expr>> =
    rows.filterIndexed { rowIndex, _ -> rowIndex != removingRow }
        .map { line -> line.filterIndexed { colIndex, _ -> colIndex != column } }

fun Matrix.inverse(): Matrix = boundedMatrixWork { eliminatedInverse() }

private fun Matrix.eliminatedInverse(): Matrix {
    if (!isSquare) throw MathException(MathError.DimensionMismatch)
    val size = rowCount
    if (freeSymbols.isEmpty()) {
        val identity = Matrix.identity(size)
        val augmented = rows.mapIndexed { rowIndex, row -> row + identity.row(rowIndex) }
        val (reduced, pivots) = Matrix.reduce(augmented, pivotColumns = size)
        if (pivots.size != size) throw MathException(MathError.Singular)
        return Matrix(
            rowCount = size,
            columnCount = size,
            entries = reduced.flatMap { it.subList(size, it.size) },
        )
    }
    if (size > ADJUGATE_LIMIT) throw MathException(MathError.Unsupported)
    if (size == 1) return Matrix.scalar(Expr.ONE.dividedBy(entries[0]))
    val det = determinant()
    if (det.isZero) throw MathException(MathError.Singular)
    val matrixRows = rows
    return Matrix.generated(size, size) { i, j ->
        val cofactor = cofactors(minor(matrixRows, removingRow = j, column = i))
        val signed = if ((i + j) % 2 == 0) cofactor else -cofactor
        signed.dividedBy(det)
    }
}

fun Matrix.reducedRowEchelonForm(): Matrix = boundedMatrixWork { rowReduced() }

private fun Matrix.rowReduced(): Matrix {
    if (freeSymbols.isNotEmpty()) throw MathException(MathError.Unsupported)
    val (reduced, _) = Matrix.reduce(rows, pivotColumns = columnCount)
    return Matrix(rowCount = rowCount, columnCount = columnCount, entries = reduced.flatten())
}

fun Matrix.rank(): Int = boundedMatrixWork { pivotCount() }

private fun Matrix.pivotCount(): Int {
    if (freeSymbols.isNotEmpty()) throw MathException(MathError.Unsupported)
    return Matrix.reduce(rows, pivotColumns = columnCount).second.size
}

internal fun Matrix.Companion.reduce(
    input: List<List<Expr>>,
    pivotColumns: Int,
): Pair<List<List<Expr>>, List<Int>> {
    if (input.isEmpty() || input[0].isEmpty()) return input to emptyList()
    val working = input.map { it.toMutableList() }.toMutableList()
    val width = working[0].size
    val pivots = ArrayList<Int>()
    var row = 0
    val limit = minOf(pivotColumns, width)
    for (column in 0 until limit) {
        if (row >= working.size) break
        val found = (row until working.size).firstOrNull { !working[it][column].isZeroEntry } ?: continue
        if (found != row) {
            val tmp = working[found]
            working[found] = working[row]
            working[row] = tmp
        }
        val pivot = working[row][column]
        for (k in 0 until width) {
            working[row][k] = working[row][k].dividedBy(pivot).expanded()
        }
        for (other in working.indices) {
            if (other == row || working[other][column].isZeroEntry) continue
            val factor = working[other][column]
            for (k in 0 until width) {
                working[other][k] = (working[other][k] - factor * working[row][k]).expanded()
            }
        }
        pivots.add(column)
        row += 1
        var totalWeight = 0L
        for (line in working) {
            for (entry in line) {
                totalWeight += entry.nodeCount
            }
        }
        if (totalWeight > Matrix.WEIGHT_LIMIT) throw MathException(MathError.Overflow)
    }
    for (r in working.indices) {
        for (k in 0 until width) {
            if (working[r][k].isZeroEntry) working[r][k] = Expr.ZERO
        }
    }
    return working.map { it.toList() } to pivots
}
