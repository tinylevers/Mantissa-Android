package dev.kosuke.mantissa.core

import kotlin.math.abs

/** Finite and infinite summation (Newton forward differences, geometric, telescoping, zeta, and exponential series). */
internal object Series {
    private data class GeometricParts(
        val coefficient: Expr,
        val ratio: Expr,
        val polynomial: Polynomial,
    )

    /** `sum f(k)` for `k` from [a] to [b] (`null` for infinity). */
    fun sum(f: Expr, k: String, a: Expr, b: Expr?): Expr {
        val start = a.rational
        if (start == null || !start.isInteger) throw MathException(MathError.Unsupported)
        val first = start.numerator.asInt
        if (first == null || abs(first.toLong()) >= 1_000_000L) throw MathException(MathError.Unsupported)
        if (f.isZero) return Expr.ZERO
        if (b == null) return infiniteSum(f, k, first)

        val end = b.rational
        if (end != null && end.isInteger) {
            val last = end.numerator.asInt
            if (last != null) {
                if (last < first) return Expr.ZERO
                val span = last.toLong() - first.toLong()
                if (span <= 400L) return explicitSum(f, k, first, last)
                if (span <= 5000L) {
                    rationalSum(f, k, first, last)?.let { return it }
                }
            }
        }
        polynomialSum(f, k, first, b)?.let { return it }
        geometricSum(f, k, first, b)?.let { return it }
        throw MathException(MathError.Unsupported)
    }

    private fun explicitSum(f: Expr, k: String, first: Int, last: Int): Expr {
        val terms = ArrayList<Expr>()
        for (index in first..last) {
            val term = f.substituting(k, Expr.integer(index)) ?: throw MathException(MathError.DivisionByZero)
            terms.add(term)
        }
        return makeSum(terms)
    }

    private fun rationalSum(f: Expr, k: String, first: Int, last: Int): Expr? {
        var total = Rational.ZERO
        for (index in first..last) {
            val term = f.substituting(k, Expr.integer(index)) as? Expr.Number ?: return null
            total += term.value
        }
        return Expr.Number(total)
    }

    private fun polynomialSum(f: Expr, k: String, a: Int, b: Expr): Expr? {
        val polynomial = f.polynomial(k) ?: return null
        if (polynomial.degree < 0 || polynomial.degree > 12) return null
        val d = polynomial.degree
        val values = ArrayList<Expr>(d + 3)
        values.add(Expr.ZERO)
        for (index in 0..(d + 1)) {
            val term = f.substituting(k, Expr.integer(a + index)) ?: return null
            values.add(values[index] + term)
        }
        val differences = ArrayList<Expr>(d + 2)
        var row: List<Expr> = values
        for (i in 0..(d + 1)) {
            differences.add(row[0])
            row = row.zipWithNext { x, y -> y - x }
        }
        val terms = b - Expr.integer(a) + Expr.ONE
        val total = ArrayList<Expr>(differences.size)
        var binomial: Expr = Expr.ONE
        for ((m, difference) in differences.withIndex()) {
            if (m > 0) {
                binomial = makeProduct(listOf(binomial, terms - Expr.integer(m - 1), Expr.Number(Rational(1, m))))
            }
            total.add(makeProduct(listOf(difference, binomial)))
        }
        return makeSum(total).expanded()
    }

    private fun geometricParts(f: Expr, k: String): GeometricParts? {
        val factors = if (f is Expr.Product) f.factors else listOf(f)
        val coefficient = ArrayList<Expr>()
        val polynomialFactors = ArrayList<Expr>()
        var ratio: Expr? = null
        for (factor in factors) {
            if (!factor.contains(k)) {
                coefficient.add(factor)
            } else if (factor is Expr.Power && !factor.base.contains(k)) {
                val (slope, constant) = factor.exponent.linear(k) ?: return null
                val power = try {
                    factor.base.raisedTo(Expr.Number(slope))
                } catch (_: MathException) {
                    return null
                }
                ratio = if (ratio == null) power else makeProduct(listOf(ratio, power))
                val shift = try {
                    factor.base.raisedTo(constant)
                } catch (_: MathException) {
                    return null
                }
                coefficient.add(shift)
            } else if (factor.polynomial(k) != null) {
                polynomialFactors.add(factor)
            } else {
                return null
            }
        }
        val finalRatio = ratio ?: return null
        val polynomial = makeProduct(polynomialFactors).polynomial(k) ?: return null
        return GeometricParts(makeProduct(coefficient), finalRatio, polynomial)
    }

