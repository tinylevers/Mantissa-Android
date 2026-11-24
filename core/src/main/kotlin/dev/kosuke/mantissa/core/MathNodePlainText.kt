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
            is MathNode.Calculus -> "${kind.functionName}(${slots.joinToString(", ") { it.plainText }})"
            is MathNode.Matrix -> {
                val lines = (0 until rows).map { row ->
                    "[" + (0 until columns).joinToString(", ") { col -> cells[row * columns + col].plainText } + "]"
                }
                "[" + lines.joinToString(", ") + "]"
            }
        }
    }
