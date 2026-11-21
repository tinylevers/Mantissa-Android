package dev.kosuke.mantissa.core

/** Univariate polynomial, rational, and transcendental inequality solver. */
internal object InequalitySolver {
    data class Constraint(
        val expression: Expr,
        val op: RelationOperator,
    )

    private data class Analysis(
        val numeratorRoots: List<SolvedValue>,
        val denominatorRoots: List<SolvedValue>,
        val boundaries: List<SolvedValue> = emptyList(),
    )

    private fun rationalAnalysis(expression: Expr, variable: String): Analysis? {
        val (numerator, denominators) = expression.together(variable = variable) ?: return null
        val polynomial = numerator.polynomial(variable = variable) ?: return null
        var numeratorRoots: List<SolvedValue> = emptyList()
        if (polynomial.degree >= 1) {
            val roots = EquationSolver.roots(polynomial) ?: return null
            numeratorRoots = roots.filter { it.isReal }
        }
        val denominatorRoots = ArrayList<SolvedValue>()
        for (denominator in denominators) {
            val base = denominator.base.polynomial(variable = variable) ?: return null
            if (base.degree < 1) return null
            val roots = EquationSolver.roots(base) ?: return null
            denominatorRoots.addAll(roots.filter { it.isReal })
        }
        return Analysis(numeratorRoots = numeratorRoots, denominatorRoots = denominatorRoots)
    }

    private fun generalAnalysis(expression: Expr, variable: String): Analysis? {
        val solved = EquationSolver.solve(expression, variable) ?: return null
        val roots: List<SolvedValue> = when (solved) {
            is Solved.Values -> solved.values.filter { it.isReal }
            is Solved.None -> emptyList()
            else -> return null
        }

        val boundaries = ArrayList<SolvedValue>()
        val edges = expression.collectAll { part ->
            when (part) {
                is Expr.Function ->
                    (part.function == MathFunction.Ln || part.function == MathFunction.Log) &&
                        part.arguments[0].contains(variable)
                is Expr.Power -> {
                    val n = part.exponent.rational
                    part.base.contains(variable) && n != null && (!n.isInteger || n.isNegative)
                }
                else -> false
            }
        }
        for (edge in edges) {
            val argument: Expr = when (edge) {
                is Expr.Function -> edge.arguments[0]
                is Expr.Power -> edge.base
                else -> continue
            }
            val polynomial = argument.together(variable = variable)?.numerator?.polynomial(variable = variable)
                ?: return null
            if (polynomial.degree >= 1) {
                val found = EquationSolver.roots(polynomial) ?: return null
                boundaries.addAll(found.filter { it.isReal })
            }
        }
        return Analysis(numeratorRoots = roots, denominatorRoots = emptyList(), boundaries = boundaries)
    }

    fun solve(constraints: List<Constraint>, variable: String): Solved? {
        val analyses = ArrayList<Analysis>(constraints.size)
        val rawCritical = ArrayList<SolvedValue>()
        val allowedSymbols = setOf(variable)
        for (constraint in constraints) {
            if (!allowedSymbols.containsAll(constraint.expression.freeSymbols)) return null
            val analysis = rationalAnalysis(constraint.expression, variable)
                ?: generalAnalysis(constraint.expression, variable)
                ?: return null
            analyses.add(analysis)
            rawCritical.addAll(analysis.numeratorRoots)
            rawCritical.addAll(analysis.denominatorRoots)
            rawCritical.addAll(analysis.boundaries)
        }
        val critical = EquationSolver.sortedAndDistinct(rawCritical)

        val points = ArrayList<BigDecimal>(critical.size)
        for (item in critical) {
            val real = item.approximation?.real ?: return null
            points.add(real)
        }
        val satisfied = ArrayList<Boolean>(2 * points.size + 1)
        val readings = Readings()
        for (element in 0..(2 * points.size)) {
            if (element % 2 == 1) {
                val point = critical[element / 2]
                satisfied.add(
                    constraints.indices.all { index ->
                        holds(point, constraints[index], analyses[index], variable, readings)
                    },
                )
            } else {
                val test = testPoint(element / 2, points)
                satisfied.add(
                    constraints.all { constraint ->
                        holdsBetween(test, constraint, variable, readings)
                    },
                )
            }
        }
        if (readings.failed) return null

        val intervals = ArrayList<SolvedInterval>()
        var start = 0
        while (start < satisfied.size) {
            if (!satisfied[start]) {
                start += 1
                continue
            }
            var end = start
            while (end + 1 < satisfied.size && satisfied[end + 1]) {
                end += 1
            }
            val lower: SolvedBound? = if (start == 0) {
                null
            } else {
                SolvedBound(
                    value = critical[if (start % 2 == 1) start / 2 else start / 2 - 1],
                    isClosed = start % 2 == 1,
                )
            }
            val upper: SolvedBound? = if (end == satisfied.size - 1) {
                null
            } else {
                SolvedBound(
                    value = critical[end / 2],
                    isClosed = end % 2 == 1,
                )
            }
            intervals.add(SolvedInterval(lower = lower, upper = upper))
            start = end + 1
        }

        if (intervals.isEmpty()) return Solved.None(variable = variable)
        if (intervals.size == 1 && intervals[0].lower == null && intervals[0].upper == null) {
            return Solved.Everything(variable = variable, excluding = emptyList())
        }
        return Solved.Intervals(variable = variable, intervals = intervals)
    }