    private fun geometricSum(f: Expr, k: String, a: Int, b: Expr): Expr? {
        val (coefficient, ratio, polynomial) = geometricParts(f, k) ?: return null
        if (polynomial.degree != 0 || ratio.contains(k) || ratio == Expr.ONE) return null
        val quotient = try {
            val top = ratio.raisedTo(b + Expr.ONE) - ratio.raisedTo(Expr.integer(a))
            top.dividedBy(ratio - Expr.ONE)
        } catch (_: MathException) {
            return null
        }
        return makeProduct(listOf(coefficient, polynomial.coefficients[0], quotient))
    }

    private fun infiniteSum(f: Expr, k: String, a: Int): Expr {
        geometricSeries(f, k, a)?.let { return it }
        telescopingSeries(f, k, a)?.let { return it }
        zetaSeries(f, k, a)?.let { return it }
        exponentialSeries(f, k, a)?.let { return it }
        if (f.polynomial(k) != null && !f.isZero) throw MathException(MathError.Undefined)
        throw MathException(MathError.Unsupported)
    }

    private fun geometricSeries(f: Expr, k: String, a: Int): Expr? {
        val (coefficient, ratio, polynomial) = geometricParts(f, k) ?: return null
        if (ratio.contains(k)) return null
        val magnitude = ratio.realValue
            ?: (try { ratio.approximation(precision = 30) } catch (_: MathException) { null })
            ?: return null
        if (magnitude.magnitude >= BigDecimal(1)) throw MathException(MathError.Undefined)

        val q = Expr.Symbol("q#")
        var series = try {
            q.raisedTo(Expr.integer(a)) * (Expr.ONE - q).raisedTo(Expr.MINUS_ONE)
        } catch (_: MathException) {
            return null
        }
        val terms = ArrayList<Expr>()
        for (c in polynomial.coefficients) {
            terms.add(c * series)
            val slope = try {
                series.derivative("q#")
            } catch (_: MathException) {
                return null
            }
            series = q * slope
        }
        val sum = makeSum(terms).substituting("q#", ratio) ?: return null
        return makeProduct(listOf(coefficient, sum))
    }

    private fun telescopingSeries(f: Expr, k: String, a: Int): Expr? {
        val together = f.together(variable = k) ?: return null
        if (together.denominators.isEmpty()) return null
        val top = together.numerator.polynomial(k)?.rationalCoefficients ?: return null
        var denominator: Expr = Expr.ONE
        for ((base, power) in together.denominators) {
            denominator *= makePower(base, Expr.integer(power))
        }
        val bottom = denominator.expanded().polynomial(k)?.rationalCoefficients ?: return null
        val numeratorPolynomial = RationalPolynomial(top)
        var rest = RationalPolynomial(bottom)
        if (numeratorPolynomial.degree >= rest.degree) return null

        val leading = rest.leading
        rest = RationalPolynomial(rest.coefficients.map { it / leading })
        val roots = ArrayList<Int>()
        var zeroRoots = 0
        while (rest.degree >= 1 && rest[0].isZero) {
            rest = RationalPolynomial(rest.coefficients.drop(1))
            zeroRoots += 1
        }
        repeat(zeroRoots) { roots.add(0) }
        while (rest.degree >= 1) {
            val (found, remaining) = rest.rationalRoots()
            if (found.isEmpty()) return null
            for (root in found) {
                if (!root.isInteger) return null
                val whole = root.numerator.asInt ?: return null
                roots.add(whole)
            }
            rest = remaining
        }
        if (rest.degree != 0 || roots.toSet().size != roots.size) return null

        val monic = RationalPolynomial(bottom.map { it / leading })
        val residues = ArrayList<Rational>(roots.size)
        for (root in roots) {
            val slope = monic.derivative.evaluate(Rational(root))
            if (slope.isZero) return null
            residues.add(numeratorPolynomial.evaluate(Rational(root)) / slope / leading)
        }
        var total = Rational.ZERO
        for (residue in residues) total += residue
        if (!total.isZero) throw MathException(MathError.Undefined)
        if (!roots.all { it < a }) throw MathException(MathError.DivisionByZero)

        var sum = Rational.ZERO
        for ((residue, root) in residues.zip(roots)) {
            var harmonic = Rational.ZERO
            val count = a.toLong() - root.toLong() - 1L
            if (count > 2_000L) return null
            if (count > 0L) {
                for (j in 1..count.toInt()) harmonic += Rational(1, j)
            }
            sum -= residue * harmonic
        }
        return Expr.Number(sum)
    }

