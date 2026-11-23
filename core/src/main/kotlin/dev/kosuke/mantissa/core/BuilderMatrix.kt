package dev.kosuke.mantissa.core

/** Value produced by evaluating a formula: scalar [Expr], [Matrix], or statistics [Report]. */
sealed class Quantity {
    data class Scalar(val expr: Expr) : Quantity()
    data class MatrixValue(val matrix: Matrix) : Quantity()
    data class ReportValue(val report: Report) : Quantity()

    val asMatrix: Matrix
        get() = if (this is MatrixValue) matrix else Matrix.scalar(asScalar ?: Expr.ZERO)

    val asScalar: Expr?
        get() = (this as? Scalar)?.expr

    fun inverse(): Quantity = when (this) {
        is Scalar -> Scalar(Expr.ONE.dividedBy(expr))
        is MatrixValue -> collapsing(matrix.inverse())
        is ReportValue -> throw MathException(MathError.Unsupported)
    }

    fun mapped(transform: (Expr) -> Expr): Quantity = when (this) {
        is Scalar -> Scalar(transform(expr))
        is MatrixValue -> MatrixValue(matrix.mapped(transform))
        is ReportValue -> ReportValue(report.mapped(transform))
    }

    companion object {
        fun collapsing(matrix: Matrix): Quantity =
            if (matrix.entries.size == 1) Scalar(matrix.entries[0]) else MatrixValue(matrix)
    }
}

fun Builder.value(syntax: Syntax): Quantity {
    if (!syntax.involvesMatrix(bound = matrixNames)) return Quantity.Scalar(build(syntax))
    return when (syntax) {
        is Syntax.Symbol -> environment[syntax.name] ?: throw MathException(MathError.Unsupported)
        is Syntax.Number, is Syntax.Constant, Syntax.Infinity -> Quantity.Scalar(build(syntax))
        is Syntax.Matrix -> {
            val built = ArrayList<List<Expr>>(syntax.rows.size)
            for (row in syntax.rows) {
                val cells = ArrayList<Expr>(row.size)
                for (cell in row) {
                    val entry = (value(cell) as? Quantity.Scalar)?.expr
                        ?: throw MathException(MathError.Unsupported)
                    cells.add(entry.trigonometricallyTidied())
                }
                built.add(cells)
            }
            val matrix = Matrix.fromRows(built) ?: throw MathException(MathError.Overflow)
            Quantity.collapsing(matrix)
        }
        is Syntax.Negate -> when (val operand = value(syntax.operand)) {
            is Quantity.Scalar -> Quantity.Scalar(-operand.expr)
            is Quantity.MatrixValue -> Quantity.MatrixValue(operand.matrix.negated())
            is Quantity.ReportValue -> throw MathException(MathError.Unsupported)
        }
        is Syntax.Binary -> binary(syntax.op, value(syntax.left), value(syntax.right))
        is Syntax.Postfix -> {
            val number = value(syntax.operand).asScalar ?: throw MathException(MathError.Unsupported)
            Quantity.Scalar(postfix(syntax.op, number))
        }
        is Syntax.Radical -> {
            val number = value(syntax.radicand).asScalar ?: throw MathException(MathError.Unsupported)
            val builtIndex = syntax.index?.let {
                value(it).asScalar ?: throw MathException(MathError.Unsupported)
            }
            Quantity.Scalar(radical(builtIndex, number))
        }
        is Syntax.Call -> {
            val values = if (syntax.function.isCalculus) {
                emptyList()
            } else {
                syntax.arguments.map { value(it) }
            }
            call(syntax.function, syntax.arguments, values)
        }
    }
}

