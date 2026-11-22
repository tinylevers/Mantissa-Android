package dev.kosuke.mantissa.core

/** Symbolic differentiation of canonical [Expr] trees. */

fun Expr.derivative(variable: String): Expr = when (this) {
    is Expr.Number, is Expr.Constant -> Expr.ZERO
    is Expr.Symbol -> if (name == variable) Expr.ONE else Expr.ZERO
    is Expr.Sum -> makeSum(terms.map { it.derivative(variable) })
    is Expr.Product -> {
        // (f_1 f_2 ... f_n)' = sum f_i' * prod_{j != i} f_j
        val parts = ArrayList<Expr>()
        for ((index, factor) in factors.withIndex()) {
            if (!factor.contains(variable)) continue
            val others = factors.toMutableList()
            others.removeAt(index)
            parts.add(makeProduct(listOf(factor.derivative(variable)) + others))
        }
        makeSum(parts)
    }
    is Expr.Power -> derivativeOfPower(base, exponent, variable)
    is Expr.Function -> derivativeOfFunction(function, arguments, variable)
}

fun Expr.derivative(variable: String, order: Int): Expr {
    var result = this
    for (i in 0 until maxOf(order, 0)) {
        result = result.derivative(variable)
    }
    return result
}

private fun derivativeOfPower(base: Expr, exponent: Expr, variable: String): Expr {
    val baseMoves = base.contains(variable)
    val exponentMoves = exponent.contains(variable)
    if (!baseMoves && !exponentMoves) return Expr.ZERO

    if (!exponentMoves) {
        // (b^n)' = n b^(n - 1) b'
        val slope = base.derivative(variable)
        return makeProduct(listOf(exponent, makePower(base, exponent - Expr.ONE), slope))
    }

    // (b^e)' = b^e (e' ln b + e b'/b), which is b^e ln b * e' when the base is constant.
    val slope = exponent.derivative(variable)
    val logarithm = Expr.apply(MathFunction.Ln, listOf(base))
    var inner = makeProduct(listOf(slope, logarithm))
    if (baseMoves) {
        val ratio = base.derivative(variable).dividedBy(base)
        inner += exponent * ratio
    }
    return makeProduct(listOf(makePower(base, exponent), inner))
}

