package dev.kosuke.mantissa.accessibility

import android.content.res.Resources
import dev.kosuke.mantissa.R
import dev.kosuke.mantissa.core.CalculusKind
import dev.kosuke.mantissa.core.MathNode
import dev.kosuke.mantissa.model.HistoryEntry

/**
 * Turns a typeset [MathNode] tree or [HistoryEntry] into natural spoken words for TalkBack
 * using localized string resources in English and Japanese.
 */
object SpokenMath {
    private val SYMBOL_WORD_IDS: Map<String, Int> = mapOf(
        "−" to R.string.spoken_sym_minus,
        "+" to R.string.spoken_sym_plus,
        "×" to R.string.spoken_sym_times,
        "·" to R.string.spoken_sym_times,
        "÷" to R.string.spoken_sym_divided_by,
        "=" to R.string.spoken_sym_equals,
        "<" to R.string.spoken_sym_less_than,
        ">" to R.string.spoken_sym_greater_than,
        "≤" to R.string.spoken_sym_less_equal,
        "≥" to R.string.spoken_sym_greater_equal,
        "≠" to R.string.spoken_sym_not_equal,
        "≈" to R.string.spoken_sym_approximately,
        "π" to R.string.spoken_sym_pi,
        "∞" to R.string.spoken_sym_infinity,
        "°" to R.string.spoken_sym_degrees,
        "!" to R.string.spoken_sym_factorial,
        "%" to R.string.spoken_sym_percent,
        "," to R.string.spoken_sym_comma,
        ";" to R.string.spoken_sym_semicolon,
        "^" to R.string.spoken_sym_power,
        "/" to R.string.spoken_sym_over,
        "|" to R.string.spoken_sym_bar,
        "[" to R.string.spoken_sym_open_bracket,
        "]" to R.string.spoken_sym_close_bracket,
        "{" to R.string.spoken_sym_open_brace,
        "}" to R.string.spoken_sym_close_brace,
        "(" to R.string.spoken_sym_open_paren,
        ")" to R.string.spoken_sym_close_paren,
        "⁻" to R.string.spoken_sym_minus,
        "⁺" to R.string.spoken_sym_plus,
        "²" to R.string.spoken_sym_squared,
        "³" to R.string.spoken_sym_cubed,
        "¹" to R.string.spoken_sym_sup_one,
        "∪" to R.string.spoken_sym_union,
    )

    private val FUNCTION_WORD_IDS: Map<String, Int> = mapOf(
        "sin" to R.string.spoken_fn_sin,
        "cos" to R.string.spoken_fn_cos,
        "tan" to R.string.spoken_fn_tan,
        "asin" to R.string.spoken_fn_asin,
        "acos" to R.string.spoken_fn_acos,
        "atan" to R.string.spoken_fn_atan,
        "sinh" to R.string.spoken_fn_sinh,
        "cosh" to R.string.spoken_fn_cosh,
        "tanh" to R.string.spoken_fn_tanh,
        "ln" to R.string.spoken_fn_ln,
        "log" to R.string.spoken_fn_log,
        "exp" to R.string.spoken_fn_exp,
        "sqrt" to R.string.spoken_fn_sqrt,
        "cbrt" to R.string.spoken_fn_cbrt,
        "abs" to R.string.spoken_fn_abs,
        "floor" to R.string.spoken_fn_floor,
        "ceil" to R.string.spoken_fn_ceil,
        "round" to R.string.spoken_fn_round,
        "det" to R.string.spoken_fn_det,
        "inverse" to R.string.spoken_fn_inverse,
        "transpose" to R.string.spoken_fn_transpose,
        "trace" to R.string.spoken_fn_trace,
        "rank" to R.string.spoken_fn_rank,
    )

    private const val RELATION_SYMBOLS = "=<>≤≥≠"

    fun text(nodes: List<MathNode>, resources: Resources): String =
        text(nodes, AndroidSpeechResources(resources))

    fun text(nodes: List<MathNode>, resources: SpeechResources): String {
        val spoken = collapseSpaces(speak(nodes, resources))
        return if (spoken.isEmpty()) resources.get(R.string.spoken_empty) else spoken
    }

    fun functionWord(name: String, resources: Resources): String =
        functionWord(name, AndroidSpeechResources(resources))

    fun functionWord(name: String, resources: SpeechResources): String {
        val id = FUNCTION_WORD_IDS[name] ?: return name
        return resources.get(id)
    }

