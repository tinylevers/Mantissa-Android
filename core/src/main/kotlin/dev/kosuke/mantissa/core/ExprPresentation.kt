package dev.kosuke.mantissa.core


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
        val hasUnknowns = terms.any { it.freeSymbols.isNotEmpty() }
        fun group(term: Expr): Int {
            if (term is Expr.Number) return if (hasUnknowns) 2 else 0
            if (term.freeSymbols.isEmpty()) return if (term.containsImaginaryUnit) 3 else 1
            return 0
        }

        fun precedes(a: IndexedValue<Expr>, b: IndexedValue<Expr>): Boolean {
            val ga = group(a.value)
            val gb = group(b.value)
            if (ga != gb) return ga < gb
            if (hasUnknowns) {
                val da = degree(a.value)
                val db = degree(b.value)
                if (da != db) return da > db
                // Same degree: a plain monomial before a term with a root in it (−b + √(b² − 4ac)), then by the powers of
                // the unknowns in alphabetical order, so that x comes before y and a²b before ab².
                val ea = monomialPowers(a.value)
                val eb = monomialPowers(b.value)
                val ma = ea != null
                val mb = eb != null
                if (ma != mb && (if (ma) b.value else a.value).hasRoot) return ma
                if (ea != null && eb != null) {
                    for (name in (ea.keys + eb.keys).sorted()) {
                        val pa = ea[name] ?: 0
                        val pb = eb[name] ?: 0
                        if (pa != pb) return pa > pb
                    }
                } else {
                    val ka = a.value.freeSymbols.sorted().joinToString("")
                    val kb = b.value.freeSymbols.sorted().joinToString("")
                    if (ka != kb) return ka < kb
                }
            } else {
                val na = splitSign(a.value).first
                val nb = splitSign(b.value).first
                if (na != nb) return !na
            }
            return a.index < b.index
        }

        // An insertion sort, as short lists are sorted on iOS: the rule about roots does not give a total order for every
        // mix of terms, which `sortedWith` may reject with an exception.
        val ordered = ArrayList<IndexedValue<Expr>>(terms.size)
        for (item in terms.withIndex()) {
            var at = ordered.size
            while (at > 0 && precedes(item, ordered[at - 1])) at -= 1
            ordered.add(at, item)
        }
        val sorted = ordered.map { it.value }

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
