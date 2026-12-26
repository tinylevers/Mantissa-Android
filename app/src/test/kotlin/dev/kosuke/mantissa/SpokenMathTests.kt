package dev.kosuke.mantissa

import dev.kosuke.mantissa.accessibility.SpokenMath
import dev.kosuke.mantissa.core.CalculusKind
import dev.kosuke.mantissa.core.MathEditor
import dev.kosuke.mantissa.core.MathNode
import dev.kosuke.mantissa.core.paste
import dev.kosuke.mantissa.model.HistoryEntry
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.Locale

/** Port of iOS `SpokenMathTests.swift` for both English and Japanese TalkBack speech. */
class SpokenMathTests {
    private val en = XmlSpeechResources(Locale.ENGLISH)
    private val ja = XmlSpeechResources(Locale.JAPANESE)

    private fun nodes(text: String): List<MathNode> {
        val editor = MathEditor()
        assertTrue(editor.paste(text), text)
        return editor.lines[0]
    }

    private fun spoken(text: String, resources: XmlSpeechResources = en): String =
        SpokenMath.text(nodes(text), resources)

    @Test
    fun englishEquationsNumbersPowersFractionsAndRoots() {
        assertEquals("x squared minus 5 x plus 6 equals 0", spoken("x^2-5x+6=0"))
        assertEquals("12.5 plus 3", spoken("12.5+3"))
        assertEquals("123", spoken("123"))
        assertEquals("x cubed", spoken("x^3"))
        assertEquals("x to the power n", spoken("x^n"))
        assertEquals("2 to the power 10", spoken("2^10"))

        assertEquals(
            "3 over 2",
            SpokenMath.text(listOf(MathNode.Fraction(listOf(MathNode.Symbol("3")), listOf(MathNode.Symbol("2")))), en),
        )
        assertEquals(
            "the fraction 1 plus x over 2, end of fraction",
            SpokenMath.text(
                listOf(MathNode.Fraction(listOf(MathNode.Symbol("1"), MathNode.Symbol("+"), MathNode.Symbol("x")), listOf(MathNode.Symbol("2")))),
                en,
            ),
        )
        assertEquals(
            "square root of 6",
            SpokenMath.text(listOf(MathNode.Radical(null, listOf(MathNode.Symbol("6")))), en),
        )
        assertEquals(
            "the square root of 6 minus x, end of root",
            SpokenMath.text(
                listOf(MathNode.Radical(null, listOf(MathNode.Symbol("6"), MathNode.Symbol("−"), MathNode.Symbol("x")))),
                en,
            ),
        )
        assertEquals(
            "root 3 of 8",
            SpokenMath.text(listOf(MathNode.Radical(listOf(MathNode.Symbol("3")), listOf(MathNode.Symbol("8")))), en),
        )
        assertEquals("empty", SpokenMath.text(emptyList(), en))
    }

    @Test
    fun englishFunctionsCalculusAndMatrices() {
        assertEquals(
            "sine of x",
            SpokenMath.text(listOf(MathNode.Function("sin", listOf(MathNode.Symbol("x")))), en),
        )
        assertEquals(
            "gcd of 4",
            SpokenMath.text(listOf(MathNode.Function("gcd", listOf(MathNode.Symbol("4")))), en),
        )
        assertEquals(
            "absolute value of minus 5",
            SpokenMath.text(listOf(MathNode.Absolute(listOf(MathNode.Symbol("−"), MathNode.Symbol("5")))), en),
        )

        val integral = MathNode.Calculus(
            CalculusKind.Integral,
            listOf(listOf(MathNode.Symbol("x"), MathNode.Superscript(listOf(MathNode.Symbol("2")))), listOf(MathNode.Symbol("x")), emptyList(), emptyList()),
        )
        assertEquals("integral of x squared with respect to x", SpokenMath.text(listOf(integral), en))

        val definite = MathNode.Calculus(
            CalculusKind.Integral,
            listOf(listOf(MathNode.Symbol("x")), listOf(MathNode.Symbol("x")), listOf(MathNode.Symbol("0")), listOf(MathNode.Symbol("1"))),
        )
        assertEquals("integral from 0 to 1 of x with respect to x", SpokenMath.text(listOf(definite), en))

        val limit = MathNode.Calculus(
            CalculusKind.Limit,
            listOf(listOf(MathNode.Symbol("x")), listOf(MathNode.Symbol("x")), listOf(MathNode.Symbol("0"))),
        )
        assertEquals("limit of x as x approaches 0", SpokenMath.text(listOf(limit), en))

        val derivative = MathNode.Calculus(
            CalculusKind.Derivative,
            listOf(listOf(MathNode.Symbol("x"), MathNode.Superscript(listOf(MathNode.Symbol("3")))), listOf(MathNode.Symbol("x"))),
        )
        assertEquals("derivative of x cubed with respect to x", SpokenMath.text(listOf(derivative), en))

        val cells = listOf(listOf(MathNode.Symbol("1")), listOf(MathNode.Symbol("2")), listOf(MathNode.Symbol("3")), listOf(MathNode.Symbol("4")))
        assertEquals(
            "matrix with 2 rows and 2 columns. row 1: 1, 2. row 2: 3, 4.",
            SpokenMath.text(listOf(MathNode.Matrix(2, 2, cells)), en),
        )
        assertEquals(
            "vector with 3 entries: 1, 2, empty",
            SpokenMath.text(listOf(MathNode.Matrix(3, 1, listOf(listOf(MathNode.Symbol("1")), listOf(MathNode.Symbol("2")), emptyList()))), en),
        )
    }

