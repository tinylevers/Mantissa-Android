package dev.kosuke.mantissa.core

import kotlin.math.abs

/** Smart constructors keeping [Expr] in canonical form. */

internal var squareFactorPuller: ((Expr, Expr) -> Expr?)? = ::pullingSquareFactors

internal val Rational.exactSquareRoot: Rational?
    get() {
        if (isNegative) return null
        if (isZero) return Rational.ZERO
        val numRoot = numerator.integerSquareRoot()
        if (numRoot * numRoot != numerator) return null
        val denRoot = denominator.integerSquareRoot()
        if (denRoot * denRoot != denominator) return null
        return Rational(numRoot, denRoot)
    }

private const val MAX_EXPANDED_TERMS = 400
private const val MAX_EXACT_BITS = NumberTheory.MAX_EXACT_BITS

operator fun Expr.unaryMinus(): Expr = makeProduct(listOf(Expr.MINUS_ONE, this))
operator fun Expr.plus(other: Expr): Expr = makeSum(listOf(this, other))
operator fun Expr.minus(other: Expr): Expr = makeSum(listOf(this, -other))
operator fun Expr.times(other: Expr): Expr = makeProduct(listOf(this, other))

fun Expr.dividedBy(divisor: Expr): Expr {
    if (divisor.isZero) throw MathException(MathError.DivisionByZero)
    return makeProduct(listOf(this, makePower(divisor, Expr.MINUS_ONE)))
}

fun Expr.raisedTo(exponent: Expr): Expr {
    val power = exponent.rational
    if (isZero && power != null) {
        if (power.isZero) throw MathException(MathError.NoValue)
        if (power.isNegative) throw MathException(MathError.DivisionByZero)
    }
    return makePower(this, exponent)
}

internal fun makeSum(terms: List<Expr>): Expr {
    WorkLimit.spend(terms.size)
    var constant = Rational.ZERO
    val order = ArrayList<Expr>()
    val coefficients = HashMap<Expr, Rational>()

    fun add(term: Expr) {
        when (term) {
            is Expr.Number -> constant += term.value
            is Expr.Sum -> term.terms.forEach(::add)
            else -> {
                val (coefficient, rest) = term.splitCoefficient()
                val existing = coefficients[rest]
                if (existing == null) {
                    order.add(rest)
                    coefficients[rest] = coefficient
                } else {
                    coefficients[rest] = existing + coefficient
                }
            }
        }
    }
    terms.forEach(::add)

    val result = ArrayList<Expr>()
    for (rest in order) {
        val coefficient = coefficients[rest]!!
        if (coefficient.isZero) continue
        result.add(if (coefficient == Rational.ONE) rest else rest.scaledBy(coefficient))
    }
    if (!constant.isZero) result.add(Expr.Number(constant))
    return when (result.size) {
        0 -> Expr.ZERO
        1 -> result[0]
        else -> Expr.Sum(Expr.sorted(result))
    }
}

internal fun Expr.splitCoefficient(): Pair<Rational, Expr> {
    if (this is Expr.Product && factors[0] is Expr.Number) {
        val coefficient = (factors[0] as Expr.Number).value
        val rest = factors.drop(1)
        return coefficient to (if (rest.size == 1) rest[0] else Expr.Product(rest))
    }
    return Rational.ONE to this
}

private fun Expr.scaledBy(coefficient: Rational): Expr =
    if (this is Expr.Product) {
        Expr.Product(listOf(Expr.Number(coefficient)) + factors)
    } else {
        Expr.Product(listOf(Expr.Number(coefficient), this))
    }

