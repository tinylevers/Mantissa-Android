package dev.kosuke.mantissa.core

/** Antiderivatives of expressions involving the square root of a quadratic polynomial. */
internal object QuadraticRadicals {
    private data class RadicalInfo(
        val base: Expr,
        val odd: Int,
        val quadratic: List<Rational>,
    )

    fun antiderivative(f: Expr, variable: String): Expr? {
        val factors = if (f is Expr.Product) f.factors else listOf(f)

        var radical: RadicalInfo? = null
        val rest = ArrayList<Expr>()
        for (factor in factors) {
            if (radical == null && factor is Expr.Power) {
                val e = factor.exponent.rational
                val odd = if (e != null && e.denominator == BigInt(2)) e.numerator.asInt else null
                val polynomial = if (odd != null) factor.base.polynomial(variable) else null
                val coefficients = if (polynomial != null && polynomial.degree == 2) polynomial.rationalCoefficients else null
                if (odd != null && coefficients != null) {
                    radical = RadicalInfo(factor.base, odd, coefficients)
                    continue
                }
            }
            rest.add(factor)
        }
        val rad = radical ?: return null
        val s = RationalPolynomial(rad.quadratic)
        val x = Expr.Symbol(variable)
        val root = makePower(rad.base, Expr.fraction(1, 2))

        // The rest of the product: constants, a polynomial, and perhaps 1/x or 1/x^2.
        val constants = ArrayList<Expr>()
        val polynomialFactors = ArrayList<Expr>()
        var inverse = 0
        for (factor in rest) {
            if (!factor.contains(variable)) {
                constants.add(factor)
            } else if (inverse == 0 && factor is Expr.Power && factor.base == x) {
                val n = factor.exponent.rational
                val whole = if (n != null && n.isInteger) n.numerator.asInt else null
                if (whole == -1 || whole == -2) {
                    inverse = -whole
                } else {
                    polynomialFactors.add(factor)
                }
            } else {
                polynomialFactors.add(factor)
            }
        }
        val numerator = makeProduct(polynomialFactors).polynomial(variable) ?: return null
        val n = numerator.rationalCoefficients ?: return null
        if (rad.odd > 21) return null
        val extraDegree = if (rad.odd >= -1) rad.odd + 1 else 0
        if (numerator.degree + extraDegree > 24) return null
        val scale = makeProduct(constants)

        if (inverse > 0) {
            if (rad.odd < -1) return null
            // N * S^((odd+1)/2) / (x^j * sqrt(S)) is a polynomial over sqrt(S) plus the terms with 1/x and 1/x^2.
            var top = RationalPolynomial(n)
            for (i in 0 until ((rad.odd + 1) / 2)) {
                top = RationalPolynomial.product(top, s)
            }
            val parts = ArrayList<Expr>()
            val polynomialPart = RationalPolynomial(top.coefficients.drop(inverse))
            if (!polynomialPart.isZero) {
                val (q, lambda) = solve(polynomialPart, s, sign = 1) ?: return null
                parts.add(makeProduct(listOf(expression(q, x), root)))
                if (!lambda.isZero) {
                    val base = inverseRootIntegral(s, x) ?: return null
                    parts.add(makeProduct(listOf(Expr.Number(lambda), base)))
                }
            }
            for (power in 1..inverse) {
                val coefficient = top[inverse - power]
                if (coefficient.isZero) continue
                val integral = reciprocalPowerTimesInverseRoot(power, s, x, rad.base) ?: return null
                parts.add(makeProduct(listOf(Expr.Number(coefficient), integral)))
            }
            return makeProduct(listOf(scale, makeSum(parts)))
        }

        if (rad.odd >= -1) {
            // N * S^(odd/2) = N * S^((odd+1)/2) / sqrt(S)
            var top = RationalPolynomial(n)
            for (i in 0 until ((rad.odd + 1) / 2)) {
                top = RationalPolynomial.product(top, s)
            }
            val (q, lambda) = solve(top, s, sign = 1) ?: return null
            val parts = ArrayList<Expr>()
            parts.add(makeProduct(listOf(expression(q, x), root)))
            if (!lambda.isZero) {
                val base = inverseRootIntegral(s, x) ?: return null
                parts.add(makeProduct(listOf(Expr.Number(lambda), base)))
            }
            return makeProduct(listOf(scale, makeSum(parts)))
        }

        if (rad.odd == -3) {
            // N / (S * sqrt(S)): the shape is Q/sqrt(S) + lambda * int(dx/sqrt(S)).
            val (q, lambda) = solve(RationalPolynomial(n), s, sign = -1) ?: return null
            val inverseRoot = makePower(rad.base, Expr.fraction(-1, 2))
            val parts = ArrayList<Expr>()
            parts.add(makeProduct(listOf(expression(q, x), inverseRoot)))
            if (!lambda.isZero) {
                val base = inverseRootIntegral(s, x) ?: return null
                parts.add(makeProduct(listOf(Expr.Number(lambda), base)))
            }
            return makeProduct(listOf(scale, makeSum(parts)))
        }

        return null
    }