internal fun Builder.binary(op: BinaryOperator, left: Quantity, right: Quantity): Quantity = when {
    left is Quantity.Scalar && right is Quantity.Scalar -> when (op) {
        BinaryOperator.Add -> Quantity.Scalar(left.expr + right.expr)
        BinaryOperator.Subtract -> Quantity.Scalar(left.expr - right.expr)
        BinaryOperator.Multiply -> Quantity.Scalar(left.expr * right.expr)
        BinaryOperator.Divide -> Quantity.Scalar(left.expr.dividedBy(right.expr))
        BinaryOperator.Power -> Quantity.Scalar(left.expr.raisedTo(right.expr))
    }
    left is Quantity.MatrixValue && right is Quantity.MatrixValue -> when (op) {
        BinaryOperator.Add -> Quantity.MatrixValue(left.matrix.adding(right.matrix))
        BinaryOperator.Subtract -> Quantity.MatrixValue(left.matrix.subtracting(right.matrix))
        BinaryOperator.Multiply -> Quantity.collapsing(left.matrix.multipliedBy(right.matrix))
        BinaryOperator.Divide, BinaryOperator.Power -> throw MathException(MathError.Unsupported)
    }
    left is Quantity.Scalar && right is Quantity.MatrixValue -> when (op) {
        BinaryOperator.Multiply -> Quantity.MatrixValue(right.matrix.scaled(left.expr))
        BinaryOperator.Add, BinaryOperator.Subtract -> throw MathException(MathError.DimensionMismatch)
        BinaryOperator.Divide, BinaryOperator.Power -> throw MathException(MathError.Unsupported)
    }
    left is Quantity.MatrixValue && right is Quantity.Scalar -> when (op) {
        BinaryOperator.Multiply -> Quantity.MatrixValue(left.matrix.scaled(right.expr))
        BinaryOperator.Divide -> Quantity.MatrixValue(left.matrix.dividedBy(right.expr))
        BinaryOperator.Add, BinaryOperator.Subtract -> throw MathException(MathError.DimensionMismatch)
        BinaryOperator.Power -> matrixPower(left.matrix, right.expr)
    }
    else -> throw MathException(MathError.Unsupported)
}

private fun matrixPower(matrix: Matrix, exponent: Expr): Quantity {
    if (exponent == Expr.Symbol("T")) return Quantity.collapsing(matrix.transposed())
    val value = exponent.rational
    if (value == null || !value.isInteger) throw MathException(MathError.Unsupported)
    val whole = value.numerator.asInt ?: throw MathException(MathError.Unsupported)
    return Quantity.collapsing(matrix.raisedTo(whole))
}

private fun Builder.call(
    function: FunctionName,
    arguments: List<Syntax>,
    values: List<Quantity>,
): Quantity {
    if (function.isCalculus) {
        return Quantity.Scalar(build(Syntax.Call(function, arguments)))
    }
    val written = arguments.map { argument ->
        when (argument) {
            is Syntax.Matrix -> true
            is Syntax.Symbol -> environment[argument.name] is Quantity.MatrixValue
            else -> false
        }
    }
    if (function.isStatisticsFunction ||
        ((function == FunctionName.Min || function == FunctionName.Max) && written.contains(true))
    ) {
        return statisticsCall(function, values, vectors = written)
    }
    if (function.isMatrixFunction) return matrixCall(function, values)
    if (values.any { it.asScalar == null }) {
        if (function != FunctionName.Abs || values.size != 1) throw MathException(MathError.Unsupported)
        val matrix = values[0].asMatrix
        return Quantity.Scalar(if (matrix.isVector) matrix.norm() else matrix.determinant())
    }
    val numbers = values.mapNotNull { it.asScalar }
    return Quantity.Scalar(call(function, numbers, arguments.any { it.mentionsPi }))
}

private fun matrixCall(function: FunctionName, values: List<Quantity>): Quantity = when (function) {
    FunctionName.Identity -> {
        val size = values[0].asScalar?.rational
        val count = if (size != null && size.isInteger) size.numerator.asInt else null
        if (count == null || count !in 1..Matrix.MAX_DIMENSION) throw MathException(MathError.Domain)
        Quantity.collapsing(Matrix.identity(count))
    }
    FunctionName.Det -> Quantity.Scalar(values[0].asMatrix.determinant())
    FunctionName.Inverse -> Quantity.collapsing(values[0].asMatrix.inverse())
    FunctionName.Transpose -> Quantity.collapsing(values[0].asMatrix.transposed())
    FunctionName.Trace -> Quantity.Scalar(values[0].asMatrix.trace())
    FunctionName.Rank -> Quantity.Scalar(Expr.integer(values[0].asMatrix.rank()))
    FunctionName.Rref -> Quantity.collapsing(values[0].asMatrix.reducedRowEchelonForm())
    FunctionName.Dot -> Quantity.Scalar(values[0].asMatrix.dot(values[1].asMatrix))
    FunctionName.Cross -> Quantity.MatrixValue(values[0].asMatrix.cross(values[1].asMatrix))
    FunctionName.Norm -> Quantity.Scalar(values[0].asMatrix.norm())
    FunctionName.Eigvals -> {
        val eigenvalues = values[0].asMatrix.eigenvalues()
        Quantity.collapsing(Matrix(rowCount = eigenvalues.size, columnCount = 1, entries = eigenvalues))
    }
    FunctionName.Eigvecs -> Quantity.collapsing(values[0].asMatrix.eigenvectors())
    else -> throw MathException(MathError.Unsupported)
}