    fun text(
        entry: HistoryEntry,
        resources: Resources,
        listName: String? = null,
    ): String = text(entry, AndroidSpeechResources(resources), listName)

    fun text(
        entry: HistoryEntry,
        resources: SpeechResources,
        listName: String? = null,
    ): String {
        val problem = if (entry.lines.isEmpty()) {
            resources.get(R.string.spoken_empty)
        } else {
            entry.lines.joinToString(", ") { text(it, resources) }
        }
        val base = when {
            entry.exact.isNotEmpty() -> {
                val isRelation = entry.text.any { it in RELATION_SYMBOLS }
                val sep = if (isRelation) ", " else " ${resources.get(R.string.spoken_sym_equals)} "
                problem + sep + text(entry.exact, resources)
            }
            entry.decimal != null -> {
                "$problem, ${resources.get(R.string.spoken_sym_approximately)} ${text(entry.decimal, resources)}"
            }
            else -> {
                "$problem, ${resources.get(R.string.graph_label)}"
            }
        }
        val sb = StringBuilder(base)
        val note = entry.note?.takeIf { it.isNotBlank() }
        if (note != null) {
            sb.append(resources.get(R.string.spoken_note_suffix, note))
        }
        val cleanListName = listName?.takeIf { it.isNotBlank() }
        if (cleanListName != null) {
            sb.append(resources.get(R.string.spoken_list_suffix, cleanListName))
        }
        return collapseSpaces(sb.toString())
    }

    private fun collapseSpaces(raw: String): String =
        raw.split(' ').filter { it.isNotEmpty() }.joinToString(" ")

    private fun speak(nodes: List<MathNode>, resources: SpeechResources): String {
        val parts = ArrayList<String>()
        var joinable = false

        for (node in joinDigits(nodes)) {
            when (node) {
                is MathNode.Symbol -> {
                    val symbol = node.text
                    val wordId = SYMBOL_WORD_IDS[symbol]
                    if (wordId != null) {
                        parts.add(resources.get(wordId))
                        joinable = false
                    } else if (
                        joinable &&
                        parts.isNotEmpty() &&
                        isNumeric(symbol) &&
                        isNumeric(parts.last().takeLast(1))
                    ) {
                        parts[parts.lastIndex] = parts.last() + symbol
                    } else {
                        parts.add(symbol)
                        joinable = isNumeric(symbol)
                    }
                    if (symbol == "." &&
                        parts.size >= 2 &&
                        isNumeric(parts[parts.size - 2].takeLast(1))
                    ) {
                        parts.removeAt(parts.lastIndex)
                        parts[parts.lastIndex] = parts.last() + "."
                        joinable = true
                    }
                }
                is MathNode.Superscript -> {
                    val base = if (parts.isNotEmpty()) parts.removeAt(parts.lastIndex) else ""
                    val spokenExponent = speak(node.content, resources)
                    val formatted = when (spokenExponent) {
                        "2" -> resources.get(R.string.spoken_squared_fmt, base)
                        "3" -> resources.get(R.string.spoken_cubed_fmt, base)
                        else -> resources.get(
                            R.string.spoken_power_fmt,
                            base,
                            spokenExponent.ifEmpty { resources.get(R.string.spoken_empty) },
                        )
                    }
                    parts.add(formatted)
                    joinable = false
                }
                else -> {
                    parts.add(structure(node, resources))
                    joinable = false
                }
            }
        }
        return parts.joinToString(" ")
    }

    /** Joins digits up front: appending thousands of them one at a time to a growing string is quadratic. */
    private fun joinDigits(nodes: List<MathNode>): List<MathNode> {
        val joined = ArrayList<MathNode>(nodes.size)
        val run = StringBuilder()
        fun flush() {
            if (run.isEmpty()) return
            joined.add(MathNode.Symbol(run.toString()))
            run.clear()
        }
        for (node in nodes) {
            if (node is MathNode.Symbol && node.text.length == 1 && node.text[0].isDigit()) {
                run.append(node.text)
            } else {
                flush()
                joined.add(node)
            }
        }
        flush()
        return joined
    }

    private fun isNumeric(text: String): Boolean =
        text.isNotEmpty() && text.all { it.isDigit() || it == '.' }

    private fun slot(nodes: List<MathNode>, resources: SpeechResources): String {
        val spoken = speak(nodes, resources)
        return if (spoken.isEmpty()) resources.get(R.string.spoken_empty) else spoken
    }

