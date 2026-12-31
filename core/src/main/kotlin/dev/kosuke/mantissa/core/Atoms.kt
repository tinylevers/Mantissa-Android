package dev.kosuke.mantissa.core

/** Finding and replacing subexpressions for algebraic and transcendental solvers. */

fun Expr.collect(predicate: (Expr) -> Boolean): List<Expr> {
    val found = ArrayList<Expr>()
    fun visit(expression: Expr) {
        if (predicate(expression)) {
            if (!found.contains(expression)) found.add(expression)
            return
        }
        when (expression) {
            is Expr.Number, is Expr.Constant, is Expr.Symbol -> Unit
            is Expr.Sum -> expression.terms.forEach(::visit)
            is Expr.Product -> expression.factors.forEach(::visit)
            is Expr.Function -> expression.arguments.forEach(::visit)
            is Expr.Power -> {
                visit(expression.base)
                visit(expression.exponent)
            }
        }
    }
    visit(this)
    return found
}

/** Whether a step function of [variable] is in the expression: `floor`, `ceil` or `round` (and so `mod`). */
internal fun Expr.hasSteps(variable: String): Boolean = collectAll { part ->
    part is Expr.Function &&
        (part.function == MathFunction.Floor || part.function == MathFunction.Ceil || part.function == MathFunction.Round) &&
        part.arguments[0].contains(variable)
}.isNotEmpty()

fun Expr.collectAll(predicate: (Expr) -> Boolean): List<Expr> {
    val found = ArrayList<Expr>()
    fun visit(expression: Expr) {
        if (predicate(expression) && !found.contains(expression)) {
            found.add(expression)
        }
        when (expression) {
            is Expr.Number, is Expr.Constant, is Expr.Symbol -> Unit
            is Expr.Sum -> expression.terms.forEach(::visit)
            is Expr.Product -> expression.factors.forEach(::visit)
            is Expr.Function -> expression.arguments.forEach(::visit)
            is Expr.Power -> {
                visit(expression.base)
                visit(expression.exponent)
            }
        }
    }
    visit(this)
    return found
}

fun Expr.replacing(choose: (Expr) -> Expr?): Expr? {
    choose(this)?.let { return it }
    return when (this) {
        is Expr.Number, is Expr.Constant, is Expr.Symbol -> this
        is Expr.Sum -> {
            val parts = ArrayList<Expr>(terms.size)
            for (term in terms) {
                val part = term.replacing(choose) ?: return null
                parts.add(part)
            }
            makeSum(parts)
        }
        is Expr.Product -> {
            val parts = ArrayList<Expr>(factors.size)
            for (factor in factors) {
                val part = factor.replacing(choose) ?: return null
                parts.add(part)
            }
            makeProduct(parts)
        }
        is Expr.Power -> {
            val newBase = base.replacing(choose) ?: return null
            val newExponent = exponent.replacing(choose) ?: return null
            try {
                newBase.raisedTo(newExponent)
            } catch (_: MathException) {
                null
            }
        }
        is Expr.Function -> {
            val parts = ArrayList<Expr>(arguments.size)
            for (argument in arguments) {
                val part = argument.replacing(choose) ?: return null
                parts.add(part)
            }
            try {
                Expr.apply(function, parts)
            } catch (_: MathException) {
                null
            }
        }
    }
}

fun Expr.contains(variable: String): Boolean = freeSymbols.contains(variable)

fun Expr.linear(variable: String): Pair<Rational, Expr>? {
    val poly = polynomial(variable) ?: return null
    if (poly.degree != 1) return null
    val c = poly.coefficients[1].rational ?: return null
    return c to poly.coefficients[0]
}

val Expr.realValue: BigDecimal?
    get() {
        if (freeSymbols.isNotEmpty()) return null
        try {
            return approximation(precision = 50)
        } catch (_: MathException) {
        }
        try {
            val complex = complexApproximation(precision = 50)
            if (complex.isReal) return complex.real
        } catch (_: MathException) {
        }
        return null
    }
