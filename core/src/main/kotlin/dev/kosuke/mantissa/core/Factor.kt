package dev.kosuke.mantissa.core

/** Factored forms, common-factor extraction, trigonometric reduction/simplification, and alternative expression forms. */
data class Factorization(
    var coefficient: Rational,
    var numerator: List<Factor>,
    var denominator: List<Factor>,
    var cancelled: BoolType,
    var combinesFractions: Boolean = false,
    var isCommonFactor: Boolean = false,
) {
    data class Factor(
        var base: Expr,
        var power: Int,
    )

    val expression: Expr
        get() {
            val factors = ArrayList<Expr>(1 + numerator.size + denominator.size)
            factors.add(Expr.Number(coefficient))
            for (factor in numerator) {
                factors.add(makePower(factor.base, Expr.integer(factor.power)))
            }
            for (factor in denominator) {
                factors.add(makePower(factor.base, Expr.integer(-factor.power)))
            }
            return makeProduct(factors)
        }

    val isTrivial: Boolean
        get() = !cancelled && denominator.isEmpty() && numerator.size <= 1 &&
            (numerator.firstOrNull()?.power ?: 1) == 1 &&
            (coefficient == Rational.ONE || numerator.isEmpty())

    val plainText: String
        get() = Typesetter.nodes(this).plainText

    val parserText: String
        get() = Typesetter.nodes(this).parserText
}

private typealias BoolType = Boolean

sealed class ExpressionForm {
    data class Expanded(val expr: Expr) : ExpressionForm()
    data class Factored(val factorization: Factorization) : ExpressionForm()
    data class Combined(val expr: Expr) : ExpressionForm()
}

object Factoring {
    const val WORK_BUDGET: Int = 100_000

    private data class RootFactor(
        val polynomial: RationalPolynomial,
        val expression: Expr,
        val order: Rational,
        var power: Int,
    )

    fun factor(polynomial: RationalPolynomial, variable: String): Pair<Rational, List<Factorization.Factor>> {
        if (polynomial.degree < 0) return Rational.ZERO to emptyList()
        if (polynomial.degree == 0) return polynomial[0] to emptyList()

        val x = Expr.Symbol(variable)
        var rest = RationalPolynomial(primitive(polynomial))
        val factors = ArrayList<RootFactor>()

        var zeros = 0
        while (rest.degree >= 1 && rest[0].isZero) {
            rest = RationalPolynomial(rest.coefficients.drop(1))
            zeros += 1
        }
        if (zeros > 0) {
            factors.add(RootFactor(RationalPolynomial(listOf(Rational.ZERO, Rational.ONE)), x, Rational.ZERO, zeros))
        }

        while (rest.degree >= 1) {
            val (roots, remaining) = rest.rationalRoots()
            if (roots.isEmpty()) break
            for (root in roots) {
                val a = root.numerator
                val b = root.denominator
                val line = RationalPolynomial(listOf(Rational(-a), Rational(b)))
                val expression = makeSum(listOf(makeProduct(listOf(Expr.Number(Rational(b)), x)), Expr.Number(Rational(-a))))
                val index = factors.indexOfFirst { it.polynomial == line }
                if (index >= 0) {
                    factors[index].power += 1
                } else {
                    factors.add(RootFactor(line, expression, root, 1))
                }
            }
            rest = remaining
        }

        factors.sortWith { a, b ->
            val aZero = a.order.isZero
            val bZero = b.order.isZero
            when {
                aZero != bZero -> if (aZero) -1 else 1
                a.order.magnitude != b.order.magnitude -> a.order.magnitude.compareTo(b.order.magnitude)
                else -> a.order.compareTo(b.order)
            }
        }

        val result = factors.mapTo(ArrayList()) { Factorization.Factor(base = it.expression, power = it.power) }
        var product = RationalPolynomial(listOf(Rational.ONE))
        for (factor in factors) {
            repeat(factor.power) {
                product = multiply(product, factor.polynomial)
            }
        }
        if (rest.degree >= 1) {
            for (piece in rest.factorsWithoutRoots()) {
                result.add(Factorization.Factor(base = expressionOf(piece, variable), power = 1))
                product = multiply(product, piece)
            }
        }
        return (polynomial.leading / product.leading) to result
    }

    internal fun compareFactors(a: MultiPolynomial, b: MultiPolynomial): Int {
        val degCmp = a.totalDegree.compareTo(b.totalDegree)
        if (degCmp != 0) return degCmp
        val countCmp = a.terms.size.compareTo(b.terms.size)
        if (countCmp != 0) return countCmp
        val aCoeffs = a.sortedTerms.map { it.second.numerator.toString().toDoubleOrNull() ?: 0.0 }
        val bCoeffs = b.sortedTerms.map { it.second.numerator.toString().toDoubleOrNull() ?: 0.0 }
        val coeffCmp = lexicographicallyCompareDoubleLists(aCoeffs, bCoeffs)
        if (coeffCmp != 0) return coeffCmp
        val aLead = a.leadingMonomial ?: emptyList()
        val bLead = b.leadingMonomial ?: emptyList()
        return lexicographicallyCompareIntLists(bLead, aLead)
    }

    fun reads(a: MultiPolynomial, before: MultiPolynomial): Boolean =
        compareFactors(a, before) < 0

    private fun primitive(polynomial: RationalPolynomial): List<Rational> {
        var integers = polynomial.primitiveIntegerCoefficients
        if (integers.lastOrNull()?.isNegative == true) {
            integers = integers.map { -it }
        }
        return integers.map { Rational(it) }
    }

    private fun expressionOf(polynomial: RationalPolynomial, variable: String): Expr =
        makeSum(
            polynomial.coefficients.mapIndexed { power, coefficient ->
                makeProduct(listOf(Expr.Number(coefficient), makePower(Expr.Symbol(variable), Expr.integer(power))))
            },
        )

