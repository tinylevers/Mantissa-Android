package dev.kosuke.mantissa.core

import kotlin.math.abs

/** Non-polynomial single-variable equation solvers: absolute values, exponentials, logarithms, and radicals. */
internal object TranscendentalSolver {
    fun solve(expression: Expr, variable: String): Solved? {
        if (expression.freeSymbols != setOf(variable)) return null

        TrigonometricEquations.solve(expression, variable)?.let { return withoutRepeats(it) }

        val strategies: List<(Expr, String) -> List<SolvedValue>?> = listOf(
            AbsoluteValueEquations::solve,
            ExponentialEquations::solve,
            LogarithmicEquations::solve,
            RadicalEquations::solve,
        )
        for (strategy in strategies) {
            val candidates = strategy(expression, variable) ?: continue
            val verified = EquationSolver.sortedAndDistinct(candidates.filter { verifies(it, expression, variable) })
            return if (verified.isEmpty()) {
                Solved.None(variable = variable)
            } else {
                Solved.Values(variable = variable, values = verified)
            }
        }

        NumericEquations.solve(expression, variable)?.let { numeric ->
            return Solved.Values(variable = variable, values = numeric)
        }
        return null
    }

    /** Without the families that another already has in it (`2πn` beside `2πn/7`). Inequalities keep them, for the period. */
    private fun withoutRepeats(solved: Solved): Solved {
        if (solved !is Solved.Periodic) return solved
        fun isWhole(value: Expr, unit: Expr): Boolean = try {
            value.expanded().dividedBy(unit).rational?.isInteger == true
        } catch (_: MathException) {
            false
        }
        val kept = solved.families.toMutableList()
        var index = 0
        while (index < kept.size) {
            val family = kept[index]
            val isInAnother = kept.indices.any { other ->
                other != index && isWhole(family.period, kept[other].period) &&
                    isWhole(family.offset - kept[other].offset, kept[other].period)
            }
            if (isInAnother) kept.removeAt(index) else index += 1
        }
        return Solved.Periodic(variable = solved.variable, families = kept)
    }

    /**
     * Whether every even root and logarithm in the expression is of something that has a real one at [x]: in complex
     * numbers `√(x − 2) − √(5/2 − 4x)` is zero at 9/10, where neither root is real.
     */
    private fun isDefined(expression: Expr, variable: String, x: BigDecimal): Boolean {
        val parts = expression.collectAll { part ->
            when (part) {
                is Expr.Power -> {
                    val n = part.exponent.rational
                    part.base.contains(variable) && n != null && !n.isInteger && n.denominator.isEven
                }
                is Expr.Function -> (part.function == MathFunction.Ln || part.function == MathFunction.Log) &&
                    part.arguments[0].contains(variable)
                else -> false
            }
        }
        for (part in parts) {
            val inside = when (part) {
                is Expr.Power -> part.base
                is Expr.Function -> part.arguments[0]
                else -> continue
            }
            val value = try {
                inside.approximation(precision = 40, values = mapOf(variable to x))
            } catch (_: MathException) {
                return false
            }
            if (value.isNegative && !value.isZero && (value.decimalOrder ?: Int.MIN_VALUE) >= -30) return false
        }
        return true
    }

    fun verifies(value: SolvedValue, expression: Expr, variable: String): Boolean {
        val approximation = value.approximation ?: return false
        if (!approximation.isReal || !isDefined(expression, variable, approximation.real)) return false
        val exact = value.exact
        if (exact != null) {
            val substituted = expression.substituting(variable, exact) ?: return false
            if (substituted.isZero) return true
            val result = try {
                substituted.approximation(precision = 40)
            } catch (_: MathException) {
                return false
            }
            return result.isZero || (result.decimalOrder ?: Int.MIN_VALUE) < -30
        }
        val result = try {
            expression.approximation(precision = 40, values = mapOf(variable to approximation.real))
        } catch (_: MathException) {
            return false
        }
        return result.isZero || (result.decimalOrder ?: Int.MIN_VALUE) < -20
    }

    fun realSolutions(expression: Expr, variable: String): List<SolvedValue>? {
        val solved = EquationSolver.solve(expression, variable) ?: return null
        return when (solved) {
            is Solved.Values -> solved.values.filter { it.isReal }
            is Solved.None -> emptyList()
            else -> null
        }
    }
}

