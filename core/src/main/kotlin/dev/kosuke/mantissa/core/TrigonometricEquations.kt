package dev.kosuke.mantissa.core

import kotlin.math.abs

/** Symbolic trigonometric equation solver producing periodic solution families. */
internal object TrigonometricEquations {
    private data class Angle(
        val function: MathFunction,
        val slope: Expr,
        val offset: Expr,
    )

    private data class AngleFamily(
        val offset: Expr,
        val period: Expr,
    )

    private val twoPi: Expr = Expr.integer(2) * Expr.PI

    private val s = Expr.Symbol("ts")
    private val c = Expr.Symbol("tc")

    /** The equation rewritten in `S = sin ψ` and `C = cos ψ`, with its denominators cleared. */
    private class Rewritten(
        val base: Expr,
        val equation: Expr,
        /** It has a tangent or a denominator, so there are values of x at which it is not defined. */
        val hasGaps: Boolean,
    )

    private fun rewritten(expression: Expr, variable: String): Rewritten? {
        val atoms = expression.collect { part ->
            part is Expr.Function &&
                (part.function == MathFunction.Sin || part.function == MathFunction.Cos || part.function == MathFunction.Tan) &&
                part.arguments[0].contains(variable)
        }
        if (atoms.isEmpty()) return null

        val angles = ArrayList<Angle>(atoms.size)
        for (atom in atoms) {
            if (atom !is Expr.Function) return null
            val polynomial = atom.arguments[0].polynomial(variable) ?: return null
            if (polynomial.degree != 1) return null
            angles.add(
                Angle(
                    function = atom.function,
                    slope = polynomial.coefficients[1],
                    offset = polynomial.coefficients[0],
                ),
            )
        }
        val base = angles.minWithOrNull { a, b ->
            val magA = (a.slope.realValue ?: BigDecimal(0)).magnitude
            val magB = (b.slope.realValue ?: BigDecimal(0)).magnitude
            magA.compareTo(magB)
        }?.slope ?: return null
        val baseValue = base.realValue ?: return null
        if (baseValue.isZero) return null

        val multiples = ArrayList<Int>(angles.size)
        for (angle in angles) {
            val ratio = try {
                angle.slope.dividedBy(base)
            } catch (_: MathException) {
                return null
            }
            val m = ratio.rational ?: return null
            if (!m.isInteger) return null
            val whole = m.numerator.asInt ?: return null
            if (whole == 0 || abs(whole) > 8) return null
            multiples.add(whole)
        }

        if (expression.contains("ts") || expression.contains("tc")) return null
        val cache = HashMap<Int, Pair<Expr, Expr>>()

        fun multipleAngle(m: Int): Pair<Expr, Expr>? {
            cache[m]?.let { return it }
            val power = try {
                (c + Expr.I * s).raisedTo(Expr.integer(m))
            } catch (_: MathException) {
                return null
            }
            val parts = power.expanded().complexParts() ?: return null
            cache[m] = parts
            return parts
        }

        fun sineAndCosine(index: Int): Pair<Expr, Expr>? {
            val m = multiples[index]
            val (cosM, sinM) = multipleAngle(abs(m)) ?: return null
            val cosQ = try {
                Expr.apply(MathFunction.Cos, listOf(angles[index].offset))
            } catch (_: MathException) {
                return null
            }
            val sinQ = try {
                Expr.apply(MathFunction.Sin, listOf(angles[index].offset))
            } catch (_: MathException) {
                return null
            }
            val sinMultiple = if (m < 0) -sinM else sinM
            return (sinMultiple * cosQ + cosM * sinQ) to (cosM * cosQ - sinMultiple * sinQ)
        }

        var failed = false
        val replaced = expression.replacing { part ->
            val index = atoms.indexOf(part)
            if (index < 0) return@replacing null
            val (sin, cos) = sineAndCosine(index) ?: run {
                failed = true
                return@replacing null
            }
            when (angles[index].function) {
                MathFunction.Sin -> sin
                MathFunction.Cos -> cos
                else -> sin * makePower(cos.expanded(), Expr.MINUS_ONE)
            }
        }
        if (failed || replaced == null || replaced.contains(variable)) return null

        val denominators = LinkedHashMap<Expr, Int>()
        for (power in replaced.collectAll { part ->
            if (part is Expr.Power) {
                val r = part.exponent.rational
                r != null && r.isInteger && r.signum < 0
            } else {
                false
            }
        }) {
            if (power is Expr.Power) {
                val n = power.exponent.rational?.numerator?.asInt ?: continue
                if (n == Int.MIN_VALUE) return null
                denominators[power.base] = maxOf(denominators[power.base] ?: 0, -n)
            }
        }
        var cleared: Expr = replaced
        for ((denomBase, power) in denominators) {
            val factor = try {
                denomBase.raisedTo(Expr.integer(power))
            } catch (_: MathException) {
                return null
            }
            cleared *= factor
        }
        // The tangent is looked for by itself: in `tan x cos x` its denominator has already cancelled.
        val hasGaps = denominators.isNotEmpty() || angles.any { it.function == MathFunction.Tan }
        return Rewritten(base = base, equation = cleared.expanded(), hasGaps = hasGaps)
    }

