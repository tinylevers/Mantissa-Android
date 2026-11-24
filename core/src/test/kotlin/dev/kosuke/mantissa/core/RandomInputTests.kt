package dev.kosuke.mantissa.core

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Port of iOS `RandomInputTests.swift`: fuzzing gate exercising evaluation, otherForms,
 * typesetting, solving, plotting, and malformed random strings without hangs or uncaught exceptions.
 */
class RandomInputTests {
    private val atoms = listOf(
        "x", "y", "2", "3", "0", "1", "10", "0.5", "π", "e", "i", "7", "100", "1/2", "∞", "a",
        "[[1,2],[3,4]]", "[[x,1],[0,y]]", "[[1],[2],[3]]", "[[0,0],[0,0]]", "[[a,b,c]]",
    )
    private val functions = listOf(
        "sin", "cos", "tan", "ln", "log", "sqrt", "abs", "asin", "atan", "exp", "cbrt", "sinh", "cosh", "floor", "sign",
        "acos", "re", "im", "conj",
        "det", "inverse", "transpose", "trace", "rank", "rref", "norm", "identity",
    )
    private val matrices = listOf(
        "[[1,2],[3,4]]", "[[x,1],[0,y]]", "[[1],[2],[3]]", "[[0,0],[0,0]]", "[[a,b,c]]", "[[2,0],[0,2]]",
    )
    private val statistics: List<Pair<String, IntRange>> = listOf(
        "mean" to 1..4, "median" to 1..4, "mode" to 1..4, "variance" to 1..4, "stdev" to 1..4, "varp" to 1..3,
        "sort" to 1..3, "count" to 1..3, "total" to 1..3, "iqr" to 1..4, "range" to 1..3, "min" to 1..3, "max" to 1..3,
        "quartile" to 2..2, "percentile" to 2..2, "cov" to 1..2, "corr" to 1..2, "slope" to 1..2, "intercept" to 1..2,
        "stats" to 1..4, "linreg" to 1..2, "polyreg" to 2..3, "expreg" to 1..2, "powreg" to 1..2, "logreg" to 1..2,
    )
    private val distributions: List<Pair<String, Int>> = listOf(
        "binompdf" to 3, "binomcdf" to 3, "binominv" to 3, "poissonpdf" to 2, "poissoncdf" to 2, "poissoninv" to 2,
        "geompdf" to 2, "geomcdf" to 2, "geominv" to 2, "hyperpdf" to 4, "hypercdf" to 4, "uniformpdf" to 3,
        "uniformcdf" to 3, "uniforminv" to 3, "exponentialpdf" to 2, "exponentialcdf" to 2, "exponentialinv" to 2,
        "normalpdf" to 3, "normalcdf" to 3, "normalinv" to 3, "erf" to 1, "erfc" to 1, "probit" to 1,
        "tpdf" to 2, "tcdf" to 2, "tinv" to 2, "chisqpdf" to 2, "chisqcdf" to 2, "chisqinv" to 2,
        "fpdf" to 3, "fcdf" to 3, "finv" to 3, "gamma" to 1, "beta" to 2,
        "gammainc" to 2, "gammaincinv" to 2, "betainc" to 3, "betaincinv" to 3,
    )
    private val distributionAtoms = listOf(
        "x", "2", "3", "0.5", "1/2", "10", "7", "0", "1", "-1", "0.9", "a", "√2", "5",
    )
    private val tables = listOf(
        "[[1],[2],[3],[4]]", "[[1,2],[2,3],[3,5]]", "[[1],[1],[1]]", "[[1,2],[1,3],[1,5]]",
        "[[0,1],[1,2],[2,4],[3,8]]", "[[x],[2],[3]]", "[[1,0],[2,0],[3,0]]",
    )
    private val operators = listOf("+", "-", "*", "/", "^")
    private val relations = listOf("=", "<", ">", "<=", ">=", "≠")

    private inner class Writer(val generator: SplitMix64) {
        fun <T> pick(list: List<T>): T = list[(generator.next() % list.size.toULong()).toInt()]

        fun expression(depth: Int): String {
            if (depth == 0 || generator.next() % 5UL == 0UL) return pick(atoms)
            return when ((generator.next() % 9UL).toInt()) {
                0, 1, 2 -> "(${expression(depth - 1)}${pick(operators)}${expression(depth - 1)})"
                3, 4 -> "${pick(functions)}(${expression(depth - 1)})"
                5 -> "${expression(depth - 1)}!"
                6 -> when ((generator.next() % 4UL).toInt()) {
                    0 -> "int(${expression(depth - 1)},x)"
                    1 -> "diff(${expression(depth - 1)},x)"
                    2 -> "lim(${expression(depth - 1)},x,${pick(atoms)})"
                    else -> "sum(${expression(depth - 1)},k,1,${pick(listOf("5", "n", "∞", "50"))})"
                }
                7 -> if (generator.next() % 3UL == 0UL) {
                    statisticsCall()
                } else {
                    "${pick(listOf("dot", "cross"))}(${expression(depth - 1)},${expression(depth - 1)})"
                }
                else -> "${pick(listOf("+", "-"))}${expression(depth - 1)}"
            }
        }

        fun statisticsCall(): String {
            if (generator.next() % 2UL == 0UL) {
                val (name, range) = pick(statistics)
                val span = (range.last - range.first + 1).toULong()
                val count = range.first + (generator.next() % span).toInt()
                val data = (0 until count).map {
                    if (generator.next() % 2UL == 0UL) pick(tables) else pick(atoms)
                }
                return "$name(${data.joinToString(",")})"
            }
            val (name, arity) = pick(distributions)
            val args = (0 until arity).map { pick(distributionAtoms) }
            return "$name(${args.joinToString(",")})"
        }

        fun statement(): String = when ((generator.next() % 7UL).toInt()) {
            0, 1 -> "${expression(3)}${pick(relations)}${expression(3)}"
            2 -> "${expression(3)}=${expression(2)}\n${expression(3)}=${expression(2)}"
            3 -> "A=${pick(matrices)}\nB=${pick(matrices)}\n" +
                "${pick(listOf("A", "B", "X", "a", "x"))}" +
                "${pick(listOf("", "*", "+", "-"))}" +
                "${pick(listOf("A", "B", "X", "(A+B)", "A^2", "A^T"))}=" +
                pick(listOf("B", "A", "X", "A*B", "[[1,2],[3,4]]", "A^(-1)"))
            4 -> statisticsCall()
            else -> expression(4)
        }
    }