internal object AbsoluteValueEquations {
    private fun isAbsolute(expression: Expr): Boolean =
        expression is Expr.Function && expression.function == MathFunction.Abs

    fun solve(expression: Expr, variable: String): List<SolvedValue>? {
        val hasUnknownInside = expression.collectAll { part ->
            part is Expr.Function && part.function == MathFunction.Abs && part.arguments[0].contains(variable)
        }.isNotEmpty()
        if (!hasUnknownInside) return null
        return solveRange(expression, variable, lower = null, upper = null)
    }

    private fun solveRange(
        expression: Expr,
        variable: String,
        lower: BigDecimal?,
        upper: BigDecimal?,
    ): List<SolvedValue>? {
        val innermost = expression.collectAll { part ->
            part is Expr.Function &&
                part.function == MathFunction.Abs &&
                part.arguments[0].contains(variable) &&
                part.arguments[0].collectAll(::isAbsolute).isEmpty()
        }
        if (innermost.isEmpty()) {
            val roots = TranscendentalSolver.realSolutions(expression, variable) ?: return null
            return roots.filter { inside(it, lower, upper) }
        }

        val rawBreakpoints = ArrayList<SolvedValue>()
        for (atom in innermost) {
            if (atom !is Expr.Function) return null
            val (numerator, denominators) = atom.arguments[0].together(variable = variable) ?: return null
            val polynomial = numerator.polynomial(variable = variable) ?: return null
            val polynomials = ArrayList<Polynomial>(1 + denominators.size)
            polynomials.add(polynomial)
            for (denominator in denominators) {
                val base = denominator.base.polynomial(variable = variable) ?: return null
                polynomials.add(base)
            }
            for (p in polynomials) {
                if (p.degree >= 1) {
                    val roots = EquationSolver.roots(p) ?: return null
                    rawBreakpoints.addAll(roots.filter { it.isReal })
                }
            }
        }
        val breakpoints = EquationSolver.sortedAndDistinct(rawBreakpoints)
        val points = breakpoints.mapNotNull { it.realValue }

        val candidates = ArrayList<SolvedValue>()
        for (stretch in 0..points.size) {
            val low = if (stretch == 0) null else points[stretch - 1]
            val high = if (stretch == points.size) null else points[stretch]
            val from = listOfNotNull(low, lower).maxOrNull()
            val to = listOfNotNull(high, upper).minOrNull()
            if (from != null && to != null && from > to) continue

            val test = testPoint(low, high)
            var unresolved = false
            val resolved = expression.replacing { part ->
                if (part !in innermost || part !is Expr.Function) return@replacing null
                val value = try {
                    part.arguments[0].approximation(precision = 40, values = mapOf(variable to test))
                } catch (_: MathException) {
                    unresolved = true
                    return@replacing null
                }
                if (value.isNegative) -part.arguments[0] else part.arguments[0]
            }
            if (unresolved || resolved == null || resolved == expression) continue
            val found = solveRange(resolved, variable, lower = from, upper = to) ?: return null
            candidates.addAll(found)
        }
        return candidates
    }

    private fun inside(value: SolvedValue, lower: BigDecimal?, upper: BigDecimal?): Boolean {
        val real = value.realValue ?: return false
        val slack = BigDecimal(BigInt.ONE, -35) * maxOf(BigDecimal(1), real.magnitude)
        if (lower != null && real < lower - slack) return false
        if (upper != null && real > upper + slack) return false
        return true
    }

    private fun testPoint(low: BigDecimal?, high: BigDecimal?): BigDecimal = when {
        low == null && high == null -> BigDecimal(0)
        low != null && high == null -> low + BigDecimal(1)
        low == null && high != null -> high - BigDecimal(1)
        else -> try {
            (low!! + high!!).dividedBy(BigDecimal(2), precision = 50)
        } catch (_: MathException) {
            low!!
        }
    }
}

internal object ExponentialEquations {
    private data class PowerTerm(
        val atom: Expr,
        val base: Expr,
        val coefficient: Rational,
        val constant: Expr,
    )