    private fun isSimple(nodes: List<MathNode>): Boolean {
        if (nodes.size == 1 && nodes[0] is MathNode.Symbol) return true
        return nodes.isNotEmpty() && nodes.all { it is MathNode.Symbol && isNumeric(it.text) }
    }

    private fun structure(node: MathNode, resources: SpeechResources): String = when (node) {
        is MathNode.Symbol, is MathNode.Superscript -> ""
        is MathNode.Fraction -> {
            val num = slot(node.numerator, resources)
            val den = slot(node.denominator, resources)
            val over = resources.get(R.string.spoken_fraction_simple, num, den)
            if (isSimple(node.numerator) && isSimple(node.denominator)) {
                over
            } else {
                resources.get(R.string.spoken_fraction_compound, over)
            }
        }
        is MathNode.Radical -> {
            val radicand = slot(node.radicand, resources)
            val index = node.index
            if (index != null) {
                val spokenIndex = slot(index, resources)
                resources.get(R.string.spoken_nth_root, spokenIndex, radicand)
            } else if (isSimple(node.radicand)) {
                resources.get(R.string.spoken_sqrt_simple, radicand)
            } else {
                resources.get(R.string.spoken_sqrt_compound, radicand)
            }
        }
        is MathNode.Group -> {
            val inner = slot(node.content, resources)
            resources.get(R.string.spoken_group_fmt, inner)
        }
        is MathNode.Function -> {
            val spokenName = functionWord(node.name, resources)
            val arg = slot(node.argument, resources)
            resources.get(R.string.spoken_function_fmt, spokenName, arg)
        }
        is MathNode.Absolute -> {
            val inner = slot(node.content, resources)
            resources.get(R.string.spoken_abs_fmt, inner)
        }
        is MathNode.Logarithm -> {
            val base = slot(node.base, resources)
            val arg = slot(node.argument, resources)
            resources.get(R.string.spoken_log_base_fmt, base, arg)
        }
        is MathNode.Calculus -> calculus(node.kind, node.slots, resources)
        is MathNode.Matrix -> matrix(node.rows, node.columns, node.cells, resources)
    }

    private fun calculus(
        kind: CalculusKind,
        slots: List<List<MathNode>>,
        resources: SpeechResources,
    ): String {
        fun at(index: Int): List<MathNode> = if (index < slots.size) slots[index] else emptyList()
        return when (kind) {
            CalculusKind.Integral -> {
                val integrand = slot(at(0), resources)
                val variable = slot(at(1), resources)
                if (at(2).isEmpty() && at(3).isEmpty()) {
                    resources.get(R.string.spoken_integral_indef_fmt, integrand, variable)
                } else {
                    val lower = slot(at(2), resources)
                    val upper = slot(at(3), resources)
                    resources.get(R.string.spoken_integral_def_fmt, integrand, variable, lower, upper)
                }
            }
            CalculusKind.Sum -> {
                val body = slot(at(0), resources)
                val variable = slot(at(1), resources)
                val lower = slot(at(2), resources)
                val upper = slot(at(3), resources)
                resources.get(R.string.spoken_sum_fmt, body, variable, lower, upper)
            }
            CalculusKind.Limit -> {
                val expr = slot(at(0), resources)
                val variable = slot(at(1), resources)
                val target = slot(at(2), resources)
                resources.get(R.string.spoken_limit_fmt, expr, variable, target)
            }
            CalculusKind.Derivative -> {
                val expr = slot(at(0), resources)
                val variable = slot(at(1), resources)
                resources.get(R.string.spoken_derivative_fmt, expr, variable)
            }
        }
    }

    private fun matrix(
        rows: Int,
        columns: Int,
        cells: List<List<MathNode>>,
        resources: SpeechResources,
    ): String {
        fun cell(row: Int, column: Int): String {
            val index = row * columns + column
            return if (index < cells.size) slot(cells[index], resources) else resources.get(R.string.spoken_empty)
        }
        val comma = resources.get(R.string.spoken_list_comma)
        if (columns == 1) {
            val entries = (0 until rows).joinToString(comma) { cell(it, 0) }
            return resources.get(R.string.spoken_vector_fmt, rows, entries)
        }
        val spokenRows = (0 until rows).map { row ->
            val rowValues = (0 until columns).joinToString(comma) { col -> cell(row, col) }
            resources.get(R.string.spoken_matrix_row_fmt, row + 1, rowValues)
        }
        return resources.get(R.string.spoken_matrix_fmt, rows, columns, spokenRows.joinToString(" "))
    }
}
