package dev.kosuke.mantissa.core

/** Vector dot product, cross product, and Euclidean norm on 1xN or Nx1 [Matrix] instances. */

fun Matrix.dot(other: Matrix): Expr {
    if (!isVector || !other.isVector || entries.size != other.entries.size) {
        throw MathException(MathError.DimensionMismatch)
    }
    val terms = ArrayList<Expr>(entries.size)
    for (index in entries.indices) {
        terms.add(entries[index] * other.entries[index])
    }
    return makeSum(terms).expanded()
}

fun Matrix.cross(other: Matrix): Matrix {
    if (!isVector || !other.isVector || entries.size != 3 || other.entries.size != 3) {
        throw MathException(MathError.DimensionMismatch)
    }
    val a = entries
    val b = other.entries
    val result = listOf(
        (a[1] * b[2] - a[2] * b[1]).expanded(),
        (a[2] * b[0] - a[0] * b[2]).expanded(),
        (a[0] * b[1] - a[1] * b[0]).expanded(),
    )
    return Matrix(rowCount = rowCount, columnCount = columnCount, entries = result)
}

fun Matrix.norm(): Expr {
    if (!isVector) throw MathException(MathError.DimensionMismatch)
    val terms = ArrayList<Expr>(entries.size)
    for (entry in entries) {
        val size = Expr.apply(MathFunction.Abs, listOf(entry))
        terms.add(size.raisedTo(Expr.integer(2)))
    }
    return makeSum(terms).expanded().raisedTo(Expr.fraction(1, 2))
}
