package dev.kosuke.mantissa.core

/** Symbolic integration toolbox verified by differentiation. */

fun Expr.antiderivative(variable: String): Expr? {
    val integrator = Integrator(variable)
    val result = integrator.integrate(this) ?: return null
    return if (integrator.confirms(result, this)) result else null
}

private class Integrator(private val variable: String) {
    var depth: Int = 0
    private val maxDepth: Int = 7
    private val x: Expr = Expr.Symbol(variable)

    /** Whether the derivative of [result] equals [integrand] at enough points. */
    fun confirms(result: Expr, integrand: Expr): Boolean {
        val slope = try {
            result.derivative(variable)
        } catch (_: MathException) {
            return false
        }
        val others = (integrand.freeSymbols + result.freeSymbols - variable).sorted()
        var agreed = 0
        for (point in listOf("0.37", "1.61", "2.9", "-0.83", "0.113", "4.2")) {
            val xVal = BigDecimal.parse(point) ?: continue
            val values = HashMap<String, BigDecimal>(others.size + 1)
            values[variable] = xVal
            for ((index, name) in others.withIndex()) {
                values[name] = BigDecimal(BigInt(13 + 7 * index), -1)
            }
            val expected = try {
                integrand.approximation(precision = 40, values = values)
            } catch (_: MathException) {
                continue
            }
            val actual = try {
                slope.approximation(precision = 40, values = values)
            } catch (_: MathException) {
                continue
            }
            val scale = maxOf(BigDecimal(1), expected.magnitude)
            if (expected.adding(-actual, precision = 60).magnitude > scale * BigDecimal(BigInt.ONE, -20)) return false
            agreed += 1
        }
        return agreed >= 2
    }

    fun integrate(f: Expr): Expr? {
        if (depth >= maxDepth) return null
        depth += 1
        try {
            if (f.isZero) return Expr.ZERO
            if (!f.contains(variable)) return f * x

            return when (f) {
                is Expr.Sum -> {
                    val parts = ArrayList<Expr>(f.terms.size)
                    for (term in f.terms) {
                        val part = integrate(term) ?: return integrateAfterExpanding(f)
                        parts.add(part)
                    }
                    makeSum(parts)
                }
                is Expr.Product -> {
                    val constants = f.factors.filter { !it.contains(variable) }
                    if (constants.isNotEmpty()) {
                        val rest = makeProduct(f.factors.filter { it.contains(variable) })
                        val inner = integrate(rest) ?: return null
                        return makeProduct(constants + inner)
                    }
                    integrateProduct(f, f.factors)
                }
                else -> integrateAtom(f)
            }
        } finally {
            depth -= 1
        }
    }

    private fun integrateAfterExpanding(f: Expr): Expr? {
        val expanded = f.expanded()
        if (expanded == f) return null
        return integrate(expanded)
    }

    private fun integrateAtom(f: Expr): Expr? {
        table(f)?.let { return it }
        trigonometricPower(f, listOf(f))?.let { return it }
        rationalFunction(f)?.let { return it }
        QuadraticRadicals.antiderivative(f, variable)?.let { return it }
        substitute(f)?.let { return it }
        return integrateAfterExpanding(f)
    }

