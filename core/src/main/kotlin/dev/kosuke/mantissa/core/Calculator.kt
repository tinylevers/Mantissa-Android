package dev.kosuke.mantissa.core

/** Configuration for [Calculator]. */
data class CalculatorSettings(
    val angleUnit: AngleUnit = AngleUnit.Radians,
    val precision: Int = 50,
)

/** Result of evaluating a single expression input. */
data class Evaluation(
    val exact: Expr,
    val approximation: BigDecimal? = null,
    val complexApproximation: ComplexDecimal? = null,
    val approximationError: MathError? = null,
    val isAntiderivative: Boolean = false,
    val otherForms: List<ExpressionForm> = emptyList(),
)

/** Typed failure reasons returned by [Calculator]. */
sealed class CalculatorError {
    data class Parse(val error: ParseError) : CalculatorError()
    data class Math(val error: MathError) : CalculatorError()
    data class Unsupported(val kind: UnsupportedKind) : CalculatorError()

    enum class UnsupportedKind {
        Equation,
        System,
        Matrix,
    }
}

class CalculatorException(
    val error: CalculatorError,
    message: String = error.toString(),
) : Exception(message)

/** What an input comes to: a number/expression, a matrix, a multi-line worksheet, or a statistics/regression report. */
sealed class Computation {
    data class Number(val evaluation: Evaluation) : Computation()
    data class MatrixValue(val matrix: Matrix) : Computation()
    data class Lines(val lines: List<WorkedLine>) : Computation()
    data class ReportValue(val report: Report) : Computation()
}

/**
 * Main entry point: text input to canonical exact [Expr] (or [Matrix], worksheet lines, or [Report]) plus
 * high-precision real or complex decimal approximation.
 */
class Calculator(
    val settings: CalculatorSettings = CalculatorSettings(),
) {
    fun evaluate(text: String): Evaluation = when (val result = compute(text)) {
        is Computation.Number -> result.evaluation
        is Computation.MatrixValue, is Computation.Lines, is Computation.ReportValue ->
            throw CalculatorException(CalculatorError.Unsupported(CalculatorError.UnsupportedKind.Matrix))
    }

    fun compute(text: String): Computation {
        val statement = try {
            Parser.parse(text)
        } catch (e: ParseException) {
            throw CalculatorException(CalculatorError.Parse(e.error))
        }
        return when (statement) {
            is Statement.Expression -> {
                val value = try {
                    Builder(angleUnit = settings.angleUnit).value(statement.syntax)
                } catch (e: MathException) {
                    throw CalculatorException(CalculatorError.Math(e.error))
                }
                val exact = when (value) {
                    is Quantity.MatrixValue -> return Computation.MatrixValue(value.matrix.mapped { it.trigonometricallyTidied() })
                    is Quantity.ReportValue -> return Computation.ReportValue(value.report)
                    is Quantity.Scalar -> value.expr
                }
                val isAntiderivative = statement.syntax is Syntax.Call &&
                    statement.syntax.function == FunctionName.Int_ &&
                    statement.syntax.arguments.size <= 2
                val result = evaluation(exact.trigonometricallyTidied())
                Computation.Number(
                    result.copy(
                        isAntiderivative = isAntiderivative,
                        otherForms = result.exact.otherForms(),
                    ),
                )
            }
            is Statement.Relation -> {
                if (statement.involvesMatrix) return Computation.Lines(worksheet(statement))
                throw CalculatorException(CalculatorError.Unsupported(CalculatorError.UnsupportedKind.Equation))
            }
            is Statement.System -> {
                if (statement.involvesMatrix) return Computation.Lines(worksheet(statement))
                throw CalculatorException(CalculatorError.Unsupported(CalculatorError.UnsupportedKind.System))
            }
        }
    }

    private fun evaluation(exact: Expr): Evaluation {
        if (exact.freeSymbols.isNotEmpty() || exact.containsInfinity) {
            return Evaluation(exact = exact)
        }
        return try {
            Evaluation(exact = exact, approximation = exact.approximation(precision = settings.precision))
        } catch (e: MathException) {
            if (e.error == MathError.Domain) {
                val complex = try {
                    exact.complexApproximation(precision = settings.precision)
                } catch (_: MathException) {
                    null
                }
                if (complex != null) {
                    return if (complex.isReal) {
                        Evaluation(exact = exact, approximation = complex.real)
                    } else {
                        Evaluation(exact = exact, complexApproximation = complex)
                    }
                }
            }
            Evaluation(exact = exact, approximationError = e.error)
        }
    }
}
