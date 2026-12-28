package dev.kosuke.mantissa.core

/**
 * The most nodes substitution carries in its equations, and in the value it puts in for an unknown. Past this even
 * checking whether something is zero takes minutes.
 */
private const val SUBSTITUTION_LIMIT = 1_000
private const val SUBSTITUTED_VALUE_LIMIT = 200

/** Substitution has grown past what can be worked through, which is not to say that there is no solution. */
private class TooLargeToSubstitute : RuntimeException()

/** Exact Gauss-Jordan linear system solver and nonlinear substitution solver. */
internal object SystemSolver {
    fun ordered(symbols: Set<String>): List<String> {
        val preferred = listOf("x", "y", "z").filter { it in symbols }
        return preferred + (symbols - preferred.toSet()).sorted()
    }

    fun solve(equations: List<Expr>, unknowns: List<String>): Solved? {
        try {
            WorkLimit.bounded { solveLinear(equations, unknowns) }?.let { return it }
        } catch (_: WorkLimit.Exceeded) {
            throw MathException(MathError.Overflow)
        }
        // A system that grows out of hand on the way is one this method does not solve.
        return try {
            WorkLimit.bounded { solveBySubstitution(equations, unknowns) }
        } catch (_: TooLargeToSubstitute) {
            null
        } catch (_: WorkLimit.Exceeded) {
            null
        }
    }

    private fun solveBySubstitution(equations: List<Expr>, unknowns: List<String>): Solved? {
        val solutions = substitute(equations, unknowns) ?: return null

        val tuples = ArrayList<List<SolvedValue>>()
        for (solution in solutions) {
            val row = ArrayList<SolvedValue>(unknowns.size)
            for (name in unknowns) {
                val value = solution[name] ?: break
                val solved = SolvedValue.exact(value) ?: break
                row.add(solved)
            }
            if (row.size != unknowns.size || !satisfies(solution, equations)) continue
            tuples.add(row)
        }
        val distinct = sortedAndDistinct(tuples)
        return if (distinct.isEmpty()) {
            Solved.None(variable = unknowns.firstOrNull() ?: "x")
        } else {
            Solved.Tuples(variables = unknowns, rows = distinct)
        }
    }

    private data class LinearEquation(
        val coefficients: List<Expr>,
        val constant: Expr,
    )

    private fun linearForm(expression: Expr, unknowns: List<String>): LinearEquation? {
        val source = expression.expanded()
        val terms = if (source is Expr.Sum) source.terms else listOf(source)
        val coefficients = List(unknowns.size) { ArrayList<Expr>() }
        val constants = ArrayList<Expr>()
        val unknownSet = unknowns.toSet()
        for (term in terms) {
            val present = unknowns.indices.filter { term.freeSymbols.contains(unknowns[it]) }
            when (present.size) {
                0 -> constants.add(term)
                1 -> {
                    val index = present[0]
                    val unknown = Expr.Symbol(unknowns[index])
                    if (term == unknown) {
                        coefficients[index].add(Expr.ONE)
                    } else if (term is Expr.Product) {
                        val position = term.factors.indexOf(unknown)
                        if (position < 0) return null
                        val rest = term.factors.toMutableList()
                        rest.removeAt(position)
                        if (rest.any { factor -> factor.freeSymbols.any { it in unknownSet } }) return null
                        coefficients[index].add(makeProduct(rest))
                    } else {
                        return null
                    }
                }
                else -> return null
            }
        }
        return LinearEquation(
            coefficients = coefficients.map { makeSum(it) },
            constant = makeSum(constants),
        )
    }