    private fun multiply(a: RationalPolynomial, b: RationalPolynomial): RationalPolynomial =
        RationalPolynomial.product(a, b)
}

fun Expr.factorization(): Factorization? {
    if (nodeCount > 400 || freeSymbols.isEmpty()) return null
    val result = if (freeSymbols.size > 1) severalUnknownsFactorization() else singleUnknownFactorization()
    if (result == null) return null
    if (this is Expr.Sum && terms.any { it.hasNegativePower }) {
        result.combinesFractions = true
    }
    return result
}

private val Expr.hasNegativePower: Boolean
    get() = collectAll { part ->
        part is Expr.Power && part.exponent.rational?.isNegative == true
    }.isNotEmpty()

private fun Expr.singleUnknownFactorization(): Factorization? {
    val variable = freeSymbols.firstOrNull() ?: return null
    val (numerator, denominators) = together(variable) ?: return null
    val top = numerator.polynomial(variable)?.rationalCoefficients ?: return null
    if (top.isEmpty()) return null
    var bottom: Expr = Expr.ONE
    for ((base, power) in denominators) {
        bottom *= makePower(base, Expr.integer(power))
    }
    val bottomCoefficients = bottom.expanded().polynomial(variable)?.rationalCoefficients ?: return null
    if (bottomCoefficients.isEmpty()) return null

    val (upperCoefficient, upperRaw) = Factoring.factor(RationalPolynomial(top), variable)
    val (lowerCoefficient, lowerRaw) = Factoring.factor(RationalPolynomial(bottomCoefficients), variable)
    val upper = upperRaw.map { it.copy() }.toMutableList()
    val lower = lowerRaw.map { it.copy() }.toMutableList()

    var cancelled = false
    for (index in upper.indices) {
        val other = lower.indexOfFirst { it.base == upper[index].base }
        if (other < 0) continue
        val common = minOf(upper[index].power, lower[other].power)
        upper[index].power -= common
        lower[other].power -= common
        if (common > 0) cancelled = true
    }
    upper.removeAll { it.power == 0 }
    lower.removeAll { it.power == 0 }
    return Factorization(
        coefficient = upperCoefficient / lowerCoefficient,
        numerator = upper,
        denominator = lower,
        cancelled = cancelled,
    )
}

private fun Expr.severalUnknownsFactorization(): Factorization? {
    val names = freeSymbols.sorted()
    if (names.size > 4) return null
    val (numerator, denominators) = together(freeSymbols) ?: return null
    var bottom: Expr = Expr.ONE
    for ((base, power) in denominators) {
        bottom *= makePower(base, Expr.integer(power))
    }
    val ring = PolynomialRing(names = names, budget = Factoring.WORK_BUDGET)
    val top = MultiPolynomial(numerator, ring) ?: return null
    if (top.isZero || top.terms.size > 80) return null
    val low = MultiPolynomial(bottom, ring) ?: return null
    if (low.isZero || low.terms.size > 80) return null

    val (upperCoefficient, upper) = top.factored()
    val (lowerCoefficient, lower) = low.factored()
    if (ring.isExhausted) return null
    val numeratorFactors = upper.map { it.copy() }.toMutableList()
    val denominatorFactors = lower.map { it.copy() }.toMutableList()
    var cancelled = false
    for (index in numeratorFactors.indices) {
        val other = denominatorFactors.indexOfFirst { it.base == numeratorFactors[index].base }
        if (other < 0) continue
        val common = minOf(numeratorFactors[index].power, denominatorFactors[other].power)
        numeratorFactors[index].power -= common
        denominatorFactors[other].power -= common
        if (common > 0) cancelled = true
    }

    fun toFactors(list: List<MultiPolynomialFactorPower>): List<Factorization.Factor> =
        list.filter { it.power > 0 }
            .sortedWith { a, b -> Factoring.compareFactors(a.base, b.base) }
            .map { Factorization.Factor(base = it.base.expression, power = it.power) }

    val result = Factorization(
        coefficient = upperCoefficient / lowerCoefficient,
        numerator = toFactors(numeratorFactors),
        denominator = toFactors(denominatorFactors),
        cancelled = cancelled,
    )
    if (result.coefficient == Rational(-1) && result.numerator.size == 1 && result.numerator[0].power == 1) {
        val flipped = numeratorFactors.firstOrNull { it.power > 0 }?.base
        if (flipped != null && flipped.terms.size == 2 && flipped.terms.values.any { it.isNegative }) {
            result.coefficient = Rational.ONE
            result.numerator = listOf(Factorization.Factor(base = (-flipped).expression, power = 1))
        }
    }
    return result
}