    /** The basic integrals, in the unknown itself. */
    private fun table(f: Expr): Expr? {
        val u = x
        return when (f) {
            is Expr.Symbol -> if (f.name == variable) u * u * Expr.fraction(1, 2) else null
            is Expr.Power -> {
                val base = f.base
                val exponent = f.exponent
                if (base == u && !exponent.contains(variable)) {
                    if (exponent == Expr.MINUS_ONE) {
                        return try {
                            Expr.apply(MathFunction.Ln, listOf(Expr.apply(MathFunction.Abs, listOf(u))))
                        } catch (_: MathException) {
                            null
                        }
                    }
                    val next = exponent + Expr.ONE
                    return makeProduct(listOf(makePower(u, next), makePower(next, Expr.MINUS_ONE)))
                }
                if (!base.contains(variable) && exponent == u) {
                    val logarithm = try {
                        Expr.apply(MathFunction.Ln, listOf(base))
                    } catch (_: MathException) {
                        return null
                    }
                    return makeProduct(listOf(f, makePower(logarithm, Expr.MINUS_ONE)))
                }
                val one = Expr.ONE
                if (base == one + u * u) {
                    if (exponent == Expr.MINUS_ONE) {
                        return try {
                            Expr.apply(MathFunction.Atan, listOf(u))
                        } catch (_: MathException) {
                            null
                        }
                    }
                    if (exponent == Expr.fraction(-1, 2)) {
                        return try {
                            Expr.apply(MathFunction.Asinh, listOf(u))
                        } catch (_: MathException) {
                            null
                        }
                    }
                    if (exponent == Expr.fraction(1, 2)) {
                        val a = try {
                            Expr.apply(MathFunction.Asinh, listOf(u))
                        } catch (_: MathException) {
                            return null
                        }
                        return Expr.fraction(1, 2) * (u * f + a)
                    }
                }
                if (base == one - u * u) {
                    if (exponent == Expr.fraction(-1, 2)) {
                        return try {
                            Expr.apply(MathFunction.Asin, listOf(u))
                        } catch (_: MathException) {
                            null
                        }
                    }
                    if (exponent == Expr.fraction(1, 2)) {
                        val a = try {
                            Expr.apply(MathFunction.Asin, listOf(u))
                        } catch (_: MathException) {
                            return null
                        }
                        return Expr.fraction(1, 2) * (u * f + a)
                    }
                }
                if (base == u * u - one && exponent == Expr.fraction(-1, 2)) {
                    return try {
                        Expr.apply(MathFunction.Acosh, listOf(u))
                    } catch (_: MathException) {
                        null
                    }
                }
                // sinh^2 and cosh^2.
                if (exponent == Expr.integer(2) && base is Expr.Function && base.arguments == listOf(u) &&
                    (base.function == MathFunction.Sinh || base.function == MathFunction.Cosh)
                ) {
                    val double = try {
                        Expr.apply(MathFunction.Sinh, listOf(Expr.integer(2) * u))
                    } catch (_: MathException) {
                        return null
                    }
                    val linearTerm = if (base.function == MathFunction.Sinh) {
                        Expr.fraction(-1, 2)
                    } else {
                        Expr.fraction(1, 2)
                    }
                    return Expr.fraction(1, 4) * double + linearTerm * u
                }
                // tan^2 = sec^2 - 1 and ln^n by parts.
                if (exponent == Expr.integer(2) && base is Expr.Function && base.function == MathFunction.Tan &&
                    base.arguments == listOf(u)
                ) {
                    val tangent = try {
                        Expr.apply(MathFunction.Tan, listOf(u))
                    } catch (_: MathException) {
                        return null
                    }
                    return tangent - u
                }
                if (base is Expr.Function && base.function == MathFunction.Ln && base.arguments == listOf(u)) {
                    val n = exponent.rational
                    val whole = if (n != null && n.isInteger) n.numerator.asInt else null
                    if (whole != null && whole >= 2) {
                        val rest = integrate(makePower(base, Expr.integer(whole - 1))) ?: return null
                        return u * f - Expr.integer(whole) * rest
                    }
                }
                // 1/cos^2 and 1/sin^2.
                if (exponent == Expr.integer(-2) && base is Expr.Function && base.arguments == listOf(u)) {
                    if (base.function == MathFunction.Cos) {
                        return try {
                            Expr.apply(MathFunction.Tan, listOf(u))
                        } catch (_: MathException) {
                            null
                        }
                    }
                    if (base.function == MathFunction.Sin) {
                        val sine = try {
                            Expr.apply(MathFunction.Sin, listOf(u))
                        } catch (_: MathException) {
                            return null
                        }
                        val cosine = try {
                            Expr.apply(MathFunction.Cos, listOf(u))
                        } catch (_: MathException) {
                            return null
                        }
                        return -(cosine * makePower(sine, Expr.MINUS_ONE))
                    }
                }
                // sec and csc: int 1/cos = ln|1+sin| - ln|cos|, int 1/sin = ln|1-cos| - ln|sin|.
                if (exponent == Expr.MINUS_ONE && base is Expr.Function && base.arguments == listOf(u) &&
                    (base.function == MathFunction.Cos || base.function == MathFunction.Sin)
                ) {
                    val sine = try {
                        Expr.apply(MathFunction.Sin, listOf(u))
                    } catch (_: MathException) {
                        return null
                    }
                    val cosine = try {
                        Expr.apply(MathFunction.Cos, listOf(u))
                    } catch (_: MathException) {
                        return null
                    }
                    fun logarithm(value: Expr): Expr? = try {
                        Expr.apply(MathFunction.Ln, listOf(Expr.apply(MathFunction.Abs, listOf(value))))
                    } catch (_: MathException) {
                        null
                    }
                    if (base.function == MathFunction.Cos) {
                        val top = logarithm(Expr.ONE + sine) ?: return null
                        val bottom = logarithm(cosine) ?: return null
                        return top - bottom
                    }
                    if (base.function == MathFunction.Sin) {
                        val top = logarithm(Expr.ONE - cosine) ?: return null
                        val bottom = logarithm(sine) ?: return null
                        return top - bottom
                    }
                }
                null
            }
            is Expr.Function -> {
                if (f.arguments != listOf(u)) return null
                when (f.function) {
                    MathFunction.Sin -> try {
                        -Expr.apply(MathFunction.Cos, listOf(u))
                    } catch (_: MathException) {
                        null
                    }
                    MathFunction.Cos -> try {
                        Expr.apply(MathFunction.Sin, listOf(u))
                    } catch (_: MathException) {
                        null
                    }
                    MathFunction.Tan -> try {
                        val cosine = Expr.apply(MathFunction.Cos, listOf(u))
                        val abs = Expr.apply(MathFunction.Abs, listOf(cosine))
                        -Expr.apply(MathFunction.Ln, listOf(abs))
                    } catch (_: MathException) {
                        null
                    }
                    MathFunction.Sinh -> try {
                        Expr.apply(MathFunction.Cosh, listOf(u))
                    } catch (_: MathException) {
                        null
                    }
                    MathFunction.Cosh -> try {
                        Expr.apply(MathFunction.Sinh, listOf(u))
                    } catch (_: MathException) {
                        null
                    }
                    MathFunction.Tanh -> try {
                        Expr.apply(MathFunction.Ln, listOf(Expr.apply(MathFunction.Cosh, listOf(u))))
                    } catch (_: MathException) {
                        null
                    }
                    MathFunction.Ln -> try {
                        u * Expr.apply(MathFunction.Ln, listOf(u)) - u
                    } catch (_: MathException) {
                        null
                    }
                    MathFunction.Atan -> try {
                        val atan = Expr.apply(MathFunction.Atan, listOf(u))
                        val ln = Expr.apply(MathFunction.Ln, listOf(Expr.ONE + u * u))
                        u * atan - Expr.fraction(1, 2) * ln
                    } catch (_: MathException) {
                        null
                    }
                    MathFunction.Asin -> try {
                        u * Expr.apply(MathFunction.Asin, listOf(u)) + makePower(Expr.ONE - u * u, Expr.fraction(1, 2))
                    } catch (_: MathException) {
                        null
                    }
                    MathFunction.Acos -> try {
                        u * Expr.apply(MathFunction.Acos, listOf(u)) - makePower(Expr.ONE - u * u, Expr.fraction(1, 2))
                    } catch (_: MathException) {
                        null
                    }
                    MathFunction.Asinh -> try {
                        u * Expr.apply(MathFunction.Asinh, listOf(u)) - makePower(u * u + Expr.ONE, Expr.fraction(1, 2))
                    } catch (_: MathException) {
                        null
                    }
                    MathFunction.Acosh -> try {
                        u * Expr.apply(MathFunction.Acosh, listOf(u)) - makePower(u * u - Expr.ONE, Expr.fraction(1, 2))
                    } catch (_: MathException) {
                        null
                    }
                    MathFunction.Atanh -> try {
                        val inverse = Expr.apply(MathFunction.Atanh, listOf(u))
                        val magnitude = Expr.apply(MathFunction.Abs, listOf(Expr.ONE - u * u))
                        val ln = Expr.apply(MathFunction.Ln, listOf(magnitude))
                        u * inverse + Expr.fraction(1, 2) * ln
                    } catch (_: MathException) {
                        null
                    }
                    MathFunction.Abs -> u * f * Expr.fraction(1, 2)
                    else -> null
                }
            }
            else -> null
        }
    }

