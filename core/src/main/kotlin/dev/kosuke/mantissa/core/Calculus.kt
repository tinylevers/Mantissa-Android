package dev.kosuke.mantissa.core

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
        // Taken from the smaller end to the larger, so that "inside" and the side of each limit mean one thing.
        return if (precedes(upper, lower)) {
            -definite(expression, antiderivative, variable, upper, lower)
        } else {
            definite(expression, antiderivative, variable, lower, upper)
        }
    }

    private fun precedes(a: LimitPoint, b: LimitPoint): Boolean = when {
        a === LimitPoint.MinusInfinity -> b !== LimitPoint.MinusInfinity
        b === LimitPoint.PlusInfinity -> a !== LimitPoint.PlusInfinity
        a is LimitPoint.Finite && b is LimitPoint.Finite -> {
            val x = a.value.realValue
            val y = b.value.realValue
            x != null && y != null && x < y
        }
        else -> false
    }

    /**
     * `F(upper) − F(lower)`, with the interval cut at every point inside it where the integrand may have no bound. The
     * antiderivative has to stay finite on both sides of each, however it looks at the ends (`−1/x` across 0), and what
     * it jumps by there is not part of the integral.
     */
    private fun definite(
        f: Expr,
        antiderivative: Expr,
        variable: String,
        lower: LimitPoint,
        upper: LimitPoint,
    ): Expr {
        val jumps = ArrayList<Expr>()
        for (point in singularities(f, variable, lower, upper)) {
            val before = value(antiderivative, variable, LimitPoint.Finite(point), LimitSide.Left)
            val after = value(antiderivative, variable, LimitPoint.Finite(point), LimitSide.Right)
            if (before.containsInfinity || after.containsInfinity) throw MathException(MathError.Undefined)
            jumps.add(after - before)
        }
        val top = value(antiderivative, variable, upper, LimitSide.Left)
        val bottom = value(antiderivative, variable, lower, LimitSide.Right)
        if (top.containsInfinity || bottom.containsInfinity) throw MathException(MathError.Undefined)
        return top - bottom - makeSum(jumps)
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

    /**
     * The points strictly between the ends at which a part of [f] may have no bound: the zeros of what it divides by, and
     * of the cosine under a tangent. Where they cannot be found there is no answer, rather than one that may be wrong. An
     * end that is a letter leaves nothing to say.
     */
    private fun singularities(f: Expr, variable: String, lower: LimitPoint, upper: LimitPoint): List<Expr> {
        val low = if (lower is LimitPoint.Finite) lower.value.realValue ?: return emptyList() else null
        val high = if (upper is LimitPoint.Finite) upper.value.realValue ?: return emptyList() else null
        val tolerance = BigDecimal(BigInt.ONE, -20)
        val found = ArrayList<Pair<Expr, BigDecimal>>()

        fun consider(point: Expr?, value: BigDecimal, zeroed: Expr) {
            if (low != null && value - low < tolerance) return
            if (high != null && high - value < tolerance) return
            if (found.any { (it.second - value).magnitude < tolerance }) return
            // A point known only as a decimal cannot be approached from its two sides. Nor can one that does not make the
            // divisor exactly zero: the antiderivative, evaluated there, would look finite where it is not.
            if (point == null || zeroed.substituting(variable, point)?.isZero != true) {
                throw MathException(MathError.Unsupported)
            }
            found.add(point to value)
        }

        val parts = f.collectAll { part ->
            when (part) {
                is Expr.Power -> part.base.contains(variable) && (part.exponent.rational?.signum ?: 0) < 0
                is Expr.Function -> part.function == MathFunction.Tan && part.arguments[0].contains(variable)
                else -> false
            }
        }
        for (part in parts) {
            val zeroed = when (part) {
                is Expr.Power -> part.base
                is Expr.Function -> try {
                    Expr.apply(MathFunction.Cos, listOf(part.arguments[0]))
                } catch (_: MathException) {
                    throw MathException(MathError.Unsupported)
                }
                else -> continue
            }
            val solved = EquationSolver.solve(zeroed, variable)
            if (solved == null) {
                // With other letters there is nothing to go by. Without them the stretch is searched, because the solver
                // claims nothing where it finds no root (`eˣ − x` has none).
                if (zeroed.freeSymbols.all { it == variable } && seemsToVanish(zeroed, variable, low, high)) {
                    throw MathException(MathError.Unsupported)
                }
                continue
            }
            when (solved) {
                is Solved.Values -> for (value in solved.values) {
                    if (!value.isReal) continue
                    val approximation = value.approximation ?: continue
                    consider(value.exact, approximation.real, zeroed)
                }
                is Solved.Periodic -> {
                    // Points without end.
                    if (low == null || high == null) throw MathException(MathError.Undefined)
                    for (family in solved.families) {
                        val offset = family.offsetApproximation
                        val period = family.periodApproximation
                        if (offset == null || period == null || period.signum <= 0) {
                            throw MathException(MathError.Unsupported)
                        }
                        val first = (low - offset).dividedBy(period, precision = 40).floor
                        val count = ((high - offset).dividedBy(period, precision = 40).floor - first).asInt
                        if (count == null || count > 1000) throw MathException(MathError.Unsupported)
                        for (step in 0..(count + 1)) {
                            val n = first + BigInt(step)
                            val point = makeSum(
                                listOf(family.offset, makeProduct(listOf(Expr.Number(Rational(n)), family.period))),
                            )
                            consider(point, offset + BigDecimal(n, 0) * period, zeroed)
                        }
                    }
                }
                is Solved.None, is Solved.Truth -> Unit
                else -> throw MathException(MathError.Unsupported)
            }
        }
        return found.map { it.first }
    }

    /** Whether sampling finds a zero strictly between the ends (looked for 100 past the other end where one is infinite). */
    private fun seemsToVanish(f: Expr, variable: String, low: BigDecimal?, high: BigDecimal?): Boolean {
        val renamed = if (variable == "x") f else f.substituting(variable, Expr.Symbol("x"))
        if (renamed == null || renamed.freeSymbols != setOf("x")) return true
        val window = NumericEquations.WINDOW
        val from = low?.doubleValue ?: minOf(-window, (high?.doubleValue ?: 0.0) - window)
        val to = high?.doubleValue ?: maxOf(window, (low?.doubleValue ?: 0.0) + window)
        if (from >= to) return false
        val margin = 1e-9 * maxOf(1.0, to - from)
        return PlotAnalysis.points(listOf(PlotFunction(renamed)), from = from, to = to, samples = 8000).any {
            it.kind == PlotPoint.Kind.Root && it.x > from + margin && it.x < to - margin
        }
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