fun Expr.commonFactorization(): Factorization? {
    if (this !is Expr.Sum || terms.size < 2) return null

    data class BaseExp(val base: Expr, var exponent: Rational)
    data class Part(val coefficient: Rational, val factors: List<BaseExp>)

    fun split(term: Expr): Part {
        var coefficient = Rational.ONE
        val factors = ArrayList<BaseExp>()
        fun add(base: Expr, exponent: Rational) {
            val index = factors.indexOfFirst { it.base == base }
            if (index >= 0) {
                factors[index].exponent += exponent
            } else {
                factors.add(BaseExp(base, exponent))
            }
        }
        val list = if (term is Expr.Product) term.factors else listOf(term)
        for (factor in list) {
            when (factor) {
                is Expr.Number -> coefficient *= factor.value
                is Expr.Power -> {
                    val n = factor.exponent.rational
                    if (n != null) add(factor.base, n) else add(factor, Rational.ONE)
                }
                else -> add(factor, Rational.ONE)
            }
        }
        return Part(coefficient, factors)
    }

    val parts = terms.map(::split)

    var numeratorGCD = BigInt.ZERO
    var denominatorLCM = BigInt.ONE
    for (part in parts) {
        numeratorGCD = BigInt.gcd(numeratorGCD, part.coefficient.numerator.magnitude)
        denominatorLCM = denominatorLCM / BigInt.gcd(denominatorLCM, part.coefficient.denominator) * part.coefficient.denominator
    }
    if (numeratorGCD.isZero) return null
    var content = Rational(numeratorGCD, denominatorLCM)
    if (parts.all { it.coefficient.isNegative }) content = -content

    val common = ArrayList<BaseExp>()
    for ((base, _) in parts[0].factors) {
        var least: Rational? = null
        var presentInAll = true
        for (part in parts) {
            val exponent = part.factors.firstOrNull { it.base == base }?.exponent
            if (exponent == null || exponent.signum <= 0) {
                presentInAll = false
                break
            }
            least = least?.let { minOf(it, exponent) } ?: exponent
        }
        if (presentInAll && least != null) {
            common.add(BaseExp(base, least))
        }
    }
    if (common.isEmpty() && (content == Rational.ONE || content == Rational(-1))) return null

    val rest = ArrayList<Expr>(parts.size)
    for (part in parts) {
        val factors = ArrayList<Expr>()
        factors.add(Expr.Number(part.coefficient / content))
        for ((base, exponent) in part.factors) {
            val taken = common.firstOrNull { it.base == base }?.exponent ?: Rational.ZERO
            if (exponent != taken) {
                factors.add(makePower(base, Expr.Number(exponent - taken)))
            }
        }
        rest.add(makeProduct(factors))
    }
    val numerator = ArrayList<Factorization.Factor>(common.size + 1)
    for ((base, exponent) in common) {
        numerator.add(Factorization.Factor(base = makePower(base, Expr.Number(exponent)), power = 1))
    }
    numerator.add(Factorization.Factor(base = makeSum(rest), power = 1))
    return Factorization(
        coefficient = content,
        numerator = numerator,
        denominator = emptyList(),
        cancelled = false,
        isCommonFactor = true,
    )
}

fun Expr.combinedOverAllDenominators(): Expr? {
    if (this !is Expr.Sum) return null
    val (numerator, denominators) = together(freeSymbols) ?: return null
    if (denominators.isEmpty()) return null
    val factors = ArrayList<Expr>(1 + denominators.size)
    factors.add(numerator)
    for ((base, power) in denominators) {
        factors.add(makePower(base, Expr.integer(-power)))
    }
    val combined = makeProduct(factors)
    return if (combined.nodeCount <= nodeCount + 4) combined else null
}

fun Expr.otherForms(): List<ExpressionForm> {
    if (freeSymbols.isEmpty() || nodeCount > 200) return emptyList()
    val forms = ArrayList<ExpressionForm>()
    val shown = parserText

    val hasDenominator = hasNegativePower
    val expanded = expanded().trigonometricallyTidied()
    if (!hasDenominator && expanded != this && expanded.nodeCount <= 400) {
        forms.add(ExpressionForm.Expanded(expanded))
    }

    val fact = factorization()
    if (fact != null && !fact.isTrivial && fact.parserText != shown) {
        forms.add(ExpressionForm.Factored(fact))
    } else {
        val comb = if (freeSymbols.size > 1) combinedOverAllDenominators() else null
        if (comb != null && comb != this && comb.parserText != shown) {
            forms.add(ExpressionForm.Combined(comb))
        } else {
            val common = commonFactorization()
            if (common != null && common.parserText != shown) {
                forms.add(ExpressionForm.Factored(common))
            }
        }
    }
    return forms
}

fun Expr.trigonometricallyReduced(): Expr? {
    if (nodeCount > 150) return null
    fun isTrigonometric(part: Expr): Boolean =
        part is Expr.Function &&
            (part.function == MathFunction.Sin || part.function == MathFunction.Cos || part.function == MathFunction.Tan)

    var angle: Expr? = null
    for (part in collectAll(::isTrigonometric)) {
        if (part !is Expr.Function) continue
        val arg = part.arguments[0]
        if (angle != null && angle != arg) return null
        if (arg.collectAll(::isTrigonometric).isNotEmpty()) return null
        angle = arg
    }
    val targetAngle = angle ?: return null

    val sine = Expr.Symbol("s#")
    val cosine = Expr.Symbol("c#")
    val rewritten = replacing { part ->
        if (part is Expr.Function && part.arguments[0] == targetAngle) {
            when (part.function) {
                MathFunction.Sin -> sine
                MathFunction.Cos -> cosine
                MathFunction.Tan -> makeProduct(listOf(sine, makePower(cosine, Expr.MINUS_ONE)))
                else -> null
            }
        } else {
            null
        }
    } ?: return null

    val names = (rewritten.freeSymbols + setOf("s#", "c#")).sorted()
    if (names.size > 4) return null
    val sineIndex = names.indexOf("s#")
    val cosineIndex = names.indexOf("c#")
    if (sineIndex < 0 || cosineIndex < 0) return null
    val (numerator, denominators) = rewritten.together(names.toSet()) ?: return null
    var bottom: Expr = Expr.ONE
    for ((base, power) in denominators) {
        bottom *= makePower(base, Expr.integer(power))
    }

    var best: Expr? = null
    for ((eliminated, kept) in listOf(sineIndex to cosineIndex, cosineIndex to sineIndex)) {
        val ring = PolynomialRing(names = names, budget = 30_000)
        val top = MultiPolynomial(numerator, ring) ?: return null
        val low = MultiPolynomial(bottom, ring) ?: return null
        if (low.isZero) return null
        val one = top.one
        val square = one - MultiPolynomial.variable(kept, ring).power(2)
        var reducedTop = top.replacingSquares(eliminated, square)
        var reducedLow = low.replacingSquares(eliminated, square)
        if (reducedLow.isZero) continue
        val common = MultiPolynomial.gcd(reducedTop, reducedLow)
        if (!common.isConstant) {
            val newTop = reducedTop.dividedExactly(common)
            val newLow = reducedLow.dividedExactly(common)
            if (newTop != null && newLow != null) {
                reducedTop = newTop
                reducedLow = newLow
            }
        }
        if (ring.isExhausted) continue

        val (topPart, topContent) = reducedTop.normalizedWithContent
        val (lowPart, lowContent) = reducedLow.normalizedWithContent
        val factors = ArrayList<Expr>(3)
        factors.add(Expr.Number(topContent / lowContent))
        factors.add(topPart.expression)
        if (!lowPart.isConstant) {
            factors.add(makePower(lowPart.expression, Expr.MINUS_ONE))
        }
        val result = makeProduct(factors)
        val restored = result.replacing { part ->
            when (part) {
                sine -> Expr.Function(MathFunction.Sin, listOf(targetAngle))
                cosine -> Expr.Function(MathFunction.Cos, listOf(targetAngle))
                else -> null
            }
        } ?: continue
        if (best == null || restored.nodeCount < best.nodeCount) {
            best = restored
        }
    }
    val chosen = best ?: return null
    if (chosen == this || chosen.nodeCount >= nodeCount) return null
    return chosen
}

