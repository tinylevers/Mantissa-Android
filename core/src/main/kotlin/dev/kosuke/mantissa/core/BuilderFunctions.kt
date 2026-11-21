package dev.kosuke.mantissa.core

/** Derived functions expressed in terms of core [Expr] functions and operators. */

internal fun Builder.inWorkingUnit(radians: Expr): Expr =
    if (angleUnit == AngleUnit.Degrees) radians * Builder.radiansToDegrees else radians

internal fun Builder.derivedCall(function: FunctionName, x: List<Expr>): Expr = when (function) {
    FunctionName.Acot -> inWorkingUnit(Expr.PI * Expr.fraction(1, 2) - Expr.apply(MathFunction.Atan, listOf(x[0])))
    FunctionName.Asec -> inWorkingUnit(Expr.apply(MathFunction.Acos, listOf(Expr.ONE.dividedBy(x[0]))))
    FunctionName.Acsc -> inWorkingUnit(Expr.apply(MathFunction.Asin, listOf(Expr.ONE.dividedBy(x[0]))))
    FunctionName.Coth -> Expr.apply(MathFunction.Cosh, listOf(x[0])).dividedBy(Expr.apply(MathFunction.Sinh, listOf(x[0])))
    FunctionName.Sech -> Expr.ONE.dividedBy(Expr.apply(MathFunction.Cosh, listOf(x[0])))
    FunctionName.Csch -> Expr.ONE.dividedBy(Expr.apply(MathFunction.Sinh, listOf(x[0])))
    FunctionName.Acoth -> Expr.apply(MathFunction.Atanh, listOf(Expr.ONE.dividedBy(x[0])))
    FunctionName.Asech -> Expr.apply(MathFunction.Acosh, listOf(Expr.ONE.dividedBy(x[0])))
    FunctionName.Acsch -> Expr.apply(MathFunction.Asinh, listOf(Expr.ONE.dividedBy(x[0])))
    FunctionName.Mod -> {
        val quotient = x[0].dividedBy(x[1])
        x[0] - x[1] * Expr.apply(MathFunction.Floor, listOf(quotient))
    }
    FunctionName.Min, FunctionName.Max -> {
        var best = x[0]
        for (next in x.drop(1)) {
            best = extremum(best, next, isMaximum = function == FunctionName.Max)
        }
        best
    }
    FunctionName.Sign ->
        x[0].numericSign?.let { Expr.integer(it) } ?: x[0].dividedBy(Expr.apply(MathFunction.Abs, listOf(x[0])))
    FunctionName.Re, FunctionName.Im, FunctionName.Conj, FunctionName.Arg -> {
        val (real, imaginary) = if (x[0].containsImaginaryUnit) {
            x[0].complexParts() ?: throw MathException(MathError.Unsupported)
        } else {
            x[0] to Expr.ZERO
        }
        when (function) {
            FunctionName.Re -> real
            FunctionName.Im -> imaginary
            FunctionName.Conj -> real - imaginary * Expr.I
            else -> inWorkingUnit(Builder.angle(imaginary, real))
        }
    }
    else -> throw MathException(MathError.Unsupported)
}

private fun extremum(a: Expr, b: Expr, isMaximum: Boolean): Expr {
    if (a.containsImaginaryUnit || b.containsImaginaryUnit) throw MathException(MathError.Domain)
    a.minus(b).numericSign?.let { sign ->
        return if ((sign >= 0) == isMaximum) a else b
    }
    val spread = Expr.apply(MathFunction.Abs, listOf(a - b))
    return Expr.fraction(1, 2) * (a + b + (if (isMaximum) spread else -spread))
}

internal fun Builder.Companion.angle(y: Expr, x: Expr): Expr {
    val signOfX = x.numericSign ?: throw MathException(MathError.Unsupported)
    val signOfY = y.numericSign ?: throw MathException(MathError.Unsupported)
    if (signOfX == 0) {
        if (signOfY == 0) throw MathException(MathError.NoValue)
        return (if (signOfY > 0) Expr.ONE else Expr.MINUS_ONE) * Expr.PI * Expr.fraction(1, 2)
    }
    val base = Expr.apply(MathFunction.Atan, listOf(y.dividedBy(x)))
    if (signOfX > 0) return base
    return if (signOfY >= 0) base + Expr.PI else base - Expr.PI
}
