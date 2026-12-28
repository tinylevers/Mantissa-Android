package dev.kosuke.mantissa.model

import dev.kosuke.mantissa.core.Assignment
import dev.kosuke.mantissa.core.ComplexDecimal
import dev.kosuke.mantissa.core.Expr
import dev.kosuke.mantissa.core.MathException
import dev.kosuke.mantissa.core.MathNode
import dev.kosuke.mantissa.core.PeriodicSolution
import dev.kosuke.mantissa.core.Quantity
import dev.kosuke.mantissa.core.Report
import dev.kosuke.mantissa.core.Solved
import dev.kosuke.mantissa.core.SolvedBound
import dev.kosuke.mantissa.core.SolvedInterval
import dev.kosuke.mantissa.core.SolvedValue
import dev.kosuke.mantissa.core.Typesetter
import dev.kosuke.mantissa.core.WorkedLine
import dev.kosuke.mantissa.core.approximation
import dev.kosuke.mantissa.core.isGaussianInteger
import dev.kosuke.mantissa.core.isWrittenLargerThan
import dev.kosuke.mantissa.core.plainText

/**
 * The largest number or matrix that is written out exactly (see `isWrittenLargerThan`). The longest exact fraction the
 * engine makes, about 42,000 digits, stays under it.
 */
internal const val SHOWN_LIMIT = 100_000

/** The same for one solution of an equation, of which there can be many. */
private const val SOLUTION_SHOWN_LIMIT = 50_000

/**
 * Localization-agnostic caption identifier for statistics/regression report rows.
 */
sealed class ReportCaption {
    data object Count : ReportCaption()
    data object Mean : ReportCaption()
    data object Total : ReportCaption()
    data object SumOfSquares : ReportCaption()
    data object SampleDeviation : ReportCaption()
    data object PopulationDeviation : ReportCaption()
    data object Minimum : ReportCaption()
    data object FirstQuartile : ReportCaption()
    data object Median : ReportCaption()
    data object ThirdQuartile : ReportCaption()
    data object Maximum : ReportCaption()
    data object Mode : ReportCaption()
    data object Line : ReportCaption()
    data object Curve : ReportCaption()
    data class Coefficient(val power: Int) : ReportCaption()
    data object ParameterA : ReportCaption()
    data object ParameterB : ReportCaption()
    data object Slope : ReportCaption()
    data object Intercept : ReportCaption()
    data object Correlation : ReportCaption()
    data object Determination : ReportCaption()

    fun defaultEnglishTitle(): String = when (this) {
        Count -> "Count"
        Mean -> "Mean"
        Total -> "Total"
        SumOfSquares -> "Sum of squares"
        SampleDeviation -> "Sample standard deviation"
        PopulationDeviation -> "Population standard deviation"
        Minimum -> "Smallest value"
        FirstQuartile -> "First quartile"
        Median -> "Median"
        ThirdQuartile -> "Third quartile"
        Maximum -> "Largest value"
        Mode -> "Mode"
        Line -> "Line"
        Curve -> "Curve"
        is Coefficient -> "a" + SolutionsDisplay.subscriptDigits(power)
        ParameterA -> "a"
        ParameterB -> "b"
        Slope -> "Slope"
        Intercept -> "Intercept"
        Correlation -> "Correlation r"
        Determination -> "r squared"
    }
}

/** The words written into history entries and copied answers, English until the screen supplies its own. */
data class OutcomeWords(
    val noSolution: String = "No solution",
    val everyNumber: String = "Every number",
    val trueText: String = "True",
    val falseText: String = "False",
    val captions: Map<ReportCaption, String> = emptyMap(),
) {
    fun caption(caption: ReportCaption): String = captions[caption] ?: caption.defaultEnglishTitle()
}

/**
 * Typeset display representation of solved equations, inequalities, systems, worksheets, and statistics reports.
 */
