package dev.kosuke.mantissa.accessibility

import dev.kosuke.mantissa.core.CalculusKind
import dev.kosuke.mantissa.core.MathNode
import dev.kosuke.mantissa.model.HistoryEntry
import java.util.Locale

/**
 * Turns a typeset [MathNode] tree or [HistoryEntry] into natural spoken words for TalkBack
 * in English and Japanese (with Japanese denominator-first fraction order and natural word order).
 */
object SpokenMath {
    private val EN_SYMBOL_WORDS: Map<String, String> = mapOf(
        "−" to "minus",
        "+" to "plus",
        "×" to "times",
        "·" to "times",
        "÷" to "divided by",
        "=" to "equals",
        "<" to "is less than",
        ">" to "is greater than",
        "≤" to "is less than or equal to",
        "≥" to "is greater than or equal to",
        "≠" to "is not equal to",
        "≈" to "approximately",
        "π" to "pi",
        "∞" to "infinity",
        "°" to "degrees",
        "!" to "factorial",
        "%" to "percent",
        "," to "comma",
        ";" to "semicolon",
        "^" to "to the power",
        "/" to "over",
        "|" to "bar",
        "[" to "open bracket",
        "]" to "close bracket",
        "{" to "open brace",
        "}" to "close brace",
        "(" to "open parenthesis",
        ")" to "close parenthesis",
        "⁻" to "minus",
        "⁺" to "plus",
        "²" to "squared",
        "³" to "cubed",
        "¹" to "1",
        "∪" to "union",
    )

    private val JA_SYMBOL_WORDS: Map<String, String> = mapOf(
        "−" to "マイナス",
        "+" to "プラス",
        "×" to "かける",
        "·" to "かける",
        "÷" to "割る",
        "=" to "イコール",
        "<" to "小なり",
        ">" to "大なり",
        "≤" to "小なりイコール",
        "≥" to "大なりイコール",
        "≠" to "ノットイコール",
        "≈" to "約",
        "π" to "パイ",
        "∞" to "無限大",
        "°" to "度",
        "!" to "の階乗",
        "%" to "パーセント",
        "," to "コンマ",
        ";" to "セミコロン",
        "^" to "のべき乗",
        "/" to "分の",
        "|" to "縦棒",
        "[" to "開き角括弧",
        "]" to "閉じ角括弧",
        "{" to "開き波括弧",
        "}" to "閉じ波括弧",
        "(" to "括弧",
        ")" to "括弧閉じ",
        "⁻" to "マイナス",
        "⁺" to "プラス",
        "²" to "の2乗",
        "³" to "の3乗",
        "¹" to "1",
        "∪" to "和集合",
    )

    private val EN_FUNCTION_WORDS: Map<String, String> = mapOf(
        "sin" to "sine",
        "cos" to "cosine",
        "tan" to "tangent",
        "asin" to "arcsine",
        "acos" to "arccosine",
        "atan" to "arctangent",
        "sinh" to "hyperbolic sine",
        "cosh" to "hyperbolic cosine",
        "tanh" to "hyperbolic tangent",
        "ln" to "natural log",
        "log" to "log",
        "exp" to "exponential",
        "sqrt" to "square root",
        "cbrt" to "cube root",
        "abs" to "absolute value",
        "floor" to "floor",
        "ceil" to "ceiling",
        "round" to "round",
        "det" to "determinant",
        "inverse" to "inverse",
        "transpose" to "transpose",
        "trace" to "trace",
        "rank" to "rank",
    )

    private val JA_FUNCTION_WORDS: Map<String, String> = mapOf(
        "sin" to "サイン",
        "cos" to "コサイン",
        "tan" to "タンジェント",
        "asin" to "アークサイン",
        "acos" to "アークコサイン",
        "atan" to "アークタンジェント",
        "sinh" to "双曲線サイン",
        "cosh" to "双曲線コサイン",
        "tanh" to "双曲線タンジェント",
        "ln" to "自然対数",
        "log" to "対数",
        "exp" to "指数関数",
        "sqrt" to "平方根",
        "cbrt" to "立方根",
        "abs" to "絶対値",
        "floor" to "床関数",
        "ceil" to "天井関数",
        "round" to "四捨五入",
        "det" to "行列式",
        "inverse" to "逆行列",
        "transpose" to "転置",
        "trace" to "トレース",
        "rank" to "階数",
    )

    private const val RELATION_SYMBOLS = "=<>≤≥≠"

    fun text(nodes: List<MathNode>, locale: Locale = Locale.getDefault()): String {
        val ja = isJapanese(locale)
        val spoken = collapseSpaces(speak(nodes, ja))
        return if (spoken.isEmpty()) emptyWord(ja) else spoken
    }