internal fun makeProduct(factors: List<Expr>): Expr {
    WorkLimit.spend(factors.size)
    var coefficient = Rational.ONE
    val bases = ArrayList<Expr>()
    val exponents = HashMap<Expr, Expr>()

    fun merge(base: Expr, exponent: Expr) {
        val existing = exponents[base]
        if (existing != null) {
            exponents[base] = makeSum(listOf(existing, exponent))
        } else {
            bases.add(base)
            exponents[base] = exponent
        }
    }

    fun collect(factor: Expr) {
        when (factor) {
            is Expr.Number -> coefficient *= factor.value
            is Expr.Product -> factor.factors.forEach(::collect)
            is Expr.Power -> merge(factor.base, factor.exponent)
            else -> merge(factor, Expr.ONE)
        }
    }
    factors.forEach(::collect)
    if (coefficient.isZero) return Expr.ZERO

    val rest = ArrayList<Expr>()
    fun absorb(expression: Expr) {
        when (expression) {
            is Expr.Number -> coefficient *= expression.value
            is Expr.Product -> expression.factors.forEach(::absorb)
            else -> rest.add(expression)
        }
    }
    for (base in bases) {
        val exponent = exponents[base]!!
        if (exponent.isZero) continue
        absorb(makePower(base, exponent))
    }
    if (coefficient.isZero) return Expr.ZERO

    val sortedRest = Expr.sorted(rest)
    if (sortedRest.isEmpty()) return Expr.Number(coefficient)
    if (sortedRest.size == 1) {
        if (coefficient == Rational.ONE) return sortedRest[0]
        val only = sortedRest[0]
        if (only is Expr.Sum) {
            return makeSum(only.terms.map { makeProduct(listOf(Expr.Number(coefficient), it)) })
        }
    }
    expandedNumericProduct(coefficient, sortedRest)?.let { return it }
    return Expr.Product(
        if (coefficient == Rational.ONE) sortedRest else listOf(Expr.Number(coefficient)) + sortedRest,
    )
}

private fun expandedNumericProduct(coefficient: Rational, factors: List<Expr>): Expr? {
    if (factors.size < 2 || factors.none { it is Expr.Sum } || factors.any { it.freeSymbols.isNotEmpty() }) {
        return null
    }
    var terms: List<Expr> = listOf(Expr.Number(coefficient))
    for (factor in factors) {
        val parts = if (factor is Expr.Sum) factor.terms else listOf(factor)
        if (terms.size.toLong() * parts.size.toLong() > MAX_EXPANDED_TERMS.toLong()) return null
        val next = ArrayList<Expr>(terms.size * parts.size)
        for (term in terms) {
            for (part in parts) {
                next.add(makeProduct(listOf(term, part)))
            }
        }
        terms = next
    }
    return makeSum(terms)
}

