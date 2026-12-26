package dev.kosuke.mantissa.core

/**
 * Converting parsed [Statement]/[Syntax] back into structured [MathNode] lines for pasting.
 */
fun MathEditor.Companion.linesFromText(text: String): List<List<MathNode>>? {
    if (text.length > MAX_PASTE_LENGTH) return null
    val lines = try {
        SyntaxLayout.lines(Parser.parse(withPowersOfTen(withoutCopiedForms(text))))
    } catch (_: ParseException) {
        return null
    } catch (_: StackOverflowError) {
        // Both walks recurse once per term, so a clipboard full of operators can exhaust the thread's stack.
        return null
    }
    return lines.takeUnless { pasted -> pasted.any { it.nestsDeeperThan(MAX_EDITOR_NESTING) } }
}

private val EMPTY_LIMITS = Regex(",\\s*,\\s*\\)")
private val LIMIT_FROM_ABOVE = Regex("⁺\\s*\\)")
private val LIMIT_FROM_BELOW = Regex("⁻\\s*\\)")
private val LOG_WITH_BASE = Regex("log([₀-₉]+|_(?=[(A-Za-zπ0-9]))")

/**
 * The iOS app, and this one up to 1.2.4, copy some formulas in forms the parser does not read: an integral without limits
 * as `int(x^2, x, , )`, a one-sided limit as `lim(1/x, x, 0⁺)` and a logarithm as `log₂(8)` or `log_x(8)`. They are turned
 * into `int(x^2, x)`, `lim(1/x, x, 0, 1)` and `log(8, 2)`.
 */
private fun withoutCopiedForms(text: String): String {
    var result = EMPTY_LIMITS.replace(text, ")")
    result = LIMIT_FROM_ABOVE.replace(result, ", 1)")
    result = LIMIT_FROM_BELOW.replace(result, ", -1)")
    var searchEnd = result.length
    // From the last one back, so that a logarithm inside another is rewritten before the one around it.
    while (searchEnd > 0) {
        val match = LOG_WITH_BASE.findAll(result).lastOrNull { it.range.first < searchEnd } ?: break
        searchEnd = match.range.first
        val written = match.groupValues[1]
        var index = match.range.last + 1
        val base = if (written == "_") {
            if (result.getOrNull(index) == '(') {
                val close = closingBracket(result, index) ?: continue
                result.substring(index + 1, close).also { index = close + 1 }
            } else {
                val start = index
                while (index < result.length && (result[index].isLetterOrDigit() || result[index] == '.')) index += 1
                result.substring(start, index)
            }
        } else {
            written.map { '0' + (it - '₀') }.joinToString("")
        }
        if (result.getOrNull(index) != '(') continue
        val close = closingBracket(result, index) ?: continue
        result = result.substring(0, match.range.first) +
            "log(" + result.substring(index + 1, close) + ", " + base + ")" + result.substring(close + 1)
    }
    return result
}

private fun closingBracket(text: String, opening: Int): Int? {
    var depth = 0
    for (index in opening until text.length) {
        if (text[index] == '(') depth += 1
        if (text[index] == ')' && --depth == 0) return index
    }
    return null
}

/**
 * Other programs write a power of ten as `3.2e5` or `1.5e-3`, which the parser would read as 3.2·e·5: an e with a number
 * written right up against it on both sides is turned into the `E` of the parser. `2e^x`, `2e - 3` and `2e` are left.
 */
internal fun withPowersOfTen(text: String): String {
    val characters = text.toCharArray()
    fun isDigit(index: Int): Boolean = index in characters.indices && characters[index] in '0'..'9'
    for (index in characters.indices) {
        if (characters[index] != 'e') continue
        // Before the e: a number, not the tail of a name such as `x1`.
        var start = index
        while (start > 0 && (isDigit(start - 1) || characters[start - 1] == '.')) start -= 1
        if (start >= index || (start until index).none(::isDigit)) continue
        if (start > 0 && characters[start - 1].isLetter()) continue
        // After it: digits, with a sign or without, and nothing that goes on from them.
        var end = index + 1
        if (end in characters.indices && (characters[end] == '+' || characters[end] == '-')) end += 1
        if (!isDigit(end)) continue
        while (isDigit(end)) end += 1
        if (end in characters.indices && (characters[end].isLetter() || characters[end] in ".^")) continue
        characters[index] = 'E'
    }
    return String(characters)
}