    fun solve(expression: Expr, variable: String): Solved? {
        // `sin(x − 4) = 0` is x = 4 + πn: spreading it into sin x and cos x would give `atan(sin 4 / cos 4)` for the 4.
        byFunction(expression, variable) { _, offset -> !offset.isZero }
            ?.let { return checked(it, expression, variable) }
        byAngle(expression, variable)?.let { return checked(it, expression, variable) }
        byFunction(expression, variable) { function, _ -> function == MathFunction.Tan }
            ?.let { return checked(it, expression, variable) }
        // `sin 3x = cos x` has roots no polynomial in one sine or tangent can name, but the formulas give them.
        twoTerms(expression, variable)?.let { return checked(it, expression, variable) }
        return null
    }

    private fun byAngle(expression: Expr, variable: String): List<PeriodicSolution>? {
        val rewritten = rewritten(expression, variable) ?: return null
        val angleFamilies = solveForAngle(rewritten.equation, s, c) ?: return null
        // x = ψ / a.
        val scale = makePower(rewritten.base, Expr.MINUS_ONE)
        return angleFamilies.map { angle ->
            PeriodicSolution(
                offset = (angle.offset * scale).expanded(),
                period = (angle.period * scale).expanded(),
            )
        }
    }

    /**
     * An equation in one sine, cosine or tangent of `u = ax + q` alone (`tan²x + 3 tan x = 1`, `sin(x − 4) = 1/2`): the
     * values of the function, then every `u` that has them.
     */
    private fun byFunction(
        expression: Expr,
        variable: String,
        applies: (MathFunction, Expr) -> Boolean,
    ): List<PeriodicSolution>? {
        val atoms = expression.collect { part ->
            part is Expr.Function &&
                (part.function == MathFunction.Sin || part.function == MathFunction.Cos || part.function == MathFunction.Tan) &&
                part.arguments[0].contains(variable)
        }
        if (atoms.size != 1) return null
        val atom = atoms[0] as? Expr.Function ?: return null
        val function = atom.function
        val angle = atom.arguments[0].polynomial(variable) ?: return null
        if (angle.degree != 1 || !applies(function, angle.coefficients[0]) || expression.contains("tt")) return null
        val replaced = expression.replacing { if (it == atom) Expr.Symbol("tt") else null } ?: return null
        if (replaced.contains(variable)) return null
        // What the denominators rule out is dropped when the families are checked.
        val (numerator, denominators) = replaced.together(variable = "tt") ?: return null
        val polynomial = numerator.polynomial("tt") ?: return null
        if (polynomial.degree < 1 || polynomial.coefficients.any { it.freeSymbols.isNotEmpty() }) return null
        val roots = EquationSolver.roots(polynomial) ?: return null
        val slope = angle.coefficients[1].realValue ?: return null
        if (slope.isZero) return null
        val inverse = try {
            Expr.ONE.dividedBy(angle.coefficients[1])
        } catch (_: MathException) {
            return null
        }
        val turn = if (function == MathFunction.Tan) Expr.PI else twoPi
        val period = (turn * (if (slope.isNegative) -inverse else inverse)).expanded()
        val families = ArrayList<PeriodicSolution>()
        for (root in roots) {
            if (!root.isReal) continue
            // No angle has a sine or cosine beyond 1.
            val real = root.approximation?.real
            if (function != MathFunction.Tan && real != null && real.magnitude > BigDecimal(1)) continue
            val exact = root.exact ?: return null
            val inverseFunction = when (function) {
                MathFunction.Sin -> MathFunction.Asin
                MathFunction.Cos -> MathFunction.Acos
                else -> MathFunction.Atan
            }
            val principal = try {
                Expr.apply(inverseFunction, listOf(exact))
            } catch (_: MathException) {
                return null
            }
            val values = when (function) {
                MathFunction.Sin -> listOf(principal, Expr.PI - principal)
                MathFunction.Cos -> listOf(principal, -principal)
                else -> listOf(principal)
            }
            for (value in values) {
                val offset = ((value - angle.coefficients[0]) * inverse).expanded()
                families.add(PeriodicSolution(offset = offset, period = period))
            }
        }
        // Where the tangent has a pole, a fraction in it may still have a limit of zero (`cot u`): that angle is a
        // candidate too.
        if (function == MathFunction.Tan && denominators.isNotEmpty()) {
            val offset = ((Expr.PI * Expr.fraction(1, 2) - angle.coefficients[0]) * inverse).expanded()
            families.add(PeriodicSolution(offset = offset, period = period))
        }
        return families
    }

