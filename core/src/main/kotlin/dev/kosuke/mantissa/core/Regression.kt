package dev.kosuke.mantissa.core

import kotlin.math.abs

/**
 * Exact and 60-digit transformed least-squares regressions: linear, polynomial (degrees 1..6),
 * exponential (`y = a b^x`), power (`y = a x^b`), and logarithmic (`y = a + b ln x`).
 */
data class Regression(
    val report: Report,
    val curve: Expr,
    val data: PairedData,
)

data class PolynomialFitResult(
    val coefficients: List<Expr>,
    val determination: Expr?,
)

data class LineFit(
    val slope: BigDecimal,
    val intercept: BigDecimal,
    val correlation: BigDecimal? = null,
    val determination: BigDecimal? = null,
)

data class TransformedFitResult(
    val a: BigDecimal,
    val b: BigDecimal,
    val fit: LineFit,
)

private const val REGRESSION_DIGITS: Int = 60

private fun BigDecimal.safeAdd(other: BigDecimal, precision: Int): BigDecimal {
    if (isZero) return other
    if (other.isZero) return this
    val gap = abs(exponent.toLong() - other.exponent.toLong())
    return if (gap <= 10_000L) this + other else adding(other, precision)
}

private fun BigDecimal.curveExpr(): Expr {
    val rounded = roundedToSignificantDigits(40)
    if (abs(rounded.exponent.toLong()) <= 10_000L) return Expr.Number(rounded.rational)
    return Expr.Number(Rational(rounded.significand)) *
        makePower(Expr.integer(10), Expr.integer(rounded.exponent))
}

private fun lineFit(xs: List<BigDecimal>, ys: List<BigDecimal>): LineFit {
    val p = REGRESSION_DIGITS
    val n = BigDecimal(xs.size)
    var sumX = BigDecimal(0)
    var sumY = BigDecimal(0)
    for (i in xs.indices) {
        sumX = sumX.safeAdd(xs[i], p + 20)
        sumY = sumY.safeAdd(ys[i], p + 20)
    }
    val meanX = sumX.dividedBy(n, precision = p + 10)
    val meanY = sumY.dividedBy(n, precision = p + 10)
    var sxx = BigDecimal(0)
    var syy = BigDecimal(0)
    var sxy = BigDecimal(0)
    for (i in xs.indices) {
        val dx = xs[i].safeAdd(-meanX, p + 10).roundedToSignificantDigits(p + 10)
        val dy = ys[i].safeAdd(-meanY, p + 10).roundedToSignificantDigits(p + 10)
        sxx = sxx.safeAdd(dx * dx, p + 20)
        syy = syy.safeAdd(dy * dy, p + 20)
        sxy = sxy.safeAdd(dx * dy, p + 20)
    }
    // A spread this small is rounding, not data.
    val tiny = BigDecimal(BigInt.ONE, -(p - 5))
    if (sxx.magnitude <= tiny) throw MathException(MathError.DegenerateData)
    val slope = sxy.dividedBy(sxx, precision = p)
    val intercept = meanY.safeAdd(-(slope * meanX), p).roundedToSignificantDigits(p)
    if (syy.magnitude <= tiny) return LineFit(slope = slope, intercept = intercept)
    val determination = (sxy * sxy).dividedBy(sxx * syy, precision = p)
    var correlation = determination.squareRoot(precision = p)
    if (sxy.isNegative) correlation = -correlation
    return LineFit(
        slope = slope,
        intercept = intercept,
        correlation = correlation,
        determination = determination,
    )
}

private fun workingDecimal(value: Expr): BigDecimal =
    value.approximation(precision = REGRESSION_DIGITS + 10)

private fun logarithms(values: List<BigDecimal>): List<BigDecimal> {
    val logs = ArrayList<BigDecimal>(values.size)
    for (value in values) {
        if (value.isNegative || value.isZero) throw MathException(MathError.Domain)
        logs.add(value.ln(precision = REGRESSION_DIGITS + 10))
    }
    return logs
}

/**
 * Exact least-squares polynomial of [degree] (`1..6`): coefficients from constant term upward and `R²`
 * (`null` when `y` has no spread).
 */
