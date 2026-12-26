package dev.kosuke.mantissa.core

/**
 * Human-readable plain text rendering of [MathNode] trees for clipboard copy and sharing.
 */
private val spacedSymbols: Set<String> = setOf("+", "−", "×", "÷", "=", "<", ">", "≤", "≥", "≠")
private const val SUBSCRIPT_DIGITS = "₀₁₂₃₄₅₆₇₈₉"

private fun endsWithTightOperand(node: MathNode): Boolean = when (node) {
    is MathNode.Superscript -> true
    is MathNode.Radical -> node.index == null
    else -> false
}

private fun startsOperand(node: MathNode): Boolean = when (node) {
    is MathNode.Symbol -> {
        val first = node.text.firstOrNull()
        first != null && (first.isLetter() || first.isDigit() || first == '∞')
    }
    is MathNode.Superscript -> false
    else -> true
}

private fun List<MathNode>.precedesOperand(index: Int): Boolean {
    var before = index - 1
    while (before >= 0) {
        val node = this[before]
        if (node is MathNode.Symbol && node.text == " ") {
            before -= 1
        } else {
            break
        }
    }
    if (before < 0) return true
    val previous = (this[before] as? MathNode.Symbol)?.text ?: return false
    return previous in spacedSymbols || previous == "," || previous == "(" || previous == "["
}

private val String.isAtomic: Boolean
    get() {
        if (isEmpty()) return true
        if (all { it.isDigit() || it == '.' }) return true
        if (length == 1) return true
        if (startsWith("√")) return substring(1).isAtomic
        val last = lastOrNull() ?: return false
        if (last != ')' && last != '|') return false
        var depth = 0
        var opening = -1
        for (index in indices) {
            val ch = this[index]
            if (ch == '(') {
                if (depth == 0) opening = index
                depth += 1
            } else if (ch == ')') {
                depth -= 1
                if (depth < 0) return false
                if (depth == 0 && index != lastIndex) return false
            }
        }
        if (depth != 0) return false
        if (last == '|') {
            return first() == '|' && substring(1, lastIndex).none { it == '|' }
        }
        if (opening < 0) return false
        if (opening == 0) return true
        var name = substring(0, opening)
        if (name.startsWith("log") && name.length > 3) {
            name = "log"
        }
        return FunctionName.entries.any { it.rawName == name }
    }

private val String.isSingleTerm: Boolean
    get() {
        if (isEmpty()) return true
        if (startsWith("−") || startsWith("-")) return false
        var depth = 0
        for (ch in this) {
            when (ch) {
                '(' -> depth += 1
                '|' -> Unit
                ')' -> depth -= 1
                ' ', '+', '−', '-', '×', '÷', '/', '=', '<', '>', '≤', '≥', '≠', ',' -> {
                    if (depth == 0) return false
                }
            }
        }
        return true
    }

val List<MathNode>.plainText: String
    get() {
        val sb = StringBuilder()
        for ((index, node) in withIndex()) {
            // `e^3e^x` would read as e^(3e^x), and `√x√2` as √(x√2): insert a dot after a tight operand.
            if (index > 0 && endsWithTightOperand(this[index - 1]) && startsOperand(node)) {
                sb.append('·')
            }
            when (node) {
                is MathNode.Symbol -> {
                    val symbol = node.text
                    if (symbol in spacedSymbols) {
                        val isSign = (symbol == "−" || symbol == "+") && precedesOperand(index)
                        if (isSign) {
                            sb.append(symbol)
                        } else {
                            sb.append(' ').append(symbol).append(' ')
                        }
                    } else if (symbol == ",") {
                        sb.append(", ")
                    } else {
                        sb.append(symbol)
                    }
                }
                else -> sb.append(node.plainText)
            }
        }
        var text = sb.toString()
        while (text.contains("  ")) {
            text = text.replace("  ", " ")
        }
        return text.trim(' ')
    }