    private data class Term(
        val coefficient: Rational,
        val function: MathFunction,
        val argument: Expr,
    )

    /** `±sin u ± sin v`, `±cos u ± cos v` or `±sin u ± cos v` with `u` and `v` linear: two linear equations modulo 2π. */
    private fun twoTerms(expression: Expr, variable: String): List<PeriodicSolution>? {
        if (expression !is Expr.Sum || expression.terms.size != 2) return null
        fun parts(term: Expr): Term? {
            var coefficient = Rational.ONE
            var rest = term
            if (term is Expr.Product && term.factors.size == 2) {
                val number = term.factors[0]
                if (number is Expr.Number) {
                    coefficient = number.value
                    rest = term.factors[1]
                }
            }
            if (rest !is Expr.Function || (rest.function != MathFunction.Sin && rest.function != MathFunction.Cos)) {
                return null
            }
            val linear = rest.arguments[0].polynomial(variable) ?: return null
            if (linear.degree > 1) return null
            return Term(coefficient, rest.function, rest.arguments[0])
        }
        var first = parts(expression.terms[0]) ?: return null
        var second = parts(expression.terms[1]) ?: return null
        val same = when (first.coefficient) {
            second.coefficient -> false // F(u) + G(v) = 0, so F(u) = −G(v)
            -second.coefficient -> true
            else -> return null
        }
        if (first.function == MathFunction.Cos && second.function == MathFunction.Sin) {
            first = second.also { second = first }
        }
        val u = first.argument
        var v = second.argument
        val halfTurn = Expr.PI * Expr.fraction(1, 2)
        val branches = when {
            first.function == MathFunction.Sin && second.function == MathFunction.Sin -> {
                if (!same) v = -v
                listOf(u - v, u + v - Expr.PI)
            }
            first.function == MathFunction.Cos && second.function == MathFunction.Cos -> {
                if (!same) v += Expr.PI
                listOf(u - v, u + v)
            }
            else -> {
                if (!same) v += Expr.PI
                listOf(halfTurn - u - v, halfTurn - u + v)
            }
        }

        val families = ArrayList<PeriodicSolution>()
        for (branch in branches) {
            // α x + β = 2πn.
            val linear = branch.expanded().polynomial(variable) ?: return null
            if (linear.degree > 1) return null
            val beta = linear.coefficients.firstOrNull() ?: Expr.ZERO
            if (linear.degree == 0) {
                // No x left: every x or none. Every x is an identity, which is asked about separately.
                val turns = try {
                    beta.dividedBy(twoPi)
                } catch (_: MathException) {
                    return null
                }
                if (turns.rational?.isInteger == true) return null
                continue
            }
            val alpha = linear.coefficients[1]
            val slope = alpha.realValue ?: return null
            if (slope.isZero) return null
            val inverse = try {
                Expr.ONE.dividedBy(alpha)
            } catch (_: MathException) {
                return null
            }
            val offset = (-beta * inverse).expanded()
            val period = (twoPi * (if (slope.isNegative) -inverse else inverse)).expanded()
            families.add(PeriodicSolution(offset = offset, period = period))
        }
        return families
    }

    private fun checked(found: List<PeriodicSolution>, expression: Expr, variable: String): Solved {
        var families = merged(found.map(::normalised))
        families = families.filter { family ->
            (-2..2).all { n ->
                val value = SolvedValue.exact(family.offset + family.period * Expr.integer(n)) ?: return@all false
                TranscendentalSolver.verifies(value, expression, variable)
            }
        }
        families = families.sortedWith { a, b ->
            val offA = a.offsetApproximation ?: BigDecimal(0)
            val offB = b.offsetApproximation ?: BigDecimal(0)
            offA.compareTo(offB)
        }
        return if (families.isEmpty()) {
            Solved.None(variable = variable)
        } else {
            Solved.Periodic(variable = variable, families = families)
        }
    }