internal fun makePower(base: Expr, exponent: Expr): Expr {
    if (exponent is Expr.Number) {
        if (exponent.value.isZero) return Expr.ONE
        if (exponent.value == Rational.ONE) return base
    }
    return when (base) {
        is Expr.Number -> {
            if (base.value.isZero) {
                val n = exponent.rational
                if (n != null && n.signum > 0) Expr.ZERO else Expr.Power(base, exponent)
            } else if (base.value == Rational.ONE) {
                Expr.ONE
            } else {
                val n = exponent.rational
                if (n != null) {
                    numberPower(base.value, n)
                } else {
                    if (base.value.signum > 0) {
                        splitNumericExponent(base, exponent)?.let { return it }
                    }
                    Expr.Power(base, exponent)
                }
            }
        }
        is Expr.Constant -> {
            if (base.constant == MathConstant.I) return imaginaryUnitPower(exponent)
            if (base.constant == MathConstant.E) {
                if (exponent is Expr.Function && exponent.function == MathFunction.Ln) {
                    return exponent.arguments[0]
                }
                if (exponent is Expr.Product && exponent.factors.size == 2 &&
                    exponent.factors[0] is Expr.Number && exponent.factors[1] is Expr.Function
                ) {
                    val fn = exponent.factors[1] as Expr.Function
                    if (fn.function == MathFunction.Ln) {
                        val c = (exponent.factors[0] as Expr.Number).value
                        return makePower(fn.arguments[0], Expr.Number(c))
                    }
                }
                eulerAngle(exponent)?.let { turn ->
                    ExactTrigonometry.unitVector(turn)?.let { return it }
                }
            }
            splitNumericExponent(base, exponent)?.let { return it }
            Expr.Power(base, exponent)
        }
        is Expr.Power -> {
            val inner = base.base
            val innerExponent = base.exponent
            if (exponent.isInteger || inner.isKnownPositive) {
                return makePower(inner, makeProduct(listOf(innerExponent, exponent)))
            }
            val n = innerExponent.rational
            if (n != null && n.isInteger && n.numerator.isEven && !inner.containsImaginaryUnit) {
                val magnitude = try {
                    Expr.apply(MathFunction.Abs, listOf(inner))
                } catch (_: MathException) {
                    null
                }
                if (magnitude != null) {
                    return makePower(magnitude, makeProduct(listOf(innerExponent, exponent)))
                }
            }
            Expr.Power(base, exponent)
        }
        is Expr.Product -> {
            val factors = base.factors
            if (exponent.isInteger) {
                return makeProduct(factors.map { makePower(it, exponent) })
            }
            val first = factors[0]
            if (first is Expr.Number && first.value.signum > 0) {
                val rest = if (factors.size == 2) factors[1] else Expr.Product(factors.drop(1))
                return makeProduct(listOf(makePower(first, exponent), makePower(rest, exponent)))
            }
            if (exponent.rational != null) {
                splittingNonNegativeFactors(factors, exponent)?.let { return it }
            }
            complexHalfPower(base, exponent)?.let { return it }
            Expr.Power(base, exponent)
        }
        is Expr.Sum -> {
            val terms = base.terms
            val n = exponent.rational
            if (n != null && n.isInteger && base.freeSymbols.isEmpty()) {
                n.numerator.asLong?.let { whole ->
                    numericSumPower(terms, base, whole)?.let { return it }
                }
            }
            if (exponent == Expr.fraction(1, 2)) {
                denestedSquareRoot(terms)?.let { return it }
            }
            complexHalfPower(base, exponent)?.let { return it }
            if (n != null) {
                val content = positiveContent(terms)
                if (content != Rational.ONE) {
                    val primitive = makeSum(terms.map { makeProduct(listOf(Expr.Number(content.reciprocal), it)) })
                    return makeProduct(listOf(makePower(Expr.Number(content), exponent), makePower(primitive, exponent)))
                }
            }
            squareFactorPuller?.invoke(base, exponent)?.let { return it }
            Expr.Power(base, exponent)
        }
        is Expr.Function -> {
            if (base.function == MathFunction.Abs) {
                val n = exponent.rational
                if (n != null && n.isInteger && n.numerator.isEven) {
                    return makePower(base.arguments[0], exponent)
                }
            }
            Expr.Power(base, exponent)
        }
        is Expr.Symbol -> Expr.Power(base, exponent)
    }
}

private fun denestedSquareRoot(terms: List<Expr>): Expr? {
    if (terms.size != 2 || terms[0] !is Expr.Number) return null
    val a = (terms[0] as Expr.Number).value
    if (a.signum <= 0) return null
    var b = Rational.ONE
    var radicand = Rational.ONE
    var hasRadical = false
    val factors = if (terms[1] is Expr.Product) (terms[1] as Expr.Product).factors else listOf(terms[1])
    for (factor in factors) {
        when {
            factor is Expr.Number -> b *= factor.value
            factor is Expr.Power && factor.base is Expr.Number && factor.exponent == Expr.fraction(1, 2) -> {
                radicand *= factor.base.value
                hasRadical = true
            }
            else -> return null
        }
    }
    if (!hasRadical || radicand.signum <= 0) return null
    val root = (a * a - b * b * radicand).exactSquareRoot ?: return null
    val m = (a + root) / Rational(2)
    val n = (a - root) / Rational(2)
    val first = makePower(Expr.Number(m), Expr.fraction(1, 2))
    val second = makePower(Expr.Number(n), Expr.fraction(1, 2))
    return makeSum(listOf(first, if (b.signum > 0) second else makeProduct(listOf(Expr.MINUS_ONE, second))))
}

private fun splittingNonNegativeFactors(factors: List<Expr>, exponent: Expr): Expr? {
    val nonNegative = ArrayList<Expr>()
    val rest = ArrayList<Expr>()
    for (factor in factors) {
        if (factor is Expr.Power) {
            val n = factor.exponent.rational
            if (n != null && n.isInteger && n.numerator.isEven && !factor.base.containsImaginaryUnit) {
                nonNegative.add(factor)
                continue
            }
        }
        rest.add(factor)
    }
    if (nonNegative.isEmpty()) return null
    val parts = ArrayList<Expr>(nonNegative.size + 1)
    for (factor in nonNegative) {
        parts.add(makePower(factor, exponent))
    }
    if (rest.isNotEmpty()) {
        parts.add(makePower(makeProduct(rest), exponent))
    }
    return makeProduct(parts)
}