    fun solve(expression: Expr, variable: String): List<SolvedValue>? {
        val atoms = expression.collect { part ->
            part is Expr.Power && !part.base.contains(variable) && part.exponent.contains(variable)
        }
        if (atoms.isEmpty()) return null

        val powers = ArrayList<PowerTerm>(atoms.size)
        for (atom in atoms) {
            if (atom !is Expr.Power) return null
            val (c, d) = atom.exponent.linear(variable) ?: return null
            val value = atom.base.realValue ?: return null
            if (value.signum <= 0 || value == BigDecimal(1)) return null
            powers.add(PowerTerm(atom = atom, base = atom.base, coefficient = c, constant = d))
        }

        val common = powers[0].base
        val exponents = ArrayList<Rational>(powers.size)
        for (power in powers) {
            if (power.base == common) {
                exponents.add(Rational.ONE)
            } else if (power.base is Expr.Number && common is Expr.Number) {
                val k = NumberTheory.exactLogarithm(value = power.base.value, base = common.value) ?: return null
                exponents.add(k)
            } else {
                return null
            }
        }

        // g^(k(cx + d)) = g^(kd) · t^(k·c/G), with t = g^(Gx) and G the largest step that keeps every power whole, so
        // that the equation in t is of the lowest degree (e^(3x) alone is t, not t³).
        var denominator = BigInt.ONE
        var numerator = BigInt.ZERO
        for ((power, k) in powers.zip(exponents)) {
            val u = k * power.coefficient
            denominator = denominator / BigInt.gcd(denominator, u.denominator) * u.denominator
            numerator = BigInt.gcd(numerator, u.numerator)
        }
        val parts = denominator.asInt ?: return null
        if (numerator.isZero || parts > 12) return null
        val step = Rational(numerator, denominator)
        val t = "t"
        if (expression.contains(t)) return null

        val replaced = expression.replacing { part ->
            val index = powers.indexOfFirst { it.atom == part }
            if (index < 0) return@replacing null
            val power = powers[index]
            val times = exponents[index] * power.coefficient * step.reciprocal
            try {
                val offset = common.raisedTo(power.constant * Expr.Number(exponents[index]))
                val unknown = Expr.Symbol(t).raisedTo(Expr.Number(times))
                offset * unknown
            } catch (_: MathException) {
                null
            }
        }
        var equation = replaced ?: return null
        if (equation.contains(variable)) return null

        val lowest = lowestPower(t, equation)
        if (lowest != null && lowest < 0) {
            val factor = try {
                Expr.Symbol(t).raisedTo(Expr.integer(-lowest))
            } catch (_: MathException) {
                null
            }
            if (factor != null) {
                equation = (equation * factor).expanded()
            }
        }
        val solved = TranscendentalSolver.realSolutions(equation, t) ?: return null

        val results = ArrayList<SolvedValue>()
        for (root in solved) {
            val exact = root.exact ?: continue
            val value = root.realValue ?: continue
            if (value.signum <= 0) continue
            val logarithm: Expr = try {
                if (common == Expr.E) {
                    Expr.apply(MathFunction.Ln, listOf(exact))
                } else {
                    Expr.apply(MathFunction.Log, listOf(exact, common))
                }
            } catch (_: MathException) {
                continue
            }
            SolvedValue.exact(Expr.Number(step.reciprocal) * logarithm)?.let { results.add(it) }
        }
        return results
    }

    private fun lowestPower(name: String, expression: Expr): Int? {
        var lowest: Int? = null
        fun visit(part: Expr) {
            when (part) {
                is Expr.Symbol -> {
                    if (part.name == name) lowest = minOf(lowest ?: 1, 1)
                }
                is Expr.Power -> {
                    val base = part.base
                    val n = part.exponent.rational
                    if (base is Expr.Symbol && base.name == name && n != null && n.isInteger) {
                        val whole = n.numerator.asInt
                        if (whole != null) {
                            lowest = minOf(lowest ?: whole, whole)
                        }
                    } else {
                        visit(part.base)
                        visit(part.exponent)
                    }
                }
                is Expr.Sum -> part.terms.forEach(::visit)
                is Expr.Product -> part.factors.forEach(::visit)
                is Expr.Function -> part.arguments.forEach(::visit)
                else -> Unit
            }
        }
        visit(expression)
        return lowest
    }
}

