package dev.kosuke.mantissa.core

/** Multivariate polynomial factorization over [Rational]. */

fun MultiPolynomial.factored(): Pair<Rational, List<MultiPolynomialFactorPower>> {
    val (coefficient, squarefree) = squarefreeDecomposition()
    var number = coefficient
    val result = ArrayList<MultiPolynomialFactorPower>()
    for ((base, power) in squarefree) {
        val (scale, pieces) = base.split()
        number *= scale.power(power)
        for (piece in pieces) {
            val existing = result.indexOfFirst { it.base == piece }
            if (existing >= 0) {
                result[existing].power += power
            } else {
                result.add(MultiPolynomialFactorPower(piece, power))
            }
        }
    }
    return number to result
}

fun MultiPolynomial.split(): Pair<Rational, List<MultiPolynomial>> {
    val work = ArrayList<MultiPolynomial>()
    work.add(normalized)
    val done = ArrayList<MultiPolynomial>()
    var steps = 0
    while (work.isNotEmpty()) {
        val piece = work.removeAt(work.lastIndex)
        steps += 1
        if (steps > 200 || ring.isExhausted) return Rational.ONE to listOf(normalized)
        val split = piece.findSplit()
        if (split != null) {
            work.add(split.second.normalized)
            work.add(split.first.normalized)
        } else {
            done.add(piece)
        }
    }
    var product = one
    for (piece in done) {
        product *= piece
    }
    val ratio = dividedExactly(product)
    val number = ratio?.constantValue
    if (number == null || number.isZero) {
        return Rational.ONE to listOf(normalized)
    }
    return number to done
}

private val MultiPolynomial.variableIndices: List<Int>
    get() = names.indices.filter { degree(it) > 0 }

private fun MultiPolynomial.findSplit(): Pair<MultiPolynomial, MultiPolynomial>? {
    if (totalDegree < 2) return null
    fun divided(factor: MultiPolynomial): Pair<MultiPolynomial, MultiPolynomial>? {
        val rest = dividedExactly(factor) ?: return null
        if (factor.isConstant || rest.isConstant) return null
        return factor to rest
    }

    for (index in names.indices) {
        if (terms.keys.all { it[index] > 0 }) {
            divided(MultiPolynomial.variable(index, ring))?.let { return it }
        }
    }
    val present = variableIndices
    for (index in present) {
        val shared = content(index)
        if (!shared.isConstant) {
            divided(shared)?.let { return it }
        }
    }

    if (present.size == 1) return univariateSplit(present[0])
    for (index in present) {
        if (degree(index) == 2) {
            quadraticSplit(index)?.let { return it }
        }
    }
    for (index in present) {
        if (degree(index) >= 3) {
            linearFactorSplit(index)?.let { return it }
        }
    }
    if (present.size == 2) {
        homogeneousSplit(present[0], present[1])?.let { return it }
    }
    return null
}

private fun MultiPolynomial.univariateSplit(index: Int): Pair<MultiPolynomial, MultiPolynomial>? {
    val polynomial = RationalPolynomial(coefficients(index).map { it.constantValue ?: Rational.ZERO })
    val factors = polynomial.irreducibleFactors()
    if (factors.size < 2) return null
    val first = MultiPolynomial.assemble(
        factors[0].coefficients.map { MultiPolynomial.constant(it, ring) },
        index,
        ring,
    )
    val rest = dividedExactly(first) ?: return null
    return first to rest
}

private fun MultiPolynomial.quadraticSplit(index: Int): Pair<MultiPolynomial, MultiPolynomial>? {
    val parts = coefficients(index)
    if (parts.size != 3) return null
    val c = parts[0]
    val b = parts[1]
    val a = parts[2]
    val discriminant = b * b - a * c.scaled(Rational(4))
    val root = discriminant.exactSquareRoot() ?: return null
    val twiceA = a.scaled(Rational(2))
    val variable = MultiPolynomial.variable(index, ring)
    val first = (twiceA * variable + b + root).primitivePart(index).normalized
    if (first.isConstant) return null
    val rest = dividedExactly(first) ?: return null
    if (rest.isConstant) return null
    return first to rest
}

private fun MultiPolynomial.linearFactorSplit(index: Int): Pair<MultiPolynomial, MultiPolynomial>? {
    val parts = coefficients(index)
    val lead = parts.lastOrNull() ?: return null
    if (parts[0].isZero) return null
    val leadDivisors = lead.divisorsForSearch() ?: return null
    val constantDivisors = parts[0].divisorsForSearch() ?: return null
    if (leadDivisors.size.toLong() * constantDivisors.size.toLong() > 3000L) return null
    val variable = MultiPolynomial.variable(index, ring)
    for (p in leadDivisors) {
        for (q in constantDivisors) {
            for (sign in intArrayOf(1, -1)) {
                val candidate = (p * variable + q.scaled(Rational(sign))).normalized
                val rest = dividedExactly(candidate)
                if (rest != null && !rest.isConstant) {
                    return candidate to rest
                }
            }
        }
    }
    return null
}

private fun MultiPolynomial.divisorsForSearch(): List<MultiPolynomial>? {
    val (coefficient, factors) = factored()
    val numbers = RationalPolynomial.divisors(coefficient.numerator.magnitude) ?: return null
    var divisors = numbers.map { MultiPolynomial.constant(Rational(it), ring) }
    for ((base, power) in factors) {
        val next = ArrayList<MultiPolynomial>(divisors.size * (power + 1))
        var multiple = one
        for (e in 0..power) {
            for (divisor in divisors) {
                next.add(divisor * multiple)
            }
            multiple *= base
        }
        divisors = next
        if (divisors.size > 400) return null
    }
    return divisors
}

private fun MultiPolynomial.homogeneousSplit(first: Int, second: Int): Pair<MultiPolynomial, MultiPolynomial>? {
    val deg = totalDegree
    if (!terms.keys.all { it.sum() == deg }) return null
    val coefficients = MutableList(deg + 1) { Rational.ZERO }
    for ((monomial, coefficient) in terms) {
        coefficients[monomial[first]] = coefficient
    }
    val factors = RationalPolynomial(coefficients).irreducibleFactors()
    if (factors.size < 2) return null
    val factor = factors[0]
    val homogeneous = HashMap<Monomial, Rational>()
    for (power in 0..factor.degree) {
        val monomial = MutableList(names.size) { 0 }
        monomial[first] = power
        monomial[second] = factor.degree - power
        homogeneous[monomial] = factor[power]
    }
    val candidate = MultiPolynomial(ring, homogeneous).normalized
    val rest = dividedExactly(candidate) ?: return null
    if (rest.isConstant) return null
    return candidate to rest
}
