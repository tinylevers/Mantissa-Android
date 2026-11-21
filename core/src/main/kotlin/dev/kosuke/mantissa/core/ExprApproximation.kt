package dev.kosuke.mantissa.core

import kotlin.math.abs

/** High-precision real decimal evaluation of canonical [Expr] trees. */

internal const val EXPR_MAX_EXTRA_DIGITS: Int = 2_500

fun Expr.approximation(
    precision: Int = BigDecimal.DEFAULT_PRECISION,
    values: Map<String, BigDecimal> = emptyMap(),
): BigDecimal {
    require(precision >= 1) { "Precision must be at least 1" }
    return evaluate(precision + 15, values).roundedToSignificantDigits(precision)
}

internal fun Expr.evaluate(working: Int, values: Map<String, BigDecimal>): BigDecimal = when (this) {
    is Expr.Number -> BigDecimal.fromRational(value, working)
    is Expr.Constant -> when (constant) {
        MathConstant.Pi -> BigDecimal.pi(working)
        MathConstant.E -> BigDecimal.e(working)
        MathConstant.I -> throw MathException(MathError.Domain)
        MathConstant.Infinity -> throw MathException(MathError.Overflow)
    }
    is Expr.Symbol -> values[name] ?: throw MathException(MathError.NotNumeric)
    is Expr.Sum -> {
        var total = BigDecimal(0)
        var largest = Int.MIN_VALUE
        for (term in terms) {
            val value = term.evaluate(working, values)
            value.decimalOrder?.let { largest = maxOf(largest, it) }
            total = total.adding(value, working)
        }
        val order = total.decimalOrder
        if (order != null && largest != Int.MIN_VALUE && order.toLong() < largest.toLong() - working.toLong() + 8L) {
            BigDecimal(0)
        } else {
            total
        }
    }
    is Expr.Product -> {
        var result = BigDecimal(1)
        for (factor in factors) {
            result = (result * factor.evaluate(working, values)).roundedToSignificantDigits(working)
        }
        result
    }
    is Expr.Power -> evaluatePower(base, exponent, working, values)
    is Expr.Function -> {
        val evaluated = arguments.mapTo(ArrayList(arguments.size)) { it.evaluate(working, values) }
        if (function.magnifiesArgumentError) {
            val order = evaluated[0].decimalOrder
            if (order != null && order > 0) {
                if (order > EXPR_MAX_EXTRA_DIGITS) throw MathException(MathError.Overflow)
                evaluated[0] = arguments[0].evaluate(working + order + 3, values)
            }
        }
        evaluateFunction(function, evaluated, working)
    }
}

internal fun evaluatePower(
    base: Expr,
    exponent: Expr,
    working: Int,
    values: Map<String, BigDecimal>,
): BigDecimal {
    var b = base.evaluate(working, values)
    val n = exponent.rational
    if (n != null) {
        if (n.isInteger) {
            val whole = n.numerator.asLong ?: throw MathException(MathError.Overflow)
            val digits = if (whole == Long.MIN_VALUE) 19 else abs(whole).toString().length
            if (digits > 1) b = base.evaluate(working + digits + 3, values)
            return b.power(whole, working)
        }
        if (b.isNegative) {
            if (n.denominator.isEven) throw MathException(MathError.Domain)
            val magnitude = b.magnitude.power(BigDecimal.fromRational(n, working), working)
            return if (n.numerator.isEven) magnitude else -magnitude
        }
        return b.power(BigDecimal.fromRational(n, working), working)
    }
    var y = exponent.evaluate(working, values)
    val order = y.decimalOrder
    if (order != null && order > 0) {
        if (order > EXPR_MAX_EXTRA_DIGITS) throw MathException(MathError.Overflow)
        if (b.signum > 0) {
            val rough = try { b.ln(10) } catch (_: MathException) { null }
            val size = rough?.let { (y * it).decimalOrder }
            if (size != null && size > 9) throw MathException(MathError.Overflow)
        }
        y = exponent.evaluate(working + order + 3, values)
        b = base.evaluate(working + order + 3, values)
    }
    if (b.isNegative) {
        val whole = y.asLong ?: throw MathException(MathError.Domain)
        return b.power(whole, working)
    }
    return b.power(y, working)
}

