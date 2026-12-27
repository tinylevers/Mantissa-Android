package dev.kosuke.mantissa.core

/**
 * A function of `x` that can be drawn: its exact [expression] and compiled [Double] evaluator.
 */
class PlotFunction(val expression: Expr) {
    private val compiled = DoubleCompiler.compileBounded(expression, y = null)

    /** The value with what rounding may have done to it. */
    internal val bounded: (Double) -> Bounded = { x -> compiled(Bounded.exact(x), Bounded.exact(Double.NaN)) }

    val evaluate: RealFunction = { x -> bounded(x).value }
}

/**
 * Extracts explicit functions of `x` from [text] (expressions in `x`, `y = ...` lines, equations in `x`,
 * or linear-in-`y` equations solved for `y`), returning an empty list when the input is not purely functional.
 */
fun Calculator.plotFunctions(text: String): List<PlotFunction> {
    val statement = try {
        Parser.parse(text)
    } catch (_: ParseException) {
        return emptyList()
    }
    val builder = Builder(angleUnit = settings.angleUnit)
    return when (statement) {
        is Statement.System -> {
            val functions = statement.parts.mapNotNull { plotLine(it, builder) }
            if (functions.size == statement.parts.size) functions else emptyList()
        }
        else -> plotLine(statement, builder)?.let { listOf(it) } ?: plotSides(statement, builder)
    }
}

private fun plotFunction(syntax: Syntax, builder: Builder, requiresUnknown: Boolean): PlotFunction? {
    val expression = try {
        builder.build(syntax)
    } catch (_: MathException) {
        return null
    }
    val symbols = expression.freeSymbols
    if (!symbols.all { it == "x" }) return null
    if (requiresUnknown && symbols.isEmpty()) return null
    if (expression.containsImaginaryUnit) return null
    return PlotFunction(expression)
}

/** Solves an equation in `x` and `y` of degree 1 in `y` for `y`. */
private fun plotSolvedForY(chain: RelationChain, builder: Builder): PlotFunction? {
    val left = try {
        builder.build(chain.first)
    } catch (_: MathException) {
        return null
    }
    val right = try {
        builder.build(chain.links[0].operand)
    } catch (_: MathException) {
        return null
    }
    val difference = left - right
    if (difference.freeSymbols != setOf("x", "y")) return null
    val polynomial = difference.polynomial("y") ?: return null
    if (polynomial.degree != 1) return null
    val expression = try {
        (-polynomial.coefficients[0]).dividedBy(polynomial.coefficients[1])
    } catch (_: MathException) {
        return null
    }
    if (!expression.freeSymbols.all { it == "x" } || expression.containsImaginaryUnit) return null
    return PlotFunction(expression)
}

/** Extracts a single plottable function line from [statement] (`expr`, `y = ...`, or linear in `y`). */
internal fun Calculator.plotLine(statement: Statement, builder: Builder): PlotFunction? = when (statement) {
    is Statement.Expression -> plotFunction(statement.syntax, builder, requiresUnknown = true)
    is Statement.Relation -> {
        val chain = statement.chain
        if (chain.links.size != 1 || chain.links[0].op != RelationOperator.Equal) {
            null
        } else if (chain.first == Syntax.Symbol("y")) {
            plotFunction(chain.links[0].operand, builder, requiresUnknown = false)
        } else if (chain.links[0].operand == Syntax.Symbol("y")) {
            plotFunction(chain.first, builder, requiresUnknown = false)
        } else {
            plotSolvedForY(chain, builder)
        }
    }
    is Statement.System -> null
}

/** Extracts the two sides of an equation in `x` alone (skipping a side that is identically zero). */
private fun plotSides(statement: Statement, builder: Builder): List<PlotFunction> {
    if (statement !is Statement.Relation) return emptyList()
    val chain = statement.chain
    if (chain.links.size != 1 || chain.links[0].op != RelationOperator.Equal) return emptyList()
    val left = plotFunction(chain.first, builder, requiresUnknown = false) ?: return emptyList()
    val right = plotFunction(chain.links[0].operand, builder, requiresUnknown = false) ?: return emptyList()
    if (left.expression.freeSymbols.isEmpty() && right.expression.freeSymbols.isEmpty()) return emptyList()
    if (right.expression.isZero) return listOf(left)
    if (left.expression.isZero) return listOf(right)
    return listOf(left, right)
}
