package dev.kosuke.mantissa.core

import kotlin.math.abs

/** Dispatches `diff`, `int`, `lim`, and `sum` function calls from [Builder]. */
internal class Calculus(
    val builder: Builder,
) {
    fun evaluate(function: FunctionName, arguments: List<Syntax>): Expr = when (function) {
        FunctionName.Diff -> differentiate(arguments)
        FunctionName.Int_ -> integrate(arguments)
        FunctionName.Lim -> limit(arguments)
        FunctionName.Sum -> series(arguments)
        else -> throw MathException(MathError.Unsupported)
    }

    /** `diff(f)`, `diff(f, x)`, or `diff(f, x, n)`. */
    private fun differentiate(arguments: List<Syntax>): Expr {
        if (arguments.size !in 1..3) throw MathException(MathError.Domain)
        val expression = builder.build(arguments[0])
        val variable = unknown(arguments, 1, expression)
        var order = 1
        if (arguments.size > 2) {
            val arg2 = arguments[2]
            if (arg2 !is Syntax.Number || !arg2.value.isInteger) throw MathException(MathError.Domain)
            val whole = arg2.value.numerator.asInt
            if (whole == null || whole < 0 || whole > 20) throw MathException(MathError.Domain)
            order = whole
        }
        return expression.derivative(variable, order).combinedOverCommonDenominator(variable)
    }

    /** `int(f)` or `int(f, x)` for antiderivative; `int(f, x, a, b)` for definite integral. */
    private fun integrate(arguments: List<Syntax>): Expr {
        if (arguments.isEmpty() || arguments.size > 4) throw MathException(MathError.Domain)
        val expression = builder.build(arguments[0])
        val variable = unknown(arguments, 1, expression)
        val antiderivative = expression.antiderivative(variable)
        if (antiderivative == null || (arguments.size == 4 && isGaussianLimits(arguments))) {
            if (arguments.size == 4) {
                val lower = try { point(arguments[2]) } catch (_: MathException) { null }
                val upper = try { point(arguments[3]) } catch (_: MathException) { null }
                if (lower != null && upper != null) {
                    expression.gaussianIntegral(variable, lower, upper)?.let { return it }
                }
            }
            if (antiderivative == null) throw MathException(MathError.Unsupported)
        }
        if (arguments.size <= 2) return antiderivative
        if (arguments.size != 4) throw MathException(MathError.Domain)

        val lower = point(arguments[2])
        val upper = point(arguments[3])
        requireNoInteriorSingularity(expression, variable, lower, upper)
        val reversed = isReversedBounds(lower, upper)
        val top = value(antiderivative, variable, upper, if (reversed) LimitSide.Right else LimitSide.Left)
        val bottom = value(antiderivative, variable, lower, if (reversed) LimitSide.Left else LimitSide.Right)
        if (top.containsInfinity || bottom.containsInfinity) throw MathException(MathError.Undefined)
        return top - bottom
    }

    private fun isReversedBounds(lower: LimitPoint, upper: LimitPoint): Boolean = when {
        lower is LimitPoint.PlusInfinity -> upper !is LimitPoint.PlusInfinity
        upper is LimitPoint.MinusInfinity -> lower !is LimitPoint.MinusInfinity
        lower is LimitPoint.Finite && upper is LimitPoint.Finite -> {
            val low = lower.value.realValue
            val high = upper.value.realValue
            low != null && high != null && low > high
        }
        else -> false
    }

    private fun isGaussianLimits(arguments: List<Syntax>): Boolean {
        fun infinite(syntax: Syntax): Boolean =
            syntax is Syntax.Infinity || (syntax is Syntax.Negate && syntax.operand is Syntax.Infinity)
        return infinite(arguments[2]) || infinite(arguments[3])
    }

    private fun point(syntax: Syntax): LimitPoint = when (syntax) {
        Syntax.Infinity -> LimitPoint.PlusInfinity
        is Syntax.Negate -> if (syntax.operand is Syntax.Infinity) {
            LimitPoint.MinusInfinity
        } else {
            LimitPoint.Finite(builder.build(syntax))
        }
        else -> LimitPoint.Finite(builder.build(syntax))
    }

    private fun value(f: Expr, variable: String, point: LimitPoint, side: LimitSide): Expr {
        if (point is LimitPoint.Finite) {
            val direct = f.substituting(variable, point.value)
            if (direct != null && (!direct.containsImaginaryUnit || f.containsImaginaryUnit)) {
                return direct
            }
        }
        return f.limit(variable, point, side)
    }

    private fun requireNoInteriorSingularity(
        f: Expr,
        variable: String,
        lower: LimitPoint,
        upper: LimitPoint,
    ) {
        val lowFinite = if (lower is LimitPoint.Finite) lower.value.realValue ?: return else null
        val highFinite = if (upper is LimitPoint.Finite) upper.value.realValue ?: return else null
        val reversed = isReversedBounds(lower, upper)
        val loPoint = if (reversed) upper else lower
        val hiPoint = if (reversed) lower else upper
        val loVal = if (reversed) highFinite else lowFinite
        val hiVal = if (reversed) lowFinite else highFinite
        if (loPoint == hiPoint && loPoint !is LimitPoint.Finite) return

        val together = f.together(variable = variable) ?: return
        val near = BigDecimal(BigInt.ONE, -9)
        val far = BigDecimal(BigInt.ONE, -8)
        val big = BigDecimal(BigInt.ONE, 5)
        for (denominator in together.denominators) {
            val polynomial = denominator.base.polynomial(variable) ?: continue
            if (polynomial.degree < 1) continue
            val roots = EquationSolver.roots(polynomial) ?: continue
            for (root in roots) {
                val c = root.realValue ?: continue
                val aboveLow = when (loPoint) {
                    LimitPoint.MinusInfinity -> true
                    LimitPoint.PlusInfinity -> false
                    is LimitPoint.Finite -> c > loVal!!
                }
                val belowHigh = when (hiPoint) {
                    LimitPoint.PlusInfinity -> true
                    LimitPoint.MinusInfinity -> false
                    is LimitPoint.Finite -> c < hiVal!!
                }
                if (!aboveLow || !belowHigh) continue

                // If the combined numerator does not vanish at `root`, the pole cannot cancel.
                if (!exprVanishesAt(together.numerator, variable, root, c)) {
                    throw MathException(MathError.Undefined)
                }

                val cOrder = c.decimalOrder ?: 0
                if (cOrder <= 1_000 && abs(c.exponent.toLong()) <= 1_000L) {
                    // Numerator vanishes too: probe near the point at sufficient working precision to detect uncancelled poles.
                    val probePrecision = maxOf(40, maxOf(cOrder, 0) + 25)
                    for ((nearPt, farPt) in listOf((c - near) to (c - far), (c + near) to (c + far))) {
                        val vNear = try {
                            f.approximation(precision = probePrecision, values = mapOf(variable to nearPt))
                        } catch (_: MathException) {
                            null
                        }
                        if (vNear != null && vNear.magnitude > big) {
                            val vFar = try {
                                f.approximation(precision = probePrecision, values = mapOf(variable to farPt))
                            } catch (_: MathException) {
                                null
                            }
                            if (vFar == null || vNear.magnitude > vFar.magnitude * BigDecimal(5)) {
                                throw MathException(MathError.Undefined)
                            }
                        }
                    }
                } else {
                    // Huge exponent root where exact `c +/- 1e-9` cannot be formed: compare vanishing orders algebraically.
                    var totalPoleOrder = 0
                    for (d in together.denominators) {
                        val poly = d.base.polynomial(variable) ?: continue
                        var deriv = d.base
                        var mult = 0
                        while (mult < poly.degree) {
                            if (!exprVanishesAt(deriv, variable, root, c)) break
                            mult += 1
                            deriv = try {
                                deriv.derivative(variable)
                            } catch (_: MathException) {
                                break
                            }
                        }
                        totalPoleOrder += mult * d.power
                    }
                    if (totalPoleOrder > 0) {
                        var numDeriv = together.numerator
                        for (k in 0 until totalPoleOrder) {
                            if (!exprVanishesAt(numDeriv, variable, root, c)) {
                                throw MathException(MathError.Undefined)
                            }
                            numDeriv = try {
                                numDeriv.derivative(variable)
                            } catch (_: MathException) {
                                throw MathException(MathError.Undefined)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun exprVanishesAt(expr: Expr, variable: String, root: SolvedValue, c: BigDecimal): Boolean {
        val exact = root.exact
        if (exact != null) {
            val substituted = expr.substituting(variable, exact) ?: return false
            if (substituted.isZero) return true
            if (substituted.freeSymbols.isNotEmpty()) return false
            return substituted.isZeroValue
        }
        val value = try {
            expr.approximation(precision = 40, values = mapOf(variable to c))
        } catch (_: MathException) {
            return false
        }
        return (value.decimalOrder ?: Int.MIN_VALUE) < -20
    }

    /** `sum(f, k, a, b)`, with `b` possibly infinity. */
    private fun series(arguments: List<Syntax>): Expr {
        if (arguments.size != 4) throw MathException(MathError.Domain)
        val expression = builder.build(arguments[0])
        val sym = arguments[1] as? Syntax.Symbol ?: throw MathException(MathError.Domain)
        val start = builder.build(arguments[2])
        val end: Expr? = if (arguments[3] is Syntax.Infinity) null else builder.build(arguments[3])
        return Series.sum(expression, sym.name, start, end)
    }

    /** `lim(f, x, a)` or `lim(f, x, a, direction)`. */
    private fun limit(arguments: List<Syntax>): Expr {
        if (arguments.size !in 3..4) throw MathException(MathError.Domain)
        val expression = builder.build(arguments[0])
        val sym = arguments[1] as? Syntax.Symbol ?: throw MathException(MathError.Domain)
        val point = point(arguments[2])
        var side = LimitSide.Both
        if (arguments.size > 3) {
            val arg3 = arguments[3]
            when {
                arg3 is Syntax.Number && arg3.value == Rational.ONE -> side = LimitSide.Right
                arg3 is Syntax.Negate && arg3.operand is Syntax.Number && arg3.operand.value == Rational.ONE ->
                    side = LimitSide.Left
                else -> throw MathException(MathError.Domain)
            }
        }
        return expression.limit(sym.name, point, side)
    }

    /** The unknown named by the argument at [index], or the one letter in [expression] (`x` first). */
    fun unknown(arguments: List<Syntax>, index: Int, expression: Expr): String {
        if (arguments.size > index) {
            val sym = arguments[index] as? Syntax.Symbol ?: throw MathException(MathError.Domain)
            return sym.name
        }
        return EquationSolver.unknown(expression.freeSymbols) ?: "x"
    }
}
