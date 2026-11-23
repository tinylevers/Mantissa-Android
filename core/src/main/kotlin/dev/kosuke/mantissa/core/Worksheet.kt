package dev.kosuke.mantissa.core

/** One line of a worked matrix worksheet (`name = quantity` or an unnamed expression). */
data class WorkedLine(
    val name: String?,
    val quantity: Quantity,
    val isGiven: Boolean = false,
)

private val Syntax.isWrittenOutInNumbers: Boolean
    get() = when (this) {
        is Syntax.Number -> true
        is Syntax.Negate -> operand.isWrittenOutInNumbers
        is Syntax.Matrix -> rows.all { row -> row.all { it.isWrittenOutInNumbers } }
        else -> false
    }

internal fun Calculator.worksheet(statement: Statement): List<WorkedLine> {
    data class Equation(val index: Int, val left: Syntax, val right: Syntax)

    val parts = if (statement is Statement.System) statement.parts else listOf(statement)
    val equations = ArrayList<Equation>()
    val expressions = ArrayList<Pair<Int, Syntax>>()
    for ((index, part) in parts.withIndex()) {
        when (part) {
            is Statement.Expression -> expressions.add(index to part.syntax)
            is Statement.Relation -> {
                val chain = part.chain
                if (chain.links.size != 1 || chain.links[0].op != RelationOperator.Equal) {
                    throw CalculatorException(CalculatorError.Unsupported(CalculatorError.UnsupportedKind.Equation))
                }
                equations.add(Equation(index = index, left = chain.first, right = chain.links[0].operand))
            }
            is Statement.System ->
                throw CalculatorException(CalculatorError.Unsupported(CalculatorError.UnsupportedKind.System))
        }
    }

    val builder = Builder(angleUnit = settings.angleUnit)
    val results = LinkedHashMap<Int, WorkedLine>()
    var pending: List<Equation> = equations
    var progress = true
    while (progress && pending.isNotEmpty()) {
        progress = false
        val waiting = ArrayList<Equation>()
        for (equation in pending) {
            val letters = LinkedHashMap<String, Int>()
            for ((name, count) in equation.left.letterCounts()) {
                letters[name] = (letters[name] ?: 0) + count
            }
            for ((name, count) in equation.right.letterCounts()) {
                letters[name] = (letters[name] ?: 0) + count
            }
            val unknown = letters.keys.filter { builder.environment[it] == null }
            if (unknown.isEmpty()) {
                progress = true
                continue
            }
            if (unknown.size != 1) {
                waiting.add(equation)
                continue
            }
            val name = unknown[0]
            try {
                val found = builder.solve(equation.left, equation.right, name)
                    .mapped { it.trigonometricallyTidied() }
                builder.environment[name] = found
                val otherSide = if (equation.left == Syntax.Symbol(name)) equation.right else equation.left
                val given = otherSide.isWrittenOutInNumbers
                results[equation.index] = WorkedLine(name = name, quantity = found, isGiven = given)
                progress = true
            } catch (e: MathException) {
                if (e.error != MathError.Unsupported) {
                    throw CalculatorException(CalculatorError.Math(e.error))
                }
                waiting.add(equation)
            }
        }
        pending = waiting
    }

    for ((index, syntax) in expressions) {
        try {
            val value = builder.value(syntax).mapped { it.trigonometricallyTidied() }
            results[index] = WorkedLine(name = null, quantity = value)
        } catch (e: MathException) {
            throw CalculatorException(CalculatorError.Math(e.error))
        }
    }
    if (results.isEmpty()) {
        throw CalculatorException(CalculatorError.Unsupported(CalculatorError.UnsupportedKind.Equation))
    }
    return results.entries.sortedBy { it.key }.map { it.value }
}

internal fun Builder.solve(left: Syntax, right: Syntax, name: String): Quantity {
    val inLeft = left.letterCounts()[name] ?: 0
    val inRight = right.letterCounts()[name] ?: 0
    if (inLeft + inRight != 1) throw MathException(MathError.Unsupported)
    val (withUnknown, without) = if (inLeft == 1) left to right else right to left
    return peel(withUnknown, target = value(without), name = name)
}

private fun Builder.peel(node: Syntax, target: Quantity, name: String): Quantity {
    fun contains(part: Syntax): Boolean = (part.letterCounts()[name] ?: 0) > 0
    return when (node) {
        is Syntax.Symbol -> {
            if (node.name != name) throw MathException(MathError.Unsupported)
            target
        }
        is Syntax.Negate -> peel(
            node.operand,
            target = binary(BinaryOperator.Multiply, Quantity.Scalar(Expr.MINUS_ONE), target),
            name = name,
        )
        is Syntax.Binary -> {
            val a = node.left
            val b = node.right
            when (node.op) {
                BinaryOperator.Add -> {
                    val (inside, outside) = if (contains(a)) a to b else b to a
                    peel(inside, target = binary(BinaryOperator.Subtract, target, value(outside)), name = name)
                }
                BinaryOperator.Subtract -> {
                    if (contains(a)) {
                        peel(a, target = binary(BinaryOperator.Add, target, value(b)), name = name)
                    } else {
                        peel(b, target = binary(BinaryOperator.Subtract, value(a), target), name = name)
                    }
                }
                BinaryOperator.Multiply -> {
                    if (contains(a)) {
                        peel(a, target = binary(BinaryOperator.Multiply, target, value(b).inverse()), name = name)
                    } else {
                        peel(b, target = binary(BinaryOperator.Multiply, value(a).inverse(), target), name = name)
                    }
                }
                BinaryOperator.Divide -> {
                    if (!contains(a)) throw MathException(MathError.Unsupported)
                    peel(a, target = binary(BinaryOperator.Multiply, target, value(b)), name = name)
                }
                BinaryOperator.Power -> {
                    if (!contains(a)) throw MathException(MathError.Unsupported)
                    val exponent = (value(b) as? Quantity.Scalar)?.expr
                        ?: throw MathException(MathError.Unsupported)
                    if (exponent == Expr.Symbol("T") && target is Quantity.MatrixValue) {
                        return peel(a, target = Quantity.collapsing(target.matrix.transposed()), name = name)
                    }
                    if (exponent == Expr.ONE) return peel(a, target = target, name = name)
                    if (exponent == Expr.MINUS_ONE) return peel(a, target = target.inverse(), name = name)
                    throw MathException(MathError.Unsupported)
                }
            }
        }
        is Syntax.Call -> {
            if (node.arguments.size != 1 || !contains(node.arguments[0])) {
                throw MathException(MathError.Unsupported)
            }
            when (node.function) {
                FunctionName.Inverse -> peel(node.arguments[0], target = target.inverse(), name = name)
                FunctionName.Transpose -> {
                    val next = if (target is Quantity.MatrixValue) {
                        Quantity.collapsing(target.matrix.transposed())
                    } else {
                        target
                    }
                    peel(node.arguments[0], target = next, name = name)
                }
                else -> throw MathException(MathError.Unsupported)
            }
        }
        else -> throw MathException(MathError.Unsupported)
    }
}
