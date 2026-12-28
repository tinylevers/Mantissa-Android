package dev.kosuke.mantissa.core

/** Trigonometric and periodic inequality solver producing repeating interval families. */
internal object PeriodicInequalities {
    private data class Point(
        val expression: Expr,
        val value: BigDecimal,
        var isRoot: Boolean,
    )

    private data class IntervalRun(
        val low: Point,
        val high: Point,
        val highValue: BigDecimal,
    )

    private val tolerance = BigDecimal(BigInt.ONE, -20)

    fun solve(constraint: InequalitySolver.Constraint, variable: String): Solved? {
        if (constraint.expression.freeSymbols != setOf(variable) ||
            constraint.op == RelationOperator.Equal ||
            constraint.op == RelationOperator.NotEqual
        ) {
            return null
        }
        val original = constraint.expression
        val expression = withTangentsAsQuotients(original)
        val (numerator, denominators) = expression.together(variable = variable) ?: return null

        val families = ArrayList<Pair<PeriodicSolution, Boolean>>()
        if (numerator.contains(variable)) {
            val solved = TrigonometricEquations.solve(numerator, variable) ?: return null
            when (solved) {
                is Solved.Periodic -> solved.families.forEach { families.add(it to true) }
                is Solved.None -> Unit
                else -> return null
            }
        }
        for (denominator in denominators) {
            val solved = TrigonometricEquations.solve(denominator.base, variable) ?: return null
            when (solved) {
                is Solved.Periodic -> solved.families.forEach { families.add(it to false) }
                is Solved.None -> Unit
                else -> return null
            }
        }

        if (families.isEmpty()) {
            val signs = LinkedHashSet<Int>()
            for (sample in listOf("0.37", "1.1", "2.9", "-0.8")) {
                val x = BigDecimal.parse(sample) ?: continue
                val value = try {
                    original.approximation(precision = 40, values = mapOf(variable to x))
                } catch (_: MathException) {
                    continue
                }
                signs.add(if (value.isNegative) -1 else 1)
            }
            if (signs.size != 1) return null
            val sign = signs.first()
            return if (InequalitySolver.satisfies(constraint.op, sign = sign)) {
                Solved.Everything(variable = variable, excluding = emptyList())
            } else {
                Solved.None(variable = variable)
            }
        }

        val longest = families.mapNotNull { it.first.periodApproximation }.maxOrNull() ?: return null
        if (longest.signum <= 0) return null
        val basis = families.firstOrNull { it.first.periodApproximation == longest }?.first?.period ?: return null

        val rawPoints = ArrayList<Point>()
        for ((family, isRoot) in families) {
            val length = family.periodApproximation ?: return null
            val start = family.offsetApproximation ?: return null
            val ratio = try {
                longest.dividedBy(length, precision = 30)
            } catch (_: MathException) {
                return null
            }
            val copies = wholeNumber(ratio) ?: return null
            if (copies !in 1..12) return null
            for (copy in 0 until copies) {
                val shift = makeProduct(listOf(Expr.integer(copy), family.period))
                val value = start + BigDecimal(BigInt(copy)) * length
                rawPoints.add(Point(expression = makeSum(listOf(family.offset, shift)), value = value, isRoot = isRoot))
            }
        }
        val single = rawPoints.toList()
        for (point in single) {
            rawPoints.add(
                Point(
                    expression = makeSum(listOf(point.expression, basis)),
                    value = point.value + longest,
                    isRoot = point.isRoot,
                ),
            )
        }
        rawPoints.sortWith { a, b -> a.value.compareTo(b.value) }
        val distinct = ArrayList<Point>()
        for (point in rawPoints) {
            val last = distinct.lastOrNull()
            if (last != null && (point.value - last.value).magnitude < tolerance) {
                if (!point.isRoot) distinct[distinct.lastIndex].isRoot = false
            } else {
                distinct.add(point.copy())
            }
        }
        val points = distinct
        val count = points.size
        if (count < 2) return null
        val whole = longest * BigDecimal(2)

        val satisfied = ArrayList<Boolean>(count)
        for (index in 0 until count) {
            val start = points[index].value
            val end = if (index + 1 < count) points[index + 1].value else points[0].value + whole
            val middle = (start + end) * BigDecimal(BigInt(5), -1)
            val value = try {
                original.approximation(precision = 40, values = mapOf(variable to middle))
            } catch (_: MathException) {
                return null
            }
            if ((value.decimalOrder ?: Int.MIN_VALUE) < -25) return null
            // The roots may repeat sooner than the sign does, and then two of their periods are not the whole story.
            val later = try {
                original.approximation(precision = 40, values = mapOf(variable to middle + whole))
            } catch (_: MathException) {
                return null
            }
            if (later.isNegative != value.isNegative) return null
            satisfied.add(InequalitySolver.satisfies(constraint.op, sign = if (value.isNegative) -1 else 1))
        }
        val includesPoints =
            constraint.op == RelationOperator.LessOrEqual || constraint.op == RelationOperator.GreaterOrEqual
        val period = makeProduct(listOf(Expr.integer(2), basis))

        if (!satisfied.contains(true)) {
            if (!includesPoints) return Solved.None(variable = variable)
            val roots = points.filter { it.isRoot }
            if (roots.isEmpty()) return Solved.None(variable = variable)
            return reduced(roots.map { it.expression to it.value }, period = basis, length = whole, variable = variable)
        }
        if (!satisfied.contains(false) && includesPoints && points.all { it.isRoot }) {
            return Solved.Everything(variable = variable, excluding = emptyList())
        }

        fun joins(index: Int): Boolean = includesPoints && points[index % count].isRoot

        val intervals = ArrayList<IntervalRun>()
        val visited = BooleanArray(count)
        val begin = (0 until count).firstOrNull { idx ->
            satisfied[idx] && !(satisfied[(idx + count - 1) % count] && joins(idx))
        } ?: return null

        for (step in 0 until count) {
            val index = (begin + step) % count
            if (!satisfied[index] || visited[index]) continue
            visited[index] = true
            var last = index
            while (satisfied[(last + 1) % count] && joins(last + 1) && !visited[(last + 1) % count]) {
                last = (last + 1) % count
                visited[last] = true
            }
            val next = (last + 1) % count
            var high = points[next]
            var highValue = high.value
            if (next <= index) {
                highValue += whole
                high = high.copy(expression = makeSum(listOf(high.expression, period)))
            }
            intervals.add(IntervalRun(low = points[index], high = high, highValue = highValue))
        }
        intervals.sortWith { a, b -> a.low.value.compareTo(b.low.value) }

        val half = longest
        var reducible = true
        for (interval in intervals) {
            val twin = interval.low.value + half
            val shifted = if (twin >= whole) twin - whole else twin
            val found = intervals.any { other ->
                (other.low.value - shifted).magnitude < tolerance &&
                    ((other.highValue - other.low.value) - (interval.highValue - interval.low.value)).magnitude < tolerance
            }
            if (!found) reducible = false
        }
        var kept: List<IntervalRun> = intervals
        var finalPeriod = period
        if (reducible) {
            kept = intervals.filter { it.low.value < half }
            finalPeriod = basis
        }
        val result = kept.map { interval ->
            SolvedInterval(
                lower = SolvedBound(
                    value = SolvedValue(
                        exact = interval.low.expression,
                        approximation = ComplexDecimal(real = interval.low.value),
                    ),
                    isClosed = includesPoints && interval.low.isRoot,
                ),
                upper = SolvedBound(
                    value = SolvedValue(
                        exact = interval.high.expression,
                        approximation = ComplexDecimal(real = interval.highValue),
                    ),
                    isClosed = includesPoints && interval.high.isRoot,
                ),
            )
        }
        return Solved.PeriodicIntervals(
            variable = variable,
            intervals = result,
            period = PeriodicSolution(offset = Expr.ZERO, period = finalPeriod),
        )
    }

