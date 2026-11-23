package dev.kosuke.mantissa.core

/**
 * Statistics function evaluation on scalars, vectors, and tables, plus one-variable summary reports.
 */

private fun wholeNumber(value: Expr, minimum: Int = 0): Int {
    val number = value.rational ?: throw MathException(MathError.Domain)
    if (!number.isInteger) throw MathException(MathError.Domain)
    val whole = number.numerator.asInt ?: throw MathException(MathError.Domain)
    if (whole < minimum) throw MathException(MathError.Domain)
    return whole
}

private fun vector(quantity: Quantity): List<Expr>? = when (quantity) {
    is Quantity.Scalar -> listOf(quantity.expr)
    is Quantity.MatrixValue -> if (quantity.matrix.isVector) quantity.matrix.entries else null
    is Quantity.ReportValue -> null
}

/** Extracts a one-variable [DataSet] from scalar arguments, one vector, or value/frequency vectors. */
fun Builder.dataSet(values: List<Quantity>, vectors: List<Boolean> = emptyList()): DataSet {
    if (values.size == 1) {
        val data = vector(values[0])
        if (data != null) return DataSet(values = data)
    }
    val written = vectors.size == values.size && vectors.all { it }
    if (values.size == 2 && (written || values.any { it.asScalar == null })) {
        val data = vector(values[0])
        val counts = vector(values[1])
        if (data != null && counts != null && data.size == counts.size) {
            val rawFrequencies = ArrayList<Long>(counts.size)
            for (count in counts) {
                val number = count.rational ?: throw MathException(MathError.Domain)
                if (!number.isInteger) throw MathException(MathError.Domain)
                val whole = number.numerator.asLong ?: throw MathException(MathError.Domain)
                if (whole < 0L) throw MathException(MathError.Domain)
                rawFrequencies.add(whole)
            }
            for (value in data) DataSet.requireReal(value)
            if (rawFrequencies.any { it > DataSet.MAX_COUNT.toLong() }) {
                throw MathException(MathError.Overflow)
            }
            return DataSet(values = data, frequencies = rawFrequencies.map { it.toInt() })
        }
    }
    if (values.all { it.asScalar != null }) {
        return DataSet(values = values.mapNotNull { it.asScalar })
    }
    throw MathException(MathError.DimensionMismatch)
}

/** Extracts [PairedData] from a two-column table or a pair of vectors. */
fun Builder.pairedData(values: List<Quantity>): PairedData {
    if (values.size == 1) {
        val table = (values[0] as? Quantity.MatrixValue)?.matrix
            ?: throw MathException(MathError.DimensionMismatch)
        if (table.columnCount != 2) throw MathException(MathError.DimensionMismatch)
        val rows = table.rows
        return PairedData(xs = rows.map { it[0] }, ys = rows.map { it[1] })
    }
    if (values.size != 2) throw MathException(MathError.DimensionMismatch)
    val xs = vector(values[0]) ?: throw MathException(MathError.DimensionMismatch)
    val ys = vector(values[1]) ?: throw MathException(MathError.DimensionMismatch)
    return PairedData(xs = xs, ys = ys)
}

/** Evaluates call [arguments] to quantities along with flags noting which were written as matrices. */
fun Builder.quantities(arguments: List<Syntax>): Pair<List<Quantity>, List<Boolean>> {
    val values = ArrayList<Quantity>(arguments.size)
    val written = ArrayList<Boolean>(arguments.size)
    for (argument in arguments) {
        values.add(value(argument))
        val isWrittenMatrix = when (argument) {
            is Syntax.Matrix -> true
            is Syntax.Symbol -> environment[argument.name] is Quantity.MatrixValue
            else -> false
        }
        written.add(isWrittenMatrix)
    }
    return values to written
}