    @Test
    fun everythingTheAppDoes() {
        val count = 400
        val limitSeconds = 20.0
        val writer = Writer(SplitMix64(4242UL))
        val calculator = Calculator()
        val slow = mutableListOf<String>()
        for (i in 0 until count) {
            val text = writer.statement()
            val started = System.nanoTime()
            try {
                when (val result = calculator.compute(text)) {
                    is Computation.Number -> {
                        result.evaluation.otherForms
                        Typesetter.nodes(result.evaluation.exact).parserText
                    }
                    is Computation.MatrixValue -> {
                        val nodes = Typesetter.nodes(result.matrix)
                        nodes.parserText
                        nodes.plainText
                        result.matrix.approximations(20)
                    }
                    is Computation.Lines -> {
                        for (line in result.lines) {
                            when (val q = line.quantity) {
                                is Quantity.Scalar -> Typesetter.nodes(q.expr).plainText
                                is Quantity.MatrixValue -> Typesetter.nodes(q.matrix).plainText
                                is Quantity.ReportValue -> {
                                    for (row in q.report.rows) {
                                        for (v in row.values) Typesetter.nodes(v).plainText
                                    }
                                }
                            }
                        }
                    }
                    is Computation.ReportValue -> {
                        for (row in result.report.rows) {
                            for (v in row.values) Typesetter.nodes(v).plainText
                        }
                    }
                }
            } catch (e: CalculatorException) {
                if (e.error is CalculatorError.Unsupported) {
                    try {
                        calculator.solve(text)
                    } catch (_: CalculatorException) {
                        // Typed calculator errors are expected for unsolvable random inputs.
                    }
                }
            }
            val content = calculator.plotContent(text)
            if (!content.isEmpty) {
                val window = PlotViewport.fit(content)
                PlotAnalysis.points(content.functions, from = window.xMin, to = window.xMax, samples = 400)
                for (fn in content.functions) {
                    PlotSampler.segments(fn, window, count = 200)
                }
                for (rel in content.relations) {
                    PlotSampler.contourLines(rel, window, columns = 40, rows = 60)
                }
            }
            val elapsed = (System.nanoTime() - started) / 1e9
            if (elapsed > limitSeconds) slow.add("${text.replace("\n", " ; ")} (${elapsed}s)")
        }
        assertTrue(slow.isEmpty(), "took over ${limitSeconds}s: $slow")
    }

    @Test
    fun randomMalformedStringsNeverCrashOrHang() {
        val rng = SplitMix64(987_654_321UL)
        val tokens = listOf(
            "x", "y", "0", "1", "9", ".", "+", "-", "*", "/", "^", "(", ")", "[", "]", "{", "}",
            "|", "=", "<", ">", "≤", "≥", "≠", "!", "%", "°", ",", "\n", " ", "√", "π", "∞",
            "sin", "log", "det", "mean", "lim", "int", "sum", "diff", "＋", "（", "）", "　", "?", "@", "\\",
        )
        val calculator = Calculator()
        val slow = mutableListOf<String>()
        for (i in 0 until 500) {
            val len = 1 + (rng.next() % 24UL).toInt()
            val text = buildString {
                repeat(len) {
                    append(tokens[(rng.next() % tokens.size.toULong()).toInt()])
                }
            }
            val started = System.nanoTime()
            try {
                calculator.compute(text)
            } catch (_: CalculatorException) {
                // Expected for malformed/unsupported input.
            }
            try {
                calculator.solve(text)
            } catch (_: CalculatorException) {
                // Expected for malformed/unsupported input.
            }
            val content = calculator.plotContent(text)
            if (!content.isEmpty) {
                val window = PlotViewport.fit(content)
                for (fn in content.functions) PlotSampler.segments(fn, window, count = 64)
            }
            val editor = MathEditor()
            editor.paste(text)
            assertTrue(editor.isValid)
            val elapsed = (System.nanoTime() - started) / 1e9
            if (elapsed > 10.0) slow.add("${text.replace("\n", " ; ")} (${elapsed}s)")
        }
        assertTrue(slow.isEmpty(), "malformed input took over 10s: $slow")
    }
}