    private fun solveLinear(equations: List<Expr>, unknowns: List<String>): Solved? {
        val rows = ArrayList<MutableList<Expr>>(equations.size)
        for (equation in equations) {
            val form = linearForm(equation, unknowns) ?: return null
            val row = ArrayList<Expr>(form.coefficients.size + 1)
            row.addAll(form.coefficients)
            row.add(-form.constant)
            rows.add(row)
        }
        val columns = unknowns.size
        fun isZero(value: Expr): Boolean = value.isZeroValue

        val pivots = ArrayList<Int>()
        var row = 0
        for (column in 0 until columns) {
            if (row >= rows.size) break
            val found = (row until rows.size).firstOrNull { !isZero(rows[it][column]) } ?: continue
            val tmp = rows[row]
            rows[row] = rows[found]
            rows[found] = tmp
            val pivot = rows[row][column]
            for (index in 0..columns) {
                val scaled = try {
                    rows[row][index].dividedBy(pivot)
                } catch (_: MathException) {
                    return null
                }
                rows[row][index] = scaled.expanded()
            }
            for (other in rows.indices) {
                if (other != row && !isZero(rows[other][column])) {
                    val factor = rows[other][column]
                    for (index in 0..columns) {
                        rows[other][index] = (rows[other][index] - factor * rows[row][index]).expanded()
                    }
                }
            }
            pivots.add(column)
            row += 1
        }

        for (index in row until rows.size) {
            if (!isZero(rows[index][columns])) {
                return Solved.None(variable = unknowns.firstOrNull() ?: "x")
            }
        }

        val free = unknowns.indices.filter { it !in pivots }
        if (free.isEmpty()) {
            val values = pivots.indices.map { rows[it][columns] }
            val tuple = ArrayList<SolvedValue>(columns)
            for (column in 0 until columns) {
                val rowIndex = pivots.indexOf(column)
                if (rowIndex < 0) return null
                val value = SolvedValue.exact(values[rowIndex]) ?: return null
                tuple.add(value)
            }
            return Solved.Tuples(variables = unknowns, rows = listOf(tuple))
        }

        val assignments = ArrayList<Assignment>(pivots.size)
        for ((rowIndex, column) in pivots.withIndex()) {
            var value = rows[rowIndex][columns]
            for (f in free) {
                value -= rows[rowIndex][f] * Expr.Symbol(unknowns[f])
            }
            val solved = SolvedValue.exact(value.expanded()) ?: return null
            assignments.add(Assignment(variable = unknowns[column], value = solved))
        }
        return Solved.Dependent(assignments = assignments, free = free.map { unknowns[it] })
    }

    private fun substitute(input: List<Expr>, unknowns: List<String>): List<Map<String, Expr>>? {
        val unknownSet = unknowns.toSet()
        val equations = ArrayList<Expr>()
        for (equation in input.map { it.expanded() }) {
            if (equation.freeSymbols.none { it in unknownSet }) {
                if (equation.isZeroValue) continue
                return if (equation.freeSymbols.isEmpty()) emptyList() else null
            }
            equations.add(equation)
        }
        requireWorkableSize(equations, SUBSTITUTION_LIMIT)
        if (equations.isEmpty()) return if (unknowns.isEmpty()) listOf(emptyMap()) else null
        if (unknowns.isEmpty()) return null

        for (equation in equations.sortedBy { it.nodeCount }) {
            for (unknown in unknowns) {
                val polynomial = equation.polynomial(unknown) ?: continue
                if (polynomial.degree != 1) continue
                val coefficient = polynomial.coefficients[1]
                val zeroable: List<String> = if (coefficient.freeSymbols.none { it in unknownSet }) {
                    emptyList()
                } else {
                    val symbols = monomialSymbols(coefficient)
                    if (symbols != null && unknown !in symbols) {
                        symbols
                    } else {
                        continue
                    }
                }
                val value = try {
                    (-polynomial.coefficients[0]).dividedBy(coefficient)
                } catch (_: MathException) {
                    continue
                }
                requireWorkableSize(listOf(value), SUBSTITUTED_VALUE_LIMIT)
                val others = ArrayList<Expr>()
                for (other in equations) {
                    if (other != equation) {
                        val replaced = other.substituting(unknown, value) ?: return null
                        others.add(replaced)
                    }
                }
                val inner = substitute(others, unknowns.filter { it != unknown }) ?: return null
                val results = ArrayList<Map<String, Expr>>()
                for (solution in inner) {
                    var resolved: Expr? = value
                    for ((name, assigned) in solution) {
                        requireWorkableSize(listOf(assigned), SUBSTITUTED_VALUE_LIMIT)
                        resolved = resolved?.substituting(name, assigned)
                    }
                    val finalValue = resolved ?: continue
                    val full = LinkedHashMap(solution)
                    full[unknown] = finalValue
                    results.add(full)
                }
                for (zeroed in zeroable) {
                    val atZero = ArrayList<Expr>(equations.size)
                    for (other in equations) {
                        val replaced = other.substituting(zeroed, Expr.ZERO) ?: return null
                        atZero.add(replaced)
                    }
                    val more = substitute(atZero, unknowns.filter { it != zeroed }) ?: return null
                    for (solution in more) {
                        val full = LinkedHashMap(solution)
                        full[zeroed] = Expr.ZERO
                        if (results.none { it == full }) {
                            results.add(full)
                        }
                    }
                }
                return results
            }
        }

        if (unknowns.size != 1) return null
        val unknown = unknowns[0]
        val solved = EquationSolver.solve(equations[0], unknown) ?: return null
        return when (solved) {
            is Solved.None -> emptyList()
            is Solved.Values -> {
                val results = ArrayList<Map<String, Expr>>()
                for (value in solved.values) {
                    val exact = value.exact ?: return null
                    val holds = equations.drop(1).all { it.substituting(unknown, exact)?.isZeroValue == true }
                    if (holds) results.add(mapOf(unknown to exact))
                }
                results
            }
            else -> null
        }
    }