/** Longer clipboard text than this is not a problem someone typed, and the editor could not draw it. */
private const val MAX_PASTE_LENGTH = 10_000

/**
 * Puts nodes at the cursor and leaves the cursor after them. Returns false, and changes nothing, when they would nest
 * structures too deeply there.
 */
fun MathEditor.insertNodes(nodes: List<MathNode>): Boolean {
    if (nodes.isEmpty()) return true
    val copy = nodes.toList()
    return keepingDepth {
        edit { sequence, offset ->
            sequence.addAll(offset, copy)
            (offset + copy.size) to Unit
        }
    }
}

/**
 * Pastes the formula [text] writes at the cursor. A system pastes its first equation there and the others on new lines after
 * it. Returns false, and changes nothing, when the text is not a complete formula or is too deeply nested.
 */
fun MathEditor.paste(text: String): Boolean {
    val pasted = MathEditor.linesFromText(text) ?: return false
    val first = pasted.firstOrNull() ?: return false
    val linesBefore = lines
    val cursorBefore = cursor
    var fits = insertNodes(first)
    for (line in pasted.drop(1)) {
        if (!fits) break
        newLine()
        fits = insertNodes(line)
    }
    if (!fits) {
        lines = linesBefore
        cursor = cursorBefore
    }
    return fits
}

internal object SyntaxLayout {
    private object Level {
        const val SUM = 1
        const val PRODUCT = 2
        const val SIGN = 3
        const val POWER = 4
        const val ATOM = 5
    }

    private data class Piece(val nodes: List<MathNode>, val level: Int) {
        fun wrapped(minimum: Int): List<MathNode> =
            if (level < minimum) listOf(MathNode.Group(nodes)) else nodes
    }

    fun lines(statement: Statement): List<List<MathNode>> = when (statement) {
        is Statement.Expression -> listOf(piece(statement.syntax).nodes)
        is Statement.Relation -> {
            val nodes = piece(statement.chain.first).nodes.toMutableList()
            for (link in statement.chain.links) {
                nodes.add(MathNode.Symbol(symbol(link.op)))
                nodes.addAll(piece(link.operand).nodes)
            }
            listOf(nodes.toList())
        }
        is Statement.System -> statement.parts.flatMap { lines(it) }
    }

    private fun symbol(op: RelationOperator): String = when (op) {
        RelationOperator.Equal -> "="
        RelationOperator.NotEqual -> "≠"
        RelationOperator.Less -> "<"
        RelationOperator.LessOrEqual -> "≤"
        RelationOperator.Greater -> ">"
        RelationOperator.GreaterOrEqual -> "≥"
    }

    private fun piece(syntax: Syntax): Piece = when (syntax) {
        is Syntax.Number -> number(syntax.value)
        is Syntax.Symbol -> Piece(listOf(MathNode.Symbol(syntax.name)), Level.ATOM)
        is Syntax.Constant -> Piece(listOf(MathNode.Symbol(syntax.constant.symbol)), Level.ATOM)
        Syntax.Infinity -> Piece(listOf(MathNode.Symbol("∞")), Level.ATOM)
        is Syntax.Negate -> Piece(
            listOf(MathNode.Symbol("−")) + piece(syntax.operand).wrapped(Level.PRODUCT),
            Level.SIGN,
        )
        is Syntax.Binary -> binary(syntax.op, syntax.left, syntax.right)
        is Syntax.Postfix -> {
            val mark = when (syntax.op) {
                PostfixOperator.Factorial -> "!"
                PostfixOperator.Percent -> "%"
                PostfixOperator.Degree -> "°"
            }
            Piece(piece(syntax.operand).wrapped(Level.ATOM) + MathNode.Symbol(mark), Level.POWER)
        }
        is Syntax.Call -> call(syntax.function, syntax.arguments)
        is Syntax.Radical -> Piece(
            listOf(MathNode.Radical(index = syntax.index?.let { piece(it).nodes }, radicand = piece(syntax.radicand).nodes)),
            Level.ATOM,
        )
        is Syntax.Matrix -> {
            val rowCount = syntax.rows.size
            val colCount = if (rowCount == 0) 0 else syntax.rows[0].size
            Piece(
                listOf(
                    MathNode.Matrix(
                        rows = rowCount,
                        columns = colCount,
                        cells = syntax.rows.flatten().map { piece(it).nodes },
                    ),
                ),
                Level.ATOM,
            )
        }
    }

