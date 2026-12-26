package dev.kosuke.mantissa.core

// An [Expr] as it is written while the calculator works in degrees.

/** Whether π appears in the expression: the parser reads an argument that writes π as radians. */
internal val Expr.writesPi: Boolean
    get() = when (this) {
        is Expr.Constant -> constant == MathConstant.Pi
        is Expr.Sum -> terms.any { it.writesPi }
        is Expr.Product -> factors.any { it.writesPi }
        is Expr.Power -> base.writesPi || exponent.writesPi
        is Expr.Function -> arguments.any { it.writesPi }
        is Expr.Number, is Expr.Symbol -> false
    }

/**
 * The expression with its trigonometry relabelled for degrees: what is returned is only for writing out, never for further
 * arithmetic, since a function in it takes or gives degrees.
 *
 * - `sin(πx/180)` is written `sin(x)`. An argument that would still write π keeps its radian form, which the parser reads as
 *   radians.
 * - An inverse function gives degrees on its way back in, so `180·asin(x)/π` is written `asin(x)`, and a bare radian
 *   `atan(x)` (an antiderivative of `1/(1 + x²)`) is written `π·atan(x)/180`.
 *
 * Sums, products and powers are rebuilt so that the conversion factors cancel. Functions are not applied again: they would be
 * worked out in radians.
 */
internal fun Expr.writtenInDegrees(): Expr = when (this) {
    is Expr.Number, is Expr.Constant, is Expr.Symbol -> this
    is Expr.Sum -> makeSum(terms.map { it.writtenInDegrees() })
    is Expr.Product -> makeProduct(factors.map { it.writtenInDegrees() })
    is Expr.Power -> makePower(base.writtenInDegrees(), exponent.writtenInDegrees())
    is Expr.Function -> {
        val parts = arguments.map { it.writtenInDegrees() }
        when (function) {
            MathFunction.Sin, MathFunction.Cos, MathFunction.Tan -> {
                val degrees = parts[0] * Builder.radiansToDegrees
                Expr.Function(function, if (degrees.writesPi) parts else listOf(degrees))
            }
            MathFunction.Asin, MathFunction.Acos, MathFunction.Atan ->
                makeProduct(listOf(Expr.Function(function, parts), Builder.degreesToRadians))
            else -> Expr.Function(function, parts)
        }
    }
}
