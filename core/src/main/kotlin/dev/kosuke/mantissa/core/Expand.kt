package dev.kosuke.mantissa.core

/** Multiplying out products/powers of sums, variable substitution, and clearing denominators. */

data class DenominatorPower(
    val base: Expr,
    val power: Int,
)

data class TogetherResult(
    val numerator: Expr,
    val denominators: List<DenominatorPower>,
)

fun Expr.expanded(): Expr = when (this) {
    is Expr.Number, is Expr.Constant, is Expr.Symbol -> this
    is Expr.Sum -> makeSum(terms.map { it.expanded() })
    is Expr.Product -> {
        val parts = factors.map { it.expanded() }
        parts.drop(1).fold(parts[0]) { acc, part -> multipliedOut(acc, part) }
    }
    is Expr.Power -> {
        val expandedBase = base.expanded()
        val n = exponent.rational
        val whole = if (n != null && n.isInteger) n.numerator.asInt else null
        val result = if (whole != null && whole > 1 && expandedBase is Expr.Sum) {
            expandedPower(expandedBase, whole)
        } else {
            null
        }
        result ?: makePower(expandedBase, exponent.expanded())
    }
    is Expr.Function -> {
        try {
            Expr.apply(function, arguments.map { it.expanded() })
        } catch (_: MathException) {
            this
        }
    }
}

private fun expandedPower(base: Expr, n: Int): Expr? {
    if (n > 64) return null
    var result: Expr = Expr.ONE
    var square = base
    var remaining = n
    while (remaining > 0) {
        if ((remaining and 1) == 1) result = multipliedOut(result, square)
        remaining = remaining shr 1
        if (remaining > 0) square = multipliedOut(square, square)
        if (result.nodeCount > 20_000 || square.nodeCount > 20_000) return null
    }
    return result
}

fun Expr.substituting(name: String, value: Expr): Expr? = when (this) {
    is Expr.Number, is Expr.Constant -> this
    is Expr.Symbol -> if (this.name == name) value else this
    is Expr.Sum -> {
        val parts = ArrayList<Expr>(terms.size)
        for (term in terms) {
            val part = term.substituting(name, value) ?: return null
            parts.add(part)
        }
        makeSum(parts)
    }
    is Expr.Product -> {
        val parts = ArrayList<Expr>(factors.size)
        for (factor in factors) {
            val part = factor.substituting(name, value) ?: return null
            parts.add(part)
        }
        makeProduct(parts)
    }
    is Expr.Power -> {
        val newBase = base.substituting(name, value) ?: return null
        val newExponent = exponent.substituting(name, value) ?: return null
        try {
            newBase.raisedTo(newExponent)
        } catch (_: MathException) {
            null
        }
    }
    is Expr.Function -> {
        val parts = ArrayList<Expr>(arguments.size)
        for (argument in arguments) {
            val part = argument.substituting(name, value) ?: return null
            parts.add(part)
        }
        try {
            Expr.apply(function, parts)
        } catch (_: MathException) {
            null
        }
    }
}

fun Expr.together(variable: String): TogetherResult? = together(setOf(variable))

fun Expr.together(variables: Set<String>): TogetherResult? {
    val source = expanded()
    val terms = if (source is Expr.Sum) source.terms else listOf(source)

    val parts = ArrayList<Pair<Expr, Map<Expr, Int>>>(terms.size)
    for (term in terms) {
        val part = term.fractionParts(variables) ?: return null
        parts.add(part)
    }
    val common = HashMap<Expr, Int>()
    val order = ArrayList<Expr>()
    for ((_, denominators) in parts) {
        for ((base, power) in denominators) {
            if (!common.containsKey(base)) order.add(base)
            common[base] = maxOf(common[base] ?: 0, power)
        }
    }

    val numerators = ArrayList<Expr>(parts.size)
    for ((num, denominators) in parts) {
        var factor = num
        for (base in order) {
            val missing = common[base]!! - (denominators[base] ?: 0)
            if (missing > 0) {
                factor = makeProduct(listOf(factor, makePower(base, Expr.integer(missing))))
            }
        }
        numerators.add(factor)
    }
    val numerator = makeSum(numerators.map { it.expanded() })
    return TogetherResult(
        numerator = numerator,
        denominators = order.map { DenominatorPower(base = it, power = common[it]!!) },
    )
}

private fun Expr.fractionParts(variables: Set<String>): Pair<Expr, Map<Expr, Int>>? {
    if (freeSymbols.none { it in variables }) return this to emptyMap()
    val numerator = ArrayList<Expr>()
    val denominators = LinkedHashMap<Expr, Int>()
    val factors = if (this is Expr.Product) this.factors else listOf(this)
    for (factor in factors) {
        if (factor.freeSymbols.none { it in variables }) {
            numerator.add(factor)
            continue
        }
        if (factor is Expr.Power) {
            val n = factor.exponent.rational
            if (n != null && n.signum < 0) {
                if (!n.isInteger) return null
                val whole = n.numerator.asInt ?: return null
                if (whole == Int.MIN_VALUE) return null
                denominators[factor.base] = (denominators[factor.base] ?: 0) + (-whole)
                continue
            }
        }
        numerator.add(factor)
    }
    return makeProduct(numerator) to denominators
}