    private fun reduced(
        roots: List<Pair<Expr, BigDecimal>>,
        period: Expr,
        length: BigDecimal,
        variable: String,
    ): Solved {
        val halfLength = length * BigDecimal(BigInt(5), -1)
        val families = roots.filter { it.second < halfLength }
        return Solved.Periodic(
            variable = variable,
            families = families.map { PeriodicSolution(offset = it.first, period = period) },
        )
    }

    private fun wholeNumber(value: BigDecimal): Int? {
        val rounded = value.roundedToPlaces(0)
        if ((value - rounded).magnitude >= BigDecimal(BigInt.ONE, -15)) return null
        return rounded.asInt
    }

    private fun withTangentsAsQuotients(expression: Expr): Expr = when (expression) {
        is Expr.Number, is Expr.Constant, is Expr.Symbol -> expression
        is Expr.Sum -> makeSum(expression.terms.map(::withTangentsAsQuotients))
        is Expr.Product -> makeProduct(expression.factors.map(::withTangentsAsQuotients))
        is Expr.Power ->
            makePower(withTangentsAsQuotients(expression.base), withTangentsAsQuotients(expression.exponent))
        is Expr.Function -> {
            if (expression.function == MathFunction.Tan) {
                val angle = withTangentsAsQuotients(expression.arguments[0])
                try {
                    val sine = Expr.apply(MathFunction.Sin, listOf(angle))
                    val cosine = Expr.apply(MathFunction.Cos, listOf(angle))
                    makeProduct(listOf(sine, makePower(cosine, Expr.MINUS_ONE)))
                } catch (_: MathException) {
                    expression
                }
            } else {
                try {
                    Expr.apply(expression.function, expression.arguments.map(::withTangentsAsQuotients))
                } catch (_: MathException) {
                    expression
                }
            }
        }
    }
}
