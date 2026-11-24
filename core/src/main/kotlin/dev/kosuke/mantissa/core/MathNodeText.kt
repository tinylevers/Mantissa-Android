package dev.kosuke.mantissa.core

/**
 * Exact parser-readable text rendering of [MathNode] trees and [MathEditor] lines.
 */
val MathNode.parserText: String
    get() = when (this) {
        is MathNode.Symbol -> text
        is MathNode.Fraction -> "((${numerator.parserText})/(${denominator.parserText}))"
        is MathNode.Radical -> {
            if (index == null) {
                "√(${radicand.parserText})"
            } else {
                "root(${radicand.parserText},${index.parserText})"
            }
        }
        is MathNode.Superscript -> "^(${content.parserText})"
        is MathNode.Group -> "(${content.parserText})"
        is MathNode.Function -> "$name(${argument.parserText})"
        is MathNode.Absolute -> "abs(${content.parserText})"
        is MathNode.Logarithm -> "log(${argument.parserText},${base.parserText})"
        is MathNode.Calculus -> {
            val arguments = mutableListOf(slots[0].parserText, slots[1].parserText)
            when (kind) {
                CalculusKind.Integral -> {
                    // An integral with no ends is indefinite; with either end it is definite,
                    // leaving a missing bound empty so the parser flags it as incomplete.
                    if (slots[2].isNotEmpty() || slots[3].isNotEmpty()) {
                        arguments.add(slots[2].parserText)
                        arguments.add(slots[3].parserText)
                    }
                }
                CalculusKind.Sum -> {
                    arguments.add(slots[2].parserText)
                    arguments.add(slots[3].parserText)
                }
                CalculusKind.Limit -> {
                    var point = slots[2]
                    var direction: String? = null
                    val last = point.lastOrNull()
                    if (last is MathNode.Symbol && (last.text == "⁺" || last.text == "⁻")) {
                        point = point.dropLast(1)
                        direction = if (last.text == "⁺") "1" else "-1"
                    }
                    arguments.add(point.parserText)
                    if (direction != null) arguments.add(direction)
                }
                CalculusKind.Derivative -> Unit
            }
            "${kind.functionName}(${arguments.joinToString(",")})"
        }
        is MathNode.Matrix -> {
            val lines = (0 until rows).map { row ->
                "[" + (0 until columns).joinToString(",") { col -> cells[row * columns + col].parserText } + "]"
            }
            "[" + lines.joinToString(",") + "]"
        }
    }

private val MathNode.isLetterSymbol: Boolean
    get() = symbolCharacter?.isLetter() == true

private val MathNode.isFunctionNode: Boolean
    get() = when (this) {
        is MathNode.Function, is MathNode.Logarithm, is MathNode.Calculus -> true
        else -> false
    }

val List<MathNode>.parserText: String
    get() {
        val text = StringBuilder()
        var previous: MathNode? = null
        for (node in this) {
            // Two adjacent letters or a letter before a function call would merge into one identifier.
            if (previous != null && previous.isLetterSymbol && (node.isLetterSymbol || node.isFunctionNode)) {
                text.append('*')
            }
            // Prevent adjacent "!" and "=" from being tokenized as "!=".
            if (previous is MathNode.Symbol && previous.text == "!" && node is MathNode.Symbol && node.text == "=") {
                text.append(' ')
            }
            text.append(node.parserText)
            previous = node
        }
        return text.toString()
    }

val MathEditor.text: String
    get() = lines.map { it.parserText }.filter { it.isNotEmpty() }.joinToString("\n")
