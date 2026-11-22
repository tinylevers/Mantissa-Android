package dev.kosuke.mantissa.core

import kotlin.math.sign

/** Layout and ordering rules shared between linear rendering and typesetting. */
internal object Presentation {
    fun splitSign(term: Expr): Pair<Boolean, Expr> = when (term) {
        is Expr.Number -> if (term.value.isNegative) true to Expr.Number(-term.value) else false to term
        is Expr.Product -> {
            val first = term.factors[0]
            if (first is Expr.Number && first.value.isNegative) true to -term else false to term
        }
        else -> false to term
    }

    fun commonDenominator(terms: List<Expr>): Pair<BigInt, Expr>? {
        if (terms.size < 2 || terms.any { it.freeSymbols.isNotEmpty() }) return null
        var denominator = BigInt.ONE
        var fractional = 0
        for (term in terms) {
            var coefficient = Rational.ONE
            when (term) {
                is Expr.Number -> coefficient = term.value
                is Expr.Product -> {
                    val first = term.factors[0]
                    if (first is Expr.Number) coefficient = first.value
                    for (factor in term.factors) {
                        if (factor is Expr.Power && factor.exponent.rational?.isNegative == true) return null
                    }
                }
                is Expr.Power -> if (term.exponent.rational?.isNegative == true) return null
                else -> Unit
            }
            if (!coefficient.denominator.isOne) fractional += 1
            denominator = denominator / BigInt.gcd(denominator, coefficient.denominator) * coefficient.denominator
        }
        if (fractional < 2 || denominator.isOne || denominator.bitWidth >= 62) return null
        val numerator = makeSum(terms.map { makeProduct(listOf(Expr.Number(Rational(denominator)), it)) })
        return denominator to numerator
    }

    fun displayOrder(terms: List<Expr>): List<Expr> {
        val allUnknowns = terms.flatMapTo(HashSet()) { it.freeSymbols }
        val hasUnknowns = allUnknowns.isNotEmpty()
        val hasMultipleUnknowns = allUnknowns.size > 1
        fun group(term: Expr): Int {
            if (term is Expr.Number) return if (hasUnknowns) 2 else 0
            if (term.freeSymbols.isEmpty()) return if (term.containsImaginaryUnit) 3 else 1
            return 0
        }

        val indexed = terms.mapIndexed { index, term -> index to term }
        val sorted = indexed.sortedWith { (ia, ta), (ib, tb) ->
            if (ia == ib) return@sortedWith 0
            val ga = group(ta)
            val gb = group(tb)
            if (ga != gb) return@sortedWith ga.compareTo(gb)
            if (hasUnknowns) {
                val da = degree(ta)
                val db = degree(tb)
                val degCmp = db.compareTo(da)
                if (degCmp != 0) return@sortedWith degCmp
                // For multivariate sums, ordering monomials before non-monomials guarantees a strict
                // weak order for TimSort while keeping plain monomials before root terms.
                // For univariate sums, like-degree monomials are already merged by makeSum, so canonical
                // index order preserves iOS presentation (e.g. `√(1 - x^2) + x asin(x)`, `-2x ln(x) + 2x + x ln(x)^2`).
                if (hasMultipleUnknowns) {
                    val ea = monomialPowers(ta)
                    val eb = monomialPowers(tb)
                    val ma = ea == null
                    val mb = eb == null
                    if (ma != mb) return@sortedWith ma.compareTo(mb)
                    if (ea != null && eb != null) {
                        val names = (ea.keys + eb.keys).sorted()
                        for (name in names) {
                            val pa = ea[name] ?: 0
                            val pb = eb[name] ?: 0
                            if (pa != pb) return@sortedWith pb.compareTo(pa)
                        }
                    } else {
                        val ka = ta.freeSymbols.sorted().joinToString("")
                        val kb = tb.freeSymbols.sorted().joinToString("")
                        if (ka != kb) return@sortedWith ka.compareTo(kb).sign
                    }
                }
            } else {
                val na = splitSign(ta).first
                val nb = splitSign(tb).first
                if (na != nb) return@sortedWith na.compareTo(nb)
            }
            ia.compareTo(ib)
        }.map { it.second }

        if (hasUnknowns && sorted.size == 2 &&
            splitSign(sorted[0]).first && !splitSign(sorted[1]).first && !sorted[1].hasRoot
        ) {
            return sorted.reversed()
        }
        return sorted
    }

    fun monomialPowers(term: Expr): Map<String, Int>? {
        val powers = LinkedHashMap<String, Int>()
        val factors = if (term is Expr.Product) term.factors else listOf(term)
        for (factor in factors) {
            when (factor) {
                is Expr.Number -> continue
                is Expr.Symbol -> powers[factor.name] = (powers[factor.name] ?: 0) + 1
                is Expr.Power -> {
                    val sym = factor.base as? Expr.Symbol ?: return null
                    val n = factor.exponent.rational ?: return null
                    if (!n.isInteger) return null
                    val whole = n.numerator.asInt ?: return null
                    if (whole <= 0) return null
                    powers[sym.name] = (powers[sym.name] ?: 0) + whole
                }
                else -> return null
            }
        }
        return if (powers.isEmpty()) null else powers
    }

    fun degree(term: Expr): Double {
        val raw = when (term) {
            is Expr.Symbol -> 1.0
            is Expr.Power -> {
                val number = term.exponent.rational
                if (number == null) {
                    degree(term.base)
                } else {
                    val num = number.numerator.toString().toDoubleOrNull()
                    val den = number.denominator.toString().toDoubleOrNull()
                    val ratio = if (num != null && den != null && num.isFinite() && den.isFinite() && den != 0.0) {
                        num / den
                    } else {
                        1.0
                    }
                    degree(term.base) * ratio
                }
            }
            is Expr.Product -> term.factors.sumOf { degree(it) }
            is Expr.Sum -> term.terms.maxOfOrNull { degree(it) } ?: 0.0
            else -> 0.0
        }
        return if (raw == 0.0) 0.0 else raw
    }
}

internal val Expr.hasRoot: Boolean
    get() {
        fun isRoot(expression: Expr): Boolean =
            expression is Expr.Power && expression.exponent.rational?.isInteger == false
        return if (this is Expr.Product) factors.any(::isRoot) else isRoot(this)
    }

val Expr.isGaussianInteger: Boolean
    get() {
        val (real, imaginary) = complexParts() ?: return false
        return real.isInteger && imaginary.isInteger
    }
