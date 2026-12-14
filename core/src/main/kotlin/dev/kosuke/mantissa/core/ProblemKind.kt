package dev.kosuke.mantissa.core

/**
 * Classifies a calculation by its kind from how its text parses (never by string-matching words),
 * matching iOS `Sources/MantissaCore/ProblemKind.swift`.
 *
 * When a problem carries marks of several kinds, the first of these wins:
 * 1. [Statistics]: statistics, regressions, probability distributions, or their special functions.
 * 2. [Calculus]: `diff`, `int`, `lim`, `sum`.
 * 3. [Matrices]: a matrix or vector literal, or a function that creates or accepts one (including worksheets).
 * 4. [NumberTheory]: `gcd`, `lcm`, `mod`, `nCr`, `nPr`.
 * 5. [Algebra]: an equation, inequality, system, or expression containing a symbolic letter.
 * 6. [Functions]: trigonometric, hyperbolic, exponential, logarithmic, or complex functions / `i`.
 * 7. [Arithmetic]: everything else.
 */
enum class ProblemKind(val rawValue: String) {
    Arithmetic("arithmetic"),
    Algebra("algebra"),
    Functions("functions"),
    Calculus("calculus"),
    Matrices("matrices"),
    Statistics("statistics"),
    NumberTheory("numberTheory");

    companion object {
        private val SPECIAL_FUNCTIONS: Set<FunctionName> = setOf(
            FunctionName.Erf,
            FunctionName.Erfc,
            FunctionName.Probit,
            FunctionName.Gamma,
            FunctionName.Beta,
            FunctionName.Gammainc,
            FunctionName.Gammaincinv,
            FunctionName.Betainc,
            FunctionName.Betaincinv,
        )

        private val NUMBER_THEORY_FUNCTIONS: Set<FunctionName> = setOf(
            FunctionName.Gcd,
            FunctionName.Lcm,
            FunctionName.Mod,
            FunctionName.NCr,
            FunctionName.NPr,
        )

        private val TRANSCENDENTAL_FUNCTIONS: Set<FunctionName> = setOf(
            FunctionName.Sin,
            FunctionName.Cos,
            FunctionName.Tan,
            FunctionName.Asin,
            FunctionName.Acos,
            FunctionName.Atan,
            FunctionName.Cot,
            FunctionName.Sec,
            FunctionName.Csc,
            FunctionName.Acot,
            FunctionName.Asec,
            FunctionName.Acsc,
            FunctionName.Sinh,
            FunctionName.Cosh,
            FunctionName.Tanh,
            FunctionName.Asinh,
            FunctionName.Acosh,
            FunctionName.Atanh,
            FunctionName.Coth,
            FunctionName.Sech,
            FunctionName.Csch,
            FunctionName.Acoth,
            FunctionName.Asech,
            FunctionName.Acsch,
            FunctionName.Ln,
            FunctionName.Log,
            FunctionName.Exp,
            FunctionName.Re,
            FunctionName.Im,
            FunctionName.Conj,
            FunctionName.Arg,
        )

        /** Returns the [ProblemKind] of [text], or `null` if [text] cannot be parsed. */
        fun classify(text: String): ProblemKind? {
            val statement = try {
                Parser.parse(text)
            } catch (_: ParseException) {
                return null
            }
            val marks = Marks()
            marks.visit(statement)
            return marks.kind(statement)
        }

        private class Marks {
            val functions: MutableSet<FunctionName> = LinkedHashSet()
            var hasLetter: Boolean = false
            var hasImaginaryUnit: Boolean = false

            fun visit(statement: Statement) {
                when (statement) {
                    is Statement.Expression -> visit(statement.syntax)
                    is Statement.Relation -> {
                        visit(statement.chain.first)
                        for (link in statement.chain.links) {
                            visit(link.operand)
                        }
                    }
                    is Statement.System -> {
                        for (part in statement.parts) {
                            visit(part)
                        }
                    }
                }
            }

            fun visit(syntax: Syntax) {
                when (syntax) {
                    is Syntax.Number, Syntax.Infinity -> Unit
                    is Syntax.Symbol -> hasLetter = true
                    is Syntax.Constant -> {
                        if (syntax.constant == MathConstant.I) {
                            hasImaginaryUnit = true
                        }
                    }
                    is Syntax.Negate -> visit(syntax.operand)
                    is Syntax.Postfix -> visit(syntax.operand)
                    is Syntax.Binary -> {
                        visit(syntax.left)
                        visit(syntax.right)
                    }
                    is Syntax.Call -> {
                        functions.add(syntax.function)
                        for (argument in syntax.arguments) {
                            visit(argument)
                        }
                    }
                    is Syntax.Radical -> {
                        syntax.index?.let(::visit)
                        visit(syntax.radicand)
                    }
                    is Syntax.Matrix -> {
                        for (row in syntax.rows) {
                            for (cell in row) {
                                visit(cell)
                            }
                        }
                    }
                }
            }

            fun kind(statement: Statement): ProblemKind {
                if (functions.any { it.isStatisticsFunction || it.isDistribution || it in SPECIAL_FUNCTIONS }) {
                    return Statistics
                }
                if (functions.any { it.isCalculus }) {
                    return Calculus
                }
                if (statement.involvesMatrix) {
                    return Matrices
                }
                if (functions.any { it in NUMBER_THEORY_FUNCTIONS }) {
                    return NumberTheory
                }
                if (hasLetter || statement.isEquationOrSystem) {
                    return Algebra
                }
                if (hasImaginaryUnit || functions.any { it in TRANSCENDENTAL_FUNCTIONS }) {
                    return Functions
                }
                return Arithmetic
            }
        }

        private val Statement.isEquationOrSystem: Boolean
            get() = when (this) {
                is Statement.Expression -> false
                is Statement.Relation, is Statement.System -> true
            }
    }
}
