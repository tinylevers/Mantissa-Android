package dev.kosuke.mantissa.ui.keyboard

import dev.kosuke.mantissa.ui.math.isMathVariable
import dev.kosuke.mantissa.core.CalculusKind
import dev.kosuke.mantissa.core.MatrixChange
import dev.kosuke.mantissa.model.KeyAction
import dev.kosuke.mantissa.model.KeyboardMode
import java.util.Locale

/**
 * Visual glyph drawn on a calculator key.
 */
sealed class KeyGlyph {
    data class Text(val text: String) : KeyGlyph()

    /** The letter of a variable, drawn as it is in a formula. */
    data class Variable(val text: String) : KeyGlyph()
    data object Fraction : KeyGlyph()
    data object Root : KeyGlyph()
    data object Power : KeyGlyph()
    data object Group : KeyGlyph()
    data object Absolute : KeyGlyph()
    data object Logarithm : KeyGlyph()
    data class MatrixIcon(val rows: Int, val columns: Int) : KeyGlyph()
    data class Word(val key: WordKey) : KeyGlyph()

    enum class WordKey {
        AddRow,
        RemoveRow,
        AddColumn,
        RemoveColumn,
    }
}

data class KeySpec(
    val id: String,
    val glyph: KeyGlyph,
    val actions: List<KeyAction>,
    val alternates: List<Alternate> = emptyList(),
    val tone: Tone = Tone.Plain,
) {
    data class Alternate(
        val title: String,
        val actions: List<KeyAction>,
    )

    enum class Tone {
        Number,
        Plain,
    }
}

enum class KeyboardPage {
    Basic,
    Functions,
    Trigonometry,
    Calculus,
    Matrix,
    Statistics,
    Probability,
}

enum class TextPage(val columns: Int) {
    Latin(10),
    Greek(8),
    Symbols(8),
}

sealed class TextKey {
    data class Key(val spec: KeySpec) : TextKey()
    data object Shift : TextKey()
}

/**
 * Full 7-page × 3-mode math keyboard and 3-page letters keyboard definitions matching iOS `KeyboardLayout.swift`.
 */
object KeyboardLayout {
    fun pagesFor(mode: KeyboardMode): List<KeyboardPage> = when (mode) {
        KeyboardMode.Standard -> listOf(
            KeyboardPage.Basic,
            KeyboardPage.Functions,
            KeyboardPage.Trigonometry,
            KeyboardPage.Calculus,
        )
        KeyboardMode.Matrix -> listOf(
            KeyboardPage.Basic,
            KeyboardPage.Functions,
            KeyboardPage.Trigonometry,
            KeyboardPage.Matrix,
        )
        KeyboardMode.Statistics -> listOf(
            KeyboardPage.Basic,
            KeyboardPage.Functions,
            KeyboardPage.Statistics,
            KeyboardPage.Probability,
        )
    }