    enum class Identity {
        Everywhere,
        ExceptWhereUndefined,
    }

    /**
     * Whether the equation is true of every angle (`sin²x + cos²x = 1`): written as A(C) + S·B(C) by S² = 1 − C², both parts
     * vanish. [solve] finds no root in such an equation, which reads 0 = 0, so the caller has to ask.
     */
    fun identity(expression: Expr, variable: String): Identity? {
        val rewritten = rewritten(expression, variable) ?: return null
        val polynomial = rewritten.equation.polynomial(s.name) ?: return null
        var even: Expr = Expr.ZERO
        var odd: Expr = Expr.ZERO
        for ((power, coefficient) in polynomial.coefficients.withIndex()) {
            val factor = try {
                (Expr.ONE - c * c).raisedTo(Expr.integer(power / 2))
            } catch (_: MathException) {
                return null
            }
            if (power % 2 == 0) even += coefficient * factor else odd += coefficient * factor
        }
        if (!even.expanded().isZero || !odd.expanded().isZero) return null
        return if (rewritten.hasGaps) Identity.ExceptWhereUndefined else Identity.Everywhere
    }

    private fun solveForAngle(equation: Expr, s: Expr.Symbol, c: Expr.Symbol): List<AngleFamily>? {
        val sName = s.name
        val cName = c.name

        reducedToOne(equation, keep = sName, eliminate = cName)?.let { polynomial ->
            return sineFamilies(polynomial)
        }
        reducedToOne(equation, keep = cName, eliminate = sName)?.let { polynomial ->
            return cosineFamilies(polynomial)
        }
        linearCombination(equation, sName, cName)?.let { return it }
        return halfAngleFamilies(equation, sName, cName)
    }

    private fun reducedToOne(equation: Expr, keep: String, eliminate: String): Polynomial? {
        val polynomial = equation.polynomial(eliminate) ?: return null
        val one = Expr.Symbol(keep)
        val total = ArrayList<Expr>()
        for ((power, coefficient) in polynomial.coefficients.withIndex()) {
            if (power % 2 == 1) {
                if (!coefficient.isZero) return null
                continue
            }
            val factor = try {
                (Expr.ONE - one * one).raisedTo(Expr.integer(power / 2))
            } catch (_: MathException) {
                return null
            }
            total.add(coefficient * factor)
        }
        return makeSum(total).expanded().polynomial(keep)
    }

    private fun sineFamilies(polynomial: Polynomial): List<AngleFamily>? {
        val roots = realRoots(polynomial) ?: return null
        val families = ArrayList<AngleFamily>()
        for (root in roots) {
            val value = root.realValue ?: continue
            if (value.magnitude > BigDecimal(1)) continue
            // A root with no exact form leaves no way to write its family, and an answer without it would be wrong.
            val exact = root.exact ?: return null
            val arcsine = try {
                Expr.apply(MathFunction.Asin, listOf(exact))
            } catch (_: MathException) {
                return null
            }
            families.add(AngleFamily(offset = arcsine, period = twoPi))
            if (value.magnitude != BigDecimal(1)) {
                families.add(AngleFamily(offset = Expr.PI - arcsine, period = twoPi))
            }
        }
        return families
    }

    private fun cosineFamilies(polynomial: Polynomial): List<AngleFamily>? {
        val roots = realRoots(polynomial) ?: return null
        val families = ArrayList<AngleFamily>()
        for (root in roots) {
            val value = root.realValue ?: continue
            if (value.magnitude > BigDecimal(1)) continue
            val exact = root.exact ?: return null
            val arccosine = try {
                Expr.apply(MathFunction.Acos, listOf(exact))
            } catch (_: MathException) {
                return null
            }
            families.add(AngleFamily(offset = arccosine, period = twoPi))
            if (value.magnitude != BigDecimal(1)) {
                families.add(AngleFamily(offset = -arccosine, period = twoPi))
            }
        }
        return families
    }

    private fun realRoots(polynomial: Polynomial): List<SolvedValue>? {
        if (polynomial.degree < 1) return emptyList()
        val roots = EquationSolver.roots(polynomial) ?: return null
        return roots.filter { it.isReal }
    }