    private fun number(value: Rational): Piece {
        val sign = if (value.isNegative) listOf(MathNode.Symbol("−")) else emptyList()
        val magnitude = value.magnitude
        val level = if (value.isNegative) Level.SIGN else Level.ATOM
        if (magnitude.isInteger) {
            return Piece(sign + magnitude.numerator.toString().map { MathNode.Symbol(it.toString()) }, level)
        }
        terminatingDecimal(magnitude)?.let { decimal ->
            return Piece(sign + decimal.map { MathNode.Symbol(it.toString()) }, level)
        }
        val fraction = MathNode.Fraction(
            numerator = magnitude.numerator.toString().map { MathNode.Symbol(it.toString()) },
            denominator = magnitude.denominator.toString().map { MathNode.Symbol(it.toString()) },
        )
        return Piece(sign + fraction, level)
    }

    private fun terminatingDecimal(value: Rational): String? {
        var rest = value.denominator
        var twos = 0
        var fives = 0
        val two = BigInt(2)
        val five = BigInt(5)
        while ((rest % two).isZero) {
            rest /= two
            twos += 1
        }
        while ((rest % five).isZero) {
            rest /= five
            fives += 1
        }
        if (!rest.isOne) return null
        val places = maxOf(twos, fives)
        val scaled = value.numerator * (BigInt.power10(places) / value.denominator)
        var digits = scaled.toString()
        if (digits.length <= places) {
            digits = "0".repeat(places - digits.length + 1) + digits
        }
        val split = digits.length - places
        return digits.substring(0, split) + "." + digits.substring(split)
    }

    private fun binary(op: BinaryOperator, left: Syntax, right: Syntax): Piece = when (op) {
        BinaryOperator.Add -> {
            if (right is Syntax.Negate) {
                val minuend = piece(left).wrapped(Level.SUM)
                Piece(minuend + MathNode.Symbol("−") + piece(right.operand).wrapped(Level.PRODUCT), Level.SUM)
            } else {
                Piece(piece(left).wrapped(Level.SUM) + MathNode.Symbol("+") + piece(right).wrapped(Level.SUM), Level.SUM)
            }
        }
        BinaryOperator.Subtract -> Piece(
            piece(left).wrapped(Level.SUM) + MathNode.Symbol("−") + piece(right).wrapped(Level.PRODUCT),
            Level.SUM,
        )
        BinaryOperator.Multiply -> {
            val first = piece(left).wrapped(Level.PRODUCT)
            val second = piece(right).wrapped(Level.SIGN)
            val joined = if (isImplicit(first, second)) first + second else first + MathNode.Symbol("×") + second
            Piece(joined, Level.PRODUCT)
        }
        BinaryOperator.Divide -> Piece(
            listOf(MathNode.Fraction(numerator = piece(left).nodes, denominator = piece(right).nodes)),
            Level.ATOM,
        )
        BinaryOperator.Power -> Piece(
            piece(left).wrapped(Level.ATOM) + MathNode.Superscript(piece(right).nodes),
            Level.POWER,
        )
    }

    private fun isImplicit(left: List<MathNode>, right: List<MathNode>): Boolean {
        val start = right.firstOrNull() ?: return false
        val end = left.lastOrNull() ?: return false
        when (start) {
            is MathNode.Symbol -> {
                val ch = start.text.firstOrNull() ?: return false
                if (!ch.isLetter()) return false
            }
            is MathNode.Superscript -> return false
            else -> Unit
        }
        return when (end) {
            is MathNode.Symbol -> {
                val ch = end.text.firstOrNull() ?: return false
                ch.isLetter() || ch.isDigit() || end.text == "!" || end.text == "%" || end.text == "°" || end.text == "∞"
            }
            is MathNode.Superscript -> true
            else -> true
        }
    }

