package dev.kosuke.mantissa.core

/** Multivariate polynomial GCD, Yun's squarefree decomposition, and exact square roots. */

data class MultiPolynomialFactorPower(
    val base: MultiPolynomial,
    var power: Int,
)

data class SquarefreeDecomposition(
    val coefficient: Rational,
    val factors: List<MultiPolynomialFactorPower>,
)

fun MultiPolynomial.content(index: Int): MultiPolynomial {
    var result = zero
    for (coefficient in coefficients(index)) {
        if (coefficient.isZero) continue
        result = if (result.isZero) coefficient.normalized else MultiPolynomial.gcd(result, coefficient)
        if (result.isConstant) return one
    }
    return result
}

fun MultiPolynomial.primitivePart(index: Int): MultiPolynomial {
    val common = content(index)
    return dividedExactly(common) ?: this
}

fun MultiPolynomial.pseudoRemainder(divisor: MultiPolynomial, index: Int): MultiPolynomial {
    val divisorDegree = divisor.degree(index)
    val divisorLead = divisor.coefficients(index)[divisorDegree]
    var remainder = this
    while (!remainder.isZero && !ring.isExhausted) {
        val remainderDegree = remainder.degree(index)
        if (remainderDegree < divisorDegree) break
        val remainderLead = remainder.coefficients(index)[remainderDegree]
        remainder = divisorLead * remainder -
            (remainderLead * divisor).multipliedByVariable(index, remainderDegree - divisorDegree)
        remainder = remainder.normalized
    }
    return remainder
}

fun MultiPolynomial.Companion.gcd(a: MultiPolynomial, b: MultiPolynomial): MultiPolynomial {
    if (a.isZero) return b.normalized
    if (b.isZero) return a.normalized
    val index = a.names.indices.firstOrNull { a.degree(it) > 0 || b.degree(it) > 0 } ?: return a.one
    if (a.degree(index) == 0) return gcd(a, b.content(index))
    if (b.degree(index) == 0) return gcd(a.content(index), b)

    val contentA = a.content(index)
    val contentB = b.content(index)
    var x = a.dividedExactly(contentA) ?: return a.one
    var y = b.dividedExactly(contentB) ?: return a.one
    val common = gcd(contentA, contentB)
    if (x.degree(index) < y.degree(index)) {
        val tmp = x
        x = y
        y = tmp
    }

    var steps = 0
    while (true) {
        val remainder = x.pseudoRemainder(y, index)
        if (remainder.isZero) break
        if (remainder.degree(index) == 0) {
            y = a.one
            break
        }
        x = y
        y = remainder.primitivePart(index)
        steps += 1
        if (steps > 64 || a.ring.isExhausted) return a.one
    }
    return (common * y).normalized
}

fun MultiPolynomial.squarefreeDecomposition(): SquarefreeDecomposition {
    if (isZero) return SquarefreeDecomposition(Rational.ZERO, emptyList())
    val (primitive, scale) = normalizedWithContent
    val factors = ArrayList<MultiPolynomialFactorPower>()
    primitive.collectSquarefreeFactors(factors)

    var product = primitive.one
    for ((base, power) in factors) {
        product *= base.power(power)
    }
    val ratio = primitive.dividedExactly(product)
    val number = ratio?.constantValue
    if (number == null || number.isZero) {
        return SquarefreeDecomposition(scale, listOf(MultiPolynomialFactorPower(primitive, 1)))
    }
    return SquarefreeDecomposition(scale * number, factors)
}

private fun MultiPolynomial.collectSquarefreeFactors(result: MutableList<MultiPolynomialFactorPower>) {
    if (isConstant) return
    val index = names.indices.firstOrNull { degree(it) > 0 } ?: return
    fun add(base: MultiPolynomial, power: Int) {
        val normal = base.normalized
        if (normal.isConstant) return
        val existing = result.indexOfFirst { it.base == normal }
        if (existing >= 0) {
            result[existing].power += power
        } else {
            result.add(MultiPolynomialFactorPower(normal, power))
        }
    }

    val shared = content(index)
    if (!shared.isConstant) {
        val inner = ArrayList<MultiPolynomialFactorPower>()
        shared.collectSquarefreeFactors(inner)
        for ((base, power) in inner) {
            add(base, power)
        }
    }
    val rest = dividedExactly(shared) ?: return
    if (rest.degree(index) <= 0) return

    val derivative = rest.derivative(index)
    val repeated = MultiPolynomial.gcd(rest, derivative)
    var b = rest.dividedExactly(repeated)
    var c = derivative.dividedExactly(repeated)
    if (b == null || c == null) {
        add(rest, 1)
        return
    }
    var d = c - b.derivative(index)
    var power = 1
    while (!b!!.isConstant && power <= 64 && !ring.isExhausted) {
        val a = MultiPolynomial.gcd(b, d)
        if (!a.isConstant) add(a, power)
        val nextB = b.dividedExactly(a)
        val nextC = d.dividedExactly(a)
        if (nextB == null || nextC == null) {
            add(b, power)
            return
        }
        b = nextB
        c = nextC
        d = c - b.derivative(index)
        power += 1
    }
}

fun MultiPolynomial.exactSquareRoot(): MultiPolynomial? {
    val lead = leadingMonomial ?: return null
    if (!lead.all { it % 2 == 0 }) return null
    val leadRoot = leadingCoefficient.exactSquareRoot ?: return null
    var root = MultiPolynomial(ring, mapOf(lead.map { it / 2 } to leadRoot))
    var remainder = this - root * root
    var steps = 0
    while (true) {
        val top = remainder.leadingMonomial ?: break
        steps += 1
        if (steps > 500 || ring.isExhausted) return null
        val rootLead = root.leadingMonomial ?: return null
        val next = IntArray(top.size)
        for (index in top.indices) {
            val diff = top[index] - rootLead[index]
            if (diff < 0) return null
            next[index] = diff
        }
        val coefficient = remainder.terms[top]!! / (Rational(2) * root.leadingCoefficient)
        root = root + MultiPolynomial(ring, mapOf(next.toList() to coefficient))
        remainder = this - root * root
    }
    return root
}

internal fun pullingSquareFactors(base: Expr, exponent: Expr): Expr? {
    val n = exponent.rational ?: return null
    if (n.isInteger || base.nodeCount > 80) return null
    val names = base.freeSymbols.sorted()
    if (names.isEmpty() || names.size > 4) return null
    val ring = PolynomialRing(names = names, budget = 20_000)
    val polynomial = MultiPolynomial(base, ring) ?: return null
    val (coefficient, factors) = polynomial.squarefreeDecomposition()
    if (ring.isExhausted || factors.none { it.power >= 2 }) return null
    val out = ArrayList<Expr>()
    var inside = MultiPolynomial.constant(coefficient, ring)
    for ((factor, power) in factors) {
        if (power >= 2) {
            out.add(makePower(makePower(factor.expression, Expr.integer(power - power % 2)), exponent))
        }
        if (power % 2 == 1) {
            inside *= factor
        }
    }
    if (inside != inside.one) {
        out.add(makePower(inside.expression, exponent))
    }
    return makeProduct(out)
}
