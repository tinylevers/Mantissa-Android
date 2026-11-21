package dev.kosuke.mantissa.core

typealias Monomial = List<Int>

internal fun lexicographicallyCompareIntLists(a: List<Int>, b: List<Int>): Int {
    val n = minOf(a.size, b.size)
    for (i in 0 until n) {
        val cmp = a[i].compareTo(b[i])
        if (cmp != 0) return cmp
    }
    return a.size.compareTo(b.size)
}

internal fun lexicographicallyCompareDoubleLists(a: List<Double>, b: List<Double>): Int {
    val n = minOf(a.size, b.size)
    for (i in 0 until n) {
        val left = if (a[i] == 0.0) 0.0 else a[i]
        val right = if (b[i] == 0.0) 0.0 else b[i]
        val cmp = left.compareTo(right)
        if (cmp != 0) return cmp
    }
    return a.size.compareTo(b.size)
}

/** Work-budgeted polynomial ring over [names]. */
class PolynomialRing(
    val names: List<String>,
    private val budget: Int,
) {
    private var remaining: Int = budget

    val isExhausted: Boolean
        get() = remaining < 0

    val spent: Int
        get() = budget - remaining

    fun charge(cost: Int) {
        remaining -= cost
    }
}

/** Multivariate polynomial over [Rational] in a work-budgeted [PolynomialRing]. */
class MultiPolynomial(
    val ring: PolynomialRing,
    rawTerms: Map<Monomial, Rational> = emptyMap(),
) {
    val names: List<String>
        get() = ring.names

    val terms: Map<Monomial, Rational> = rawTerms.filterValues { !it.isZero }

    val one: MultiPolynomial
        get() = constant(Rational.ONE, ring)

    val zero: MultiPolynomial
        get() = MultiPolynomial(ring)

    val isZero: Boolean
        get() = terms.isEmpty()

    val isConstant: Boolean
        get() = terms.keys.all { monomial -> monomial.all { it == 0 } }

    val constantValue: Rational?
        get() = if (isConstant) (terms.values.firstOrNull() ?: Rational.ZERO) else null

    fun degree(index: Int): Int = terms.keys.maxOfOrNull { it[index] } ?: 0

    val totalDegree: Int
        get() = terms.keys.maxOfOrNull { it.sum() } ?: 0

    val leadingMonomial: Monomial?
        get() = terms.keys.maxWithOrNull { a, b -> lexicographicallyCompareIntLists(a, b) }

    val leadingCoefficient: Rational
        get() = leadingMonomial?.let { terms[it] } ?: Rational.ZERO

    val sortedTerms: List<Pair<Monomial, Rational>>
        get() = terms.entries
            .sortedWith { a, b -> lexicographicallyCompareIntLists(b.key, a.key) }
            .map { it.key to it.value }

    private val coefficientBits: Int
        get() = terms.values.fold(0) { acc, r -> maxOf(acc, r.numerator.bitWidth + r.denominator.bitWidth) }

    private fun cost(other: MultiPolynomial, perPair: Boolean): Int {
        val size = if (perPair) terms.size * other.terms.size else terms.size + other.terms.size
        return size * (1 + (coefficientBits + other.coefficientBits) / 64)
    }

    operator fun plus(other: MultiPolynomial): MultiPolynomial {
        ring.charge(cost(other, perPair = false))
        if (ring.isExhausted) return zero
        val sum = HashMap<Monomial, Rational>(terms)
        for ((monomial, coefficient) in other.terms) {
            sum[monomial] = (sum[monomial] ?: Rational.ZERO) + coefficient
        }
        return MultiPolynomial(ring, sum)
    }

    operator fun unaryMinus(): MultiPolynomial =
        MultiPolynomial(ring, terms.mapValues { -it.value })

    operator fun minus(other: MultiPolynomial): MultiPolynomial = this + (-other)

    operator fun times(other: MultiPolynomial): MultiPolynomial {
        ring.charge(cost(other, perPair = true))
        if (ring.isExhausted) return zero
        val product = HashMap<Monomial, Rational>()
        for ((left, leftCoefficient) in terms) {
            for ((right, rightCoefficient) in other.terms) {
                val monomial = IntArray(left.size) { i -> left[i] + right[i] }.toList()
                product[monomial] = (product[monomial] ?: Rational.ZERO) + leftCoefficient * rightCoefficient
            }
        }
        return MultiPolynomial(ring, product)
    }

    fun scaled(factor: Rational): MultiPolynomial =
        MultiPolynomial(ring, terms.mapValues { it.value * factor })

    fun multipliedByVariable(index: Int, power: Int): MultiPolynomial {
        val shifted = HashMap<Monomial, Rational>(terms.size)
        for ((monomial, coefficient) in terms) {
            val next = monomial.toMutableList()
            next[index] += power
            shifted[next] = coefficient
        }
        return MultiPolynomial(ring, shifted)
    }

    fun power(exponent: Int): MultiPolynomial {
        var result = one
        repeat(exponent) {
            result *= this
        }
        return result
    }

    fun dividedExactly(divisor: MultiPolynomial): MultiPolynomial? {
        val lead = divisor.leadingMonomial ?: return null
        val leadCoefficient = divisor.terms[lead]!!
        var remainder = this
        val quotient = HashMap<Monomial, Rational>()
        var steps = 0
        while (true) {
            val top = remainder.leadingMonomial ?: break
            steps += 1
            ring.charge(divisor.cost(remainder, perPair = false))
            if (steps > 20_000 || ring.isExhausted) return null
            val shift = IntArray(top.size)
            for (index in top.indices) {
                val diff = top[index] - lead[index]
                if (diff < 0) return null
                shift[index] = diff
            }
            val shiftList = shift.toList()
            val factor = remainder.terms[top]!! / leadCoefficient
            quotient[shiftList] = factor
            val step = HashMap<Monomial, Rational>(divisor.terms.size)
            for ((monomial, coefficient) in divisor.terms) {
                val next = IntArray(monomial.size) { i -> monomial[i] + shift[i] }.toList()
                step[next] = coefficient * factor
            }
            remainder = remainder - MultiPolynomial(ring, step)
        }
        return MultiPolynomial(ring, quotient)
    }

    fun derivative(index: Int): MultiPolynomial {
        val result = HashMap<Monomial, Rational>()
        for ((monomial, coefficient) in terms) {
            val exp = monomial[index]
            if (exp > 0) {
                val next = monomial.toMutableList()
                next[index] = exp - 1
                result[next] = coefficient * Rational(exp)
            }
        }
        return MultiPolynomial(ring, result)
    }

    fun coefficients(index: Int): List<MultiPolynomial> {
        if (isZero) return emptyList()
        ring.charge(terms.size)
        val deg = degree(index)
        val parts = List(deg + 1) { HashMap<Monomial, Rational>() }
        for ((monomial, coefficient) in terms) {
            val rest = monomial.toMutableList()
            val power = rest[index]
            rest[index] = 0
            parts[power][rest] = coefficient
        }
        return parts.map { MultiPolynomial(ring, it) }
    }

    fun substituting(index: Int, value: Rational): MultiPolynomial {
        val result = HashMap<Monomial, Rational>()
        for ((monomial, coefficient) in terms) {
            val next = monomial.toMutableList()
            val power = next[index]
            next[index] = 0
            result[next] = (result[next] ?: Rational.ZERO) + coefficient * value.power(power)
        }
        return MultiPolynomial(ring, result)
    }

    val normalizedWithContent: Pair<MultiPolynomial, Rational>
        get() {
            if (isZero) return this to Rational.ONE
            var multiple = BigInt.ONE
            for (coefficient in terms.values) {
                multiple = multiple / BigInt.gcd(multiple, coefficient.denominator) * coefficient.denominator
            }
            var divisor = BigInt.ZERO
            for (coefficient in terms.values) {
                divisor = BigInt.gcd(divisor, (coefficient.numerator * (multiple / coefficient.denominator)).magnitude)
            }
            var scale = Rational(multiple, divisor)
            if (leadingCoefficient.isNegative) scale = -scale
            return scaled(scale) to scale.reciprocal
        }

    val normalized: MultiPolynomial
        get() = normalizedWithContent.first

    val expression: Expr
        get() = makeSum(
            sortedTerms.map { (monomial, coefficient) ->
                val factors = ArrayList<Expr>()
                factors.add(Expr.Number(coefficient))
                for ((index, exponent) in monomial.withIndex()) {
                    if (exponent > 0) {
                        factors.add(makePower(Expr.Symbol(names[index]), Expr.integer(exponent)))
                    }
                }
                makeProduct(factors)
            },
        )

    override fun equals(other: Any?): Boolean =
        other is MultiPolynomial && ring.names == other.ring.names && terms == other.terms

    override fun hashCode(): Int = 31 * ring.names.hashCode() + terms.hashCode()

    companion object {
        fun constant(value: Rational, ring: PolynomialRing): MultiPolynomial =
            MultiPolynomial(ring, mapOf(List(ring.names.size) { 0 } to value))

        fun variable(index: Int, ring: PolynomialRing): MultiPolynomial {
            val monomial = MutableList(ring.names.size) { 0 }
            monomial[index] = 1
            return MultiPolynomial(ring, mapOf(monomial to Rational.ONE))
        }

        fun assemble(coefficients: List<MultiPolynomial>, index: Int, ring: PolynomialRing): MultiPolynomial {
            var result = MultiPolynomial(ring)
            for ((power, coefficient) in coefficients.withIndex()) {
                result += coefficient.multipliedByVariable(index, power)
            }
            return result
        }

        operator fun invoke(expression: Expr, ring: PolynomialRing): MultiPolynomial? =
            from(expression, ring)

        fun from(expression: Expr, ring: PolynomialRing): MultiPolynomial? {
            val names = ring.names
            val source = expression.expanded()
            val list = if (source is Expr.Sum) source.terms else listOf(source)
            val terms = HashMap<Monomial, Rational>()
            for (term in list) {
                var coefficient = Rational.ONE
                val exponents = MutableList(names.size) { 0 }
                val factors = if (term is Expr.Product) term.factors else listOf(term)
                for (factor in factors) {
                    when (factor) {
                        is Expr.Number -> coefficient *= factor.value
                        is Expr.Symbol -> {
                            val index = names.indexOf(factor.name)
                            if (index < 0) return null
                            exponents[index] += 1
                        }
                        is Expr.Power -> {
                            val sym = factor.base as? Expr.Symbol ?: return null
                            val index = names.indexOf(sym.name)
                            val n = factor.exponent.rational
                            val whole = if (n != null && n.isInteger && n.signum > 0) n.numerator.asInt else null
                            if (index < 0 || whole == null) return null
                            exponents[index] += whole
                        }
                        else -> return null
                    }
                }
                val key = exponents.toList()
                terms[key] = (terms[key] ?: Rational.ZERO) + coefficient
            }
            return MultiPolynomial(ring, terms)
        }
    }
}