    /** `int f dx` through `u = g(x)` for a subexpression `g`. */
    private fun substitute(f: Expr): Expr? {
        val marker = "u#"
        val u = Expr.Symbol(marker)

        val seen = ArrayList<Expr>()
        fun consider(g: Expr) {
            if (g.contains(variable) && g != x && !seen.contains(g)) seen.add(g)
        }
        for (part in f.collectAll { true }) {
            when (part) {
                is Expr.Function -> {
                    consider(part)
                    part.arguments.forEach(::consider)
                }
                is Expr.Power -> {
                    consider(part)
                    consider(part.base)
                    consider(part.exponent)
                }
                is Expr.Sum -> consider(part)
                else -> Unit
            }
        }
        val candidates = if (seen.size > 24) seen.take(24) else seen

        for (g in candidates) {
            val slope = try {
                g.derivative(variable)
            } catch (_: MathException) {
                continue
            }
            if (slope.isZero) continue
            val quotient = try {
                f.dividedBy(slope)
            } catch (_: MathException) {
                continue
            }

            // For g = h^r with h linear and r a fraction, h is u^(1/r) and x is (u^(1/r) - b)/a.
            if (g is Expr.Power) {
                val r = g.exponent.rational
                val lin = if (r != null && !r.isInteger) g.base.linear(variable) else null
                if (r != null && lin != null) {
                    val (a, b) = lin
                    val hValue = try {
                        u.raisedTo(Expr.Number(r.reciprocal))
                    } catch (_: MathException) {
                        null
                    }
                    if (hValue != null) {
                        val rewritten = quotient.replacing { part ->
                            when (part) {
                                g -> u
                                g.base -> hValue
                                x -> (hValue - b) * Expr.Number(a.reciprocal)
                                else -> null
                            }
                        }?.expanded()
                        if (rewritten != null && !rewritten.contains(variable)) {
                            val inUnknown = Integrator(marker).also { it.depth = depth }
                            val integral = inUnknown.integrate(rewritten)
                            if (integral != null) {
                                val back = integral.replacing { if (it == u) g else null }
                                if (back != null && !back.contains(marker)) return back
                            }
                        }
                    }
                    continue
                }
            }

            var rewritten = rewrite(quotient, replacing = g, with = u) ?: continue
            if (rewritten.contains(variable)) {
                val (a, b) = g.linear(variable) ?: continue
                val replaced = rewritten.replacing {
                    if (it == x) (u - b) * Expr.Number(a.reciprocal) else null
                } ?: continue
                rewritten = replaced.expanded()
                if (rewritten.contains(variable)) continue
            }
            val inUnknown = Integrator(marker).also { it.depth = depth }
            val integral = inUnknown.integrate(rewritten) ?: continue
            val back = integral.replacing { if (it == u) g else null }
            if (back != null && !back.contains(marker)) return back
        }
        return null
    }