private fun positiveContent(terms: List<Expr>): Rational {
    var numeratorGCD = BigInt.ZERO
    var denominatorLCM = BigInt.ONE
    for (term in terms) {
        val coefficient = if (term is Expr.Number) term.value else term.splitCoefficient().first
        numeratorGCD = BigInt.gcd(numeratorGCD, coefficient.numerator)
        denominatorLCM = denominatorLCM / BigInt.gcd(denominatorLCM, coefficient.denominator) * coefficient.denominator
    }
    return if (numeratorGCD.isZero) Rational.ONE else Rational(numeratorGCD, denominatorLCM)
}

private fun numericSumPower(terms: List<Expr>, base: Expr, exponent: Long): Expr? {
    if (exponent == -1L) {
        base.complexParts()?.let { (real, imaginary) ->
            if (!imaginary.isZero) {
                val norm = makeSum(listOf(makePower(real, Expr.integer(2)), makePower(imaginary, Expr.integer(2))))
                val conjugate = makeSum(listOf(real, makeProduct(listOf(Expr.MINUS_ONE, imaginary, Expr.I))))
                return makeProduct(listOf(conjugate, makePower(norm, Expr.MINUS_ONE)))
            }
        }
        if (terms.size != 2) return null
        return rationalizedReciprocal(terms[0], terms[1])
    }
    if (exponent < -1L) {
        if (exponent < -64L) return null
        val positive = numericSumPower(terms, base, -exponent) ?: return null
        return makePower(positive, Expr.MINUS_ONE)
    }
    if (exponent > 64L) return null
    var result: Expr = Expr.ONE
    var square = base
    var remaining = exponent
    while (remaining > 0L) {
        if ((remaining and 1L) == 1L) result = multipliedOut(result, square)
        remaining = remaining shr 1
        if (remaining > 0L) square = multipliedOut(square, square)
        if (result.nodeCount > 4000 || square.nodeCount > 4000) return null
    }
    return result
}

internal fun multipliedOut(a: Expr, b: Expr): Expr {
    fun terms(expression: Expr): List<Expr> =
        if (expression is Expr.Sum) expression.terms else listOf(expression)
    val leftTerms = terms(a)
    val rightTerms = terms(b)
    val products = ArrayList<Expr>(leftTerms.size * rightTerms.size)
    for (left in leftTerms) {
        for (right in rightTerms) {
            products.add(makeProduct(listOf(left, right)))
        }
    }
    return makeSum(products)
}

private fun rationalizedReciprocal(a: Expr, b: Expr): Expr? {
    val aSquared = makePower(a, Expr.integer(2)) as? Expr.Number ?: return null
    val bSquared = makePower(b, Expr.integer(2)) as? Expr.Number ?: return null
    val norm = aSquared.value - bSquared.value
    if (norm.isZero) return null
    return makeProduct(listOf(Expr.Number(norm.reciprocal), a - b))
}

private fun splitNumericExponent(base: Expr, exponent: Expr): Expr? {
    if (exponent !is Expr.Sum || exponent.terms[0] !is Expr.Number) return null
    val remainder = makeSum(exponent.terms.drop(1))
    // Combine without merging equal bases because makePower would immediately re-split them.
    return joined(listOf(makePower(base, exponent.terms[0]), makePower(base, remainder)))
}

private fun joined(factors: List<Expr>): Expr {
    var coefficient = Rational.ONE
    val rest = ArrayList<Expr>()
    fun absorb(factor: Expr) {
        when (factor) {
            is Expr.Number -> coefficient *= factor.value
            is Expr.Product -> factor.factors.forEach(::absorb)
            else -> rest.add(factor)
        }
    }
    factors.forEach(::absorb)
    if (coefficient.isZero) return Expr.ZERO
    val sortedRest = Expr.sorted(rest)
    if (sortedRest.isEmpty()) return Expr.Number(coefficient)
    if (coefficient == Rational.ONE && sortedRest.size == 1) return sortedRest[0]
    return Expr.Product(
        if (coefficient == Rational.ONE) sortedRest else listOf(Expr.Number(coefficient)) + sortedRest,
    )
}

