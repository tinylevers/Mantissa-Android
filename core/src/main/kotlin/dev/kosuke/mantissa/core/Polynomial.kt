package dev.kosuke.mantissa.core

/** A polynomial in one unknown whose coefficients are [Expr] trees free of that unknown. */
data class Polynomial(
    val coefficients: List<Expr>,
) {
    val degree: Int
        get() = coefficients.size - 1

    val isZero: Boolean
        get() = coefficients.isEmpty()

    val rationalCoefficients: List<Rational>?
        get() {
            val result = ArrayList<Rational>(coefficients.size)
            for (coefficient in coefficients) {
                val value = coefficient.rational ?: return null
                result.add(value)
            }
            return result
        }
}

fun Expr.polynomial(variable: String, maxDegree: Int = 200): Polynomial? {
    val source = expanded()
    val terms = if (source is Expr.Sum) source.terms else listOf(source)

    val byDegree = HashMap<Int, MutableList<Expr>>()
    for (term in terms) {
        val (degree, coefficient) = term.monomial(variable) ?: return null
        if (degree > maxDegree) return null
        byDegree.getOrPut(degree) { ArrayList() }.add(coefficient)
    }
    val maxDeg = byDegree.keys.maxOrNull() ?: -1
    val coefficients = MutableList(maxDeg + 1) { Expr.ZERO }
    for ((degree, parts) in byDegree) {
        coefficients[degree] = makeSum(parts)
    }
    while (coefficients.lastOrNull()?.isZero == true) {
        coefficients.removeAt(coefficients.lastIndex)
    }
    return Polynomial(coefficients = coefficients)
}

private fun Expr.monomial(variable: String): Pair<Int, Expr>? {
    if (!freeSymbols.contains(variable)) return 0 to this
    return when (this) {
        is Expr.Symbol -> 1 to Expr.ONE
        is Expr.Power -> {
            val n = exponent.rational
            val degree = if (base == Expr.Symbol(variable) && n != null && n.isInteger && n.signum > 0) {
                n.numerator.asInt
            } else {
                null
            }
            if (degree != null) degree to Expr.ONE else null
        }
        is Expr.Product -> {
            var degree = 0
            val rest = ArrayList<Expr>()
            for (factor in factors) {
                if (!factor.freeSymbols.contains(variable)) {
                    rest.add(factor)
                    continue
                }
                val (k, coefficient) = factor.monomial(variable) ?: return null
                if (coefficient != Expr.ONE) return null
                degree += k
            }
            degree to makeProduct(rest)
        }
        else -> null
    }
}