    /** `expression` with `g` replaced by `u`; for `g = a^(kx)` also its integer and fractional powers. */
    private fun rewrite(expression: Expr, replacing: Expr, with: Expr): Expr? {
        var base: Expr? = null
        var exponent: Expr? = null
        if (replacing is Expr.Power && !replacing.base.contains(variable) && replacing.exponent.contains(variable)) {
            base = replacing.base
            exponent = replacing.exponent
        }
        return expression.replacing { part ->
            if (part == replacing) return@replacing with
            if (base != null && exponent != null && part is Expr.Power && part.base == base) {
                val m = try {
                    part.exponent.dividedBy(exponent).rational
                } catch (_: MathException) {
                    null
                }
                if (m != null) {
                    return@replacing try {
                        with.raisedTo(Expr.Number(m))
                    } catch (_: MathException) {
                        null
                    }
                }
            }
            null
        }
    }

    private fun integrateProduct(f: Expr, factors: List<Expr>): Expr? {
        table(f)?.let { return it }
        polynomialTimes(factors)?.let { return it }
        exponentialTimesTrigonometric(factors)?.let { return it }
        trigonometricPower(f, factors)?.let { return it }
        productOfTrigonometric(factors)?.let { return it }
        productOfExponentials(f, factors)?.let { return it }
        rationalFunction(f)?.let { return it }
        QuadraticRadicals.antiderivative(f, variable)?.let { return it }
        substitute(f)?.let { return it }
        return integrateAfterExpanding(f)
    }

    private fun splitPolynomial(factors: List<Expr>): Pair<Polynomial, Expr>? {
        val polynomialFactors = ArrayList<Expr>()
        val rest = ArrayList<Expr>()
        for (factor in factors) {
            if (factor.polynomial(variable) != null) {
                polynomialFactors.add(factor)
            } else {
                rest.add(factor)
            }
        }
        if (polynomialFactors.isEmpty() || rest.isEmpty()) return null
        val polynomial = makeProduct(polynomialFactors).polynomial(variable) ?: return null
        if (polynomial.degree < 1) return null
        return polynomial to makeProduct(rest)
    }

