package dev.kosuke.mantissa.core

/** Equation, inequality, and system solving entry points on [Calculator]. */

fun Calculator.solve(text: String, variable: String? = null): Solved {
    val statement = try {
        Parser.parse(text)
    } catch (e: ParseException) {
        throw CalculatorException(CalculatorError.Parse(e.error))
    }
    val builder = Builder(angleUnit = settings.angleUnit)
    return try {
        solve(statement, builder, variable)
    } catch (e: MathException) {
        // What the arithmetic cannot do, or a step too large to work through, turns up in the middle of solving.
        throw CalculatorException(CalculatorError.Math(e.error))
    }
}

private fun solve(statement: Statement, builder: Builder, variable: String?): Solved =
    when (statement) {
        is Statement.Expression ->
            throw CalculatorException(CalculatorError.Unsupported(CalculatorError.UnsupportedKind.Equation))
        is Statement.Relation -> {
            val chain = statement.chain
            if (chain.links.size == 1 && chain.links[0].op == RelationOperator.Equal) {
                solveEquation(chain, builder, preferred = variable)
            } else {
                solveInequality(chain, builder)
            }
        }
        is Statement.System -> solveSystem(statement.parts, builder)
    }

fun Calculator.unknowns(text: String): List<String> {
    val statement = try {
        Parser.parse(text)
    } catch (_: ParseException) {
        return emptyList()
    }
    if (statement !is Statement.Relation) return emptyList()
    val chain = statement.chain
    if (chain.links.size != 1 || chain.links[0].op != RelationOperator.Equal) return emptyList()
    val builder = Builder(angleUnit = settings.angleUnit)
    val left = try {
        builder.build(chain.first)
    } catch (_: MathException) {
        return emptyList()
    }
    val right = try {
        builder.build(chain.links[0].operand)
    } catch (_: MathException) {
        return emptyList()
    }
    val letters = left.freeSymbols + right.freeSymbols
    if (letters.size < 2) return emptyList()
    val first = EquationSolver.unknown(letters) ?: return emptyList()
    return listOf(first) + (letters - first).sorted()
}

private fun buildSyntax(syntax: Syntax, builder: Builder): Expr = try {
    builder.build(syntax)
} catch (e: MathException) {
    throw CalculatorException(CalculatorError.Math(e.error))
}

private fun solveEquation(
    chain: RelationChain,
    builder: Builder,
    preferred: String? = null,
): Solved {
    val left = buildSyntax(chain.first, builder)
    val right = buildSyntax(chain.links[0].operand, builder)
    val letters = left.freeSymbols + right.freeSymbols
    val chosen = preferred?.takeIf { it in letters }
    val definesFunction = chosen == null &&
        ((chain.first == Syntax.Symbol("y") && setOf("x").containsAll(right.freeSymbols)) ||
            (chain.links[0].operand == Syntax.Symbol("y") && setOf("x").containsAll(left.freeSymbols)))
    if (definesFunction) {
        throw CalculatorException(CalculatorError.Unsupported(CalculatorError.UnsupportedKind.Equation))
    }
    val difference = left - right
    val variable = chosen ?: EquationSolver.unknown(letters) ?: return Solved.Truth(difference.isZeroValue)
    val solved = EquationSolver.solve(difference, variable)
        ?: throw CalculatorException(CalculatorError.Unsupported(CalculatorError.UnsupportedKind.Equation))
    // An identity (sin²x + cos²x = 1) has not no solutions but all. Only the equation itself is answered this way:
    // inequalities read "no root" rightly, as a sign that never changes.
    if (solved is Solved.None) {
        val identity = TrigonometricEquations.identity(difference, variable) ?: return solved
        // With a tangent it is every x but whole families of them, for which there is no form yet.
        if (identity != TrigonometricEquations.Identity.Everywhere) {
            throw CalculatorException(CalculatorError.Unsupported(CalculatorError.UnsupportedKind.Equation))
        }
        return Solved.Everything(variable = variable, excluding = emptyList())
    }
    return solved
}

private fun solveInequality(chain: RelationChain, builder: Builder): Solved {
    val operands = ArrayList<Expr>(chain.links.size + 1)
    operands.add(buildSyntax(chain.first, builder))
    for (link in chain.links) {
        operands.add(buildSyntax(link.operand, builder))
    }

    val constraints = ArrayList<InequalitySolver.Constraint>(chain.links.size)
    for ((index, link) in chain.links.withIndex()) {
        constraints.add(InequalitySolver.Constraint(expression = operands[index] - operands[index + 1], op = link.op))
    }

    val letters = operands.fold(emptySet<String>()) { acc, expr -> acc + expr.freeSymbols }
    if (letters.isEmpty()) {
        for (constraint in constraints) {
            val sign = if (constraint.expression.isZeroValue) {
                0
            } else {
                val value = try {
                    constraint.expression.approximation(precision = 40)
                } catch (_: MathException) {
                    throw CalculatorException(CalculatorError.Unsupported(CalculatorError.UnsupportedKind.Equation))
                }
                if (value.isNegative) -1 else 1
            }
            if (!InequalitySolver.satisfies(constraint.op, sign = sign)) {
                return Solved.Truth(false)
            }
        }
        return Solved.Truth(true)
    }
    if (letters.size != 1) {
        throw CalculatorException(CalculatorError.Unsupported(CalculatorError.UnsupportedKind.Equation))
    }
    val variable = letters.first()
    InequalitySolver.solve(constraints, variable)?.let { return it }
    if (constraints.size == 1) {
        PeriodicInequalities.solve(constraints[0], variable)?.let { return it }
    }
    throw CalculatorException(CalculatorError.Unsupported(CalculatorError.UnsupportedKind.Equation))
}

private fun solveSystem(statements: List<Statement>, builder: Builder): Solved {
    val equations = ArrayList<Expr>(statements.size)
    for (statement in statements) {
        if (statement !is Statement.Relation) {
            throw CalculatorException(CalculatorError.Unsupported(CalculatorError.UnsupportedKind.System))
        }
        val chain = statement.chain
        if (chain.links.size != 1 || chain.links[0].op != RelationOperator.Equal) {
            throw CalculatorException(CalculatorError.Unsupported(CalculatorError.UnsupportedKind.System))
        }
        equations.add(buildSyntax(chain.first, builder) - buildSyntax(chain.links[0].operand, builder))
    }

    val letters = equations.fold(emptySet<String>()) { acc, expr -> acc + expr.freeSymbols }
    if (letters.isEmpty()) {
        return Solved.Truth(equations.all { it.isZeroValue })
    }
    val unknowns = SystemSolver.ordered(letters)
    val solved = SystemSolver.solve(equations, unknowns)
        ?: throw CalculatorException(CalculatorError.Unsupported(CalculatorError.UnsupportedKind.System))

    if (solved is Solved.Tuples && solved.variables.size == 1) {
        return Solved.Values(variable = solved.variables[0], values = solved.rows.map { it[0] })
    }
    return solved
}