    private fun holds(
        point: SolvedValue,
        constraint: Constraint,
        analysis: Analysis,
        variable: String,
        readings: Readings,
    ): Boolean {
        if (analysis.denominatorRoots.any { same(it, point) }) return false
        if (analysis.numeratorRoots.any { same(it, point) }) return satisfies(constraint.op, sign = 0)
        val real = point.approximation?.real ?: return false
        val s = sign(constraint.expression, real, variable, readings) ?: return false
        return satisfies(constraint.op, sign = s)
    }

    private fun holdsBetween(
        test: BigDecimal,
        constraint: Constraint,
        variable: String,
        readings: Readings,
    ): Boolean {
        val s = sign(constraint.expression, test, variable, readings) ?: return false
        return satisfies(constraint.op, sign = s)
    }

    private class Readings {
        var failed: Boolean = false
    }

    private fun sign(expression: Expr, value: BigDecimal, variable: String, readings: Readings): Int? {
        val result = try {
            expression.approximation(precision = 50, values = mapOf(variable to value))
        } catch (e: MathException) {
            if (e.error == MathError.Overflow || e.error == MathError.Unsupported) {
                readings.failed = true
            }
            return null
        }
        if (result.isZero) return 0
        val order = result.decimalOrder
        if (order != null && order < -30) return 0
        return if (result.isNegative) -1 else 1
    }

    fun satisfies(op: RelationOperator, sign: Int): Boolean = when (op) {
        RelationOperator.Less -> sign < 0
        RelationOperator.LessOrEqual -> sign <= 0
        RelationOperator.Greater -> sign > 0
        RelationOperator.GreaterOrEqual -> sign >= 0
        RelationOperator.Equal -> sign == 0
        RelationOperator.NotEqual -> sign != 0
    }

    private fun same(a: SolvedValue, b: SolvedValue): Boolean {
        val x = a.approximation?.real ?: return false
        val y = b.approximation?.real ?: return false
        val scale = maxOf(BigDecimal(1), x.magnitude)
        return (x - y).magnitude <= scale * BigDecimal(BigInt.ONE, -30)
    }

    private fun testPoint(stretch: Int, points: List<BigDecimal>): BigDecimal {
        if (points.isEmpty()) return BigDecimal(0)
        fun step(point: BigDecimal): BigDecimal {
            val half = point.magnitude.halved
            return if (half > BigDecimal(1)) half else BigDecimal(1)
        }
        if (stretch == 0) return points[0].adding(-step(points[0]), precision = 60)
        if (stretch == points.size) return points[stretch - 1].adding(step(points[stretch - 1]), precision = 60)
        val sum = points[stretch - 1].adding(points[stretch], precision = 60)
        return try {
            sum.dividedBy(BigDecimal(2), precision = 50)
        } catch (_: MathException) {
            points[stretch - 1]
        }
    }
}
