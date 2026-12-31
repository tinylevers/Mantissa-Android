package dev.kosuke.mantissa.core

/** One solution of an equation: exact symbolic form and/or decimal approximation. */
data class SolvedValue(
    val exact: Expr?,
    val approximation: ComplexDecimal?,
) {
    val isReal: Boolean
        get() = approximation?.isReal == true

    val realValue: BigDecimal?
        get() = if (approximation != null && approximation.isReal) approximation.real else null

    companion object {
        fun exact(value: Expr): SolvedValue? {
            try {
                val real = value.approximation(precision = 50)
                return SolvedValue(exact = value, approximation = ComplexDecimal(real = real))
            } catch (_: MathException) {
            }
            try {
                val complex = value.complexApproximation(precision = 50)
                return SolvedValue(exact = value, approximation = complex)
            } catch (_: MathException) {
            }
            return if (value.freeSymbols.isEmpty()) null else SolvedValue(exact = value, approximation = null)
        }
    }
}

/** One bound of an interval solution. */
data class SolvedBound(
    val value: SolvedValue,
    val isClosed: Boolean,
)

/** An interval of real numbers satisfying an inequality. */
data class SolvedInterval(
    val lower: SolvedBound?,
    val upper: SolvedBound?,
) {
    val isPoint: Boolean
        get() {
            val low = lower ?: return false
            val high = upper ?: return false
            if (!low.isClosed || !high.isClosed) return false
            return low.value.exact == high.value.exact && low.value.approximation == high.value.approximation
        }
}

/** The value assigned to one unknown in an underdetermined system. */
data class Assignment(
    val variable: String,
    val value: SolvedValue,
)

/** A periodic family of solutions `offset + period * n` for integer `n`. */
data class PeriodicSolution(
    val offset: Expr,
    val period: Expr,
    val offsetApproximation: BigDecimal? = offset.realValue,
    val periodApproximation: BigDecimal? = period.realValue,
)

/** Result of solving an equation, inequality, or system of equations. */
sealed class Solved {
    data class Truth(val value: Boolean) : Solved()
    data class Everything(val variable: String, val excluding: List<SolvedValue>) : Solved()
    data class None(val variable: String) : Solved()
    data class Values(val variable: String, val values: List<SolvedValue>) : Solved()
    data class Intervals(val variable: String, val intervals: List<SolvedInterval>) : Solved()
    data class Periodic(val variable: String, val families: List<PeriodicSolution>) : Solved()
    data class PeriodicIntervals(
        val variable: String,
        val intervals: List<SolvedInterval>,
        val period: PeriodicSolution,
    ) : Solved()
    data class Tuples(val variables: List<String>, val rows: List<List<SolvedValue>>) : Solved()
    data class Dependent(val assignments: List<Assignment>, val free: List<String>) : Solved()
}

internal object EquationSolver {
    fun unknown(symbols: Set<String>): String? {
        for (preferred in listOf("x", "y", "z")) {
            if (preferred in symbols) return preferred
        }
        return symbols.minOrNull()
    }

    fun solve(expression: Expr, variable: String): Solved? {
        // A step function is level over whole stretches. What a search finds there is one point of a stretch, and what it
        // finds elsewhere may be one of endlessly many (`x = floor x`): no list would be right.
        if (expression.hasSteps(variable)) return null
        val together = expression.together(variable = variable)
        val polynomial = together?.numerator?.polynomial(variable = variable)
        if (together == null || polynomial == null) {
            return TranscendentalSolver.solve(expression, variable)
        }
        val denominators = together.denominators

        val excluded = denominators.mapNotNull { it.base.polynomial(variable = variable) }
        if (excluded.size != denominators.size) return null

        if (polynomial.isZero) {
            val values = excludedValues(excluded) ?: return null
            return Solved.Everything(variable = variable, excluding = values)
        }
        if (polynomial.degree == 0) return Solved.None(variable = variable)

        var candidates = roots(polynomial) ?: return null
        candidates = candidates.filter { candidate -> excluded.none { vanishes(it, candidate) } }
        candidates = sortedAndDistinct(candidates)
        return if (candidates.isEmpty()) {
            Solved.None(variable = variable)
        } else {
            Solved.Values(variable = variable, values = candidates)
        }
    }

