package dev.kosuke.mantissa.core

import kotlin.math.abs
import kotlin.math.log10

/** High-precision complex decimal evaluation of canonical [Expr] trees. */

fun Expr.complexApproximation(
    precision: Int = BigDecimal.DEFAULT_PRECISION,
    values: Map<String, BigDecimal> = emptyMap(),
): ComplexDecimal {
    require(precision >= 1) { "Precision must be at least 1" }
    val p = precision + 15
    val raw = complexEvaluate(p, values)
    val real = snapped(raw.real, raw.imaginary, p)
    val imaginary = snapped(raw.imaginary, raw.real, p)
    return ComplexDecimal(real, imaginary).roundedToSignificantDigits(precision)
}

private fun snapped(part: BigDecimal, against: BigDecimal, working: Int): BigDecimal {
    val order = part.decimalOrder ?: return part
    val largest = against.decimalOrder ?: return part
    return if (order.toLong() < largest.toLong() - working.toLong() + 8L) BigDecimal(0) else part
}

private fun Expr.complexEvaluate(working: Int, values: Map<String, BigDecimal>): ComplexDecimal = when (this) {
    is Expr.Number -> ComplexDecimal(BigDecimal.fromRational(value, working))
    is Expr.Constant -> when (constant) {
        MathConstant.Pi -> ComplexDecimal(BigDecimal.pi(working))
        MathConstant.E -> ComplexDecimal(BigDecimal.e(working))
        MathConstant.I -> ComplexDecimal(BigDecimal(0), BigDecimal(1))
        MathConstant.Infinity -> throw MathException(MathError.Overflow)
    }
    is Expr.Symbol -> {
        val value = values[name] ?: throw MathException(MathError.NotNumeric)
        ComplexDecimal(value)
    }
    is Expr.Sum -> {
        var total = ComplexDecimal(BigDecimal(0))
        var largest = Int.MIN_VALUE
        for (term in terms) {
            val value = term.complexEvaluate(working, values)
            value.real.decimalOrder?.let { largest = maxOf(largest, it) }
            value.imaginary.decimalOrder?.let { largest = maxOf(largest, it) }
            total = total.adding(value, working)
        }
        if (largest != Int.MIN_VALUE) {
            val reOrder = total.real.decimalOrder
            val imOrder = total.imaginary.decimalOrder
            val threshold = largest.toLong() - working.toLong() + 8L
            val newRe = if (reOrder != null && reOrder.toLong() < threshold) BigDecimal(0) else total.real
            val newIm = if (imOrder != null && imOrder.toLong() < threshold) BigDecimal(0) else total.imaginary
            total = ComplexDecimal(newRe, newIm)
        }
        total
    }
    is Expr.Product -> {
        var result = ComplexDecimal(BigDecimal(1))
        for (factor in factors) {
            result = result.multipliedBy(factor.complexEvaluate(working, values), working)
        }
        result
    }
    is Expr.Power -> complexPower(base, exponent, working, values)
    is Expr.Function -> complexFunction(function, arguments, working, values)
}

private fun complexPower(
    base: Expr,
    exponent: Expr,
    working: Int,
    values: Map<String, BigDecimal>,
): ComplexDecimal {
    var b = base.complexEvaluate(working, values)
    var y = exponent.complexEvaluate(working, values)

    if (b.isReal && y.isReal) {
        try {
            return ComplexDecimal(evaluatePower(base, exponent, working, values))
        } catch (e: MathException) {
            if (e.error != MathError.Domain) throw e
        }
    }

    if (b.isZero) {
        if (y.real.signum > 0 && y.isReal) return ComplexDecimal(BigDecimal(0))
        throw MathException(if (y.isReal) MathError.DivisionByZero else MathError.Domain)
    }

    if (y.isReal) {
        val whole = y.real.asInt
        if (whole != null) {
            if (whole != 0) {
                val dominantOrder = listOfNotNull(b.real.decimalOrder, b.imaginary.decimalOrder).maxOrNull() ?: 0
                val digitsPerFactor = if (abs(dominantOrder.toLong()) > 400_000_000L) {
                    abs(dominantOrder.toLong()).toDouble()
                } else {
                    val mag = b.magnitude(10)
                    val approximate = mag.doubleValue
                    if (approximate.isFinite() && approximate > 0.0) {
                        abs(log10(approximate))
                    } else {
                        abs((mag.decimalOrder ?: 0).toDouble())
                    }
                }
                val limit = if (whole < 0) 500_000_000.0 else 1_000_000_000.0
                if (digitsPerFactor * abs(whole.toLong()).toDouble() >= limit) {
                    throw MathException(MathError.Overflow)
                }
            }
            val digits = abs(whole.toLong()).toString().length
            if (digits > 1) b = base.complexEvaluate(working + digits + 3, values)
            return b.power(whole, working)
        }
    }

    val rough = y.multipliedBy(b.ln(20), 20)
    val extra = listOfNotNull(
        rough.real.decimalOrder,
        rough.imaginary.decimalOrder,
        y.real.decimalOrder,
        y.imaginary.decimalOrder,
    ).maxOrNull() ?: 0
    if (extra > EXPR_MAX_EXTRA_DIGITS) throw MathException(MathError.Overflow)
    if (extra > 0) {
        b = base.complexEvaluate(working + extra + 3, values)
        y = exponent.complexEvaluate(working + extra + 3, values)
    }
    val product = y.multipliedBy(b.ln(working + extra + 3), working + extra + 3)
    return product.exp(working)
}

private fun complexFunction(
    function: MathFunction,
    arguments: List<Expr>,
    working: Int,
    values: Map<String, BigDecimal>,
): ComplexDecimal {
    val evaluated = arguments.mapTo(ArrayList(arguments.size)) { it.complexEvaluate(working, values) }

    if (evaluated.all { it.isReal }) {
        var allStillReal = true
        val reals = evaluated.mapTo(ArrayList(evaluated.size)) { it.real }
        if (function.magnifiesArgumentError) {
            val order = reals[0].decimalOrder
            if (order != null && order > 0) {
                if (order > EXPR_MAX_EXTRA_DIGITS) throw MathException(MathError.Overflow)
                val extra = working + order + 3
                try {
                    reals[0] = arguments[0].evaluate(extra, values)
                } catch (e: MathException) {
                    if (e.error != MathError.Domain) throw e
                    val high = arguments[0].complexEvaluate(extra, values)
                    if (high.isReal) {
                        reals[0] = high.real
                    } else {
                        allStillReal = false
                        evaluated[0] = high
                    }
                }
            }
        }
        if (allStillReal) {
            try {
                return ComplexDecimal(evaluateFunction(function, reals, working))
            } catch (e: MathException) {
                if (e.error != MathError.Domain) throw e
                if (function != MathFunction.Ln && function != MathFunction.Log) throw e
            }
        }
    }

    val z = evaluated[0]
    return when (function) {
        MathFunction.Abs -> ComplexDecimal(z.magnitude(working))
        MathFunction.Sin -> z.sin(working)
        MathFunction.Cos -> z.cos(working)
        MathFunction.Sinh -> z.sinh(working)
        MathFunction.Cosh -> z.cosh(working)
        MathFunction.Tan -> z.sin(working + 5).dividedBy(z.cos(working + 5), working)
        MathFunction.Tanh -> z.sinh(working + 5).dividedBy(z.cosh(working + 5), working)
        MathFunction.Ln -> z.ln(working)
        MathFunction.Log -> z.ln(working + 5).dividedBy(evaluated[1].ln(working + 5), working)
        else -> throw MathException(MathError.Domain)
    }
}