    /** `P(x) * g(x)` by parts. */
    private fun polynomialTimes(factors: List<Expr>): Expr? {
        val (polynomial, g) = splitPolynomial(factors) ?: return null
        val p = makeSum(
            polynomial.coefficients.mapIndexed { deg, coeff ->
                makeProduct(listOf(coeff, makePower(x, Expr.integer(deg))))
            },
        )

        // Logarithms and inverse trigonometric functions: u = g, dv = P dx.
        if (g is Expr.Function && g.function in setOf(
                MathFunction.Ln,
                MathFunction.Atan,
                MathFunction.Asin,
                MathFunction.Acos,
                MathFunction.Asinh,
                MathFunction.Acosh,
                MathFunction.Atanh,
            )
        ) {
            val q = integrate(p) ?: return null
            val slope = try {
                g.derivative(variable)
            } catch (_: MathException) {
                return null
            }
            val rest = integrate((q * slope).expanded()) ?: integrate(makeProduct(listOf(q, slope))) ?: return null
            return q * g - rest
        }

        if (!isRepeatable(g)) return null
        val total = ArrayList<Expr>()
        var antiderivative = g
        var current = p
        var sign = Expr.ONE
        for (i in 0..(polynomial.degree + 1)) {
            if (current.isZero) break
            val next = integrate(antiderivative) ?: return null
            antiderivative = next
            total.add(makeProduct(listOf(sign, current, antiderivative)))
            val slope = try {
                current.derivative(variable)
            } catch (_: MathException) {
                return null
            }
            current = slope
            sign = -sign
        }
        return makeSum(total)
    }

    private fun isRepeatable(g: Expr): Boolean = when (g) {
        is Expr.Function -> g.function in setOf(
            MathFunction.Sin,
            MathFunction.Cos,
            MathFunction.Sinh,
            MathFunction.Cosh,
        ) && g.arguments[0].linear(variable) != null
        is Expr.Power -> {
            if (!g.base.contains(variable)) {
                g.exponent.linear(variable) != null
            } else if (g.base.linear(variable) != null) {
                val n = g.exponent.rational
                n != null && !(n.isInteger && n.isNegative)
            } else {
                false
            }
        }
        else -> false
    }

    /** `e^(ax+d) * sin(bx+c)` and `e^(ax+d) * cos(bx+c)`. */
    private fun exponentialTimesTrigonometric(factors: List<Expr>): Expr? {
        if (factors.size != 2) return null
        var exponent: Expr? = null
        var trig: Pair<MathFunction, Expr>? = null
        for (factor in factors) {
            if (factor is Expr.Power && factor.base == Expr.E) {
                exponent = factor.exponent
            } else if (factor is Expr.Function &&
                (factor.function == MathFunction.Sin || factor.function == MathFunction.Cos)
            ) {
                trig = factor.function to factor.arguments[0]
            }
        }
        val exp = exponent ?: return null
        val (function, angle) = trig ?: return null
        val (a, _) = exp.linear(variable) ?: return null
        val (b, _) = angle.linear(variable) ?: return null

        val sine = try {
            Expr.apply(MathFunction.Sin, listOf(angle))
        } catch (_: MathException) {
            return null
        }
        val cosine = try {
            Expr.apply(MathFunction.Cos, listOf(angle))
        } catch (_: MathException) {
            return null
        }
        val scale = Expr.Number(Rational.ONE / (a * a + b * b))
        val numerator = if (function == MathFunction.Sin) {
            Expr.Number(a) * sine - Expr.Number(b) * cosine
        } else {
            Expr.Number(a) * cosine + Expr.Number(b) * sine
        }
        return makeProduct(listOf(scale, makePower(Expr.E, exp), numerator))
    }

    /** `sin A cos B`, `sin A sin B`, `cos A cos B` with different linear angles. */
    private fun productOfTrigonometric(factors: List<Expr>): Expr? {
        if (factors.size != 2) return null
        val first = factors[0] as? Expr.Function ?: return null
        val second = factors[1] as? Expr.Function ?: return null
        val allowed = setOf(MathFunction.Sin, MathFunction.Cos)
        if (first.function !in allowed || second.function !in allowed) return null
        val p = first.arguments[0]
        val q = second.arguments[0]
        if (p == q || p.linear(variable) == null || q.linear(variable) == null) return null

        fun call(fn: MathFunction, angle: Expr): Expr? = try {
            Expr.apply(fn, listOf(angle))
        } catch (_: MathException) {
            null
        }
        val sinSum = call(MathFunction.Sin, p + q) ?: return null
        val sinDiff = call(MathFunction.Sin, p - q) ?: return null
        val cosSum = call(MathFunction.Cos, p + q) ?: return null
        val cosDiff = call(MathFunction.Cos, p - q) ?: return null

        val half = Expr.fraction(1, 2)
        val sum = when {
            first.function == MathFunction.Sin && second.function == MathFunction.Cos -> half * (sinSum + sinDiff)
            first.function == MathFunction.Cos && second.function == MathFunction.Sin -> half * (sinSum - sinDiff)
            first.function == MathFunction.Cos && second.function == MathFunction.Cos -> half * (cosSum + cosDiff)
            else -> half * (cosDiff - cosSum)
        }
        return integrate(sum)
    }