fun Expr.trigonometricallySimplified(): Expr? {
    if (freeSymbols.isEmpty() && nodeCount <= 1) return null
    val result = simplifiedTrigonometry()
    return if (result != this && result.nodeCount <= nodeCount) result else null
}

private fun Expr.simplifiedTrigonometry(): Expr = when (this) {
    is Expr.Number, is Expr.Constant, is Expr.Symbol -> this
    is Expr.Sum -> simplifiedTrigonometrySum(terms.map { it.simplifiedTrigonometry() })
    is Expr.Product ->
        simplifiedTrigonometrySum(listOf(makeProduct(factors.map { it.simplifiedTrigonometry() })))
    is Expr.Power ->
        makePower(base.simplifiedTrigonometry(), exponent.simplifiedTrigonometry())
    is Expr.Function -> {
        try {
            Expr.apply(function, arguments.map { it.simplifiedTrigonometry() })
        } catch (_: MathException) {
            this
        }
    }
}

private data class SquareKey(
    val rest: Expr,
    val angle: Expr,
)

private fun simplifiedTrigonometrySum(terms: List<Expr>): Expr {
    val plain = LinkedHashMap<Expr, Rational>()
    val sines = LinkedHashMap<SquareKey, Rational>()
    val cosines = LinkedHashMap<SquareKey, Rational>()
    val extra = ArrayList<Expr>()
    var changed = false

    for (term in terms) {
        var (coefficient, body) = term.splitCoefficient()
        if (term is Expr.Number) {
            coefficient = term.value
            body = Expr.ONE
        }
        val factors = if (body is Expr.Product) body.factors else listOf(body)

        val sc = sineAndCosine(factors)
        val half = halved(coefficient)
        if (sc != null && half != null) {
            val (angle, remaining) = sc
            val doubleSin = try {
                Expr.apply(MathFunction.Sin, listOf(makeProduct(listOf(Expr.integer(2), angle))))
            } catch (_: MathException) {
                null
            }
            if (doubleSin != null) {
                extra.add(makeProduct(listOf(Expr.Number(half), makeProduct(remaining), doubleSin)))
                changed = true
                continue
            }
        }

        val sq = squareInFactors(factors)
        if (sq != null) {
            val (isSine, angle, remaining) = sq
            val key = SquareKey(rest = makeProduct(remaining), angle = angle)
            if (isSine) {
                sines[key] = (sines[key] ?: Rational.ZERO) + coefficient
            } else {
                cosines[key] = (cosines[key] ?: Rational.ZERO) + coefficient
            }
        } else {
            plain[body] = (plain[body] ?: Rational.ZERO) + coefficient
        }
    }

    val allKeys = LinkedHashSet<SquareKey>()
    allKeys.addAll(sines.keys)
    allKeys.addAll(cosines.keys)
    for (key in allKeys) {
        var s = sines[key] ?: Rational.ZERO
        var c = cosines[key] ?: Rational.ZERO
        var p = plain[key.rest] ?: Rational.ZERO
        fun doubleCos(): Expr? = try {
            Expr.apply(MathFunction.Cos, listOf(makeProduct(listOf(Expr.integer(2), key.angle))))
        } catch (_: MathException) {
            null
        }

        if (!s.isZero && s == c) {
            p += s
            s = Rational.ZERO
            c = Rational.ZERO
            changed = true
        } else if (!s.isZero && s == -c) {
            val cos2 = doubleCos()
            if (cos2 != null) {
                extra.add(makeProduct(listOf(Expr.Number(c), key.rest, cos2)))
                s = Rational.ZERO
                c = Rational.ZERO
                changed = true
            }
        } else if (!s.isZero && !p.isZero && s == -p * Rational(2)) {
            val cos2 = doubleCos()
            if (cos2 != null) {
                extra.add(makeProduct(listOf(Expr.Number(p), key.rest, cos2)))
                s = Rational.ZERO
                p = Rational.ZERO
                changed = true
            }
        } else if (!c.isZero && !p.isZero && c == -p * Rational(2)) {
            val cos2 = doubleCos()
            if (cos2 != null) {
                extra.add(makeProduct(listOf(Expr.Number(-p), key.rest, cos2)))
                c = Rational.ZERO
                p = Rational.ZERO
                changed = true
            }
        } else if (!s.isZero && !p.isZero && s == -p) {
            c += p
            s = Rational.ZERO
            p = Rational.ZERO
            changed = true
        } else if (!c.isZero && !p.isZero && c == -p) {
            s += p
            c = Rational.ZERO
            p = Rational.ZERO
            changed = true
        }
        sines[key] = s
        cosines[key] = c
        plain[key.rest] = p
    }
    if (!changed) return makeSum(terms)

    val rebuilt = ArrayList<Expr>(extra)
    for ((rest, coefficient) in plain) {
        if (!coefficient.isZero) {
            rebuilt.add(makeProduct(listOf(Expr.Number(coefficient), rest)))
        }
    }
    for ((key, coefficient) in sines) {
        if (!coefficient.isZero) {
            val square = makePower(Expr.Function(MathFunction.Sin, listOf(key.angle)), Expr.integer(2))
            rebuilt.add(makeProduct(listOf(Expr.Number(coefficient), key.rest, square)))
        }
    }
    for ((key, coefficient) in cosines) {
        if (!coefficient.isZero) {
            val square = makePower(Expr.Function(MathFunction.Cos, listOf(key.angle)), Expr.integer(2))
            rebuilt.add(makeProduct(listOf(Expr.Number(coefficient), key.rest, square)))
        }
    }
    return makeSum(rebuilt)
}