internal fun evaluateFunction(
    function: MathFunction,
    args: List<BigDecimal>,
    working: Int,
): BigDecimal = when (function) {
    MathFunction.Sin -> args[0].sin(working)
    MathFunction.Cos -> args[0].cos(working)
    MathFunction.Tan -> args[0].tan(working)
    MathFunction.Asin -> args[0].arcsine(working)
    MathFunction.Acos -> args[0].arccosine(working)
    MathFunction.Atan -> args[0].arctangent(working)
    MathFunction.Sinh -> args[0].sinh(working)
    MathFunction.Cosh -> args[0].cosh(working)
    MathFunction.Tanh -> args[0].tanh(working)
    MathFunction.Asinh -> args[0].asinh(working)
    MathFunction.Acosh -> args[0].acosh(working)
    MathFunction.Atanh -> args[0].atanh(working)
    MathFunction.Ln -> args[0].ln(working)
    MathFunction.Log -> args[0].log(args[1], working)
    MathFunction.Abs -> args[0].magnitude
    MathFunction.Floor -> when {
        args[0].exponent >= 0 -> args[0]
        args[0].decimalOrder?.let { it <= 0 } == true -> BigDecimal(if (args[0].isNegative) -1 else 0)
        else -> BigDecimal(args[0].floor)
    }
    MathFunction.Ceil -> when {
        args[0].exponent >= 0 -> args[0]
        args[0].decimalOrder?.let { it <= 0 } == true -> BigDecimal(if (args[0].isNegative) 0 else 1)
        else -> -BigDecimal((-args[0]).floor)
    }
    MathFunction.Round -> args[0].roundedToPlaces(0)
    MathFunction.Factorial -> {
        if (!args[0].isInteger || args[0].isNegative) throw MathException(MathError.Domain)
        val n = args[0].asInt ?: throw MathException(MathError.Overflow)
        val value = NumberTheory.factorial(n) ?: throw MathException(MathError.Overflow)
        BigDecimal(value)
    }
    MathFunction.Combinations, MathFunction.Permutations -> {
        if (!args[0].isInteger || !args[1].isInteger || args[0].isNegative || args[1].isNegative || args[1] > args[0]) {
            throw MathException(MathError.Domain)
        }
        val n = args[0].asInt ?: throw MathException(MathError.Overflow)
        val r = args[1].asInt ?: throw MathException(MathError.Overflow)
        val result = if (function == MathFunction.Combinations) {
            NumberTheory.combinations(n, r)
        } else {
            NumberTheory.permutations(n, r)
        }
        BigDecimal(result ?: throw MathException(MathError.Overflow))
    }
    MathFunction.Gcd, MathFunction.Lcm -> {
        if (!args[0].isInteger || !args[1].isInteger) throw MathException(MathError.Domain)
        val a = args[0].floor
        val b = args[1].floor
        val divisor = BigInt.gcd(a, b)
        if (function == MathFunction.Gcd) {
            BigDecimal(divisor)
        } else if (divisor.isZero) {
            BigDecimal(0)
        } else {
            BigDecimal((a * b).magnitude / divisor)
        }
    }
    MathFunction.Erf -> args[0].erf(working)
    MathFunction.Erfc -> args[0].erfc(working)
    MathFunction.Probit -> args[0].probit(working)
    MathFunction.Gamma -> args[0].gamma(working)
    MathFunction.Gammainc -> BigDecimal.gammaP(args[0], args[1], working)
    MathFunction.Gammaincinv -> BigDecimal.inverseGammaP(args[0], args[1], working)
    MathFunction.Betainc -> BigDecimal.betaI(args[0], args[1], args[2], working)
    MathFunction.Betaincinv -> BigDecimal.inverseBetaI(args[0], args[1], args[2], working)
}
