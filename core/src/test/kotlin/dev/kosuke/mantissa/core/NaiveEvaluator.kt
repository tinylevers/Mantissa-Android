package dev.kosuke.mantissa.core

/**
 * Unsimplified direct decimal evaluator at 120 digits, mirroring iOS Mantissa's `NaiveEvaluator.swift`.
 */
class NaiveEvaluator(val angleUnit: AngleUnit) {
    val precision: Int = 120

    fun evaluate(syntax: Syntax): BigDecimal {
        val p = precision
        return when (syntax) {
            is Syntax.Number -> BigDecimal.fromRational(syntax.value, p)
            is Syntax.Symbol, Syntax.Infinity, is Syntax.Matrix -> throw MathException(MathError.NotNumeric)
            is Syntax.Constant -> when (syntax.constant) {
                MathConstant.Pi -> BigDecimal.pi(p)
                MathConstant.E -> BigDecimal.e(p)
                else -> throw MathException(MathError.Domain)
            }
            is Syntax.Negate -> -evaluate(syntax.operand)
            is Syntax.Binary -> {
                val a = evaluate(syntax.left)
                val b = evaluate(syntax.right)
                when (syntax.op) {
                    BinaryOperator.Add -> a.adding(b, p)
                    BinaryOperator.Subtract -> a.adding(-b, p)
                    BinaryOperator.Multiply -> (a * b).roundedToSignificantDigits(p)
                    BinaryOperator.Divide -> a.dividedBy(b, p)
                    BinaryOperator.Power -> power(a, b)
                }
            }
            is Syntax.Postfix -> {
                val value = evaluate(syntax.operand)
                when (syntax.op) {
                    PostfixOperator.Factorial -> {
                        val n = value.asInt ?: throw MathException(MathError.Domain)
                        if (n < 0) throw MathException(MathError.Domain)
                        val result = NumberTheory.factorial(n) ?: throw MathException(MathError.Overflow)
                        BigDecimal(result)
                    }
                    PostfixOperator.Percent -> value.dividedBy(BigDecimal(100), p)
                    PostfixOperator.Degree -> if (angleUnit == AngleUnit.Degrees) value else toRadians(value)
                }
            }
            is Syntax.Call -> {
                val values = syntax.arguments.map { evaluate(it) }
                val mentionsPi = syntax.arguments.any { it.mentionsPi }
                call(syntax.function, values, mentionsPi)
            }
            is Syntax.Radical -> {
                val value = evaluate(syntax.radicand)
                if (syntax.index == null) value.squareRoot(p)
                else root(value, evaluate(syntax.index))
            }
        }
    }

    private fun power(base: BigDecimal, exponent: BigDecimal): BigDecimal {
        if (!exponent.isInteger) requireWellConditioned(exponent)
        return base.power(exponent, precision)
    }

    private fun requireWellConditioned(argument: BigDecimal) {
        val order = argument.decimalOrder
        if (order != null && order > 60) throw MathException(MathError.Overflow)
    }

    private fun root(value: BigDecimal, index: BigDecimal): BigDecimal {
        val reciprocal = BigDecimal(1).dividedBy(index, precision)
        val n = index.asLong
        if (value.isNegative && n != null && n % 2L != 0L) {
            return -(value.magnitude.power(reciprocal, precision))
        }
        return value.power(reciprocal, precision)
    }

    private fun snapped(value: BigDecimal): BigDecimal {
        val order = value.decimalOrder ?: return value
        return if (order < -(precision - 15)) BigDecimal(0) else value
    }

    private fun toRadians(value: BigDecimal): BigDecimal =
        (value * BigDecimal.pi(precision)).dividedBy(BigDecimal(180), precision)

    private fun toDegrees(value: BigDecimal): BigDecimal =
        (value * BigDecimal(180)).dividedBy(BigDecimal.pi(precision), precision)

