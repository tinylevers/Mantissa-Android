package dev.kosuke.mantissa.core

/** Labelled statistics or regression report returned by `stats(...)` and regression functions. */
data class Report(
    val rows: List<Row>,
    val model: Model? = null,
) {
    sealed class Label {
        data object Count : Label()
        data object Mean : Label()
        data object Sum : Label()
        data object SumOfSquares : Label()
        data object SampleDeviation : Label()
        data object PopulationDeviation : Label()
        data object Minimum : Label()
        data object FirstQuartile : Label()
        data object Median : Label()
        data object ThirdQuartile : Label()
        data object Maximum : Label()
        data object Mode : Label()
        data object Equation : Label()
        data object Slope : Label()
        data object Intercept : Label()
        data object Correlation : Label()
        data object Determination : Label()
        data class Coefficient(val power: Int) : Label()
        data object ParameterA : Label()
        data object ParameterB : Label()
    }

    sealed class Model {
        data object Linear : Model()
        data class Polynomial(val degree: Int) : Model()
        data object Exponential : Model()
        data object Power : Model()
        data object Logarithmic : Model()
    }

    data class Row(
        val label: Label,
        val values: List<Expr> = emptyList(),
        val approximations: List<BigDecimal> = emptyList(),
    )

    fun mapped(transform: (Expr) -> Expr): Report =
        copy(rows = rows.map { row -> row.copy(values = row.values.map(transform)) })
}