    /**
     * The keys of a page. A window with room shows the basic keys beside the other pages, so those pages then leave their
     * number pad out (`withNumberPad = false`) and have the operations as keys of their own.
     */
    fun rows(page: KeyboardPage, withNumberPad: Boolean = true): List<List<KeySpec>> = when (page) {
        KeyboardPage.Basic -> listOf(
            listOf(
                KeySpec(
                    id = "group",
                    glyph = KeyGlyph.Group,
                    actions = listOf(KeyAction.Group),
                    alternates = listOf(
                        KeySpec.Alternate("(", listOf(KeyAction.Literal("("))),
                        KeySpec.Alternate(")", listOf(KeyAction.Literal(")"))),
                        KeySpec.Alternate("|□|", listOf(KeyAction.Absolute)),
                    ),
                ),
                symbol(">", alternates = listOf("<", "≤", "≥", "≠").map(::alternate)),
                digit("7"),
                digit("8"),
                digit("9"),
                symbol("÷"),
            ),
            listOf(
                KeySpec("fraction", KeyGlyph.Fraction, listOf(KeyAction.Fraction)),
                KeySpec(
                    id = "root",
                    glyph = KeyGlyph.Root,
                    actions = listOf(KeyAction.SquareRoot),
                    alternates = listOf(
                        KeySpec.Alternate("ⁿ√□", listOf(KeyAction.NthRoot)),
                        KeySpec.Alternate("∛□", listOf(KeyAction.NthRoot, KeyAction.Symbol("3"), KeyAction.Right)),
                    ),
                ),
                digit("4"),
                digit("5"),
                digit("6"),
                symbol(
                    "×",
                    alternates = listOf(
                        KeySpec.Alternate(
                            "×10ⁿ",
                            listOf(KeyAction.Symbol("×"), KeyAction.Symbol("1"), KeyAction.Symbol("0"), KeyAction.Power),
                        ),
                    ),
                ),
            ),
            listOf(
                KeySpec(
                    id = "power",
                    glyph = KeyGlyph.Power,
                    actions = listOf(KeyAction.Power),
                    alternates = listOf(
                        KeySpec.Alternate("□²", listOf(KeyAction.Exponent("2"))),
                        KeySpec.Alternate("□³", listOf(KeyAction.Exponent("3"))),
                    ),
                ),
                symbol("x", alternates = listOf("y", "z", "a", "b", "t").map(::alternate)),
                digit("1"),
                digit("2"),
                digit("3"),
                symbol("−"),
            ),
            listOf(
                symbol("π", alternates = listOf("e", "i").map(::alternate)),
                symbol("%", alternates = listOf("!", "°").map(::alternate)),
                digit("0"),
                symbol(".", alternates = listOf(alternate(","))),
                symbol("=", alternates = listOf(alternate("≠"))),
                symbol("+"),
            ),
        )

        KeyboardPage.Functions -> listOf(
            listOf(
                function("ln"),
                function("log"),
                KeySpec("log□", KeyGlyph.Logarithm, listOf(KeyAction.Logarithm)),
                KeySpec("eˣ", KeyGlyph.Text("eˣ"), listOf(KeyAction.Symbol("e"), KeyAction.Power)),
                symbol("e"),
                KeySpec(
                    id = "abs",
                    glyph = KeyGlyph.Absolute,
                    actions = listOf(KeyAction.Absolute),
                    alternates = listOf("re", "im", "conj", "arg").map(::functionAlternate),
                ),
            ),
            listOf(
                function("nCr"),
                function("nPr"),
                symbol("!", alternates = listOf("gamma", "beta").map(::functionAlternate)),
                function("mod"),
                function("gcd"),
                function("lcm"),
            ),
            listOf(
                function("floor"),
                function("ceil"),
                function("round"),
                function("sign"),
                function("min"),
                function("max"),
            ),
            listOf(
                symbol(","),
                key("(", listOf(KeyAction.Symbol("("))),
                key(")", listOf(KeyAction.Symbol(")"))),
                symbol("π"),
                symbol("i"),
                symbol("="),
            ),
        )

        KeyboardPage.Trigonometry -> listOf(
            listOf(
                function("sin"),
                function("cos"),
                function("tan"),
                function("asin"),
                function("acos"),
                KeySpec(
                    id = "atan",
                    glyph = KeyGlyph.Text("atan"),
                    actions = listOf(KeyAction.Function("atan")),
                    alternates = listOf(
                        KeySpec.Alternate(
                            "atan(y, x)",
                            listOf(KeyAction.Function("atan"), KeyAction.Symbol("y"), KeyAction.Symbol(","), KeyAction.Symbol("x")),
                        ),
                    ),
                ),
            ),
            listOf(
                function("sinh"),
                function("cosh"),
                function("tanh"),
                function("asinh"),
                function("acosh"),
                function("atanh"),
            ),
            listOf(
                function("cot", alternates = listOf("acot", "coth", "acoth")),
                function("sec", alternates = listOf("asec", "sech", "asech")),
                function("csc", alternates = listOf("acsc", "csch", "acsch")),
                symbol("°"),
                symbol("π"),
                symbol("="),
            ),
            listOf(
                key("(", listOf(KeyAction.Symbol("("))),
                key(")", listOf(KeyAction.Symbol(")"))),
                symbol(","),
                symbol("x"),
                symbol("y"),
                symbol("e"),
            ),
        )

        KeyboardPage.Calculus -> listOf(
            listOf(
                KeySpec("lim", KeyGlyph.Text("lim"), listOf(KeyAction.Calculus(CalculusKind.Limit))),
                KeySpec("d/dx", KeyGlyph.Text("d/dx"), listOf(KeyAction.Calculus(CalculusKind.Derivative))),
                KeySpec("∫", KeyGlyph.Text("∫"), listOf(KeyAction.Calculus(CalculusKind.Integral))),
                KeySpec("Σ", KeyGlyph.Text("Σ"), listOf(KeyAction.Calculus(CalculusKind.Sum))),
                symbol("∞"),
                symbol(","),
            ),
            listOf(
                symbol("x"),
                symbol("y"),
                symbol("k"),
                symbol("n"),
                key("(", listOf(KeyAction.Symbol("("))),
                key(")", listOf(KeyAction.Symbol(")"))),
            ),
            listOf(
                symbol("π"),
                symbol("e"),
                symbol("i"),
                symbol("−"),
                symbol("+"),
                symbol("="),
            ),
            listOf(
                KeySpec("above", KeyGlyph.Text("a⁺"), listOf(KeyAction.Symbol("⁺"))),
                KeySpec("below", KeyGlyph.Text("a⁻"), listOf(KeyAction.Symbol("⁻"))),
                digit("0"),
                digit("1"),
                digit("2"),
                KeySpec("power", KeyGlyph.Power, listOf(KeyAction.Power)),
            ),
        )

        KeyboardPage.Probability -> if (!withNumberPad) {
            listOf(
                listOf(
                    family("binom", "binompdf", listOf("binomcdf", "binominv")),
                    family("poisson", "poissonpdf", listOf("poissoncdf", "poissoninv")),
                    family("geom", "geompdf", listOf("geomcdf", "geominv")),
                    family("hyper", "hyperpdf", listOf("hypercdf")),
                    family("uniform", "uniformpdf", listOf("uniformcdf", "uniforminv")),
                    family("expo", "exponentialpdf", listOf("exponentialcdf", "exponentialinv")),
                ),
                listOf(
                    function("normalpdf"),
                    function("normalcdf"),
                    function("normalinv"),
                    function("erf", alternates = listOf("erfc", "probit")),
                    function("gamma", alternates = listOf("beta", "gammainc", "betainc")),
                    symbol(","),
                ),
                listOf(
                    function("tpdf"),
                    function("tcdf"),
                    function("tinv"),
                    function("fpdf"),
                    function("fcdf"),
                    function("finv"),
                ),
                listOf(
                    function("chisqpdf"),
                    function("chisqcdf"),
                    function("chisqinv"),
                    function("nCr"),
                    function("nPr"),
                    symbol("."),
                ),
            )
        } else {
            listOf(
                listOf(
                    family("binom", "binompdf", listOf("binomcdf", "binominv")),
                    family("poisson", "poissonpdf", listOf("poissoncdf", "poissoninv")),
                    digit("7"),
                    digit("8"),
                    digit("9"),
                    symbol("÷"),
                ),
                listOf(
                    family("geom", "geompdf", listOf("geomcdf", "geominv", "hyperpdf", "hypercdf")),
                    family("normal", "normalcdf", listOf("normalpdf", "normalinv", "erf", "erfc", "probit")),
                    digit("4"),
                    digit("5"),
                    digit("6"),
                    symbol("−"),
                ),
                listOf(
                    family("t", "tcdf", listOf("tpdf", "tinv")),
                    family("chisq", "chisqcdf", listOf("chisqpdf", "chisqinv")),
                    digit("1"),
                    digit("2"),
                    digit("3"),
                    symbol("+"),
                ),
                listOf(
                    family("F", "fcdf", listOf("fpdf", "finv")),
                    family(
                        "uniform",
                        "uniformpdf",
                        listOf("uniformcdf", "uniforminv", "exponentialpdf", "exponentialcdf", "exponentialinv"),
                    ),
                    digit("0"),
                    symbol("."),
                    symbol(","),
                    symbol("="),
                ),
            )
        }

        KeyboardPage.Statistics -> if (!withNumberPad) {
            listOf(
                listOf(
                    dataKey("column", rows = 3, columns = 1, others = listOf(5 to 1, 8 to 1, 10 to 1, 20 to 1)),
                    dataKey("table", rows = 3, columns = 2, others = listOf(5 to 2, 8 to 2, 10 to 2, 20 to 2)),
                    KeySpec(
                        id = "addRow",
                        glyph = KeyGlyph.Word(KeyGlyph.WordKey.AddRow),
                        actions = listOf(KeyAction.MatrixOp(MatrixChange.AddRow)),
                        alternates = listOf(KeySpec.Alternate("− row", listOf(KeyAction.MatrixOp(MatrixChange.RemoveRow)))),
                    ),
                    function("stats"),
                    function("linreg"),
                    function("sort", alternates = listOf("mode")),
                ),
                listOf(
                    function("mean", alternates = listOf("count")),
                    function("median"),
                    function("total", alternates = listOf("sumsq")),
                    function("min"),
                    function("max"),
                    function("range"),
                ),
                listOf(
                    function("variance", alternates = listOf("varp")),
                    function("stdev", alternates = listOf("stdevp")),
                    function("quartile", alternates = listOf("iqr")),
                    function("percentile"),
                    function("cov", alternates = listOf("covp")),
                    function("corr"),
                ),
                listOf(
                    function("slope", alternates = listOf("intercept")),
                    function("mode"),
                    symbol(","),
                    key("(", listOf(KeyAction.Symbol("("))),
                    key(")", listOf(KeyAction.Symbol(")"))),
                    symbol("="),
                ),
            )
        } else {
            listOf(
                listOf(
                    dataKey(
                        "column",
                        rows = 3,
                        columns = 1,
                        others = listOf(5 to 1, 8 to 1, 10 to 1, 20 to 1, 3 to 2, 5 to 2, 8 to 2),
                    ),
                    KeySpec(
                        id = "addRow",
                        glyph = KeyGlyph.Word(KeyGlyph.WordKey.AddRow),
                        actions = listOf(KeyAction.MatrixOp(MatrixChange.AddRow)),
                        alternates = listOf(KeySpec.Alternate("− row", listOf(KeyAction.MatrixOp(MatrixChange.RemoveRow)))),
                    ),
                    digit("7"),
                    digit("8"),
                    digit("9"),
                    symbol("×"),
                ),
                listOf(
                    function("mean", alternates = listOf("median", "mode", "total", "count", "sumsq")),
                    function("stdev", alternates = listOf("variance", "stdevp", "varp", "range", "iqr")),
                    digit("4"),
                    digit("5"),
                    digit("6"),
                    symbol("−"),
                ),
                listOf(
                    function("quartile", alternates = listOf("percentile", "sort", "min", "max")),
                    function("stats", alternates = listOf("linreg")),
                    digit("1"),
                    digit("2"),
                    digit("3"),
                    symbol("+"),
                ),
                listOf(
                    function("corr", alternates = listOf("cov", "covp", "slope", "intercept")),
                    KeySpec(
                        id = "(",
                        glyph = KeyGlyph.Text("("),
                        actions = listOf(KeyAction.Symbol("(")),
                        alternates = listOf(alternate(")")),
                    ),
                    digit("0"),
                    symbol("."),
                    symbol(","),
                    symbol("="),
                ),
            )
        }

        KeyboardPage.Matrix -> if (!withNumberPad) {
            listOf(
                listOf(
                    KeySpec(
                        id = "matrix",
                        glyph = KeyGlyph.MatrixIcon(rows = 2, columns = 2),
                        actions = listOf(KeyAction.Matrix(rows = 2, columns = 2)),
                        alternates = listOf(
                            matrixSize(2, 3),
                            matrixSize(3, 2),
                            matrixSize(4, 4),
                        ),
                    ),
                    KeySpec("matrix3", KeyGlyph.MatrixIcon(rows = 3, columns = 3), listOf(KeyAction.Matrix(3, 3))),
                    KeySpec(
                        id = "vector",
                        glyph = KeyGlyph.MatrixIcon(rows = 3, columns = 1),
                        actions = listOf(KeyAction.Matrix(rows = 3, columns = 1)),
                        alternates = listOf(
                            matrixSize(2, 1),
                            matrixSize(4, 1),
                            matrixSize(1, 2),
                            matrixSize(1, 3),
                        ),
                    ),
                    KeySpec("identity", KeyGlyph.Text("Iₙ"), listOf(KeyAction.Function("identity"))),
                    KeySpec("addRow", KeyGlyph.Word(KeyGlyph.WordKey.AddRow), listOf(KeyAction.MatrixOp(MatrixChange.AddRow))),
                    KeySpec(
                        "addColumn",
                        KeyGlyph.Word(KeyGlyph.WordKey.AddColumn),
                        listOf(KeyAction.MatrixOp(MatrixChange.AddColumn)),
                    ),
                ),
                listOf(
                    function("det"),
                    function("trace"),
                    function("rank"),
                    function("rref"),
                    KeySpec("A⁻¹", KeyGlyph.Text("A⁻¹"), listOf(KeyAction.Power, KeyAction.Symbol("−"), KeyAction.Symbol("1"), KeyAction.Right)),
                    KeySpec("Aᵀ", KeyGlyph.Text("Aᵀ"), listOf(KeyAction.Power, KeyAction.Symbol("T"), KeyAction.Right)),
                ),
                listOf(
                    function("dot"),
                    function("cross"),
                    function("norm"),
                    KeySpec("eigvals", KeyGlyph.Text("λ"), listOf(KeyAction.Function("eigvals"))),
                    function("eigvecs"),
                    KeySpec("abs", KeyGlyph.Absolute, listOf(KeyAction.Absolute)),
                ),
                listOf(
                    KeySpec(
                        "removeRow",
                        KeyGlyph.Word(KeyGlyph.WordKey.RemoveRow),
                        listOf(KeyAction.MatrixOp(MatrixChange.RemoveRow)),
                    ),
                    KeySpec(
                        "removeColumn",
                        KeyGlyph.Word(KeyGlyph.WordKey.RemoveColumn),
                        listOf(KeyAction.MatrixOp(MatrixChange.RemoveColumn)),
                    ),
                    symbol(","),
                    key("(", listOf(KeyAction.Symbol("("))),
                    key(")", listOf(KeyAction.Symbol(")"))),
                    KeySpec("power", KeyGlyph.Power, listOf(KeyAction.Power)),
                ),
            )
        } else {
            listOf(
                listOf(
                    KeySpec(
                        id = "matrix",
                        glyph = KeyGlyph.MatrixIcon(rows = 2, columns = 2),
                        actions = listOf(KeyAction.Matrix(rows = 2, columns = 2)),
                        alternates = listOf(
                            matrixSize(3, 3),
                            matrixSize(2, 3),
                            matrixSize(3, 2),
                            KeySpec.Alternate("Iₙ", listOf(KeyAction.Function("identity"))),
                        ),
                    ),
                    KeySpec(
                        id = "vector",
                        glyph = KeyGlyph.MatrixIcon(rows = 3, columns = 1),
                        actions = listOf(KeyAction.Matrix(rows = 3, columns = 1)),
                        alternates = listOf(
                            matrixSize(2, 1),
                            matrixSize(4, 1),
                            matrixSize(1, 2),
                            matrixSize(1, 3),
                        ),
                    ),
                    digit("7"),
                    digit("8"),
                    digit("9"),
                    symbol("×"),
                ),
                listOf(
                    KeySpec(
                        id = "addRow",
                        glyph = KeyGlyph.Word(KeyGlyph.WordKey.AddRow),
                        actions = listOf(KeyAction.MatrixOp(MatrixChange.AddRow)),
                        alternates = listOf(KeySpec.Alternate("− row", listOf(KeyAction.MatrixOp(MatrixChange.RemoveRow)))),
                    ),
                    KeySpec(
                        id = "addColumn",
                        glyph = KeyGlyph.Word(KeyGlyph.WordKey.AddColumn),
                        actions = listOf(KeyAction.MatrixOp(MatrixChange.AddColumn)),
                        alternates = listOf(KeySpec.Alternate("− col", listOf(KeyAction.MatrixOp(MatrixChange.RemoveColumn)))),
                    ),
                    digit("4"),
                    digit("5"),
                    digit("6"),
                    symbol("−"),
                ),
                listOf(
                    KeySpec(
                        id = "det",
                        glyph = KeyGlyph.Text("det"),
                        actions = listOf(KeyAction.Function("det")),
                        alternates = listOf("trace", "rank", "rref").map(::functionAlternate) +
                            listOf(KeySpec.Alternate("|□|", listOf(KeyAction.Absolute))),
                    ),
                    KeySpec(
                        id = "A⁻¹",
                        glyph = KeyGlyph.Text("A⁻¹"),
                        actions = listOf(KeyAction.Power, KeyAction.Symbol("−"), KeyAction.Symbol("1"), KeyAction.Right),
                        alternates = listOf(
                            KeySpec.Alternate("Aᵀ", listOf(KeyAction.Power, KeyAction.Symbol("T"), KeyAction.Right)),
                        ),
                    ),
                    digit("1"),
                    digit("2"),
                    digit("3"),
                    symbol("+"),
                ),
                listOf(
                    KeySpec(
                        id = "dot",
                        glyph = KeyGlyph.Text("dot"),
                        actions = listOf(KeyAction.Function("dot")),
                        alternates = listOf("cross", "norm").map(::functionAlternate),
                    ),
                    KeySpec(
                        id = "eigvals",
                        glyph = KeyGlyph.Text("λ"),
                        actions = listOf(KeyAction.Function("eigvals")),
                        alternates = listOf(functionAlternate("eigvecs")),
                    ),
                    digit("0"),
                    symbol("."),
                    symbol(","),
                    KeySpec("power", KeyGlyph.Power, listOf(KeyAction.Power)),
                ),
            )
        }
    }