/**
 * The formula as it is put on the clipboard: written as a person writes it ([plainText]) when that is read back as the same
 * formula, here and by the iOS app, and as the calculator reads it ([parserText]) when it is not: `(2/3)^2` written
 * `2/3^2` would be pasted as another number. A logarithm with a base is written `log(8, 2)`, since `log₂(8)` is not read.
 */
val List<MathNode>.clipboardText: String
    get() {
        val readable = map(::withTypedLogarithms).plainText
        val typed = parserText
        val meant = statement(typed) ?: return readable
        // Pasting reads `3e+6` as a power of ten, so the calculator's own writing of 3·e + 6 is not always a way out.
        return when (meant) {
            statement(withPowersOfTen(readable)) -> readable
            statement(withPowersOfTen(typed)) -> typed
            else -> readable
        }
    }

private fun statement(text: String): Statement? = try {
    Parser.parse(text)
} catch (_: ParseException) {
    null
} catch (_: StackOverflowError) {
    null
}

private fun withTypedLogarithms(node: MathNode): MathNode {
    fun all(nodes: List<MathNode>) = nodes.map(::withTypedLogarithms)
    return when (node) {
        is MathNode.Symbol -> node
        is MathNode.Fraction -> MathNode.Fraction(all(node.numerator), all(node.denominator))
        is MathNode.Radical -> MathNode.Radical(node.index?.let(::all), all(node.radicand))
        is MathNode.Superscript -> MathNode.Superscript(all(node.content))
        is MathNode.Group -> MathNode.Group(all(node.content))
        is MathNode.Function -> MathNode.Function(node.name, all(node.argument))
        is MathNode.Absolute -> MathNode.Absolute(all(node.content))
        is MathNode.Logarithm ->
            MathNode.Function("log", all(node.argument) + MathNode.Symbol(",") + all(node.base))
        is MathNode.Calculus -> MathNode.Calculus(node.kind, node.slots.map(::all))
        is MathNode.Matrix -> MathNode.Matrix(node.rows, node.columns, node.cells.map(::all))
    }
}

val MathNode.plainText: String
    get() {
        fun bracketed(nodes: List<MathNode>, strict: Boolean = true): String {
            val text = nodes.plainText
            return if (if (strict) text.isAtomic else text.isSingleTerm) text else "($text)"
        }
        return when (this) {
            is MathNode.Symbol -> text
            is MathNode.Fraction -> "${bracketed(numerator, strict = false)}/${bracketed(denominator)}"
            is MathNode.Radical -> {
                if (index == null) {
                    "√${bracketed(radicand)}"
                } else {
                    "root(${radicand.plainText}, ${index.plainText})"
                }
            }
            is MathNode.Superscript -> "^${bracketed(content)}"
            is MathNode.Group -> "(${content.plainText})"
            is MathNode.Function -> "$name(${argument.plainText})"
            is MathNode.Absolute -> {
                val inner = content.plainText
                if ('|' in inner) "abs($inner)" else "|$inner|"
            }
            is MathNode.Logarithm -> {
                val digits = base.plainText
                val written = if (digits.isNotEmpty() && digits.all { it in '0'..'9' }) {
                    digits.map { SUBSCRIPT_DIGITS[it - '0'] }.joinToString("")
                } else {
                    "_${bracketed(base)}"
                }
                "log$written(${argument.plainText})"
            }
            // An integral without limits is written `int(x^2, x)`: with the two empty places it could not be pasted back.
            is MathNode.Calculus -> {
                val written = if (kind == CalculusKind.Integral && slots[2].isEmpty() && slots[3].isEmpty()) slots.take(2) else slots
                "${kind.functionName}(${written.joinToString(", ") { it.plainText }})"
            }
            is MathNode.Matrix -> {
                val lines = (0 until rows).map { row ->
                    "[" + (0 until columns).joinToString(", ") { col -> cells[row * columns + col].plainText } + "]"
                }
                "[" + lines.joinToString(", ") + "]"
            }
        }
    }