    private fun zetaSeries(f: Expr, k: String, a: Int): Expr? {
        val factors = if (f is Expr.Product) f.factors else listOf(f)
        val coefficient = ArrayList<Expr>()
        var power: Int? = null
        var alternating = false
        val symbol = Expr.Symbol(k)

        for (factor in factors) {
            if (!factor.contains(k)) {
                coefficient.add(factor)
            } else if (factor is Expr.Power && factor.base == symbol) {
                val n = factor.exponent.rational
                val whole = if (n != null && n.isInteger && n.isNegative) n.numerator.asInt else null
                if (whole != null && whole >= -12 && power == null) {
                    power = -whole
                } else {
                    return null
                }
            } else if (factor is Expr.Power && factor.base is Expr.Number &&
                factor.base.value == Rational(-1) && factor.exponent == symbol
            ) {
                if (alternating) return null
                alternating = true
            } else {
                return null
            }
        }
        val s = power ?: return null
        if (a < 1 || a > 400) return null
        val pi = Expr.PI
        val value: Expr = if (!alternating) {
            when (s) {
                2 -> Expr.fraction(1, 6) * pi * pi
                4 -> Expr.fraction(1, 90) * makePower(pi, Expr.integer(4))
                6 -> Expr.fraction(1, 945) * makePower(pi, Expr.integer(6))
                8 -> Expr.fraction(1, 9450) * makePower(pi, Expr.integer(8))
                10 -> Expr.fraction(1, 93555) * makePower(pi, Expr.integer(10))
                12 -> Expr.fraction(691, 638_512_875) * makePower(pi, Expr.integer(12))
                else -> return null
            }
        } else {
            when (s) {
                1 -> try {
                    -Expr.apply(MathFunction.Ln, listOf(Expr.integer(2)))
                } catch (_: MathException) {
                    return null
                }
                2 -> Expr.fraction(-1, 12) * pi * pi
                4 -> Expr.fraction(-7, 720) * makePower(pi, Expr.integer(4))
                else -> return null
            }
        }
        val head = ArrayList<Expr>()
        if (a > 1) {
            for (index in 1 until a) {
                val term = f.substituting(k, Expr.integer(index)) ?: return null
                head.add(term)
            }
        }
        val series = makeProduct(coefficient + value)
        return series - makeSum(head)
    }

    private fun exponentialSeries(f: Expr, k: String, a: Int): Expr? {
        if (a < 0 || a > 400) return null
        val factors = if (f is Expr.Product) f.factors else listOf(f)
        val coefficient = ArrayList<Expr>()
        var ratio: Expr = Expr.ONE
        var hasFactorial = false
        val symbol = Expr.Symbol(k)

        for (factor in factors) {
            if (!factor.contains(k)) {
                coefficient.add(factor)
            } else if (factor is Expr.Power && factor.base is Expr.Function &&
                factor.base.function == MathFunction.Factorial && factor.base.arguments == listOf(symbol) &&
                factor.exponent == Expr.MINUS_ONE
            ) {
                hasFactorial = true
            } else if (factor is Expr.Power && !factor.base.contains(k) && factor.exponent == symbol) {
                ratio = makeProduct(listOf(ratio, factor.base))
            } else {
                return null
            }
        }
        if (!hasFactorial) return null
        val head = ArrayList<Expr>()
        if (a > 0) {
            for (index in 0 until a) {
                val term = f.substituting(k, Expr.integer(index)) ?: return null
                head.add(term)
            }
        }
        return makeProduct(coefficient + makePower(Expr.E, ratio)) - makeSum(head)
    }
}