fun PairedData.polynomialFit(degree: Int): PolynomialFitResult {
    if (degree !in 1..6) throw MathException(MathError.Domain)
    if (count <= degree) throw MathException(MathError.InsufficientData)
    val size = degree + 1
    // The normal equations: Σ x^(i+j) · a_j = Σ x^i · y.
    val powers = ArrayList<List<Expr>>(2 * degree + 1)
    powers.add(List(count) { Expr.ONE })
    for (k in 1..(2 * degree)) {
        val prev = powers[k - 1]
        powers.add(prev.zip(xs) { p, x -> (p * x).expanded() })
    }
    val sums = powers.map { makeSum(it).expanded() }
    val normal = Matrix.generated(size, size) { row, column -> sums[row + column] }
    val rightEntries = (0 until size).map { row ->
        makeSum(powers[row].zip(ys) { p, y -> (p * y).expanded() }).expanded()
    }
    val right = Matrix(rowCount = size, columnCount = 1, entries = rightEntries)
    val solution = try {
        normal.inverse().multipliedBy(right)
    } catch (e: MathException) {
        // The points do not have enough distinct x values for a polynomial of this degree.
        if (e.error == MathError.Singular) throw MathException(MathError.DegenerateData)
        throw e
    }
    val coefficients = solution.entries
    val syyValue = syy
    if (syyValue.isZeroEntry) return PolynomialFitResult(coefficients = coefficients, determination = null)

    val residual = ArrayList<Expr>(count)
    for (i in 0 until count) {
        val x = xs[i]
        val y = ys[i]
        var value: Expr = Expr.ZERO
        var power: Expr = Expr.ONE
        for (coefficient in coefficients) {
            value += coefficient * power
            power = (power * x).expanded()
        }
        val difference = y - value
        residual.add((difference * difference).expanded())
    }
    val fraction = makeSum(residual).expanded().dividedBy(syyValue).expanded()
    return PolynomialFitResult(
        coefficients = coefficients,
        determination = (Expr.ONE - fraction).expanded(),
    )
}

/** `y = a b^x`: linear fit through `(x, ln y)`, with `a = e^intercept` and `b = e^slope`. All `y > 0`. */
fun PairedData.exponentialFit(): TransformedFitResult {
    val x = xs.map(::workingDecimal)
    val y = logarithms(ys.map(::workingDecimal))
    val fit = lineFit(x, y)
    return TransformedFitResult(
        a = fit.intercept.exp(precision = REGRESSION_DIGITS),
        b = fit.slope.exp(precision = REGRESSION_DIGITS),
        fit = fit,
    )
}

/** `y = a x^b`: linear fit through `(ln x, ln y)`, with `a = e^intercept` and `b = slope`. All `x, y > 0`. */
fun PairedData.powerFit(): TransformedFitResult {
    val x = logarithms(xs.map(::workingDecimal))
    val y = logarithms(ys.map(::workingDecimal))
    val fit = lineFit(x, y)
    return TransformedFitResult(
        a = fit.intercept.exp(precision = REGRESSION_DIGITS),
        b = fit.slope,
        fit = fit,
    )
}

/** `y = a + b ln x`: linear fit through `(ln x, y)`. All `x > 0`. */
fun PairedData.logarithmicFit(): TransformedFitResult {
    val x = logarithms(xs.map(::workingDecimal))
    val y = ys.map(::workingDecimal)
    val fit = lineFit(x, y)
    return TransformedFitResult(
        a = fit.intercept,
        b = fit.slope,
        fit = fit,
    )
}