private fun numberPower(base: Rational, exponent: Rational): Expr {
    val unevaluated = Expr.Power(Expr.Number(base), Expr.Number(exponent))
    if (exponent.isInteger) {
        val n = exponent.numerator.asLong ?: return unevaluated
        if (n == Long.MIN_VALUE) return unevaluated
        val nMag = abs(n)
        val bits = maxOf(base.numerator.bitWidth, base.denominator.bitWidth).toLong()
        if (nMag > MAX_EXACT_BITS.toLong() || nMag * bits > MAX_EXACT_BITS.toLong()) return unevaluated
        return Expr.Number(base.power(n.toInt()))
    }
    if (base.signum < 0) {
        if (exponent.denominator.isEven) {
            val q = exponent.denominator.asInt ?: return unevaluated
            if (12 % q != 0) return unevaluated
            val k = (exponent.numerator * BigInt(12 / q) % BigInt(24)).asInt ?: return unevaluated
            val direction = ExactTrigonometry.unitVector(k) ?: return unevaluated
            return makeProduct(listOf(numberPower(-base, exponent), direction))
        }
        val magnitude = numberPower(-base, exponent)
        return if (exponent.numerator.isEven) magnitude else makeProduct(listOf(Expr.MINUS_ONE, magnitude))
    }
    return radical(base, exponent) ?: unevaluated
}

private fun radical(base: Rational, exponent: Rational): Expr? {
    var coefficient = Rational.ONE
    val atoms = ArrayList<Pair<BigInt, Rational>>()
    for ((part, sign) in listOf(base.numerator to 1, base.denominator to -1)) {
        if (part.isOne) continue
        val factorization = NumberTheory.factor(part)
        val pieces = ArrayList<Pair<BigInt, Int>>(factorization.primes.size + 1)
        for (entry in factorization.primes) {
            pieces.add(entry.prime to entry.exponent)
        }
        if (!factorization.cofactor.isOne) {
            pieces.add(factorization.cofactor to 1)
        }
        for ((prime, count) in pieces) {
            val total = exponent * Rational(sign.toLong() * count.toLong())
            val whole = total.numerator.floorDividedBy(total.denominator)
            val wholeLong = whole.asLong ?: return null
            if (wholeLong == Long.MIN_VALUE) return null
            val wholeMag = abs(wholeLong)
            if (wholeMag > MAX_EXACT_BITS.toLong() || wholeMag * prime.bitWidth.toLong() > MAX_EXACT_BITS.toLong()) {
                return null
            }
            coefficient *= Rational(prime).power(wholeLong.toInt())
            val fraction = total - Rational(whole)
            if (!fraction.isZero) atoms.add(prime to fraction)
        }
    }
    val radicals = atoms.sortedBy { it.first }
        .map { Expr.Power(Expr.Number(Rational(it.first)), Expr.Number(it.second)) }
    if (radicals.isEmpty()) return Expr.Number(coefficient)
    if (coefficient == Rational.ONE) return if (radicals.size == 1) radicals[0] else Expr.Product(radicals)
    return Expr.Product(listOf(Expr.Number(coefficient)) + radicals)
}

private fun imaginaryUnitPower(exponent: Expr): Expr {
    val n = exponent.rational ?: return Expr.Power(Expr.I, exponent)
    if (n.isInteger) {
        var remainder = (n.numerator % BigInt(4)).asInt ?: 0
        if (remainder < 0) remainder += 4
        return when (remainder) {
            0 -> Expr.ONE
            1 -> Expr.I
            2 -> Expr.MINUS_ONE
            else -> makeProduct(listOf(Expr.MINUS_ONE, Expr.I))
        }
    }
    val sixths = n * Rational(6)
    if (sixths.isInteger) {
        val k = (sixths.numerator % BigInt(24)).asInt
        if (k != null) {
            ExactTrigonometry.unitVector(k)?.let { return it }
        }
    }
    return Expr.Power(Expr.I, exponent)
}

private fun eulerAngle(exponent: Expr): Int? {
    var coefficient = Rational.ONE
    var rest = exponent
    if (exponent is Expr.Product && exponent.factors[0] is Expr.Number) {
        coefficient = (exponent.factors[0] as Expr.Number).value
        rest = if (exponent.factors.size == 2) exponent.factors[1] else Expr.Product(exponent.factors.drop(1))
    }
    if (rest !is Expr.Product || rest.factors != listOf(Expr.PI, Expr.I)) return null
    val twelfths = coefficient * Rational(12)
    if (!twelfths.isInteger) return null
    return (twelfths.numerator % BigInt(24)).asInt
}