private fun derivativeOfFunction(
    function: MathFunction,
    arguments: List<Expr>,
    variable: String,
): Expr {
    if (arguments.none { it.contains(variable) }) return Expr.ZERO
    val g = arguments[0]
    val slope = g.derivative(variable)

    fun call(fn: MathFunction, argument: Expr): Expr = Expr.apply(fn, listOf(argument))
    fun rootOf(expression: Expr): Expr = makePower(expression, Expr.fraction(-1, 2))
    val square = makePower(g, Expr.integer(2))

    return when (function) {
        MathFunction.Sin -> makeProduct(listOf(call(MathFunction.Cos, g), slope))
        MathFunction.Cos -> makeProduct(listOf(Expr.MINUS_ONE, call(MathFunction.Sin, g), slope))
        MathFunction.Tan -> makeProduct(listOf(Expr.ONE + makePower(call(MathFunction.Tan, g), Expr.integer(2)), slope))
        MathFunction.Asin -> makeProduct(listOf(rootOf(Expr.ONE - square), slope))
        MathFunction.Acos -> makeProduct(listOf(Expr.MINUS_ONE, rootOf(Expr.ONE - square), slope))
        MathFunction.Atan -> makeProduct(listOf(makePower(Expr.ONE + square, Expr.MINUS_ONE), slope))
        MathFunction.Sinh -> makeProduct(listOf(call(MathFunction.Cosh, g), slope))
        MathFunction.Cosh -> makeProduct(listOf(call(MathFunction.Sinh, g), slope))
        MathFunction.Tanh -> makeProduct(listOf(Expr.ONE - makePower(call(MathFunction.Tanh, g), Expr.integer(2)), slope))
        MathFunction.Asinh -> makeProduct(listOf(rootOf(square + Expr.ONE), slope))
        MathFunction.Acosh -> makeProduct(listOf(rootOf(square - Expr.ONE), slope))
        MathFunction.Atanh -> makeProduct(listOf(makePower(Expr.ONE - square, Expr.MINUS_ONE), slope))
        MathFunction.Ln -> slope.dividedBy(g)
        MathFunction.Log -> {
            if (arguments[1].contains(variable)) throw MathException(MathError.Unsupported)
            slope.dividedBy(g * call(MathFunction.Ln, arguments[1]))
        }
        MathFunction.Abs -> makeProduct(listOf(g, makePower(call(MathFunction.Abs, g), Expr.MINUS_ONE), slope))
        MathFunction.Floor, MathFunction.Ceil, MathFunction.Round -> Expr.ZERO
        MathFunction.Factorial,
        MathFunction.Combinations,
        MathFunction.Permutations,
        MathFunction.Gcd,
        MathFunction.Lcm -> throw MathException(MathError.Unsupported)
        MathFunction.Erf, MathFunction.Erfc -> {
            // d/dx erf(g) = 2/sqrt(pi) * e^(-g^2) * g', and erfc is 1 - erf.
            val bell = makeProduct(
                listOf(
                    Expr.integer(2),
                    makePower(Expr.PI, Expr.fraction(-1, 2)),
                    Expr.E.raisedTo(-square),
                    slope,
                ),
            )
            if (function == MathFunction.Erf) bell else -bell
        }
        MathFunction.Gamma,
        MathFunction.Gammaincinv,
        MathFunction.Betaincinv -> throw MathException(MathError.Unsupported)
        MathFunction.Gammainc -> {
            // d/dx P(a, x) = x^(a - 1) e^(-x) / Gamma(a), when only x moves.
            if (arguments[0].contains(variable)) throw MathException(MathError.Unsupported)
            val x = arguments[1]
            val density = makeProduct(
                listOf(
                    x.raisedTo(arguments[0] - Expr.ONE),
                    Expr.E.raisedTo(-x),
                    makePower(call(MathFunction.Gamma, arguments[0]), Expr.MINUS_ONE),
                ),
            )
            makeProduct(listOf(density, x.derivative(variable)))
        }
        MathFunction.Betainc -> {
            // d/dx I_x(a, b) = x^(a - 1) (1 - x)^(b - 1) / B(a, b), when only x moves.
            if (arguments[1].contains(variable) || arguments[2].contains(variable)) {
                throw MathException(MathError.Unsupported)
            }
            val x = arguments[0]
            val a = arguments[1]
            val b = arguments[2]
            val beta = makeProduct(
                listOf(
                    call(MathFunction.Gamma, a),
                    call(MathFunction.Gamma, b),
                    makePower(call(MathFunction.Gamma, a + b), Expr.MINUS_ONE),
                ),
            )
            val density = makeProduct(
                listOf(
                    x.raisedTo(a - Expr.ONE),
                    (Expr.ONE - x).raisedTo(b - Expr.ONE),
                    makePower(beta, Expr.MINUS_ONE),
                ),
            )
            makeProduct(listOf(density, x.derivative(variable)))
        }
        MathFunction.Probit -> {
            // d/dp probit(p) = 1 / phi(probit(p)) = sqrt(2*pi) * e^(probit(p)^2 / 2).
            val z = call(MathFunction.Probit, g)
            val reciprocalDensity = makeProduct(
                listOf(
                    makePower(Expr.integer(2) * Expr.PI, Expr.fraction(1, 2)),
                    Expr.E.raisedTo(makePower(z, Expr.integer(2)) * Expr.fraction(1, 2)),
                ),
            )
            makeProduct(listOf(reciprocalDensity, slope))
        }
    }
}
