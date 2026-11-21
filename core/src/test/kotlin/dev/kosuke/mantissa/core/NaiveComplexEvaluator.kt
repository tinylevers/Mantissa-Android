package dev.kosuke.mantissa.core

import kotlin.math.abs

/**
 * Unsimplified direct complex evaluator at 100 digits, mirroring iOS Mantissa's `NaiveComplexEvaluator.swift`.
 */
class NaiveComplexEvaluator {
    val precision: Int = 100

    fun evaluate(syntax: Syntax): ComplexDecimal {
        val p = precision
        return when (syntax) {
            is Syntax.Number -> ComplexDecimal(BigDecimal.fromRational(syntax.value, p))
            is Syntax.Symbol, Syntax.Infinity, is Syntax.Matrix -> throw MathException(MathError.NotNumeric)
            is Syntax.Constant -> when (syntax.constant) {
                MathConstant.Pi -> ComplexDecimal(BigDecimal.pi(p))
                MathConstant.E -> ComplexDecimal(BigDecimal.e(p))
                MathConstant.I -> ComplexDecimal(BigDecimal(0), BigDecimal(1))
                MathConstant.Infinity -> throw MathException(MathError.NotNumeric)
            }
            is Syntax.Negate -> -evaluate(syntax.operand)
            is Syntax.Binary -> {
                val a = evaluate(syntax.left)
                val b = evaluate(syntax.right)
                when (syntax.op) {
                    BinaryOperator.Add -> cleaned(a.adding(b, p))
                    BinaryOperator.Subtract -> cleaned(a.adding(-b, p))
                    BinaryOperator.Multiply -> cleaned(a.multipliedBy(b, p))
                    BinaryOperator.Divide -> cleaned(a.dividedBy(b, p))
                    BinaryOperator.Power -> {
                        val rat = (syntax.right as? Syntax.Number)?.value
                        power(a, b, rat)
                    }
                }
            }
            is Syntax.Postfix -> throw MathException(MathError.NotNumeric)
            is Syntax.Call -> {
                val values = syntax.arguments.map { evaluate(it) }
                when (syntax.function) {
                    FunctionName.Abs -> ComplexDecimal(values[0].magnitude(p))
                    FunctionName.Sqrt -> power(
                        values[0],
                        ComplexDecimal(BigDecimal.fromRational(Rational(1, 2), p)),
                        Rational(1, 2),
                    )
                    FunctionName.Cbrt -> power(
                        values[0],
                        ComplexDecimal(BigDecimal.fromRational(Rational(1, 3), p)),
                        Rational(1, 3),
                    )
                    else -> throw MathException(MathError.NotNumeric)
                }
            }
            is Syntax.Radical -> {
                val value = evaluate(syntax.radicand)
                if (syntax.index == null) {
                    power(
                        value,
                        ComplexDecimal(BigDecimal.fromRational(Rational(1, 2), p)),
                        Rational(1, 2),
                    )
                } else {
                    val n = evaluate(syntax.index)
                    val reciprocal = ComplexDecimal(BigDecimal(1)).dividedBy(n, p)
                    val rat = (syntax.index as? Syntax.Number)?.value?.takeIf { !it.isZero }?.reciprocal
                    power(value, reciprocal, rat)
                }
            }
        }
    }

    private fun cleaned(value: ComplexDecimal): ComplexDecimal {
        var re = value.real
        var im = value.imaginary
        val reOrder = re.decimalOrder
        val imOrder = im.decimalOrder
        if (reOrder != null && imOrder != null) {
            if (reOrder < imOrder - precision + 12) re = BigDecimal(0)
            if (imOrder < reOrder - precision + 12) im = BigDecimal(0)
        }
        return ComplexDecimal(re, im)
    }

    private fun power(base: ComplexDecimal, exponent: ComplexDecimal, rational: Rational?): ComplexDecimal {
        val p = precision
        if (base.isZero) {
            if (exponent.isReal && exponent.real.signum > 0) return ComplexDecimal(BigDecimal(0))
            throw MathException(if (exponent.isReal) MathError.DivisionByZero else MathError.Domain)
        }
        val whole = if (exponent.isReal) exponent.real.asInt else null
        if (whole != null && abs(whole.toLong()) < 200L) {
            return cleaned(base.power(whole, p))
        }
        if (exponent.isReal && base.isReal && base.real.isNegative && rational != null) {
            if (!rational.denominator.isEven) {
                val magnitude = base.real.magnitude.power(exponent.real, p)
                return ComplexDecimal(if (rational.numerator.isEven) magnitude else -magnitude)
            }
        }
        val logarithm = base.ln(p + 10)
        return cleaned(exponent.multipliedBy(logarithm, p + 10).exp(p))
    }
}

class ComplexSyntaxGenerator(seed: ULong) {
    private val base = SyntaxGenerator(seed)

    fun leaf(): Syntax = when (base.nextInt(0..9)) {
        in 0..2 -> Syntax.Constant(MathConstant.I)
        3 -> Syntax.Number(Rational(base.nextInt(1..5), base.nextInt(2..5)))
        4 -> Syntax.Radical(null, Syntax.Number(Rational(-base.nextInt(1..12))))
        else -> Syntax.Number(Rational(base.nextInt(0..6)))
    }

    fun exponent(): Syntax = when (base.nextInt(0..9)) {
        0, 1 -> Syntax.Number(Rational(2))
        2 -> Syntax.Number(Rational(-1))
        3 -> Syntax.Number(Rational(3))
        4 -> Syntax.Number(Rational(1, 2))
        5 -> Syntax.Number(Rational(1, 4))
        6 -> Syntax.Number(Rational(3, 2))
        7 -> Syntax.Number(Rational(-1, 2))
        8 -> Syntax.Number(Rational(1, 3))
        else -> Syntax.Number(Rational(base.nextInt(-4..5)))
    }

    fun make(depth: Int): Syntax {
        if (depth == 0 || base.nextInt(0..3) == 0) return leaf()
        val child = depth - 1
        return when (base.nextInt(0..10)) {
            0 -> Syntax.Negate(make(child))
            1, 2 -> Syntax.Binary(BinaryOperator.Add, make(child), make(child))
            3 -> Syntax.Binary(BinaryOperator.Subtract, make(child), make(child))
            4, 5 -> Syntax.Binary(BinaryOperator.Multiply, make(child), make(child))
            6 -> Syntax.Binary(BinaryOperator.Divide, make(child), make(child))
            7, 8 -> Syntax.Binary(BinaryOperator.Power, make(child), exponent())
            9 -> Syntax.Radical(null, make(child))
            else -> Syntax.Call(FunctionName.Abs, listOf(make(child)))
        }
    }
}
