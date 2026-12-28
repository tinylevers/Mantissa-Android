package dev.kosuke.mantissa.core

/** Exact characteristic-polynomial eigenvalues, null-space basis, and eigenvectors. */

private const val LAMBDA = "λ#"
private const val EIGEN_LIMIT = 5

fun Matrix.eigenvalues(): List<Expr> = boundedMatrixWork { characteristicRoots() }

private fun Matrix.characteristicRoots(): List<Expr> {
    if (!isSquare) throw MathException(MathError.DimensionMismatch)
    if (freeSymbols.isNotEmpty() || rowCount > EIGEN_LIMIT) throw MathException(MathError.Unsupported)
    val size = rowCount
    if (size == 1) return listOf(entries[0])

    val shifted = Matrix.generated(size, size) { row, column ->
        if (row == column) this[row, column] - Expr.Symbol(LAMBDA) else this[row, column]
    }
    val polynomial = shifted.determinant()
    val solved = EquationSolver.solve(polynomial, LAMBDA) as? Solved.Values
        ?: throw MathException(MathError.Unsupported)

    val values = ArrayList<Expr>(size)
    for (root in solved.values) {
        val exact = root.exact ?: throw MathException(MathError.Unsupported)
        var multiplicity = 0
        var derivative = polynomial
        while (multiplicity < size) {
            val value = derivative.substituting(LAMBDA, exact)?.expanded() ?: break
            if (!value.isZeroEntry) break
            multiplicity += 1
            derivative = derivative.derivative(LAMBDA)
        }
        repeat(maxOf(multiplicity, 1)) { values.add(exact) }
    }
    if (values.size != size) throw MathException(MathError.Unsupported)
    return values
        .map { it to eigenOrderKey(it) }
        .sortedWith { a, b -> a.second.compareTo(b.second) }
        .map { it.first }
}

private data class EigenOrderKey(
    val group: Int,
    val primary: BigDecimal,
    val secondary: BigDecimal,
) : Comparable<EigenOrderKey> {
    override fun compareTo(other: EigenOrderKey): Int {
        val g = group.compareTo(other.group)
        if (g != 0) return g
        val p = primary.compareTo(other.primary)
        if (p != 0) return p
        return secondary.compareTo(other.secondary)
    }
}

private fun eigenOrderKey(value: Expr): EigenOrderKey {
    val real = try {
        value.approximation(precision = 20)
    } catch (_: MathException) {
        null
    }
    if (real != null) return EigenOrderKey(0, real, BigDecimal(0))
    val complex = try {
        value.complexApproximation(precision = 20)
    } catch (_: MathException) {
        null
    }
    if (complex != null) return EigenOrderKey(1, complex.real, complex.imaginary)
    return EigenOrderKey(2, BigDecimal(0), BigDecimal(0))
}

fun Matrix.eigenvectors(): Matrix = boundedMatrixWork { eigenbasis() }

private fun Matrix.eigenbasis(): Matrix {
    val values = eigenvalues()
    val size = rowCount
    val columns = ArrayList<List<Expr>>(size)
    var index = 0
    while (index < values.size) {
        val value = values[index]
        var multiplicity = 1
        while (index + multiplicity < values.size && values[index + multiplicity] == value) {
            multiplicity += 1
        }
        val shifted = Matrix.generated(size, size) { row, column ->
            if (row == column) this[row, column] - value else this[row, column]
        }
        val basis = shifted.nullSpace()
        if (basis.size != multiplicity) throw MathException(MathError.Unsupported)
        for (vector in basis) {
            columns.add(clearedVector(vector))
        }
        index += multiplicity
    }
    return Matrix.generated(size, size) { row, column -> columns[column][row] }
}

internal fun Matrix.nullSpace(): List<List<Expr>> {
    val (reduced, pivots) = try {
        Matrix.reduce(rows, pivotColumns = columnCount)
    } catch (_: MathException) {
        return emptyList()
    }
    val pivotSet = pivots.toHashSet()
    val basis = ArrayList<List<Expr>>()
    for (free in 0 until columnCount) {
        if (free in pivotSet) continue
        val vector = MutableList(columnCount) { Expr.ZERO }
        vector[free] = Expr.ONE
        for ((rowIndex, pivot) in pivots.withIndex()) {
            vector[pivot] = -reduced[rowIndex][free]
        }
        basis.add(vector)
    }
    return basis
}

private fun clearedVector(vector: List<Expr>): List<Expr> {
    val numbers = vector.mapNotNull { it.rational }
    if (numbers.size != vector.size) return vector
    var scale = BigInt.ONE
    for (number in numbers) {
        scale = scale / BigInt.gcd(scale, number.denominator) * number.denominator
    }
    var whole = numbers.map { it.numerator * (scale / it.denominator) }
    var divisor = BigInt.ZERO
    for (entry in whole) {
        divisor = BigInt.gcd(divisor, entry)
    }
    if (divisor.isZero) return vector
    whole = whole.map { it / divisor }
    val firstNonZero = whole.firstOrNull { !it.isZero }
    if (firstNonZero != null && firstNonZero.isNegative) {
        whole = whole.map { -it }
    }
    return whole.map { Expr.Number(Rational(it)) }
}