    fun roots(polynomial: Polynomial): List<SolvedValue>? {
        val rational = polynomial.rationalCoefficients
        if (rational != null) {
            val solved = PolynomialRoots.solve(RationalPolynomial(rational))
            return solved.exact.mapNotNull(SolvedValue::exact) +
                solved.numeric.map { SolvedValue(exact = null, approximation = it) }
        }
        val c = polynomial.coefficients
        return when (polynomial.degree) {
            1 -> {
                val root = try {
                    (-c[0]).dividedBy(c[1])
                } catch (_: MathException) {
                    return null
                }
                listOfNotNull(SolvedValue.exact(root))
            }
            2 -> quadratic(c[2], c[1], c[0]).mapNotNull(SolvedValue::exact)
            else -> null
        }
    }

    private fun quadratic(a: Expr, b: Expr, c: Expr): List<Expr> {
        val discriminant = (b * b - Expr.integer(4) * a * c).expanded()
        val scale = try {
            Expr.ONE.dividedBy(Expr.integer(2) * a)
        } catch (_: MathException) {
            return emptyList()
        }
        if (discriminant.isZero) return listOf((-b) * scale)
        val root = makePower(discriminant, Expr.fraction(1, 2))
        return listOf((-b + root) * scale, (-b - root) * scale)
    }

    private fun excludedValues(polynomials: List<Polynomial>): List<SolvedValue>? {
        val values = ArrayList<SolvedValue>()
        for (polynomial in polynomials) {
            val found = roots(polynomial) ?: return null
            values.addAll(found)
        }
        return sortedAndDistinct(values)
    }

    private fun vanishes(polynomial: Polynomial, value: SolvedValue): Boolean {
        val exact = value.exact
        if (exact != null) {
            val terms = ArrayList<Expr>(polynomial.coefficients.size)
            for ((power, coefficient) in polynomial.coefficients.withIndex()) {
                val term = try {
                    coefficient * exact.raisedTo(Expr.integer(power))
                } catch (_: MathException) {
                    return false
                }
                terms.add(term)
            }
            val total = makeSum(terms)
            if (total.isZero) return true
            if (total.freeSymbols.isEmpty()) {
                val size = try {
                    total.complexApproximation(precision = 40)
                } catch (_: MathException) {
                    null
                }
                if (size != null) {
                    return (size.magnitudeSquared.decimalOrder ?: Int.MIN_VALUE) < -60
                }
            }
            return false
        }
        val point = value.approximation ?: return false
        val coefficients = try {
            polynomial.coefficients.map { it.complexApproximation(precision = 40) }
        } catch (_: MathException) {
            return false
        }
        var total = ComplexDecimal(real = BigDecimal(0))
        for (coefficient in coefficients.asReversed()) {
            total = total.multipliedBy(point, precision = 40).adding(coefficient, precision = 40)
        }
        return (total.magnitudeSquared.decimalOrder ?: Int.MIN_VALUE) < -40
    }

    fun sortedAndDistinct(values: List<SolvedValue>): List<SolvedValue> {
        val numbers = values.filter { it.approximation != null }
        val symbolic = values.filter { it.approximation == null }
        val sorted = numbers.sortedWith { a, b ->
            val x = a.approximation!!
            val y = b.approximation!!
            when {
                x.isReal != y.isReal -> if (x.isReal) -1 else 1
                x.real != y.real -> x.real.compareTo(y.real)
                else -> x.imaginary.compareTo(y.imaginary)
            }
        }
        val result = ArrayList<SolvedValue>()
        for (value in sorted) {
            val z = value.approximation!!
            val duplicate = result.any { other ->
                val w = other.approximation!!
                val scale = maxOf(BigDecimal(1), z.real.magnitude, z.imaginary.magnitude)
                val tolerance = scale * BigDecimal(BigInt.ONE, -30)
                (w.real - z.real).magnitude <= tolerance && (w.imaginary - z.imaginary).magnitude <= tolerance
            }
            if (!duplicate) result.add(value)
        }
        for (value in symbolic) {
            if (result.none { it.exact == value.exact }) {
                result.add(value)
            }
        }
        return result
    }
}

val Expr.isZeroValue: Boolean
    get() {
        if (isZero) return true
        if (freeSymbols.isNotEmpty()) return false
        try {
            val real = approximation(precision = 40)
            return (real.decimalOrder ?: Int.MIN_VALUE) < -35
        } catch (_: MathException) {
        }
        try {
            val complex = complexApproximation(precision = 40)
            return (complex.magnitudeSquared.decimalOrder ?: Int.MIN_VALUE) < -70
        } catch (_: MathException) {
        }
        return false
    }