    @Test
    fun japaneseOrderAndHistoryRows() {
        assertEquals(
            "3分の2",
            SpokenMath.text(listOf(MathNode.Fraction(listOf(MathNode.Symbol("2")), listOf(MathNode.Symbol("3")))), ja),
        )
        assertEquals(
            "6の平方根",
            SpokenMath.text(listOf(MathNode.Radical(null, listOf(MathNode.Symbol("6")))), ja),
        )
        assertEquals("xの2乗 マイナス 5 x プラス 6 イコール 0", spoken("x^2-5x+6=0", ja))

        val definite = MathNode.Calculus(
            CalculusKind.Integral,
            listOf(listOf(MathNode.Symbol("x")), listOf(MathNode.Symbol("x")), listOf(MathNode.Symbol("0")), listOf(MathNode.Symbol("1"))),
        )
        assertEquals("xをxで0から1まで積分", SpokenMath.text(listOf(definite), ja))

        val cells = listOf(listOf(MathNode.Symbol("1")), listOf(MathNode.Symbol("2")), listOf(MathNode.Symbol("3")), listOf(MathNode.Symbol("4")))
        assertEquals(
            "2行2列の行列．1行目：1，2． 2行目：3，4．",
            SpokenMath.text(listOf(MathNode.Matrix(2, 2, cells)), ja),
        )

        fun entry(problem: String, exact: String? = null, decimal: String? = null): HistoryEntry =
            HistoryEntry(
                lines = listOf(nodes(problem)),
                exact = exact?.let { nodes(it) } ?: emptyList(),
                decimal = decimal?.let { nodes(it) },
            )

        assertEquals("2 plus 3 equals 5", SpokenMath.text(entry("2+3", exact = "5"), en))
        val solved = entry("x^2-5x+6=0").copy(
            exact = nodes("x=2") + listOf(MathNode.Symbol(","), MathNode.Symbol(" ")) + nodes("x=3"),
        )
        assertEquals(
            "x squared minus 5 x plus 6 equals 0, x equals 2 comma x equals 3",
            SpokenMath.text(solved, en),
        )
        assertEquals("1 over 3, approximately 0.333", SpokenMath.text(entry("1/3", decimal = "0.333"), en))
        assertEquals("sine of x, Graph", SpokenMath.text(entry("sin(x)"), en))
        assertEquals("2 プラス 3 イコール 5", SpokenMath.text(entry("2+3", exact = "5"), ja))
        assertEquals("3分の1, 約 0.333", SpokenMath.text(entry("1/3", decimal = "0.333"), ja))
    }

    @Test
    fun functionKeyWordsInEnglishAndJapanese() {
        assertEquals("sine", SpokenMath.functionWord("sin", en))
        assertEquals("natural log", SpokenMath.functionWord("ln", en))
        assertEquals("determinant", SpokenMath.functionWord("det", en))
        assertEquals("gcd", SpokenMath.functionWord("gcd", en))

        assertEquals("サイン", SpokenMath.functionWord("sin", ja))
        assertEquals("自然対数", SpokenMath.functionWord("ln", ja))
        assertEquals("行列式", SpokenMath.functionWord("det", ja))
        assertEquals("gcd", SpokenMath.functionWord("gcd", ja))
    }

    @Test
    fun historyRowReadsNoteAndListInEnglishAndJapanese() {
        val noted = HistoryEntry(
            lines = listOf(nodes("2+3")),
            exact = nodes("5"),
            decimal = null,
            note = "check the sign",
        )
        assertEquals(
            "2 plus 3 equals 5. note: check the sign. list: Exam 1",
            SpokenMath.text(noted, en, listName = "Exam 1"),
        )
        assertEquals(
            "2 plus 3 equals 5. note: check the sign",
            SpokenMath.text(noted, en),
        )
        assertEquals(
            "2 プラス 3 イコール 5. メモ: check the sign. リスト: 試験1",
            SpokenMath.text(noted, ja, listName = "試験1"),
        )
    }
}