data class SolutionsDisplay(
    val kind: Kind,
    val lines: List<Line> = emptyList(),
    val choices: List<String> = emptyList(),
    val chosen: String? = null,
    val notation: List<MathNode>? = null,
    val heading: List<MathNode>? = null,
) {
    sealed class Kind {
        data object Values : Kind()
        data object None : Kind()
        data object Everything : Kind()
        data class Truth(val value: Boolean) : Kind()
        data class Dependent(val free: List<String>) : Kind()
        data object Intervals : Kind()
        data class Periodic(val integer: String) : Kind()
        data object Report : Kind()
    }

    data class Line(
        val exact: List<MathNode>,
        val decimal: List<MathNode>? = null,
        val decimalIsLabelled: Boolean = false,
        val caption: ReportCaption? = null,
    )

    fun reportText(captionText: (ReportCaption) -> String = { it.defaultEnglishTitle() }): String? {
        if (kind != Kind.Report) return null
        return lines.joinToString("\n") { line ->
            val title = line.caption?.let(captionText) ?: ""
            buildString {
                append(title)
                append(" = ")
                append(line.exact.plainText)
                line.decimal?.let { decimalNodes ->
                    append(" ≈ ")
                    append(decimalNodes.plainText)
                }
            }
        }
    }

    fun summary(
        noSolutionText: String = "No solution",
        everyNumberText: String = "Every number",
        trueText: String = "True",
        falseText: String = "False",
        captionText: (ReportCaption) -> String = { it.defaultEnglishTitle() },
    ): List<MathNode> = when (kind) {
        Kind.Values, is Kind.Dependent, is Kind.Periodic -> {
            val sep = listOf(MathNode.Symbol(","), MathNode.Symbol(" "))
            joinedNodes(lines.map { it.exact }, sep)
        }
        Kind.Intervals -> notation ?: emptyList()
        Kind.Report -> {
            val sep = textNodes(", ")
            val rows = lines.take(3).map { line ->
                val title = line.caption?.let(captionText) ?: ""
                textNodes("$title = ") + line.exact
            }
            joinedNodes(rows, sep)
        }
        Kind.None -> textNodes(noSolutionText)
        Kind.Everything -> textNodes(everyNumberText)
        is Kind.Truth -> textNodes(if (kind.value) trueText else falseText)
    }

    fun summary(words: OutcomeWords): List<MathNode> = summary(
        noSolutionText = words.noSolution,
        everyNumberText = words.everyNumber,
        trueText = words.trueText,
        falseText = words.falseText,
        captionText = words::caption,
    )

    /** What copying the whole card puts on the clipboard. */
    fun copyText(words: OutcomeWords): String = reportText(words::caption) ?: summary(words).plainText

    companion object {
        private val SUBSCRIPT_DIGITS = "₀₁₂₃₄₅₆₇₈₉"

        fun fromSolved(solved: Solved, digits: Int): SolutionsDisplay {
            val precision = digits.coerceAtLeast(1)
            return when (solved) {
                is Solved.Truth -> SolutionsDisplay(kind = Kind.Truth(solved.value))
                is Solved.None -> SolutionsDisplay(kind = Kind.None)
                is Solved.Everything -> {
                    val lines = solved.excluding.map { value ->
                        Line(
                            exact = listOf(MathNode.Symbol(solved.variable), MathNode.Symbol("≠")) +
                                nodesOf(value, precision),
                        )
                    }
                    SolutionsDisplay(kind = Kind.Everything, lines = lines)
                }
                is Solved.Values -> SolutionsDisplay(
                    kind = Kind.Values,
                    lines = solved.values.map {
                        assignmentLine(listOf(Assignment(solved.variable, it)), precision)
                    },
                )
                is Solved.Tuples -> {
                    val lines = solved.rows.map { row ->
                        val paired = solved.variables.zip(row) { variable, value ->
                            Assignment(variable = variable, value = value)
                        }
                        assignmentLine(paired, precision)
                    }
                    SolutionsDisplay(kind = Kind.Values, lines = lines)
                }
                is Solved.Dependent -> SolutionsDisplay(
                    kind = Kind.Dependent(free = solved.free),
                    lines = solved.assignments.map { assignmentLine(listOf(it), precision) },
                )
                is Solved.Periodic -> {
                    val integer = if (solved.variable == "n") "k" else "n"
                    SolutionsDisplay(
                        kind = Kind.Periodic(integer = integer),
                        lines = solved.families.map { periodicLine(it, solved.variable, integer, precision) },
                    )
                }
                is Solved.PeriodicIntervals -> {
                    val integer = if (solved.variable == "n") "k" else "n"
                    val lines = solved.intervals.map { interval ->
                        Line(exact = periodicInequality(interval, solved.variable, solved.period, integer))
                    }
                    SolutionsDisplay(kind = Kind.Periodic(integer = integer), lines = lines)
                }
                is Solved.Intervals -> {
                    val lines = solved.intervals.map {
                        Line(exact = inequality(it, solved.variable, precision))
                    }
                    SolutionsDisplay(
                        kind = Kind.Intervals,
                        lines = lines,
                        notation = notation(solved.intervals, precision),
                    )
                }
            }
        }

        /** Whether part of [solved] is too large to write out and has no decimal value that could be shown instead. */
        fun isTooLargeToShow(solved: Solved): Boolean {
            fun alone(value: SolvedValue) =
                value.approximation == null && value.exact?.isWrittenLargerThan(SOLUTION_SHOWN_LIMIT) == true
            fun large(family: PeriodicSolution) = family.offset.isWrittenLargerThan(SOLUTION_SHOWN_LIMIT) ||
                family.period.isWrittenLargerThan(SOLUTION_SHOWN_LIMIT)
            fun bounds(intervals: List<SolvedInterval>) =
                intervals.any { interval -> listOfNotNull(interval.lower, interval.upper).any { alone(it.value) } }
            return when (solved) {
                is Solved.Truth, is Solved.None -> false
                is Solved.Everything -> solved.excluding.any(::alone)
                is Solved.Values -> solved.values.any(::alone)
                is Solved.Tuples -> solved.rows.any { row -> row.any(::alone) }
                is Solved.Dependent -> solved.assignments.any { alone(it.value) }
                is Solved.Periodic -> solved.families.any(::large)
                is Solved.PeriodicIntervals -> large(solved.period) || bounds(solved.intervals)
                is Solved.Intervals -> bounds(solved.intervals)
            }
        }

        fun isTooLargeToShow(quantity: Quantity): Boolean = when (quantity) {
            is Quantity.Scalar -> quantity.expr.isWrittenLargerThan(SHOWN_LIMIT)
            is Quantity.MatrixValue -> quantity.matrix.isWrittenLargerThan(SHOWN_LIMIT)
            is Quantity.ReportValue -> false
        }

        /** The exact form of a solution, unless it is too large to write out and there is a decimal value instead. */
        private fun shownExact(value: SolvedValue): Expr? = value.exact?.takeUnless {
            value.approximation != null && it.isWrittenLargerThan(SOLUTION_SHOWN_LIMIT)
        }

        fun fromWorksheet(worked: List<WorkedLine>, digits: Int): SolutionsDisplay {
            val precision = digits.coerceAtLeast(1)
            val lines = worked.filter { !it.isGiven }.flatMap { workedLine ->
                val prefix = workedLine.name?.let {
                    listOf(MathNode.Symbol(it), MathNode.Symbol("="))
                } ?: emptyList()
                when (val quantity = workedLine.quantity) {
                    is Quantity.Scalar -> {
                        val number = quantity.expr
                        val exact = prefix + Typesetter.nodes(number)
                        val decimal = if (
                            number.freeSymbols.isEmpty() &&
                            number.rational?.isInteger != true &&
                            !number.isGaussianInteger
                        ) {
                            try {
                                Typesetter.nodes(number.approximation(precision = precision), precision)
                            } catch (_: MathException) {
                                null
                            }
                        } else {
                            null
                        }
                        listOf(Line(exact = exact, decimal = decimal))
                    }
                    is Quantity.MatrixValue -> {
                        val matrix = quantity.matrix
                        val exact = prefix + Typesetter.nodes(matrix)
                        val values = matrix.approximations(precision)
                        val decimal = if (values != null && matrix.entries.any { it.rational?.isInteger != true }) {
                            Typesetter.nodes(matrix, values, precision)
                        } else {
                            null
                        }
                        listOf(Line(exact = exact, decimal = decimal))
                    }
                    is Quantity.ReportValue -> {
                        quantity.report.rows.map { reportLine(it, precision, quantity.report.model) }
                    }
                }
            }
            return SolutionsDisplay(kind = Kind.Values, lines = lines)
        }

        fun fromReport(report: Report, digits: Int): SolutionsDisplay {
            val precision = digits.coerceAtLeast(1)
            val lines = report.rows.map { reportLine(it, precision, report.model) }
            val heading = report.model?.let(::headingFor)
            return SolutionsDisplay(kind = Kind.Report, lines = lines, heading = heading)
        }

        fun subscriptDigits(number: Int): String = buildString {
            for (ch in number.toString()) {
                if (ch in '0'..'9') {
                    append(SUBSCRIPT_DIGITS[ch - '0'])
                } else {
                    append(ch)
                }
            }
        }

        /** Words among the nodes of an answer: a symbol to a word, not to a letter, which would set it as a variable. */
        private fun textNodes(text: String): List<MathNode> {
            val nodes = ArrayList<MathNode>()
            val word = StringBuilder()
            fun endWord() {
                if (word.isNotEmpty()) nodes.add(MathNode.Symbol(word.toString()))
                word.clear()
            }
            for (character in text) {
                if (character.isLetter()) {
                    word.append(character)
                } else {
                    endWord()
                    nodes.add(MathNode.Symbol(character.toString()))
                }
            }
            endWord()
            return nodes
        }

        /**
         * An answer recorded by an earlier version has its words spelled one letter to a symbol (`No solution`,
         * `Count = 8`); this puts them together. A word there is known by a space beside its letters, or by being the
         * whole answer; the letters of a product (`2ab`) have neither.
         */
        fun joiningWords(nodes: List<MathNode>): List<MathNode> {
            fun letter(index: Int): String? =
                (nodes[index] as? MathNode.Symbol)?.text?.takeIf { it.length == 1 && it[0].isLetter() }
            val space = MathNode.Symbol(" ")
            val whole = nodes.plainText
            if (whole == "True" || whole == "False") return listOf(MathNode.Symbol(whole))
            val joined = ArrayList<MathNode>()
            var start = 0
            while (start < nodes.size) {
                var end = start
                val word = StringBuilder()
                while (end < nodes.size) {
                    word.append(letter(end) ?: break)
                    end += 1
                }
                val spaced = (start > 0 && nodes[start - 1] == space) || (end < nodes.size && nodes[end] == space)
                if (end - start > 1 && spaced) {
                    joined.add(MathNode.Symbol(word.toString()))
                    start = end
                } else {
                    joined.add(nodes[start])
                    start += 1
                }
            }
            return joined
        }

        private fun joinedNodes(parts: List<List<MathNode>>, separator: List<MathNode>): List<MathNode> {
            val result = ArrayList<MathNode>()
            for ((index, part) in parts.withIndex()) {
                if (index > 0) result.addAll(separator)
                result.addAll(part)
            }
            return result
        }

        private fun headingFor(model: Report.Model): List<MathNode> {
            val prefix = listOf(MathNode.Symbol("y"), MathNode.Symbol("="))
            return when (model) {
                Report.Model.Linear -> prefix + listOf(
                    MathNode.Symbol("a"),
                    MathNode.Symbol("x"),
                    MathNode.Symbol("+"),
                    MathNode.Symbol("b"),
                )
                is Report.Model.Polynomial -> {
                    val nodes = ArrayList<MathNode>(prefix)
                    for (power in model.degree downTo 0) {
                        if (power < model.degree) nodes.add(MathNode.Symbol("+"))
                        nodes.add(MathNode.Symbol("a" + subscriptDigits(power)))
                        if (power >= 1) nodes.add(MathNode.Symbol("x"))
                        if (power >= 2) nodes.add(MathNode.Superscript(textNodes(power.toString())))
                    }
                    nodes
                }
                Report.Model.Exponential -> prefix + listOf(
                    MathNode.Symbol("a"),
                    MathNode.Symbol("b"),
                    MathNode.Superscript(listOf(MathNode.Symbol("x"))),
                )
                Report.Model.Power -> prefix + listOf(
                    MathNode.Symbol("a"),
                    MathNode.Symbol("x"),
                    MathNode.Superscript(listOf(MathNode.Symbol("b"))),
                )
                Report.Model.Logarithmic -> prefix + listOf(
                    MathNode.Symbol("a"),
                    MathNode.Symbol("+"),
                    MathNode.Symbol("b"),
                    MathNode.Function(name = "ln", argument = listOf(MathNode.Symbol("x"))),
                )
            }
        }

        private fun Report.Label.toCaption(model: Report.Model?): ReportCaption = when (this) {
            Report.Label.Count -> ReportCaption.Count
            Report.Label.Mean -> ReportCaption.Mean
            Report.Label.Sum -> ReportCaption.Total
            Report.Label.SumOfSquares -> ReportCaption.SumOfSquares
            Report.Label.SampleDeviation -> ReportCaption.SampleDeviation
            Report.Label.PopulationDeviation -> ReportCaption.PopulationDeviation
            Report.Label.Minimum -> ReportCaption.Minimum
            Report.Label.FirstQuartile -> ReportCaption.FirstQuartile
            Report.Label.Median -> ReportCaption.Median
            Report.Label.ThirdQuartile -> ReportCaption.ThirdQuartile
            Report.Label.Maximum -> ReportCaption.Maximum
            Report.Label.Mode -> ReportCaption.Mode
            Report.Label.Equation -> if (model != null && model != Report.Model.Linear) {
                ReportCaption.Curve
            } else {
                ReportCaption.Line
            }
            is Report.Label.Coefficient -> ReportCaption.Coefficient(power)
            Report.Label.ParameterA -> ReportCaption.ParameterA
            Report.Label.ParameterB -> ReportCaption.ParameterB
            Report.Label.Slope -> ReportCaption.Slope
            Report.Label.Intercept -> ReportCaption.Intercept
            Report.Label.Correlation -> ReportCaption.Correlation
            Report.Label.Determination -> ReportCaption.Determination
        }

        private fun reportLine(row: Report.Row, digits: Int, model: Report.Model?): Line {
            val caption = row.label.toCaption(model)
            if (row.values.isEmpty()) {
                val exact = ArrayList<MathNode>()
                exact.add(MathNode.Symbol("≈"))
                for ((index, value) in row.approximations.withIndex()) {
                    if (index > 0) {
                        exact.add(MathNode.Symbol(","))
                        exact.add(MathNode.Symbol(" "))
                    }
                    exact.addAll(Typesetter.nodes(value, digits))
                }
                return Line(exact = exact, caption = caption)
            }

            val exact = ArrayList<MathNode>()
            if (row.label == Report.Label.Equation) {
                exact.add(MathNode.Symbol("y"))
                exact.add(MathNode.Symbol("="))
            }
            val decimal = ArrayList<MathNode>()
            var needsDecimal = false
            for ((index, value) in row.values.withIndex()) {
                if (index > 0) {
                    exact.add(MathNode.Symbol(","))
                    exact.add(MathNode.Symbol(" "))
                }
                exact.addAll(Typesetter.nodes(value))
                if (value.freeSymbols.isEmpty()) {
                    val approx = try {
                        value.approximation(precision = digits)
                    } catch (_: MathException) {
                        null
                    }
                    if (approx != null) {
                        if (decimal.isNotEmpty()) {
                            decimal.add(MathNode.Symbol(","))
                            decimal.add(MathNode.Symbol(" "))
                        }
                        decimal.addAll(Typesetter.nodes(approx, digits))
                        if (value.rational?.isInteger != true) {
                            needsDecimal = true
                        }
                    }
                }
            }
            return Line(
                exact = exact,
                decimal = if (needsDecimal) decimal else null,
                caption = caption,
            )
        }

        private fun assignmentLine(assignments: List<Assignment>, digits: Int): Line {
            val exact = ArrayList<MathNode>()
            val decimal = ArrayList<MathNode>()
            var needsDecimal = false
            for ((index, assignment) in assignments.withIndex()) {
                if (index > 0) {
                    exact.add(MathNode.Symbol(","))
                    exact.add(MathNode.Symbol(" "))
                }
                val name = MathNode.Symbol(assignment.variable)
                val value = assignment.value
                val expression = shownExact(value)
                if (expression == null) {
                    exact.add(name)
                    exact.add(MathNode.Symbol("≈"))
                    exact.addAll(decimalNodes(value.approximation, digits))
                    continue
                }
                exact.add(name)
                exact.add(MathNode.Symbol("="))
                exact.addAll(Typesetter.nodes(expression))
                if (value.approximation == null ||
                    expression.rational?.isInteger == true ||
                    expression.isGaussianInteger
                ) {
                    continue
                }
                if (needsDecimal) {
                    decimal.add(MathNode.Symbol(","))
                    decimal.add(MathNode.Symbol(" "))
                }
                needsDecimal = true
                decimal.add(name)
                decimal.add(MathNode.Symbol("≈"))
                decimal.addAll(decimalNodes(value.approximation, digits))
            }
            if (!needsDecimal) return Line(exact = exact)
            if (assignments.count() == 1) {
                return Line(exact = exact, decimal = decimal.drop(2))
            }
            return Line(exact = exact, decimal = decimal, decimalIsLabelled = true)
        }

        private fun nodesOf(value: SolvedValue, digits: Int): List<MathNode> =
            shownExact(value)?.let { Typesetter.nodes(it) } ?: decimalNodes(value.approximation, digits)

        private fun decimalNodes(value: ComplexDecimal?, digits: Int): List<MathNode> {
            if (value == null) return emptyList()
            return if (value.isReal) {
                Typesetter.nodes(value.real, digits)
            } else {
                Typesetter.nodes(value, digits)
            }
        }

        private fun periodicLine(
            family: PeriodicSolution,
            variable: String,
            integer: String,
            digits: Int,
        ): Line {
            val n = MathNode.Symbol(integer)
            val exact = ArrayList<MathNode>()
            exact.add(MathNode.Symbol(variable))
            exact.add(MathNode.Symbol("="))
            if (!family.offset.isZero) {
                exact.addAll(Typesetter.nodes(family.offset))
                exact.add(MathNode.Symbol("+"))
            }
            exact.addAll(Typesetter.nodes(family.period))
            exact.add(n)

            var decimal: List<MathNode>? = null
            val wholeNumbers = family.offset.rational?.isInteger == true && family.period.rational?.isInteger == true
            val offsetApprox = family.offsetApproximation
            val periodApprox = family.periodApproximation
            if (!wholeNumbers && offsetApprox != null && periodApprox != null) {
                val shown = minOf(digits, 8).coerceAtLeast(1)
                val dec = ArrayList<MathNode>()
                if (!offsetApprox.isZero) {
                    dec.addAll(Typesetter.nodes(offsetApprox, shown))
                    dec.add(MathNode.Symbol("+"))
                }
                dec.addAll(Typesetter.nodes(periodApprox, shown))
                dec.add(n)
                decimal = dec
            }
            return Line(exact = exact, decimal = decimal)
        }

        private fun periodicInequality(
            interval: SolvedInterval,
            variable: String,
            period: PeriodicSolution,
            integer: String,
        ): List<MathNode> {
            fun shifted(bound: SolvedBound): List<MathNode> {
                val nodes = ArrayList<MathNode>()
                bound.value.exact?.let { expr ->
                    if (!expr.isZero) {
                        nodes.addAll(Typesetter.nodes(expr))
                        nodes.add(MathNode.Symbol("+"))
                    }
                }
                nodes.addAll(Typesetter.nodes(period.period))
                nodes.add(MathNode.Symbol(integer))
                return nodes
            }
            val lower = interval.lower ?: return emptyList()
            val upper = interval.upper ?: return emptyList()
            return shifted(lower) + listOf(
                MathNode.Symbol(if (lower.isClosed) "≤" else "<"),
                MathNode.Symbol(variable),
                MathNode.Symbol(if (upper.isClosed) "≤" else "<"),
            ) + shifted(upper)
        }

        private fun inequality(
            interval: SolvedInterval,
            variable: String,
            digits: Int,
        ): List<MathNode> {
            val name = MathNode.Symbol(variable)
            val lower = interval.lower
            val upper = interval.upper
            if (interval.isPoint && lower != null) {
                return listOf(name, MathNode.Symbol("=")) + bound(lower, digits)
            }
            if (lower == null && upper != null) {
                return listOf(name, MathNode.Symbol(if (upper.isClosed) "≤" else "<")) + bound(upper, digits)
            }
            if (upper == null && lower != null) {
                return listOf(name, MathNode.Symbol(if (lower.isClosed) "≥" else ">")) + bound(lower, digits)
            }
            val result = ArrayList<MathNode>()
            if (lower != null) {
                result.addAll(bound(lower, digits))
                result.add(MathNode.Symbol(if (lower.isClosed) "≤" else "<"))
            }
            result.add(name)
            if (upper != null) {
                result.add(MathNode.Symbol(if (upper.isClosed) "≤" else "<"))
                result.addAll(bound(upper, digits))
            }
            return result
        }

        private fun bound(bound: SolvedBound, digits: Int): List<MathNode> =
            shownExact(bound.value)?.let { Typesetter.nodes(it) }
                ?: (listOf(MathNode.Symbol("≈")) + decimalNodes(bound.value.approximation, digits))

        private fun notation(intervals: List<SolvedInterval>, digits: Int): List<MathNode> {
            val result = ArrayList<MathNode>()
            for ((index, interval) in intervals.withIndex()) {
                if (index > 0) result.add(MathNode.Symbol("∪"))
                val lower = interval.lower
                val upper = interval.upper
                if (interval.isPoint && lower != null) {
                    result.add(MathNode.Symbol("{"))
                    result.addAll(bound(lower, digits))
                    result.add(MathNode.Symbol("}"))
                    continue
                }
                result.add(MathNode.Symbol(if (lower?.isClosed == true) "[" else "("))
                if (lower != null) {
                    result.addAll(bound(lower, digits))
                } else {
                    result.add(MathNode.Symbol("−"))
                    result.add(MathNode.Symbol("∞"))
                }
                result.add(MathNode.Symbol(","))
                result.add(MathNode.Symbol(" "))
                if (upper != null) {
                    result.addAll(bound(upper, digits))
                } else {
                    result.add(MathNode.Symbol("∞"))
                }
                result.add(MathNode.Symbol(if (upper?.isClosed == true) "]" else ")"))
            }
            return result
        }
    }
}