    /** `Q` and `lambda` with `N = Q'S + 1/2 Q S' + lambda` (`sign` 1) or `N = Q'S - 1/2 Q S' + lambda S` (`sign` -1). */
    private fun solve(
        numerator: RationalPolynomial,
        s: RationalPolynomial,
        sign: Int,
    ): Pair<RationalPolynomial, Rational>? {
        val degreeOfQ = if (sign > 0) maxOf(numerator.degree - 1, -1) else maxOf(numerator.degree - 1, 1)
        val unknowns = degreeOfQ + 2
        val equations = maxOf(numerator.degree, degreeOfQ + 1, 2) + 1
        val half = Rational(sign, 2)
        val sPrime = s.derivative

        val columns = ArrayList<RationalPolynomial>(unknowns)
        if (degreeOfQ >= 0) {
            for (k in 0..degreeOfQ) {
                val monomial = MutableList(k + 1) { Rational.ZERO }
                monomial[k] = Rational.ONE
                val power = RationalPolynomial(monomial)
                val derived = RationalPolynomial.product(power.derivative, s)
                val scaled = RationalPolynomial(RationalPolynomial.product(power, sPrime).coefficients.map { it * half })
                columns.add(add(derived, scaled))
            }
        }
        columns.add(if (sign > 0) RationalPolynomial(listOf(Rational.ONE)) else s)

        val matrix = Array(equations) { row ->
            (columns.map { it[row] } + numerator[row]).toMutableList()
        }

        var pivotRow = 0
        val pivots = ArrayList<Int>()
        for (column in 0 until unknowns) {
            val found = (pivotRow until equations).firstOrNull { !matrix[it][column].isZero } ?: continue
            val tmp = matrix[pivotRow]
            matrix[pivotRow] = matrix[found]
            matrix[found] = tmp

            val pivot = matrix[pivotRow][column]
            matrix[pivotRow] = matrix[pivotRow].map { it / pivot }.toMutableList()
            for (row in 0 until equations) {
                if (row == pivotRow || matrix[row][column].isZero) continue
                val factor = matrix[row][column]
                for (index in 0..unknowns) {
                    matrix[row][index] -= factor * matrix[pivotRow][index]
                }
            }
            pivots.add(column)
            pivotRow += 1
        }
        for (row in pivotRow until equations) {
            if (!matrix[row][unknowns].isZero) return null
        }
        if (pivots.size != unknowns) return null
        val solution = pivots.indices.map { matrix[it][unknowns] }
        return RationalPolynomial(solution.take(degreeOfQ + 1)) to solution[unknowns - 1]
    }

    private fun add(a: RationalPolynomial, b: RationalPolynomial): RationalPolynomial {
        val count = maxOf(a.coefficients.size, b.coefficients.size)
        return RationalPolynomial((0 until count).map { a[it] + b[it] })
    }

    private fun expression(polynomial: RationalPolynomial, x: Expr): Expr =
        makeSum(
            polynomial.coefficients.mapIndexed { power, coefficient ->
                makeProduct(listOf(Expr.Number(coefficient), makePower(x, Expr.integer(power))))
            },
        )