private fun halved(coefficient: Rational): Rational? {
    if (!coefficient.isInteger || !coefficient.numerator.isEven || coefficient.isZero) return null
    return coefficient / Rational(2)
}

private fun squareInFactors(factors: List<Expr>): Triple<Boolean, Expr, List<Expr>>? {
    for ((index, factor) in factors.withIndex()) {
        if (factor is Expr.Power && factor.exponent == Expr.integer(2) && factor.base is Expr.Function) {
            val fn = factor.base
            if (fn.function == MathFunction.Sin || fn.function == MathFunction.Cos) {
                val remaining = factors.toMutableList()
                remaining.removeAt(index)
                return Triple(fn.function == MathFunction.Sin, fn.arguments[0], remaining)
            }
        }
    }
    return null
}

private fun sineAndCosine(factors: List<Expr>): Pair<Expr, List<Expr>>? {
    for ((sineIndex, factor) in factors.withIndex()) {
        if (factor is Expr.Function && factor.function == MathFunction.Sin) {
            val cosineIndex = factors.indexOf(Expr.Function(MathFunction.Cos, factor.arguments))
            if (cosineIndex >= 0) {
                val remaining = factors.toMutableList()
                remaining.removeAt(maxOf(sineIndex, cosineIndex))
                remaining.removeAt(minOf(sineIndex, cosineIndex))
                return factor.arguments[0] to remaining
            }
        }
    }
    return null
}

fun Expr.trigonometricallyTidied(): Expr {
    var current = this
    repeat(3) {
        var changed = false
        current.trigonometricallyReduced()?.let {
            current = it
            changed = true
        }
        current.trigonometricallySimplified()?.let {
            current = it
            changed = true
        }
        if (!changed) return current
    }
    return current
}

fun MultiPolynomial.replacingSquares(index: Int, replacement: MultiPolynomial): MultiPolynomial {
    var result = zero
    val powers = HashMap<Int, MultiPolynomial>()
    for ((monomial, coefficient) in terms) {
        val rest = monomial.toMutableList()
        val exponent = rest[index]
        rest[index] = exponent % 2
        val pairs = exponent / 2
        var term = MultiPolynomial(ring, mapOf(rest.toList() to coefficient))
        if (pairs > 0) {
            val pow = powers.getOrPut(pairs) { replacement.power(pairs) }
            term *= pow
        }
        result += term
    }
    return result
}

val Expr.plainText: String
    get() = Typesetter.nodes(this).plainText

val Expr.parserText: String
    get() = Typesetter.nodes(this).parserText

// MARK: Typesetter and MathNode text rendering

internal sealed class MathNode {
    data class Symbol(val text: String) : MathNode()
    data class Fraction(val numerator: List<MathNode>, val denominator: List<MathNode>) : MathNode()
    data class Radical(val index: List<MathNode>?, val radicand: List<MathNode>) : MathNode()
    data class Superscript(val content: List<MathNode>) : MathNode()
    data class Group(val content: List<MathNode>) : MathNode()
    data class Function(val name: String, val argument: List<MathNode>) : MathNode()
    data class Absolute(val content: List<MathNode>) : MathNode()
    data class Logarithm(val base: List<MathNode>, val argument: List<MathNode>) : MathNode()

    val symbolCharacter: Char?
        get() = (this as? Symbol)?.text?.firstOrNull()
}

internal object Typesetter {
    private object Level {
        const val SUM = 1
        const val PRODUCT = 2
        const val FACTOR = 3
        const val POWER = 4
        const val ATOM = 5
    }

    private data class Piece(
        val nodes: List<MathNode>,
        val level: Int,
    ) {
        fun wrapped(minimum: Int): List<MathNode> =
            if (level < minimum) listOf(MathNode.Group(nodes)) else nodes
    }

    fun nodes(expression: Expr): List<MathNode> = typeset(expression).nodes