    fun functionWord(name: String, locale: Locale = Locale.getDefault()): String {
        val fnWords = if (isJapanese(locale)) JA_FUNCTION_WORDS else EN_FUNCTION_WORDS
        return fnWords[name] ?: name
    }

    fun text(
        entry: HistoryEntry,
        locale: Locale = Locale.getDefault(),
        listName: String? = null,
    ): String {
        val ja = isJapanese(locale)
        val problem = if (entry.lines.isEmpty()) {
            emptyWord(ja)
        } else {
            entry.lines.joinToString(", ") { text(it, locale) }
        }
        val base = when {
            entry.exact.isNotEmpty() -> {
                val isRelation = entry.text.any { it in RELATION_SYMBOLS }
                val sep = if (isRelation) ", " else " ${equalsWord(ja)} "
                problem + sep + text(entry.exact, locale)
            }
            entry.decimal != null -> {
                "$problem, ${approximatelyWord(ja)} ${text(entry.decimal, locale)}"
            }
            else -> {
                "$problem, ${graphWord(ja)}"
            }
        }
        val sb = StringBuilder(base)
        val note = entry.note?.takeIf { it.isNotBlank() }
        if (note != null) {
            sb.append(if (ja) ". メモ: " else ". note: ").append(note)
        }
        val cleanListName = listName?.takeIf { it.isNotBlank() }
        if (cleanListName != null) {
            sb.append(if (ja) ". リスト: " else ". list: ").append(cleanListName)
        }
        return collapseSpaces(sb.toString())
    }

    private fun isJapanese(locale: Locale): Boolean =
        locale.language == Locale.JAPANESE.language

    private fun emptyWord(ja: Boolean): String = if (ja) "空" else "empty"

    private fun equalsWord(ja: Boolean): String = if (ja) "イコール" else "equals"

    private fun approximatelyWord(ja: Boolean): String = if (ja) "約" else "approximately"

    private fun graphWord(ja: Boolean): String = if (ja) "グラフ" else "Graph"

    private fun collapseSpaces(raw: String): String =
        raw.split(' ').filter { it.isNotEmpty() }.joinToString(" ")