    /** `int(dx / (x^j sqrt(S)))` for `j` 1 or 2 and `S = a x^2 + b x + c` with `c != 0`. */
    private fun reciprocalPowerTimesInverseRoot(
        j: Int,
        s: RationalPolynomial,
        x: Expr,
        base: Expr,
    ): Expr? {
        val c = s[0]
        val b = s[1]
        val a = s[2]
        if (c.isZero) return null
        val root = makePower(base, Expr.fraction(1, 2))
        fun reciprocalRoot(value: Rational): Expr = makePower(Expr.Number(value), Expr.fraction(-1, 2))

        val first: Expr
        if (c.signum > 0) {
            // -(1/sqrt(c)) ln|(c + bx/2 + sqrt(c) sqrt(S))/x|
            val inside = makeProduct(
                listOf(
                    makeSum(
                        listOf(
                            Expr.Number(c),
                            makeProduct(listOf(Expr.Number(b / Rational(2)), x)),
                            makeProduct(listOf(makePower(Expr.Number(c), Expr.fraction(1, 2)), root)),
                        ),
                    ),
                    makePower(x, Expr.MINUS_ONE),
                ),
            )
            val logarithm = try {
                Expr.apply(MathFunction.Ln, listOf(Expr.apply(MathFunction.Abs, listOf(inside))))
            } catch (_: MathException) {
                return null
            }
            first = makeProduct(listOf(Expr.MINUS_ONE, reciprocalRoot(c), logarithm))
        } else {
            // (1/sqrt(-c)) asin((bx + 2c) / (|x| sqrt(b^2 - 4ac)))
            val discriminant = b * b - Rational(4) * a * c
            if (discriminant.signum <= 0) return null
            val magnitude = try {
                Expr.apply(MathFunction.Abs, listOf(x))
            } catch (_: MathException) {
                return null
            }
            val argument = makeProduct(
                listOf(
                    makeSum(listOf(makeProduct(listOf(Expr.Number(b), x)), Expr.Number(Rational(2) * c))),
                    makePower(magnitude, Expr.MINUS_ONE),
                    reciprocalRoot(discriminant),
                ),
            )
            val function = try {
                Expr.apply(MathFunction.Asin, listOf(argument))
            } catch (_: MathException) {
                return null
            }
            first = makeProduct(listOf(reciprocalRoot(-c), function))
        }
        if (j == 1) return first

        // int(dx/(x^2 sqrt(S))) = -sqrt(S)/(c x) - (b/(2c)) int(dx/(x sqrt(S)))
        val leading = makeProduct(listOf(Expr.Number(-c.reciprocal), root, makePower(x, Expr.MINUS_ONE)))
        return makeSum(listOf(leading, makeProduct(listOf(Expr.Number(-b / (Rational(2) * c)), first))))
    }

    /** `int(dx / sqrt(ax^2 + bx + c))`. */
    private fun inverseRootIntegral(s: RationalPolynomial, x: Expr): Expr? {
        val c = s[0]
        val b = s[1]
        val a = s[2]
        val discriminant = b * b - Rational(4) * a * c
        fun root(value: Rational): Expr = makePower(Expr.Number(value), Expr.fraction(1, 2))
        fun reciprocalRoot(value: Rational): Expr = makePower(Expr.Number(value), Expr.fraction(-1, 2))

        val linear = makeSum(listOf(makeProduct(listOf(Expr.Number(Rational(2) * a), x)), Expr.Number(b)))
        if (a.signum > 0) {
            if (discriminant.signum < 0) {
                val argument = makeProduct(listOf(linear, reciprocalRoot(-discriminant)))
                val function = try {
                    Expr.apply(MathFunction.Asinh, listOf(argument))
                } catch (_: MathException) {
                    return null
                }
                return makeProduct(listOf(reciprocalRoot(a), function))
            }
            if (discriminant.signum > 0) {
                // ln|ax + b/2 + sqrt(a) sqrt(S)|
                val sExpression = expression(s, x)
                val inside = makeSum(
                    listOf(
                        makeProduct(listOf(Expr.Number(a), x)),
                        Expr.Number(b / Rational(2)),
                        makeProduct(listOf(root(a), makePower(sExpression, Expr.fraction(1, 2)))),
                    ),
                )
                val logarithm = try {
                    Expr.apply(MathFunction.Ln, listOf(Expr.apply(MathFunction.Abs, listOf(inside))))
                } catch (_: MathException) {
                    return null
                }
                return makeProduct(listOf(reciprocalRoot(a), logarithm))
            }
            return null
        }
        if (a.signum >= 0 || discriminant.signum <= 0) return null
        // (1/sqrt(-a)) asin((-2ax - b) / sqrt(b^2 - 4ac))
        val argument = makeProduct(listOf(Expr.MINUS_ONE, linear, reciprocalRoot(discriminant)))
        val function = try {
            Expr.apply(MathFunction.Asin, listOf(argument))
        } catch (_: MathException) {
            return null
        }
        return makeProduct(listOf(reciprocalRoot(-a), function))
    }
}