    fun nodes(factorization: Factorization): List<MathNode> {
        fun product(factors: List<Factorization.Factor>, leading: BigInt?, signed: Boolean = false): List<MathNode> {
            val nodes = ArrayList<MathNode>()
            if (leading != null && (!leading.isOne || factors.isEmpty())) {
                nodes.addAll(digits(leading))
            }
            for (factor in factors) {
                val alone = factors.size == 1 && factor.power == 1 && (leading?.isOne != false) && !signed
                val minimum = if (factor.power > 1) Level.ATOM else Level.FACTOR
                val piece = ArrayList<MathNode>()
                if (alone) {
                    piece.addAll(typeset(factor.base).nodes)
                } else {
                    piece.addAll(typeset(factor.base).wrapped(minimum))
                }
                if (factor.power > 1) {
                    piece.add(MathNode.Superscript(digits(BigInt(factor.power))))
                }
                nodes.addAll(piece)
            }
            return nodes
        }

        val coefficient = factorization.coefficient
        val sign = if (coefficient.isNegative) listOf(MathNode.Symbol("−")) else emptyList()
        if (factorization.denominator.isEmpty() && coefficient.denominator.isOne) {
            return sign + product(factorization.numerator, leading = coefficient.numerator.magnitude, signed = sign.isNotEmpty())
        }
        val top = product(factorization.numerator, leading = coefficient.numerator.magnitude)
        val bottom = product(factorization.denominator, leading = coefficient.denominator)
        return sign + listOf(MathNode.Fraction(numerator = top, denominator = bottom))
    }

    private fun digits(value: BigInt): List<MathNode> =
        value.magnitude.toString().map { MathNode.Symbol(it.toString()) }

    private fun typeset(expression: Expr): Piece = when (expression) {
        is Expr.Number -> number(expression.value)
        is Expr.Constant -> Piece(nodes = listOf(MathNode.Symbol(expression.constant.symbol)), level = Level.ATOM)
        is Expr.Symbol -> Piece(nodes = listOf(MathNode.Symbol(expression.name)), level = Level.ATOM)
        is Expr.Sum -> sum(expression.terms)
        is Expr.Product -> fraction(expression.factors)
        is Expr.Power -> {
            if (expression.exponent.rational?.isNegative == true) {
                fraction(listOf(expression))
            } else {
                power(expression.base, expression.exponent)
            }
        }
        is Expr.Function -> call(expression.function, expression.arguments)
    }

    private fun number(value: Rational): Piece {
        val sign = if (value.isNegative) listOf(MathNode.Symbol("−")) else emptyList()
        if (value.isInteger) {
            return Piece(nodes = sign + digits(value.numerator), level = if (value.isNegative) Level.SUM else Level.ATOM)
        }
        val stacked = MathNode.Fraction(numerator = digits(value.numerator), denominator = digits(value.denominator))
        return Piece(nodes = sign + listOf(stacked), level = if (value.isNegative) Level.SUM else Level.PRODUCT)
    }

    private fun sum(terms: List<Expr>): Piece {
        Presentation.commonDenominator(terms)?.let { (denominator, numerator) ->
            val stacked = MathNode.Fraction(numerator = typeset(numerator).nodes, denominator = digits(denominator))
            return Piece(nodes = listOf(stacked), level = Level.PRODUCT)
        }
        val nodes = ArrayList<MathNode>()
        for ((index, term) in Presentation.displayOrder(terms).withIndex()) {
            val (negative, magnitude) = Presentation.splitSign(term)
            val body = typeset(magnitude).wrapped(Level.PRODUCT)
            if (index == 0) {
                if (negative) nodes.add(MathNode.Symbol("−"))
                nodes.addAll(body)
            } else {
                nodes.add(MathNode.Symbol(if (negative) "−" else "+"))
                nodes.addAll(body)
            }
        }
        return Piece(nodes = nodes, level = Level.SUM)
    }

    private fun fraction(factors: List<Expr>): Piece {
        var coefficient = Rational.ONE
        var numerator = ArrayList<Expr>()
        val denominator = ArrayList<Expr>()
        for (factor in factors) {
            when (factor) {
                is Expr.Number -> coefficient *= factor.value
                is Expr.Power -> {
                    val number = factor.exponent.rational
                    if (number != null && number.isNegative) {
                        denominator.add(
                            if (number == Rational(-1)) factor.base else Expr.Power(factor.base, Expr.Number(-number)),
                        )
                    } else {
                        numerator.add(factor)
                    }
                }
                else -> numerator.add(factor)
            }
        }

        if (denominator.isNotEmpty() && numerator.size == 1 && coefficient.numerator.magnitude.isOne) {
            val only = numerator[0]
            if (only is Expr.Sum && only.terms.none { it.hasRoot }) {
                val terms = only.terms
                val flipped = terms.map { makeProduct(listOf(Expr.MINUS_ONE, it)) }
                val keptNegatives = terms.count { Presentation.splitSign(it).first }
                val flippedNegatives = flipped.count { Presentation.splitSign(it).first }
                if (flippedNegatives < keptNegatives || (flippedNegatives == keptNegatives && coefficient.isNegative)) {
                    numerator = arrayListOf(makeSum(flipped))
                    coefficient = -coefficient
                }
            }
        }

        val sign = if (coefficient.isNegative) listOf(MathNode.Symbol("−")) else emptyList()
        val level = if (coefficient.isNegative) Level.SUM else Level.PRODUCT
        val isFraction = !(denominator.isEmpty() && coefficient.denominator.isOne)
        val top = if (isFraction && numerator.size == 1 && coefficient.numerator.magnitude.isOne) {
            typeset(numerator[0]).nodes
        } else {
            join(numerator, leading = coefficient.numerator.magnitude)
        }
        if (!isFraction) return Piece(nodes = sign + top, level = level)

        val hasNumericSum = denominator.any { it is Expr.Sum && it.freeSymbols.isEmpty() }
        if (denominator.size >= 2 && hasNumericSum) {
            var chain = top
            if (!coefficient.denominator.isOne) {
                chain = listOf(MathNode.Fraction(numerator = chain, denominator = digits(coefficient.denominator)))
            }
            for (factor in denominator) {
                chain = listOf(MathNode.Fraction(numerator = chain, denominator = typeset(factor).nodes))
            }
            return Piece(nodes = sign + chain, level = level)
        }
        val bottom = if (denominator.size == 1 && coefficient.denominator.isOne) {
            typeset(denominator[0]).nodes
        } else {
            join(denominator, leading = coefficient.denominator)
        }
        return Piece(nodes = sign + listOf(MathNode.Fraction(numerator = top, denominator = bottom)), level = level)
    }