/** Evaluates a statistics or regression call on evaluated [Quantity] arguments. */
fun Builder.statisticsCall(
    function: FunctionName,
    values: List<Quantity>,
    vectors: List<Boolean> = emptyList(),
): Quantity {
    if (values.any { it is Quantity.ReportValue }) throw MathException(MathError.Unsupported)
    return when (function) {
        FunctionName.Quartile, FunctionName.Percentile -> {
            if (values.size != 2) throw MathException(MathError.DimensionMismatch)
            val parameter = values[1].asScalar ?: throw MathException(MathError.DimensionMismatch)
            val data = dataSet(listOf(values[0]))
            if (function == FunctionName.Quartile) {
                return Quantity.Scalar(data.quartile(wholeNumber(parameter)))
            }
            val percent = parameter.rational ?: throw MathException(MathError.Unsupported)
            Quantity.Scalar(data.percentile(percent))
        }

        FunctionName.Cov, FunctionName.Covp, FunctionName.Corr, FunctionName.Slope, FunctionName.Intercept -> {
            val pairs = pairedData(values)
            val scalar = when (function) {
                FunctionName.Cov -> pairs.covariance(population = false)
                FunctionName.Covp -> pairs.covariance(population = true)
                FunctionName.Corr -> pairs.correlation()
                FunctionName.Slope -> pairs.slope()
                else -> pairs.intercept()
            }
            Quantity.Scalar(scalar)
        }

        FunctionName.Linreg, FunctionName.Polyreg, FunctionName.Expreg, FunctionName.Powreg, FunctionName.Logreg ->
            Quantity.ReportValue(regression(function, values, vectors = vectors).report)

        FunctionName.Stats ->
            Quantity.ReportValue(summary(dataSet(values, vectors = vectors)))

        FunctionName.Sort -> {
            val data = dataSet(values, vectors = vectors)
            if (data.count > Matrix.MAX_ROWS) throw MathException(MathError.Overflow)
            val sorted = ArrayList<Expr>(data.count)
            for (i in data.values.indices) {
                val item = data.values[i]
                repeat(data.frequencies[i]) { sorted.add(item) }
            }
            Quantity.collapsing(Matrix(rowCount = sorted.size, columnCount = 1, entries = sorted))
        }

        FunctionName.Mode -> {
            val modes = dataSet(values, vectors = vectors).modes ?: throw MathException(MathError.NoMode)
            Quantity.collapsing(Matrix(rowCount = modes.size, columnCount = 1, entries = modes))
        }

        else -> {
            val data = dataSet(values, vectors = vectors)
            val scalar = when (function) {
                FunctionName.Count -> Expr.integer(data.count)
                FunctionName.Total -> data.total
                FunctionName.Sumsq -> data.sumOfSquares
                FunctionName.Mean -> data.mean
                FunctionName.Median -> data.median
                FunctionName.Range -> data.range
                FunctionName.Min -> data.minimum
                FunctionName.Max -> data.maximum
                FunctionName.Variance -> data.variance(population = false)
                FunctionName.Varp -> data.variance(population = true)
                FunctionName.Stdev -> data.deviation(population = false)
                FunctionName.Stdevp -> data.deviation(population = true)
                FunctionName.Iqr -> (data.quartile(3) - data.quartile(1)).expanded()
                else -> throw MathException(MathError.Unsupported)
            }
            Quantity.Scalar(scalar)
        }
    }
}

/** Evaluates a statistics function on scalar arguments. */
fun Builder.statisticsCall(
    function: FunctionName,
    scalars: List<Expr>,
): Expr {
    val result = statisticsCall(function, scalars.map { Quantity.Scalar(it) })
    return (result as? Quantity.Scalar)?.expr ?: throw MathException(MathError.Unsupported)
}

private fun summary(data: DataSet): Report {
    val rows = ArrayList<Report.Row>(12)
    rows.add(Report.Row(Report.Label.Count, listOf(Expr.integer(data.count))))
    rows.add(Report.Row(Report.Label.Mean, listOf(data.mean)))
    rows.add(Report.Row(Report.Label.Sum, listOf(data.total)))
    rows.add(Report.Row(Report.Label.SumOfSquares, listOf(data.sumOfSquares)))
    if (data.count >= 2) {
        rows.add(Report.Row(Report.Label.SampleDeviation, listOf(data.deviation(population = false))))
    }
    rows.add(Report.Row(Report.Label.PopulationDeviation, listOf(data.deviation(population = true))))
    rows.add(Report.Row(Report.Label.Minimum, listOf(data.minimum)))
    rows.add(Report.Row(Report.Label.FirstQuartile, listOf(data.quartile(1))))
    rows.add(Report.Row(Report.Label.Median, listOf(data.median)))
    rows.add(Report.Row(Report.Label.ThirdQuartile, listOf(data.quartile(3))))
    rows.add(Report.Row(Report.Label.Maximum, listOf(data.maximum)))
    data.modes?.let { modes ->
        rows.add(Report.Row(Report.Label.Mode, modes))
    }
    return Report(rows = rows)
}