internal object LogarithmicEquations {
    fun solve(expression: Expr, variable: String): List<SolvedValue>? {
        val logarithms = expression.collect { part ->
            when (part) {
                is Expr.Function -> when (part.function) {
                    MathFunction.Ln -> part.arguments[0].contains(variable)
                    MathFunction.Log -> part.arguments[0].contains(variable) && !part.arguments[1].contains(variable)
                    else -> false
                }
                else -> false
            }
        }
        if (logarithms.isEmpty()) return null

        val natural = expression.replacing { part ->
            if (part !in logarithms || part !is Expr.Function) return@replacing null
            if (part.function != MathFunction.Log) return@replacing part
            try {
                val ln = Expr.apply(MathFunction.Ln, listOf(part.arguments[0]))
                val base = Expr.apply(MathFunction.Ln, listOf(part.arguments[1]))
                ln.dividedBy(base)
            } catch (_: MathException) {
                null
            }
        } ?: return null

        val atoms = natural.collect { part ->
            part is Expr.Function && part.function == MathFunction.Ln && part.arguments[0].contains(variable)
        }
        if (atoms.isEmpty()) return null

        val names = atoms.indices.map { "l$it" }
        if (names.any { natural.contains(it) }) return null
        val linear = natural.replacing { part ->
            val idx = atoms.indexOf(part)
            if (idx >= 0) Expr.Symbol(names[idx]) else null
        }?.expanded() ?: return null

        // A polynomial in one logarithm (`ln²x + 5 ln x − 1`): the values of the logarithm first, then where it has them.
        if (atoms.size == 1) {
            val polynomial = linear.polynomial(names[0])
            if (polynomial != null && polynomial.degree >= 2) return byValues(atoms[0], polynomial, variable)
        }

        val coefficients = ArrayList<Expr>(names.size)
        var rest = linear
        for (name in names) {
            val polynomial = rest.polynomial(name) ?: return null
            if (polynomial.degree != 1) return null
            coefficients.add(polynomial.coefficients[1])
            rest = polynomial.coefficients[0]
        }
        if (rest.freeSymbols.isNotEmpty() || coefficients.any { it.freeSymbols.isNotEmpty() }) return null

        val ratios = ArrayList<Rational>(coefficients.size)
        for (coefficient in coefficients) {
            val ratio = try {
                coefficient.dividedBy(coefficients[0])
            } catch (_: MathException) {
                return null
            }
            val value = ratio.rational ?: return null
            ratios.add(value)
        }
        var denominator = BigInt.ONE
        for (ratio in ratios) {
            denominator = denominator / BigInt.gcd(denominator, ratio.denominator) * ratio.denominator
        }
        val multiple = denominator.asInt ?: return null
        if (multiple > 6) return null

        val delta = try {
            (-rest).dividedBy(coefficients[0])
        } catch (_: MathException) {
            return null
        }
        val target = try {
            makePower(Expr.E, delta).raisedTo(Expr.integer(multiple))
        } catch (_: MathException) {
            return null
        }

        val top = ArrayList<Expr>()
        val bottom = ArrayList<Expr>()
        for ((argument, ratio) in atoms.zip(ratios)) {
            if (argument !is Expr.Function) return null
            val n = (ratio * Rational(multiple)).numerator
            val whole = n.asInt ?: return null
            if (whole == Int.MIN_VALUE) return null
            val power = try {
                argument.arguments[0].raisedTo(Expr.integer(abs(whole)))
            } catch (_: MathException) {
                return null
            }
            if (whole > 0) top.add(power) else bottom.add(power)
        }
        val equation = (makeProduct(top) - target * makeProduct(bottom)).expanded()
        return TranscendentalSolver.realSolutions(equation, variable)
    }

    private fun byValues(atom: Expr, polynomial: Polynomial, variable: String): List<SolvedValue>? {
        if (atom !is Expr.Function || polynomial.coefficients.any { it.freeSymbols.isNotEmpty() }) return null
        val roots = EquationSolver.roots(polynomial) ?: return null
        val results = ArrayList<SolvedValue>()
        for (root in roots) {
            if (!root.isReal) continue
            val exact = root.exact ?: return null
            val equation = (atom.arguments[0] - makePower(Expr.E, exact)).expanded()
            results.addAll(TranscendentalSolver.realSolutions(equation, variable) ?: return null)
        }
        return results
    }
}