    private fun join(factors: List<Expr>, leading: BigInt): List<MathNode> {
        val pieces = ArrayList<List<MathNode>>()
        if (!leading.isOne || factors.isEmpty()) {
            pieces.add(digits(leading))
        }

        var radicand = BigInt.ONE
        var hasRadical = false
        val others = ArrayList<Expr>()
        for (factor in factors) {
            if (factor is Expr.Power &&
                factor.base is Expr.Number &&
                factor.base.value.isInteger &&
                factor.base.value.signum > 0 &&
                factor.exponent == Expr.fraction(1, 2)
            ) {
                radicand *= factor.base.value.numerator
                hasRadical = true
            } else {
                others.add(factor)
            }
        }
        for (factor in displayOrder(others)) {
            if (factor != Expr.I) {
                pieces.add(typeset(factor).wrapped(Level.FACTOR))
            }
        }
        if (hasRadical) {
            pieces.add(listOf(MathNode.Radical(index = null, radicand = digits(radicand))))
        }
        if (others.contains(Expr.I)) {
            pieces.add(listOf(MathNode.Symbol("i")))
        }

        val nodes = ArrayList<MathNode>(pieces[0])
        for (i in 1 until pieces.size) {
            val piece = pieces[i]
            val first = piece.firstOrNull()?.symbolCharacter
            if (first != null && first.isDigit()) {
                nodes.add(MathNode.Symbol("×"))
            }
            nodes.addAll(piece)
        }
        return nodes
    }

    private fun displayOrder(factors: List<Expr>): List<Expr> {
        fun rank(factor: Expr): Int = when (factor) {
            is Expr.Number, is Expr.Constant -> 0
            is Expr.Symbol -> 1
            is Expr.Power -> when (factor.base) {
                is Expr.Symbol -> 1
                is Expr.Sum -> 2
                else -> 3
            }
            is Expr.Sum, is Expr.Product -> 2
            is Expr.Function -> {
                if (factor.function == MathFunction.Abs) {
                    if (factor.arguments[0] is Expr.Symbol) 1 else 2
                } else {
                    4
                }
            }
        }

        fun name(factor: Expr): String = when (factor) {
            is Expr.Symbol -> factor.name
            is Expr.Power -> (factor.base as? Expr.Symbol)?.name ?: ""
            is Expr.Function -> {
                if (factor.function == MathFunction.Abs) {
                    (factor.arguments[0] as? Expr.Symbol)?.name ?: ""
                } else {
                    ""
                }
            }
            else -> ""
        }

        return factors.withIndex().sortedWith(
            compareBy<IndexedValue<Expr>> { rank(it.value) }
                .thenBy { name(it.value) }
                .thenBy { it.index },
        ).map { it.value }
    }

    private fun power(base: Expr, exponent: Expr): Piece {
        if (exponent == Expr.fraction(1, 2)) {
            return Piece(nodes = listOf(MathNode.Radical(index = null, radicand = typeset(base).nodes)), level = Level.ATOM)
        }
        val baseNodes = typeset(base).wrapped(Level.ATOM)
        return Piece(nodes = baseNodes + listOf(MathNode.Superscript(typeset(exponent).nodes)), level = Level.POWER)
    }

    private fun call(function: MathFunction, arguments: List<Expr>): Piece = when {
        function == MathFunction.Factorial ->
            Piece(nodes = typeset(arguments[0]).wrapped(Level.ATOM) + listOf(MathNode.Symbol("!")), level = Level.ATOM)
        function == MathFunction.Abs ->
            Piece(nodes = listOf(MathNode.Absolute(typeset(arguments[0]).nodes)), level = Level.ATOM)
        function == MathFunction.Log && arguments[1] != Expr.integer(10) ->
            Piece(
                nodes = listOf(MathNode.Logarithm(base = typeset(arguments[1]).nodes, argument = typeset(arguments[0]).nodes)),
                level = Level.ATOM,
            )
        function == MathFunction.Log ->
            Piece(nodes = listOf(MathNode.Function(name = "log", argument = typeset(arguments[0]).nodes)), level = Level.ATOM)
        else -> {
            val list = ArrayList<MathNode>()
            for ((index, argument) in arguments.withIndex()) {
                if (index > 0) list.add(MathNode.Symbol(","))
                list.addAll(typeset(argument).nodes)
            }
            Piece(nodes = listOf(MathNode.Function(name = function.rawName, argument = list)), level = Level.ATOM)
        }
    }
}

private val spacedSymbols: Set<String> = setOf("+", "−", "×", "÷", "=", "<", ">", "≤", "≥", "≠")

private fun endsWithTightOperand(node: MathNode): Boolean = when (node) {
    is MathNode.Superscript -> true
    is MathNode.Radical -> node.index == null
    else -> false
}

private fun startsOperand(node: MathNode): Boolean = when (node) {
    is MathNode.Symbol -> {
        val first = node.text.firstOrNull() ?: return false
        first.isLetter() || first.isDigit() || first == '∞'
    }
    is MathNode.Superscript -> false
    else -> true
}