    fun textRows(page: TextPage, shifted: Boolean): List<List<TextKey>> {
        fun letter(text: String, tone: KeySpec.Tone = KeySpec.Tone.Plain): TextKey =
            TextKey.Key(KeySpec(text, KeyGlyph.Text(text), listOf(KeyAction.Symbol(text)), tone = tone))

        fun row(characters: String, applyShift: Boolean = false, tone: KeySpec.Tone = KeySpec.Tone.Plain): List<TextKey> =
            characters.map { ch ->
                val text = if (applyShift) ch.toString().uppercase(Locale.ROOT) else ch.toString()
                letter(text, tone)
            }

        fun literal(text: String): TextKey =
            TextKey.Key(KeySpec(text, KeyGlyph.Text(text), listOf(KeyAction.Literal(text))))

        return when (page) {
            TextPage.Latin -> listOf(
                row("1234567890", tone = KeySpec.Tone.Number),
                row("qwertyuiop", applyShift = shifted),
                row("asdfghjkl", applyShift = shifted) + listOf(letter("=")),
                listOf(TextKey.Shift) + row("zxcvbnm", applyShift = shifted) + listOf(letter(","), letter(".")),
            )
            TextPage.Greek -> listOf(
                row("αβγδεζηθ"),
                row("ικλμνξοπ"),
                row("ρστυφχψω"),
                row("ΓΔΘΛΞΦΨΩ"),
            )
            TextPage.Symbols -> listOf(
                listOf(
                    letter("("),
                    letter(")"),
                    literal("["),
                    literal("]"),
                    literal("{"),
                    literal("}"),
                    literal("|"),
                    letter(","),
                ),
                listOf(
                    letter("="),
                    letter("≠"),
                    letter("<"),
                    letter(">"),
                    letter("≤"),
                    letter("≥"),
                    letter("."),
                    letter(";"),
                ),
                listOf(
                    letter("+"),
                    letter("−"),
                    letter("×"),
                    letter("÷"),
                    letter("!"),
                    letter("%"),
                    letter("°"),
                    letter("∞"),
                ),
                listOf(
                    letter("π"),
                    letter("e"),
                    letter("i"),
                    letter("^"),
                    letter("/"),
                    letter("²"),
                    letter("³"),
                    TextKey.Key(KeySpec("⁻¹", KeyGlyph.Text("⁻¹"), listOf(KeyAction.Symbol("⁻"), KeyAction.Symbol("¹")))),
                ),
            )
        }
    }