internal object RadicalEquations {
    private fun isRadical(expression: Expr, variable: String): Boolean {
        if (expression !is Expr.Power) return false
        val n = expression.exponent.rational ?: return false
        return !n.isInteger && expression.base.contains(variable)
    }

    fun solve(expression: Expr, variable: String): List<SolvedValue>? {
        val radicals = expression.collect { isRadical(it, variable) }
        if (radicals.isEmpty()) return null

        val bases = ArrayList<Expr>()
        for (radical in radicals) {
            if (radical is Expr.Power && radical.base !in bases) {
                bases.add(radical.base)
            }
        }
        val order = ArrayList<Int>(bases.size)
        for (base in bases) {
            var common = 1
            for (radical in radicals) {
                if (radical !is Expr.Power || radical.base != base) continue
                val n = radical.exponent.rational ?: return null
                val q = n.denominator.asInt ?: return null
                common = common / gcd(common, q) * q
            }
            if (common > 3) return null
            order.add(common)
        }
        val names = bases.indices.map { "r$it" }
        if (names.any { expression.contains(it) }) return null

        var current = expression.replacing { part ->
            if (part !is Expr.Power) return@replacing null
            val n = part.exponent.rational ?: return@replacing null
            if (n.isInteger) return@replacing null
            val index = bases.indexOf(part.base)
            if (index < 0) return@replacing null
            val times = n * Rational(order[index])
            if (!times.isInteger) return@replacing null
            try {
                Expr.Symbol(names[index]).raisedTo(Expr.Number(times))
            } catch (_: MathException) {
                null
            }
        } ?: return null

        for (index in bases.indices) {
            current = eliminate(names[index], order = order[index], base = bases[index], expression = current)
                ?: return null
        }
        return TranscendentalSolver.realSolutions(current, variable)
    }

    private fun eliminate(name: String, order: Int, base: Expr, expression: Expr): Expr? {
        var scaled = expression
        val symbol = Expr.Symbol(name)
        val negative = lowestPower(name, expression)
        if (negative != null && negative < 0) {
            val factor = try {
                symbol.raisedTo(Expr.integer(-negative))
            } catch (_: MathException) {
                return null
            }
            scaled = (expression * factor).expanded()
        }
        val polynomial = scaled.polynomial(name) ?: return null

        val reduced = List(order) { ArrayList<Expr>() }
        for ((power, coefficient) in polynomial.coefficients.withIndex()) {
            val times = try {
                base.raisedTo(Expr.integer(power / order))
            } catch (_: MathException) {
                return null
            }
            reduced[power % order].add(coefficient * times)
        }
        val c = reduced.map { makeSum(it).expanded() }
        if (order == 2) {
            return (c[0] * c[0] - c[1] * c[1] * base).expanded()
        }
        val c0 = c[0]
        val c1 = c[1]
        val c2 = c[2]
        val b2 = (base * base).expanded()
        val norm = c0 * c0 * c0 + c1 * c1 * c1 * base + c2 * c2 * c2 * b2 - Expr.integer(3) * c0 * c1 * c2 * base
        return norm.expanded()
    }

    private fun lowestPower(name: String, expression: Expr): Int? {
        var lowest: Int? = null
        fun visit(part: Expr) {
            when (part) {
                is Expr.Power -> {
                    val base = part.base
                    val n = part.exponent.rational
                    if (base is Expr.Symbol && base.name == name && n != null && n.isInteger) {
                        val whole = n.numerator.asInt
                        if (whole != null) {
                            lowest = minOf(lowest ?: whole, whole)
                        }
                    } else {
                        visit(part.base)
                        visit(part.exponent)
                    }
                }
                is Expr.Symbol -> {
                    if (part.name == name) lowest = minOf(lowest ?: 1, 1)
                }
                is Expr.Sum -> part.terms.forEach(::visit)
                is Expr.Product -> part.factors.forEach(::visit)
                is Expr.Function -> part.arguments.forEach(::visit)
                else -> Unit
            }
        }
        visit(expression)
        return lowest
    }

    private fun gcd(a: Int, b: Int): Int = if (b == 0) a else gcd(b, a % b)
}