/** Computes a regression report, symbolic curve in `x`, and validated paired data. */
fun Builder.regression(
    function: FunctionName,
    values: List<Quantity>,
    vectors: List<Boolean> = emptyList(),
): Regression {
    var remaining = values
    var degree = 0L
    if (function == FunctionName.Polyreg) {
        if (remaining.size < 2) throw MathException(MathError.DimensionMismatch)
        val last = remaining.last().asScalar ?: throw MathException(MathError.DimensionMismatch)
        remaining = remaining.dropLast(1)
        val whole = last.rational
        if (whole == null || !whole.isInteger) throw MathException(MathError.Domain)
        degree = whole.numerator.asLong ?: throw MathException(MathError.Domain)
    }
    val data = pairedData(remaining)
    val x = Expr.Symbol("x")

    return when (function) {
        FunctionName.Linreg -> {
            val slope = data.slope()
            val intercept = data.intercept()
            val line = (slope * x + intercept).expanded()
            val report = Report(
                rows = listOf(
                    Report.Row(Report.Label.Equation, listOf(line)),
                    Report.Row(Report.Label.Slope, listOf(slope)),
                    Report.Row(Report.Label.Intercept, listOf(intercept)),
                    Report.Row(Report.Label.Correlation, listOf(data.correlation())),
                    Report.Row(Report.Label.Determination, listOf(data.determination())),
                    Report.Row(Report.Label.Count, listOf(Expr.integer(data.count))),
                ),
                model = Report.Model.Linear,
            )
            Regression(report = report, curve = line, data = data)
        }

        FunctionName.Polyreg -> {
            if (degree !in 1L..6L) throw MathException(MathError.Domain)
            val degreeInt = degree.toInt()
            val (coefficients, determination) = data.polynomialFit(degreeInt)
            var curve: Expr = Expr.ZERO
            var power: Expr = Expr.ONE
            for (coefficient in coefficients) {
                curve += coefficient * power
                power *= x
            }
            curve = curve.expanded()
            val rows = ArrayList<Report.Row>(coefficients.size + 3)
            rows.add(Report.Row(Report.Label.Equation, listOf(curve)))
            for (powerIndex in coefficients.indices.reversed()) {
                rows.add(Report.Row(Report.Label.Coefficient(powerIndex), listOf(coefficients[powerIndex])))
            }
            if (determination != null) {
                rows.add(Report.Row(Report.Label.Determination, listOf(determination)))
            }
            rows.add(Report.Row(Report.Label.Count, listOf(Expr.integer(data.count))))
            Regression(
                report = Report(rows = rows, model = Report.Model.Polynomial(degreeInt)),
                curve = curve,
                data = data,
            )
        }

        FunctionName.Expreg, FunctionName.Powreg, FunctionName.Logreg -> {
            val (a, b, fit) = when (function) {
                FunctionName.Expreg -> data.exponentialFit()
                FunctionName.Powreg -> data.powerFit()
                else -> data.logarithmicFit()
            }
            val model = when (function) {
                FunctionName.Expreg -> Report.Model.Exponential
                FunctionName.Powreg -> Report.Model.Power
                else -> Report.Model.Logarithmic
            }
            val rows = ArrayList<Report.Row>(5)
            rows.add(Report.Row(Report.Label.ParameterA, approximations = listOf(a)))
            rows.add(Report.Row(Report.Label.ParameterB, approximations = listOf(b)))
            if (fit.correlation != null && fit.determination != null) {
                rows.add(Report.Row(Report.Label.Correlation, approximations = listOf(fit.correlation)))
                rows.add(Report.Row(Report.Label.Determination, approximations = listOf(fit.determination)))
            }
            rows.add(Report.Row(Report.Label.Count, listOf(Expr.integer(data.count))))
            val fractionA = a.curveExpr()
            val fractionB = b.curveExpr()
            val curve = when (model) {
                is Report.Model.Exponential -> fractionA * makePower(fractionB, x)
                is Report.Model.Power -> fractionA * makePower(x, fractionB)
                else -> fractionA + fractionB * Expr.apply(MathFunction.Ln, listOf(x))
            }
            Regression(report = Report(rows = rows, model = model), curve = curve, data = data)
        }

        else -> throw MathException(MathError.Unsupported)
    }
}

/**
 * Extracts regression scatter points and the fitted curve for plotting, or `null` if [text] is not
 * a valid regression call.
 */
fun Calculator.regressionContent(text: String): PlotContent? {
    val statement = try {
        Parser.parse(text)
    } catch (_: ParseException) {
        return null
    }
    if (statement !is Statement.Expression) return null
    val call = statement.syntax as? Syntax.Call ?: return null
    if (!call.function.isRegression) return null
    val builder = Builder(angleUnit = settings.angleUnit)
    val (values, written) = try {
        builder.quantities(call.arguments)
    } catch (_: MathException) {
        return null
    }
    val reg = try {
        builder.regression(call.function, values, vectors = written)
    } catch (_: MathException) {
        return null
    }
    val points = reg.data.xs.zip(reg.data.ys).mapNotNull { (x, y) ->
        try {
            val px = x.approximation(precision = 20).doubleValue
            val py = y.approximation(precision = 20).doubleValue
            if (px.isFinite() && py.isFinite()) PlotDataPoint(x = px, y = py) else null
        } catch (_: MathException) {
            null
        }
    }
    return PlotContent(functions = listOf(PlotFunction(reg.curve)), points = points)
}