    private fun call(function: FunctionName, x: List<BigDecimal>, mentionsPi: Boolean): BigDecimal {
        val p = precision
        return when (function) {
            FunctionName.Sin, FunctionName.Cos, FunctionName.Tan -> {
                val angle = if (angleUnit == AngleUnit.Degrees && !mentionsPi) toRadians(x[0]) else x[0]
                requireWellConditioned(angle)
                val sine = snapped(angle.sin(p))
                val cosine = snapped(angle.cos(p))
                when (function) {
                    FunctionName.Sin -> sine
                    FunctionName.Cos -> cosine
                    else -> sine.dividedBy(cosine, p)
                }
            }
            FunctionName.Cot, FunctionName.Sec, FunctionName.Csc -> {
                val angle = if (angleUnit == AngleUnit.Degrees && !mentionsPi) toRadians(x[0]) else x[0]
                requireWellConditioned(angle)
                val sine = snapped(angle.sin(p))
                val cosine = snapped(angle.cos(p))
                when (function) {
                    FunctionName.Cot -> cosine.dividedBy(sine, p)
                    FunctionName.Sec -> BigDecimal(1).dividedBy(cosine, p)
                    else -> BigDecimal(1).dividedBy(sine, p)
                }
            }
            FunctionName.Asin, FunctionName.Acos, FunctionName.Atan -> {
                if (function == FunctionName.Atan && x.size == 2) {
                    val y = x[0]
                    val abscissa = x[1]
                    if (abscissa.isZero) {
                        if (y.isZero) throw MathException(MathError.Domain)
                        val quarter = BigDecimal.pi(p).dividedBy(BigDecimal(2), p)
                        val signed = if (y.isNegative) -quarter else quarter
                        return if (angleUnit == AngleUnit.Degrees) toDegrees(signed) else signed
                    }
                    val base = y.dividedBy(abscissa, p).arctangent(p)
                    val moved = if (abscissa.isNegative) {
                        if (y.isNegative) base - BigDecimal.pi(p) else base + BigDecimal.pi(p)
                    } else {
                        base
                    }
                    return if (angleUnit == AngleUnit.Degrees) toDegrees(moved) else moved
                }
                val result = when (function) {
                    FunctionName.Asin -> x[0].arcsine(p)
                    FunctionName.Acos -> x[0].arccosine(p)
                    else -> x[0].arctangent(p)
                }
                if (angleUnit == AngleUnit.Degrees) toDegrees(result) else result
            }
            FunctionName.Sinh -> { requireWellConditioned(x[0]); x[0].sinh(p) }
            FunctionName.Cosh -> { requireWellConditioned(x[0]); x[0].cosh(p) }
            FunctionName.Tanh -> { requireWellConditioned(x[0]); x[0].tanh(p) }
            FunctionName.Asinh -> x[0].asinh(p)
            FunctionName.Acosh -> x[0].acosh(p)
            FunctionName.Atanh -> x[0].atanh(p)
            FunctionName.Ln -> x[0].ln(p)
            FunctionName.Log -> x[0].log(if (x.size == 2) x[1] else BigDecimal(10), p)
            FunctionName.Sqrt -> x[0].squareRoot(p)
            FunctionName.Cbrt -> root(x[0], BigDecimal(3))
            FunctionName.Root -> root(x[0], x[1])
            FunctionName.Exp -> { requireWellConditioned(x[0]); x[0].exp(p) }
            FunctionName.Abs -> x[0].magnitude
            FunctionName.Floor -> BigDecimal(x[0].floor)
            FunctionName.Ceil -> -BigDecimal((-x[0]).floor)
            FunctionName.Round -> x[0].roundedToPlaces(0)
            FunctionName.NCr, FunctionName.NPr -> {
                val n = x[0].asInt ?: throw MathException(MathError.Domain)
                val r = x[1].asInt ?: throw MathException(MathError.Domain)
                if (n < 0 || r < 0 || r > n) throw MathException(MathError.Domain)
                val value = if (function == FunctionName.NCr) NumberTheory.combinations(n, r) else NumberTheory.permutations(n, r)
                BigDecimal(value ?: throw MathException(MathError.Overflow))
            }
            FunctionName.Acot -> {
                val result = BigDecimal.pi(p).dividedBy(BigDecimal(2), p) - x[0].arctangent(p)
                if (angleUnit == AngleUnit.Degrees) toDegrees(result) else result
            }
            FunctionName.Asec, FunctionName.Acsc -> {
                val reciprocal = BigDecimal(1).dividedBy(x[0], p)
                val result = if (function == FunctionName.Asec) reciprocal.arccosine(p) else reciprocal.arcsine(p)
                if (angleUnit == AngleUnit.Degrees) toDegrees(result) else result
            }
            FunctionName.Coth, FunctionName.Sech, FunctionName.Csch -> {
                requireWellConditioned(x[0])
                val s = x[0].sinh(p)
                val c = x[0].cosh(p)
                when (function) {
                    FunctionName.Coth -> c.dividedBy(s, p)
                    FunctionName.Sech -> BigDecimal(1).dividedBy(c, p)
                    else -> BigDecimal(1).dividedBy(s, p)
                }
            }
            FunctionName.Acoth, FunctionName.Asech, FunctionName.Acsch -> {
                val reciprocal = BigDecimal(1).dividedBy(x[0], p)
                when (function) {
                    FunctionName.Acoth -> reciprocal.atanh(p)
                    FunctionName.Asech -> reciprocal.acosh(p)
                    else -> reciprocal.asinh(p)
                }
            }
            FunctionName.Mod -> {
                if (x[1].isZero) throw MathException(MathError.DivisionByZero)
                val quotient = x[0].dividedBy(x[1], p + 10)
                val fraction = quotient - BigDecimal(quotient.floor)
                val tolerance = BigDecimal(BigInt.ONE, -30)
                if (fraction.magnitude < tolerance || (BigDecimal(1) - fraction).magnitude < tolerance) {
                    throw MathException(MathError.Domain)
                }
                x[0] - x[1] * BigDecimal(quotient.floor)
            }
            FunctionName.Min -> x.drop(1).fold(x[0]) { a, b -> if (a < b) a else b }
            FunctionName.Max -> x.drop(1).fold(x[0]) { a, b -> if (a > b) a else b }
            FunctionName.Sign -> {
                val order = x[0].decimalOrder
                if (order != null && order < -(p - 15)) throw MathException(MathError.Domain)
                BigDecimal(if (x[0].isZero) 0 else if (x[0].isNegative) -1 else 1)
            }
            FunctionName.Gcd, FunctionName.Lcm -> {
                if (!x[0].isInteger || !x[1].isInteger) throw MathException(MathError.Domain)
                val a = x[0].floor
                val b = x[1].floor
                val divisor = BigInt.gcd(a, b)
                if (function == FunctionName.Gcd) BigDecimal(divisor)
                else if (divisor.isZero) BigDecimal(0) else BigDecimal((a * b).magnitude / divisor)
            }
            else -> throw MathException(MathError.NotNumeric)
        }
    }
}