    /** A product of powers of constants, `2^x * 3^x`. */
    private fun productOfExponentials(f: Expr, factors: List<Expr>): Expr? {
        var rate: Expr = Expr.ZERO
        for (factor in factors) {
            if (factor !is Expr.Power || factor.base.contains(variable)) return null
            val (c, _) = factor.exponent.linear(variable) ?: return null
            val logarithm = try {
                Expr.apply(MathFunction.Ln, listOf(factor.base))
            } catch (_: MathException) {
                return null
            }
            rate += Expr.Number(c) * logarithm
        }
        if (rate.isZero) return null
        val inverse = try {
            Expr.ONE.dividedBy(rate)
        } catch (_: MathException) {
            return null
        }
        return f * inverse
    }

    /** `sin(theta)^m cos(theta)^n` for whole `m, n >= 0` and `theta` linear. */
    private fun trigonometricPower(f: Expr, factors: List<Expr>): Expr? {
        var m = 0
        var n = 0
        var angle: Expr? = null
        for (factor in factors) {
            var base = factor
            var power = 1
            if (factor is Expr.Power) {
                val k = factor.exponent.rational
                val whole = if (k != null && k.isInteger) k.numerator.asInt else null
                if (whole != null && whole > 0) {
                    if (whole > 10) return null
                    base = factor.base
                    power = whole
                }
            }
            if (base !is Expr.Function || (base.function != MathFunction.Sin && base.function != MathFunction.Cos)) {
                return null
            }
            val arg = base.arguments[0]
            if (angle != null && angle != arg) return null
            angle = arg
            if (base.function == MathFunction.Sin) m += power else n += power
            if (m + n > 10) return null
        }
        val theta = angle ?: return null
        val (slope, _) = theta.linear(variable) ?: return null
        if (m + n > 10) return null
        return trigonometricProduct(sinePower = m, cosinePower = n, angle = theta, slope = slope)
    }

    private fun trigonometricProduct(sinePower: Int, cosinePower: Int, angle: Expr, slope: Rational): Expr? {
        val e = Expr.Symbol("E#")
        val inverse = makePower(e, Expr.MINUS_ONE)
        val sine = (e - inverse) * makePower(Expr.integer(2) * Expr.I, Expr.MINUS_ONE)
        val cosine = (e + inverse) * Expr.fraction(1, 2)
        val product = try {
            makePower(sine, Expr.integer(sinePower)) * makePower(cosine, Expr.integer(cosinePower))
        } catch (_: MathException) {
            return null
        }
        val expanded = product.expanded()
        val coefficients = HashMap<Int, Expr>()
        val terms = if (expanded is Expr.Sum) expanded.terms else listOf(expanded)
        for (term in terms) {
            var power = 0
            val rest = ArrayList<Expr>()
            val innerFactors = if (term is Expr.Product) term.factors else listOf(term)
            for (factor in innerFactors) {
                if (factor == e) {
                    power += 1
                } else if (factor is Expr.Power && factor.base == e) {
                    val k = factor.exponent.rational?.numerator?.asInt
                    if (k != null) power += k else rest.add(factor)
                } else {
                    rest.add(factor)
                }
            }
            coefficients[power] = makeSum(listOf(coefficients[power] ?: Expr.ZERO, makeProduct(rest)))
        }

        val parts = ArrayList<Expr>()
        for (k in coefficients.keys.sorted()) {
            if (k < 0) continue
            val plus = coefficients[k] ?: Expr.ZERO
            val minus = coefficients[-k] ?: Expr.ZERO
            val cosineCoefficient = (if (k == 0) plus else plus + minus).expanded()
            val sineCoefficient = makeProduct(listOf(Expr.I, plus - minus)).expanded()
            if (k == 0) {
                parts.add(makeProduct(listOf(cosineCoefficient, x)))
                continue
            }
            val multiple = Expr.integer(k) * angle
            val cosK = try {
                Expr.apply(MathFunction.Cos, listOf(multiple))
            } catch (_: MathException) {
                return null
            }
            val sinK = try {
                Expr.apply(MathFunction.Sin, listOf(multiple))
            } catch (_: MathException) {
                return null
            }
            val scale = makePower(Expr.integer(k) * Expr.Number(slope), Expr.MINUS_ONE)
            parts.add(makeProduct(listOf(cosineCoefficient, sinK, scale)))
            parts.add(makeProduct(listOf(sineCoefficient, -cosK, scale)))
        }
        val result = makeSum(parts)
        return if (result.containsImaginaryUnit) null else result
    }

