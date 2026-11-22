package dev.kosuke.mantissa.core

/** Common-denominator combination and cancellation for calculus results. */

internal fun Expr.combinedOverCommonDenominator(variable: String): Expr {
    if (!freeSymbols.contains(variable) || !containsNegativePower()) return this
    val together = together(variable = variable) ?: return this

    var numerator2 = together.numerator
    val kept = ArrayList<DenominatorPower>()
    for ((base, power) in together.denominators) {
        var remaining = power
        // Cancel a factor of the denominator that the numerator has (polynomials with rational coefficients only).
        while (remaining > 0) {
            val quotient = divideExpr(numerator2, by = base, variable = variable) ?: break
            numerator2 = quotient
            remaining -= 1
        }
        if (remaining > 0) kept.add(DenominatorPower(base = base, power = remaining))
    }

    val factors = ArrayList<Expr>(kept.size + 1)
    factors.add(numerator2)
    for ((base, power) in kept) {
        factors.add(makePower(base, Expr.integer(-power)))
    }
    val combined = makeProduct(factors)
    return if (combined.nodeCount < nodeCount) combined else this
}

private fun Expr.containsNegativePower(): Boolean =
    collectAll { part ->
        part is Expr.Power && part.exponent.rational?.isNegative == true
    }.isNotEmpty()

/** `numerator / divisor` when both are polynomials in `variable` with rational coefficients and the division is exact. */
private fun divideExpr(numerator: Expr, by: Expr, variable: String): Expr? {
    val top = numerator.polynomial(variable)?.rationalCoefficients ?: return null
    val bottom = by.polynomial(variable)?.rationalCoefficients ?: return null
    if (bottom.isEmpty() || top.isEmpty()) return null
    val (quotient, remainder) = RationalPolynomial(top).quotientAndRemainder(RationalPolynomial(bottom))
    if (!remainder.isZero) return null
    val symbol = Expr.Symbol(variable)
    val terms = quotient.coefficients.mapIndexed { power, coefficient ->
        makeProduct(listOf(Expr.Number(coefficient), makePower(symbol, Expr.integer(power))))
    }
    return makeSum(terms)
}