    private fun linearCombination(equation: Expr, sName: String, cName: String): List<AngleFamily>? {
        val inS = equation.polynomial(sName) ?: return null
        if (inS.degree != 1) return null
        val inC = inS.coefficients[0].polynomial(cName) ?: return null
        if (inC.degree > 1) return null

        val a = inS.coefficients[1]
        val b = if (inC.degree == 1) inC.coefficients[1] else Expr.ZERO
        val d = inC.coefficients.firstOrNull() ?: Expr.ZERO
        if (a.freeSymbols.isNotEmpty() || b.freeSymbols.isNotEmpty() || d.freeSymbols.isNotEmpty() || b.isZero) {
            return null
        }
        val aValue = a.realValue ?: return null

        val radius = makePower((a * a + b * b).expanded(), Expr.fraction(1, 2))
        val phase = try {
            val ratio = b.dividedBy(a)
            Expr.apply(MathFunction.Atan, listOf(ratio))
        } catch (_: MathException) {
            return null
        }
        val sign = if (aValue.isNegative) Expr.MINUS_ONE else Expr.ONE
        val target = try {
            (-d).dividedBy(radius * sign)
        } catch (_: MathException) {
            return null
        }
        val value = target.realValue ?: return null
        if (value.magnitude > BigDecimal(1)) return emptyList()
        val arcsine = try {
            Expr.apply(MathFunction.Asin, listOf(target))
        } catch (_: MathException) {
            return emptyList()
        }
        val families = ArrayList<AngleFamily>(2)
        families.add(AngleFamily(offset = arcsine - phase, period = twoPi))
        if (value.magnitude != BigDecimal(1)) {
            families.add(AngleFamily(offset = Expr.PI - arcsine - phase, period = twoPi))
        }
        return families
    }

    private fun halfAngleFamilies(equation: Expr, sName: String, cName: String): List<AngleFamily>? {
        val tau = Expr.Symbol("tau")
        val denominator = Expr.ONE + tau * tau
        val sines = try {
            (Expr.integer(2) * tau).dividedBy(denominator)
        } catch (_: MathException) {
            return null
        }
        val cosines = try {
            (Expr.ONE - tau * tau).dividedBy(denominator)
        } catch (_: MathException) {
            return null
        }
        val substituted = equation.substituting(sName, sines)?.substituting(cName, cosines) ?: return null
        val (numerator, _) = substituted.together(variable = "tau") ?: return null
        val polynomial = numerator.polynomial("tau") ?: return null

        val families = ArrayList<AngleFamily>()
        if (polynomial.degree >= 1) {
            val roots = EquationSolver.roots(polynomial) ?: return null
            for (root in roots) {
                if (!root.isReal) continue
                val exact = root.exact ?: return null
                val arctangent = try {
                    Expr.apply(MathFunction.Atan, listOf(exact))
                } catch (_: MathException) {
                    return null
                }
                families.add(AngleFamily(offset = Expr.integer(2) * arctangent, period = twoPi))
            }
        }
        val atPi = equation.substituting(sName, Expr.ZERO)?.substituting(cName, Expr.MINUS_ONE)
        if (atPi != null && atPi.isZeroValue) {
            families.add(AngleFamily(offset = Expr.PI, period = twoPi))
        }
        return families
    }

    private fun normalised(family: PeriodicSolution): PeriodicSolution {
        val offset = family.offsetApproximation ?: return family
        val period = family.periodApproximation ?: return family
        if (period.signum <= 0) return family
        val quotient = try {
            offset.dividedBy(period, precision = 40)
        } catch (_: MathException) {
            return family
        }
        val turns = quotient.floor
        if (turns.isZero) return family
        val shift = turns.asInt ?: return family
        return PeriodicSolution(
            offset = (family.offset - Expr.integer(shift) * family.period).expanded(),
            period = family.period,
        )
    }

    private fun merged(families: List<PeriodicSolution>): List<PeriodicSolution> {
        var current = families.distinctBy { it.period to it.offset }
        while (true) {
            val remaining = current.toMutableList()
            val result = ArrayList<PeriodicSolution>()
            var changed = false
            while (remaining.isNotEmpty()) {
                val first = remaining.removeAt(0)
                val half = (first.period * Expr.fraction(1, 2)).expanded()
                val index = remaining.indexOfFirst { other ->
                    other.period == first.period &&
                        ((other.offset - first.offset - half).expanded().isZeroValue ||
                            (first.offset - other.offset - half).expanded().isZeroValue)
                }
                if (index < 0) {
                    result.add(first)
                    continue
                }
                val other = remaining.removeAt(index)
                val otherVal = other.offset.realValue ?: BigDecimal(0)
                val firstVal = first.offset.realValue ?: BigDecimal(0)
                val lower = if (otherVal < firstVal) other.offset else first.offset
                result.add(normalised(PeriodicSolution(offset = lower, period = half)))
                changed = true
            }
            current = result
            if (!changed) return current
        }
    }
}