    private fun speak(nodes: List<MathNode>, ja: Boolean): String {
        val symbolWords = if (ja) JA_SYMBOL_WORDS else EN_SYMBOL_WORDS
        val parts = ArrayList<String>()
        var joinable = false

        for (node in nodes) {
            when (node) {
                is MathNode.Symbol -> {
                    val symbol = node.text
                    val word = symbolWords[symbol]
                    if (word != null) {
                        parts.add(word)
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
                    val spokenExponent = speak(node.content, ja)
                    val formatted = if (ja) {
                        when (spokenExponent) {
                            "2" -> "${base}の2乗"
                            "3" -> "${base}の3乗"
                            else -> "${base}の${spokenExponent.ifEmpty { emptyWord(true) }}乗"
                        }
                    } else {
                        when (spokenExponent) {
                            "2" -> "$base squared"
                            "3" -> "$base cubed"
                            else -> "$base to the power ${spokenExponent.ifEmpty { emptyWord(false) }}"
                        }
                    }
                    parts.add(formatted)
                    joinable = false
                }
                else -> {
                    parts.add(structure(node, ja))
                    joinable = false
                }
            }
        }
        return parts.joinToString(" ")
    }

    private fun isNumeric(text: String): Boolean =
        text.isNotEmpty() && text.all { it.isDigit() || it == '.' }

    private fun slot(nodes: List<MathNode>, ja: Boolean): String {
        val spoken = speak(nodes, ja)
        return if (spoken.isEmpty()) emptyWord(ja) else spoken
    }

    private fun isSimple(nodes: List<MathNode>): Boolean {
        if (nodes.size == 1 && nodes[0] is MathNode.Symbol) return true
        return nodes.isNotEmpty() && nodes.all { it is MathNode.Symbol && isNumeric(it.text) }
    }

    private fun structure(node: MathNode, ja: Boolean): String = when (node) {
        is MathNode.Symbol, is MathNode.Superscript -> ""
        is MathNode.Fraction -> {
            val num = slot(node.numerator, ja)
            val den = slot(node.denominator, ja)
            if (ja) {
                val over = "${den}分の${num}"
                if (isSimple(node.numerator) && isSimple(node.denominator)) {
                    over
                } else {
                    "分数 ${over}、分数終わり"
                }
            } else {
                val over = "$num over $den"
                if (isSimple(node.numerator) && isSimple(node.denominator)) {
                    over
                } else {
                    "the fraction $over, end of fraction"
                }
            }
        }
        is MathNode.Radical -> {
            val radicand = slot(node.radicand, ja)
            val index = node.index
            if (index != null) {
                val spokenIndex = slot(index, ja)
                if (ja) "${radicand}の${spokenIndex}乗根" else "root $spokenIndex of $radicand"
            } else if (ja) {
                if (isSimple(node.radicand)) {
                    "${radicand}の平方根"
                } else {
                    "${radicand}の平方根、根号終わり"
                }
            } else {
                if (isSimple(node.radicand)) {
                    "square root of $radicand"
                } else {
                    "the square root of $radicand, end of root"
                }
            }
        }
        is MathNode.Group -> {
            val inner = slot(node.content, ja)
            if (ja) "括弧 $inner 括弧閉じ" else "open parenthesis $inner close parenthesis"
        }
        is MathNode.Function -> {
            val spokenName = functionWord(node.name, if (ja) Locale.JAPANESE else Locale.ENGLISH)
            val arg = slot(node.argument, ja)
            if (ja) "${arg}の${spokenName}" else "$spokenName of $arg"
        }
        is MathNode.Absolute -> {
            val inner = slot(node.content, ja)
            if (ja) "${inner}の絶対値" else "absolute value of $inner"
        }
        is MathNode.Logarithm -> {
            val base = slot(node.base, ja)
            val arg = slot(node.argument, ja)
            if (ja) "${base}を底とする${arg}の対数" else "log base $base of $arg"
        }
        is MathNode.Calculus -> calculus(node.kind, node.slots, ja)
        is MathNode.Matrix -> matrix(node.rows, node.columns, node.cells, ja)
    }

    private fun calculus(kind: CalculusKind, slots: List<List<MathNode>>, ja: Boolean): String {
        fun at(index: Int): List<MathNode> = if (index < slots.size) slots[index] else emptyList()
        return when (kind) {
            CalculusKind.Integral -> {
                val integrand = slot(at(0), ja)
                val variable = slot(at(1), ja)
                if (at(2).isEmpty() && at(3).isEmpty()) {
                    if (ja) {
                        "${integrand}を${variable}で積分"
                    } else {
                        "integral of $integrand with respect to $variable"
                    }
                } else {
                    val lower = slot(at(2), ja)
                    val upper = slot(at(3), ja)
                    if (ja) {
                        "${integrand}を${variable}で${lower}から${upper}まで積分"
                    } else {
                        "integral from $lower to $upper of $integrand with respect to $variable"
                    }
                }
            }
            CalculusKind.Sum -> {
                val body = slot(at(0), ja)
                val variable = slot(at(1), ja)
                val lower = slot(at(2), ja)
                val upper = slot(at(3), ja)
                if (ja) {
                    "${variable}が${lower}から${upper}までの${body}の総和"
                } else {
                    "sum of $body for $variable from $lower to $upper"
                }
            }
            CalculusKind.Limit -> {
                val expr = slot(at(0), ja)
                val variable = slot(at(1), ja)
                val target = slot(at(2), ja)
                if (ja) {
                    "${variable}が${target}に近づくときの${expr}の極限"
                } else {
                    "limit of $expr as $variable approaches $target"
                }
            }
            CalculusKind.Derivative -> {
                val expr = slot(at(0), ja)
                val variable = slot(at(1), ja)
                if (ja) {
                    "${expr}を${variable}で微分"
                } else {
                    "derivative of $expr with respect to $variable"
                }
            }
        }
    }

    private fun matrix(
        rows: Int,
        columns: Int,
        cells: List<List<MathNode>>,
        ja: Boolean,
    ): String {
        fun cell(row: Int, column: Int): String {
            val index = row * columns + column
            return if (index < cells.size) slot(cells[index], ja) else emptyWord(ja)
        }
        val comma = if (ja) "，" else ", "
        if (columns == 1) {
            val entries = (0 until rows).joinToString(comma) { cell(it, 0) }
            return if (ja) {
                "${rows}要素のベクトル：${entries}"
            } else {
                "vector with $rows entries: $entries"
            }
        }
        val spokenRows = (0 until rows).map { row ->
            val rowValues = (0 until columns).joinToString(comma) { col -> cell(row, col) }
            if (ja) {
                "${row + 1}行目：${rowValues}．"
            } else {
                "row ${row + 1}: $rowValues."
            }
        }
        return if (ja) {
            "${rows}行${columns}列の行列．" + spokenRows.joinToString(" ")
        } else {
            "matrix with $rows rows and $columns columns. " + spokenRows.joinToString(" ")
        }
    }
}