    private data class LinearFactor(val root: Rational, var power: Int)
    private data class BasisLabel(val kind: Int, val index: Int, val power: Int)

    private fun rationalFunction(f: Expr): Expr? {
        val together = f.together(variable = variable) ?: return null
        if (together.denominators.isEmpty()) return null
        val top = together.numerator.polynomial(variable)?.rationalCoefficients ?: return null
        var denominator: Expr = Expr.ONE
        for ((base, power) in together.denominators) {
            denominator *= makePower(base, Expr.integer(power))
        }
        val bottom = denominator.expanded().polynomial(variable)?.rationalCoefficients ?: return null
        val (quotient, remainder) = RationalPolynomial(top).quotientAndRemainder(RationalPolynomial(bottom))

        val parts = ArrayList<Expr>()
        if (!quotient.isZero) {
            val polynomialPart = makeSum(
                quotient.coefficients.mapIndexed { deg, coeff ->
                    makeProduct(listOf(Expr.Number(coeff), makePower(x, Expr.integer(deg))))
                },
            )
            val integral = integrate(polynomialPart) ?: return null
            parts.add(integral)
        }
        if (!remainder.isZero) {
            val fractions = partialFractions(remainder, RationalPolynomial(bottom)) ?: return null
            parts.addAll(fractions)
        }
        return makeSum(parts)
    }

    private fun partialFractions(numerator: RationalPolynomial, denominator: RationalPolynomial): List<Expr>? {
        val overall = denominator.leading
        var rest = RationalPolynomial(denominator.coefficients.map { it / overall })
        val linear = ArrayList<LinearFactor>()
        var zeroPower = 0
        while (rest.degree >= 1 && rest[0].isZero) {
            rest = RationalPolynomial(rest.coefficients.drop(1))
            zeroPower += 1
        }
        if (zeroPower > 0) linear.add(LinearFactor(Rational.ZERO, zeroPower))
        while (rest.degree >= 1) {
            val (roots, remaining) = rest.rationalRoots()
            if (roots.isEmpty()) break
            for (root in roots) {
                val existing = linear.firstOrNull { it.root == root }
                if (existing != null) existing.power += 1 else linear.add(LinearFactor(root, 1))
            }
            rest = remaining
        }
        val quadratic: RationalPolynomial? = when {
            rest.degree == 2 -> rest
            rest.degree == 0 -> null
            else -> return null
        }

        val basis = ArrayList<RationalPolynomial>()
        val labels = ArrayList<BasisLabel>()
        fun monic(polynomial: RationalPolynomial): RationalPolynomial =
            RationalPolynomial(polynomial.coefficients.map { it / polynomial.leading })
        val monicDenominator = monic(denominator)
        fun polyPower(polynomial: RationalPolynomial, n: Int): RationalPolynomial {
            var result = RationalPolynomial(listOf(Rational.ONE))
            repeat(n) { result = multiply(result, polynomial) }
            return result
        }
        for ((index, factor) in linear.withIndex()) {
            val linearFactor = RationalPolynomial(listOf(-factor.root, Rational.ONE))
            for (j in 1..factor.power) {
                val (divided, _) = monicDenominator.quotientAndRemainder(polyPower(linearFactor, j))
                basis.add(divided)
                labels.add(BasisLabel(0, index, j))
            }
        }
        if (quadratic != null) {
            val (divided, _) = monicDenominator.quotientAndRemainder(quadratic)
            basis.add(multiply(divided, RationalPolynomial(listOf(Rational.ZERO, Rational.ONE))))
            labels.add(BasisLabel(1, 0, 1))
            basis.add(divided)
            labels.add(BasisLabel(2, 0, 1))
        }

        val size = basis.size
        if (size != monicDenominator.degree || size > 24) return null
        val matrix = Array(size) { row ->
            (basis.map { it[row] } + (numerator[row] / overall)).toMutableList()
        }
        for (column in 0 until size) {
            val pivot = (column until size).firstOrNull { !matrix[it][column].isZero } ?: return null
            val tmp = matrix[column]
            matrix[column] = matrix[pivot]
            matrix[pivot] = tmp
            val divisor = matrix[column][column]
            matrix[column] = matrix[column].map { it / divisor }.toMutableList()
            for (other in 0 until size) {
                if (other == column || matrix[other][column].isZero) continue
                val factor = matrix[other][column]
                for (index in 0..size) {
                    matrix[other][index] -= factor * matrix[column][index]
                }
            }
        }
        val solution = (0 until size).map { matrix[it][size] }

        val integrals = ArrayList<Expr>()
        var quadraticB = Rational.ZERO
        var quadraticC = Rational.ZERO
        for ((label, coefficient) in labels.zip(solution)) {
            if (coefficient.isZero) continue
            when (label.kind) {
                0 -> {
                    val root = linear[label.index].root
                    val shifted = x - Expr.Number(root)
                    if (label.power == 1) {
                        val shown = if (root.denominator.isOne) {
                            shifted
                        } else {
                            Expr.Number(Rational(root.denominator)) * x - Expr.Number(Rational(root.numerator))
                        }
                        val ln = try {
                            Expr.apply(MathFunction.Ln, listOf(Expr.apply(MathFunction.Abs, listOf(shown))))
                        } catch (_: MathException) {
                            return null
                        }
                        integrals.add(Expr.Number(coefficient) * ln)
                    } else {
                        val k = Rational(1 - label.power)
                        integrals.add(makeProduct(listOf(Expr.Number(coefficient / k), makePower(shifted, Expr.Number(k)))))
                    }
                }
                1 -> quadraticB = coefficient
                else -> quadraticC = coefficient
            }
        }
        if (quadratic != null && !(quadraticB.isZero && quadraticC.isZero)) {
            val integral = integrateQuadraticFraction(quadraticB, quadraticC, quadratic) ?: return null
            integrals.add(integral)
        }
        return integrals
    }

