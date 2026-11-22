package dev.kosuke.mantissa.core

/** Definite Gaussian integrals of `x^m * e^(quadratic(x))` over full and half lines. */

internal fun Expr.gaussianIntegral(variable: String, lower: LimitPoint, upper: LimitPoint): Expr? {
    val factors = if (this is Expr.Product) this.factors else listOf(this)
    val constants = ArrayList<Expr>()
    var power = 0
    var exponent: Expr? = null
    val symbol = Expr.Symbol(variable)

    for (factor in factors) {
        if (!factor.contains(variable)) {
            constants.add(factor)
        } else if (factor == symbol) {
            power += 1
        } else if (factor is Expr.Power) {
            if (factor.base == symbol) {
                val n = factor.exponent.rational
                val whole = if (n != null && n.isInteger && n.signum > 0) n.numerator.asInt else null
                if (whole != null && whole <= 20 && power + whole <= 20) {
                    power += whole
                } else {
                    return null
                }
            } else if (factor.base == Expr.E && exponent == null) {
                exponent = factor.exponent
            } else {
                return null
            }
        } else {
            return null
        }
    }

    val exp = exponent ?: return null
    if (power > 20) return null
    val q = exp.polynomial(variable) ?: return null
    if (q.degree != 2 || q.coefficients[0].contains(variable) || q.coefficients[1].contains(variable)) return null
    val c0 = q.coefficients[0]
    val c1 = q.coefficients[1]
    val a = -q.coefficients[2]
    if (a.freeSymbols.isNotEmpty() || a.numericSign != 1) return null
    val constant = makeProduct(constants)
    if (constant.contains(variable)) return null

    val sqrtPi = makePower(Expr.PI, Expr.fraction(1, 2))
    // int t^j e^(-a t^2) dt over (-inf, inf): (j-1)!!/(2a)^(j/2) * sqrt(pi/a) for even j, 0 for odd j.
    fun moment(j: Int): Expr {
        if (j % 2 != 0) return Expr.ZERO
        var doubleFactorial = 1L
        var k = j - 1
        while (k > 1) {
            doubleFactorial *= k.toLong()
            k -= 2
        }
        val scale = makePower(Expr.integer(2) * a, Expr.integer(-(j / 2)))
        val root = makePower(a, Expr.fraction(-1, 2))
        return makeProduct(listOf(Expr.integer(doubleFactorial), scale, sqrtPi, root))
    }

    fun isZeroPoint(point: LimitPoint): Boolean = point is LimitPoint.Finite && point.value.isZero

    var value: Expr
    when {
        lower is LimitPoint.MinusInfinity && upper is LimitPoint.PlusInfinity -> {
            // Complete the square: -a x^2 + c1 x + c0 = -a(x - h)^2 + c0 + c1^2/(4a) with h = c1/(2a).
            val h = makeProduct(listOf(c1, makePower(Expr.integer(2) * a, Expr.MINUS_ONE)))
            val shift = c0 + makeProduct(listOf(c1, c1, makePower(Expr.integer(4) * a, Expr.MINUS_ONE)))
            var total: Expr = Expr.ZERO
            for (j in 0..power) {
                val binomial = Expr.integer(NumberTheory.combinations(power, j)?.asLong ?: 0L)
                total += makeProduct(listOf(binomial, makePower(h, Expr.integer(power - j)), moment(j)))
            }
            val growth = try {
                Expr.E.raisedTo(shift)
            } catch (_: MathException) {
                return null
            }
            value = makeProduct(listOf(growth, total))
        }
        lower is LimitPoint.PlusInfinity || upper is LimitPoint.MinusInfinity -> return null
        (isZeroPoint(lower) && upper is LimitPoint.PlusInfinity) ||
            (lower is LimitPoint.MinusInfinity && isZeroPoint(upper)) -> {
            if (!c1.isZero) return null
            // Half-line: half of whole line for even power; for odd power, ((m-1)/2)! / (2 a^((m+1)/2)).
            val growth = makePower(Expr.E, c0)
            if (power % 2 == 0) {
                value = makeProduct(listOf(growth, Expr.fraction(1, 2), moment(power)))
            } else {
                var factorial = 1L
                if (power >= 3) {
                    for (k in 2..((power - 1) / 2)) {
                        factorial *= k.toLong()
                    }
                }
                val scale = makePower(a, Expr.integer(-(power + 1) / 2))
                value = makeProduct(listOf(growth, Expr.integer(factorial), Expr.fraction(1, 2), scale))
                if (lower is LimitPoint.MinusInfinity) value = -value
            }
        }
        else -> return null
    }
    return makeProduct(listOf(constant, value))
}