    private fun call(function: FunctionName, arguments: List<Syntax>): Piece {
        fun atom(node: MathNode): Piece = Piece(listOf(node), Level.ATOM)
        fun list(args: List<Syntax>): List<MathNode> {
            val nodes = mutableListOf<MathNode>()
            for ((index, argument) in args.withIndex()) {
                if (index > 0) nodes.add(MathNode.Symbol(","))
                nodes.addAll(piece(argument).nodes)
            }
            return nodes.toList()
        }

        return when (function) {
            FunctionName.Sqrt -> atom(MathNode.Radical(index = null, radicand = list(arguments)))
            FunctionName.Cbrt -> atom(MathNode.Radical(index = listOf(MathNode.Symbol("3")), radicand = list(arguments)))
            FunctionName.Root -> atom(
                MathNode.Radical(index = piece(arguments[1]).nodes, radicand = piece(arguments[0]).nodes),
            )
            FunctionName.Abs -> atom(MathNode.Absolute(list(arguments)))
            FunctionName.Log if arguments.size == 2 -> atom(
                MathNode.Logarithm(base = piece(arguments[1]).nodes, argument = piece(arguments[0]).nodes),
            )
            FunctionName.Int_, FunctionName.Sum, FunctionName.Lim, FunctionName.Diff -> {
                calculus(function, arguments)?.let { atom(it) }
                    ?: atom(MathNode.Function(name = function.rawName, argument = list(arguments)))
            }
            else -> atom(MathNode.Function(name = function.rawName, argument = list(arguments)))
        }
    }

    private fun calculus(function: FunctionName, arguments: List<Syntax>): MathNode? {
        if (arguments.isEmpty()) return null
        fun variable(index: Int): List<MathNode>? {
            val sym = arguments.getOrNull(index) as? Syntax.Symbol ?: return null
            return listOf(MathNode.Symbol(sym.name))
        }

        val expression = piece(arguments[0]).nodes
        return when (function) {
            FunctionName.Int_ -> when (arguments.size) {
                1 -> MathNode.Calculus(CalculusKind.Integral, listOf(expression, listOf(MathNode.Symbol("x")), emptyList(), emptyList()))
                2 -> {
                    val name = variable(1) ?: return null
                    MathNode.Calculus(CalculusKind.Integral, listOf(expression, name, emptyList(), emptyList()))
                }
                4 -> {
                    val name = variable(1) ?: return null
                    MathNode.Calculus(
                        CalculusKind.Integral,
                        listOf(expression, name, piece(arguments[2]).nodes, piece(arguments[3]).nodes),
                    )
                }
                else -> null
            }
            FunctionName.Sum -> {
                if (arguments.size < 4) return null
                val name = variable(1) ?: return null
                MathNode.Calculus(
                    CalculusKind.Sum,
                    listOf(expression, name, piece(arguments[2]).nodes, piece(arguments[3]).nodes),
                )
            }
            FunctionName.Lim -> {
                if (arguments.size < 3) return null
                val name = variable(1) ?: return null
                val point = piece(arguments[2]).nodes.toMutableList()
                if (arguments.size == 4) {
                    when (val side = arguments[3]) {
                        is Syntax.Number -> if (side.value == Rational.ONE) {
                            point.add(MathNode.Symbol("⁺"))
                        } else {
                            return null
                        }
                        is Syntax.Negate -> {
                            val inner = side.operand as? Syntax.Number ?: return null
                            if (inner.value == Rational.ONE) {
                                point.add(MathNode.Symbol("⁻"))
                            } else {
                                return null
                            }
                        }
                        else -> return null
                    }
                }
                MathNode.Calculus(CalculusKind.Limit, listOf(expression, name, point.toList()))
            }
            else -> {
                if (arguments.size > 2) return null
                MathNode.Calculus(CalculusKind.Derivative, listOf(expression, variable(1) ?: listOf(MathNode.Symbol("x"))))
            }
        }
    }
}