    private fun multiply(a: RationalPolynomial, b: RationalPolynomial): RationalPolynomial =
        RationalPolynomial.product(a, b)

    private fun integrateQuadraticFraction(b: Rational, c: Rational, quadratic: RationalPolynomial): Expr? {
        val p = quadratic[1] / quadratic[2]
        val q = quadratic[0] / quadratic[2]
        val shift = p / Rational(2)
        val remainder = q - shift * shift
        val middle = x + Expr.Number(shift)
        // A quadratic with two real roots is negative between them.
        val ln = try {
            var inside = x * x + Expr.Number(p) * x + Expr.Number(q)
            if (remainder.signum < 0) inside = Expr.apply(MathFunction.Abs, listOf(inside))
            Expr.apply(MathFunction.Ln, listOf(inside))
        } catch (_: MathException) {
            return null
        }
        val parts = ArrayList<Expr>()
        if (!b.isZero) parts.add(Expr.Number(b / Rational(2)) * ln)
        val constant = c - b * shift
        if (!constant.isZero) {
            if (remainder.signum > 0) {
                val a = makePower(Expr.Number(remainder), Expr.fraction(1, 2))
                val atan = try {
                    Expr.apply(MathFunction.Atan, listOf(middle * makePower(a, Expr.MINUS_ONE)))
                } catch (_: MathException) {
                    return null
                }
                parts.add(makeProduct(listOf(Expr.Number(constant), makePower(a, Expr.MINUS_ONE), atan)))
            } else if (remainder.signum < 0) {
                val a = makePower(Expr.Number(-remainder), Expr.fraction(1, 2))
                val lnRatio = try {
                    val ratio = (middle - a).dividedBy(middle + a)
                    Expr.apply(MathFunction.Ln, listOf(Expr.apply(MathFunction.Abs, listOf(ratio))))
                } catch (_: MathException) {
                    return null
                }
                parts.add(
                    makeProduct(
                        listOf(Expr.Number(constant), Expr.fraction(1, 2), makePower(a, Expr.MINUS_ONE), lnRatio),
                    ),
                )
            } else {
                parts.add(makeProduct(listOf(Expr.Number(-constant), makePower(middle, Expr.MINUS_ONE))))
            }
        }
        return makeSum(parts)
    }
}