    private fun key(id: String, actions: List<KeyAction>): KeySpec =
        KeySpec(id = id, glyph = KeyGlyph.Text(id), actions = actions)

    private fun symbol(
        text: String,
        tone: KeySpec.Tone = KeySpec.Tone.Plain,
        alternates: List<KeySpec.Alternate> = emptyList(),
    ): KeySpec = KeySpec(
        id = text,
        glyph = if (text.isMathVariable()) KeyGlyph.Variable(text) else KeyGlyph.Text(text),
        actions = listOf(KeyAction.Symbol(text)),
        alternates = alternates,
        tone = tone,
    )

    private fun digit(text: String): KeySpec = symbol(text, tone = KeySpec.Tone.Number)

    private fun function(name: String, alternates: List<String> = emptyList()): KeySpec = KeySpec(
        id = name,
        glyph = KeyGlyph.Text(name),
        actions = listOf(KeyAction.Function(name)),
        alternates = alternates.map(::functionAlternate),
    )

    private fun family(title: String, name: String, others: List<String>): KeySpec = KeySpec(
        id = title,
        glyph = KeyGlyph.Text(title),
        actions = listOf(KeyAction.Function(name)),
        alternates = listOf(functionAlternate(name)) + others.map(::functionAlternate),
    )

    private fun functionAlternate(name: String): KeySpec.Alternate =
        KeySpec.Alternate(title = name, actions = listOf(KeyAction.Function(name)))

    private fun alternate(text: String): KeySpec.Alternate =
        KeySpec.Alternate(title = text, actions = listOf(KeyAction.Symbol(text)))

    private fun matrixSize(rows: Int, columns: Int): KeySpec.Alternate =
        KeySpec.Alternate(title = "${rows}×$columns", actions = listOf(KeyAction.Matrix(rows, columns)))

    private fun dataKey(id: String, rows: Int, columns: Int, others: List<Pair<Int, Int>>): KeySpec = KeySpec(
        id = id,
        glyph = KeyGlyph.MatrixIcon(rows = minOf(rows, 3), columns = columns),
        actions = listOf(KeyAction.Matrix(rows = rows, columns = columns)),
        alternates = others.map { (r, c) -> matrixSize(r, c) },
    )
}