internal fun Expr.complexParts(): Pair<Expr, Expr>? {
    val realTerms = ArrayList<Expr>()
    val imaginaryTerms = ArrayList<Expr>()
    val terms = if (this is Expr.Sum) terms else listOf(this)
    for (term in terms) {
        if (!term.containsImaginaryUnit) {
            realTerms.add(term)
        } else if (term == Expr.I) {
            imaginaryTerms.add(Expr.ONE)
        } else if (term is Expr.Product) {
            val position = term.factors.indexOf(Expr.I)
            if (position < 0) return null
            val rest = term.factors.toMutableList()
            rest.removeAt(position)
            if (rest.any { it.containsImaginaryUnit }) return null
            imaginaryTerms.add(makeProduct(rest))
        } else {
            return null
        }
    }
    return makeSum(realTerms) to makeSum(imaginaryTerms)
}

private fun complexSquareRoot(base: Expr): Expr? {
    if (base.freeSymbols.isNotEmpty() || !base.containsImaginaryUnit) return null
    val (real, imaginary) = base.complexParts() ?: return null
    if (imaginary.isZero) return null
    val sign = imaginary.numericSign ?: return null
    if (sign == 0) return null
    val modulus = makePower(
        makeSum(listOf(makePower(real, Expr.integer(2)), makePower(imaginary, Expr.integer(2)))),
        Expr.fraction(1, 2),
    )
    val half = Expr.fraction(1, 2)
    val first = makePower(makeProduct(listOf(half, makeSum(listOf(modulus, real)))), Expr.fraction(1, 2))
    val second = makePower(
        makeProduct(listOf(half, makeSum(listOf(modulus, makeProduct(listOf(Expr.MINUS_ONE, real)))))),
        Expr.fraction(1, 2),
    )
    if (first.hasRootOfSum || second.hasRootOfSum) return null
    return makeSum(listOf(first, makeProduct(listOf(Expr.integer(sign), second, Expr.I))))
}

private fun complexHalfPower(base: Expr, exponent: Expr): Expr? {
    val n = exponent.rational ?: return null
    if (n.denominator != BigInt(2)) return null
    val root = complexSquareRoot(base) ?: return null
    return makePower(root, Expr.Number(Rational(n.numerator)))
}

internal val Expr.numericSign: Int?
    get() {
        if (freeSymbols.isNotEmpty()) return null
        val value = try {
            approximation(30)
        } catch (_: MathException) {
            return null
        }
        return when {
            value.isZero -> 0
            value.isNegative -> -1
            else -> 1
        }
    }

internal val Expr.hasRootOfSum: Boolean
    get() = when (this) {
        is Expr.Number, is Expr.Constant, is Expr.Symbol -> false
        is Expr.Power -> (base is Expr.Sum && exponent.rational?.isInteger != true) ||
            base.hasRootOfSum || exponent.hasRootOfSum
        is Expr.Sum -> terms.any { it.hasRootOfSum }
        is Expr.Product -> factors.any { it.hasRootOfSum }
        is Expr.Function -> arguments.any { it.hasRootOfSum }
    }

internal val Expr.isInteger: Boolean get() = rational?.isInteger == true

internal val Expr.isKnownPositive: Boolean
    get() = when (this) {
        is Expr.Number -> value.signum > 0
        is Expr.Constant -> constant != MathConstant.I
        is Expr.Power -> base.isKnownPositive
        is Expr.Product -> factors.all { it.isKnownPositive }
        is Expr.Sum -> terms.all { it.isKnownPositive }
        is Expr.Symbol, is Expr.Function -> false
    }

internal fun Expr.rebuilt(): Expr = when (this) {
    is Expr.Number, is Expr.Constant, is Expr.Symbol -> this
    is Expr.Sum -> makeSum(terms.map { it.rebuilt() })
    is Expr.Product -> makeProduct(factors.map { it.rebuilt() })
    is Expr.Power -> base.rebuilt().raisedTo(exponent.rebuilt())
    is Expr.Function -> Expr.apply(function, arguments.map { it.rebuilt() })
}