private fun List<MathNode>.precedesOperand(index: Int): Boolean {
    var before = index - 1
    while (before >= 0 && (this[before] as? MathNode.Symbol)?.text == " ") {
        before -= 1
    }
    if (before < 0) return true
    val previous = (this[before] as? MathNode.Symbol)?.text ?: return false
    return previous in spacedSymbols || previous == "," || previous == "(" || previous == "["
}

internal val List<MathNode>.plainText: String
    get() {
        val sb = StringBuilder()
        for ((index, node) in withIndex()) {
            if (index > 0 && endsWithTightOperand(this[index - 1]) && startsOperand(node)) {
                sb.append("·")
            }
            when (node) {
                is MathNode.Symbol -> {
                    val symbol = node.text
                    if (symbol in spacedSymbols) {
                        val isSign = (symbol == "−" || symbol == "+") && precedesOperand(index)
                        if (isSign) {
                            sb.append(symbol)
                        } else {
                            sb.append(" ").append(symbol).append(" ")
                        }
                    } else if (symbol == ",") {
                        sb.append(", ")
                    } else {
                        sb.append(symbol)
                    }
                }
                else -> sb.append(node.plainText)
            }
        }
        var text = sb.toString()
        while (text.contains("  ")) {
            text = text.replace("  ", " ")
        }
        return text.trim(' ')
    }

private val String.isAtomic: Boolean
    get() {
        if (isEmpty()) return true
        if (all { it.isDigit() || it == '.' }) return true
        if (length == 1) return true
        if (startsWith("√")) return substring(1).isAtomic
        val lastChar = lastOrNull() ?: return false
        if (lastChar != ')' && lastChar != '|') return false
        var depth = 0
        var opening: Int? = null
        for (index in indices) {
            if (this[index] == '(') {
                if (depth == 0) opening = index
                depth += 1
            } else if (this[index] == ')') {
                depth -= 1
                if (depth == 0 && index != lastIndex) return false
            }
        }
        if (lastChar == '|') {
            return first() == '|' && substring(1, lastIndex).all { it != '|' }
        }
        val openIdx = opening ?: return false
        if (openIdx == 0) return true
        var name = substring(0, openIdx)
        if (name.startsWith("log") && name.length > 3) name = "log"
        return FunctionName.entries.any { it.rawName == name }
    }

private val String.isSingleTerm: Boolean
    get() {
        if (isEmpty()) return true
        if (startsWith("−") || startsWith("-")) return false
        var depth = 0
        for (character in this) {
            when (character) {
                '(' -> depth += 1
                ')' -> depth -= 1
                ' ', '+', '−', '-', '×', '÷', '/', '=', '<', '>', '≤', '≥', '≠', ',' -> {
                    if (depth == 0) return false
                }
            }
        }
        return true
    }

internal val MathNode.plainText: String
    get() {
        fun bracketed(nodes: List<MathNode>, strict: Boolean = true): String {
            val text = nodes.plainText
            return if (if (strict) text.isAtomic else text.isSingleTerm) text else "($text)"
        }
        return when (this) {
            is MathNode.Symbol -> text
            is MathNode.Fraction -> bracketed(numerator, strict = false) + "/" + bracketed(denominator)
            is MathNode.Radical -> {
                if (index == null) {
                    "√" + bracketed(radicand)
                } else {
                    "root(${radicand.plainText}, ${index.plainText})"
                }
            }
            is MathNode.Superscript -> "^" + bracketed(content)
            is MathNode.Group -> "(${content.plainText})"
            is MathNode.Function -> "$name(${argument.plainText})"
            is MathNode.Absolute -> {
                val inner = content.plainText
                if (inner.contains("|")) "abs($inner)" else "|$inner|"
            }
            is MathNode.Logarithm -> {
                val subscripts = mapOf(
                    '0' to '₀', '1' to '₁', '2' to '₂', '3' to '₃', '4' to '₄',
                    '5' to '₅', '6' to '₆', '7' to '₇', '8' to '₈', '9' to '₉',
                )
                val digits = base.plainText
                val written = if (digits.isNotEmpty() && digits.all { it.isDigit() && subscripts.containsKey(it) }) {
                    digits.map { subscripts[it]!! }.joinToString("")
                } else {
                    "_" + bracketed(base)
                }
                "log$written(${argument.plainText})"
            }
        }
    }

internal val MathNode.parserText: String
    get() = when (this) {
        is MathNode.Symbol -> text
        is MathNode.Fraction -> "((${numerator.parserText})/(${denominator.parserText}))"
        is MathNode.Radical -> {
            if (index == null) {
                "√(${radicand.parserText})"
            } else {
                "root(${radicand.parserText},${index.parserText})"
            }
        }
        is MathNode.Superscript -> "^(${content.parserText})"
        is MathNode.Group -> "(${content.parserText})"
        is MathNode.Function -> "$name(${argument.parserText})"
        is MathNode.Absolute -> "abs(${content.parserText})"
        is MathNode.Logarithm -> "log(${argument.parserText},${base.parserText})"
    }

private val MathNode.isLetterSymbol: Boolean
    get() = symbolCharacter?.isLetter() == true

private val MathNode.isFunctionNode: Boolean
    get() = when (this) {
        is MathNode.Function, is MathNode.Logarithm -> true
        else -> false
    }

internal val List<MathNode>.parserText: String
    get() {
        val sb = StringBuilder()
        var previous: MathNode? = null
        for (node in this) {
            if (previous != null && previous.isLetterSymbol && (node.isLetterSymbol || node.isFunctionNode)) {
                sb.append("*")
            }
            if ((previous as? MathNode.Symbol)?.text == "!" && (node as? MathNode.Symbol)?.text == "=") {
                sb.append(" ")
            }
            sb.append(node.parserText)
            previous = node
        }
        return sb.toString()
    }
