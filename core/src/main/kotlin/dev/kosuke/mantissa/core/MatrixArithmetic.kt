package dev.kosuke.mantissa.core

import kotlin.math.abs

/** Matrix addition, subtraction, negation, scaling, multiplication, transpose, trace, and integer powers. */

fun Matrix.adding(other: Matrix): Matrix {
    if (rowCount != other.rowCount || columnCount != other.columnCount) {
        throw MathException(MathError.DimensionMismatch)
    }
    val result = ArrayList<Expr>(entries.size)
    for (index in entries.indices) {
        result.add((entries[index] + other.entries[index]).expanded())
    }
    return Matrix(rowCount = rowCount, columnCount = columnCount, entries = result)
}

fun Matrix.subtracting(other: Matrix): Matrix {
    if (rowCount != other.rowCount || columnCount != other.columnCount) {
        throw MathException(MathError.DimensionMismatch)
    }
    val result = ArrayList<Expr>(entries.size)
    for (index in entries.indices) {
        result.add((entries[index] - other.entries[index]).expanded())
    }
    return Matrix(rowCount = rowCount, columnCount = columnCount, entries = result)
}

fun Matrix.negated(): Matrix =
    Matrix(rowCount = rowCount, columnCount = columnCount, entries = entries.map { -it })

fun Matrix.scaled(factor: Expr): Matrix {
    if (factor.nodeCount.toLong() * weight > PRODUCT_WORK_LIMIT) throw MathException(MathError.Overflow)
    val result = Matrix(
        rowCount = rowCount,
        columnCount = columnCount,
        entries = entries.map { (it * factor).expanded() },
    )
    if (result.weight > Matrix.WEIGHT_LIMIT) throw MathException(MathError.Overflow)
    return result
}

fun Matrix.dividedBy(divisor: Expr): Matrix {
    if (divisor.isZeroEntry) throw MathException(MathError.DivisionByZero)
    return scaled(Expr.ONE.dividedBy(divisor))
}

private const val PRODUCT_WORK_LIMIT = 1_000_000L

fun Matrix.multipliedBy(other: Matrix): Matrix {
    if (columnCount != other.rowCount) throw MathException(MathError.DimensionMismatch)
    if (rowCount.toLong() * other.columnCount.toLong() > Matrix.MAX_PRODUCT_ENTRIES.toLong()) {
        throw MathException(MathError.Overflow)
    }
    // Entries that hold many roots make the work, and the answer, grow out of all proportion.
    var work = 0L
    for (k in 0 until columnCount) {
        val left = (0 until rowCount).sumOf { this[it, k].nodeCount.toLong() }
        val right = (0 until other.columnCount).sumOf { other[k, it].nodeCount.toLong() }
        work += left * right
    }
    if (work > PRODUCT_WORK_LIMIT) throw MathException(MathError.Overflow)
    val result = Matrix.generated(rowCount, other.columnCount) { row, column ->
        val terms = ArrayList<Expr>(columnCount)
        for (k in 0 until columnCount) {
            terms.add(this[row, k] * other[k, column])
        }
        makeSum(terms).expanded()
    }
    if (result.weight > Matrix.WEIGHT_LIMIT) throw MathException(MathError.Overflow)
    return result
}

fun Matrix.transposed(): Matrix =
    Matrix.generated(columnCount, rowCount) { row, column -> this[column, row] }

fun Matrix.trace(): Expr {
    if (!isSquare) throw MathException(MathError.DimensionMismatch)
    return makeSum((0 until rowCount).map { this[it, it] }).expanded()
}

fun Matrix.raisedTo(exponent: Int): Matrix {
    if (!isSquare) throw MathException(MathError.DimensionMismatch)
    val absExponent = abs(exponent.toLong())
    val limit = if (freeSymbols.isEmpty()) 1000L else 16L
    if (absExponent > limit) throw MathException(MathError.Overflow)

    var base = if (exponent < 0) inverse() else this
    var remaining = absExponent.toInt()
    var result = Matrix.identity(rowCount)
    var isIdentity = true
    while (remaining > 0) {
        if ((remaining and 1) == 1) {
            result = if (isIdentity) base else result.multipliedBy(base)
            isIdentity = false
        }
        remaining = remaining ushr 1
        if (remaining > 0) {
            base = base.multipliedBy(base)
        }
    }
    return result
}

val Expr.isZeroEntry: Boolean
    get() = if (this is Expr.Number) value.isZero else isZeroValue