    private fun requireWorkableSize(expressions: List<Expr>, limit: Int) {
        if (expressions.sumOf { it.nodeCount.toLong() } > limit) throw TooLargeToSubstitute()
    }

    private fun monomialSymbols(expression: Expr): List<String>? = when (expression) {
        is Expr.Symbol -> listOf(expression.name)
        is Expr.Power -> {
            val base = expression.base
            val n = expression.exponent.rational
            if (base is Expr.Symbol && n != null && n.isInteger && n.signum > 0) {
                listOf(base.name)
            } else {
                null
            }
        }
        is Expr.Product -> {
            val names = ArrayList<String>()
            for (factor in expression.factors) {
                if (factor is Expr.Number) continue
                val part = monomialSymbols(factor) ?: return null
                names.addAll(part)
            }
            if (names.isEmpty()) null else names.toSet().sorted()
        }
        else -> null
    }

    private fun satisfies(solution: Map<String, Expr>, equations: List<Expr>): Boolean {
        for (equation in equations) {
            var value: Expr? = equation
            for ((name, assigned) in solution) {
                requireWorkableSize(listOf(assigned), SUBSTITUTED_VALUE_LIMIT)
                value = value?.substituting(name, assigned)
            }
            val finalValue = value ?: return false
            requireWorkableSize(listOf(finalValue), SUBSTITUTION_LIMIT)
            if (!finalValue.expanded().isZeroValue) return false
        }
        return true
    }

    private fun compareValues(x: SolvedValue, y: SolvedValue): Int {
        val p = x.approximation
        val q = y.approximation
        if (p != null && q != null) {
            if (p.isReal != q.isReal) return if (p.isReal) -1 else 1
            val realCmp = p.real.compareTo(q.real)
            if (realCmp != 0) return realCmp
            return p.imaginary.compareTo(q.imaginary)
        }
        if (p != null) return -1
        if (q != null) return 1
        return (x.exact?.toString() ?: "").compareTo(y.exact?.toString() ?: "")
    }

    private fun sortedAndDistinct(tuples: List<List<SolvedValue>>): List<List<SolvedValue>> {
        val sorted = tuples.sortedWith { a, b ->
            val count = minOf(a.size, b.size)
            for (i in 0 until count) {
                val cmp = compareValues(a[i], b[i])
                if (cmp != 0) return@sortedWith cmp
            }
            a.size.compareTo(b.size)
        }
        fun close(a: List<SolvedValue>, b: List<SolvedValue>): Boolean =
            a.size == b.size && a.zip(b).all { (x, y) ->
                val p = x.approximation
                val q = y.approximation
                if (p == null || q == null) {
                    x.exact == y.exact
                } else {
                    val scale = maxOf(BigDecimal(1), p.real.magnitude, p.imaginary.magnitude)
                    val tolerance = scale * BigDecimal(BigInt.ONE, -30)
                    (p.real - q.real).magnitude <= tolerance && (p.imaginary - q.imaginary).magnitude <= tolerance
                }
            }
        val result = ArrayList<List<SolvedValue>>()
        for (tuple in sorted) {
            if (result.none { close(it, tuple) }) {
                result.add(tuple)
            }
        }
        return result
    }
}
