package dev.kosuke.mantissa.core

/**
 * Unevaluated AST produced by [Parser], converted to canonical [Expr] by [Builder],
 * and also evaluated directly by naive property-test evaluators.
 */
sealed class Syntax {
    data class Number(val value: Rational) : Syntax()
    data class Symbol(val name: String) : Syntax()
    data class Constant(val constant: MathConstant) : Syntax()
    data class Negate(val operand: Syntax) : Syntax()
    data class Binary(val op: BinaryOperator, val left: Syntax, val right: Syntax) : Syntax()
    data class Postfix(val op: PostfixOperator, val operand: Syntax) : Syntax()
    data class Call(val function: FunctionName, val arguments: List<Syntax>) : Syntax()
    data class Radical(val index: Syntax?, val radicand: Syntax) : Syntax()
    data object Infinity : Syntax()
    data class Matrix(val rows: List<List<Syntax>>) : Syntax()

    val mentionsPi: Boolean
        get() = when (this) {
            is Constant -> constant == MathConstant.Pi
            is Number, is Symbol, Infinity -> false
            is Negate -> operand.mentionsPi
            is Postfix -> operand.mentionsPi
            is Binary -> left.mentionsPi || right.mentionsPi
            is Call -> arguments.any { it.mentionsPi }
            is Radical -> (index?.mentionsPi == true) || radicand.mentionsPi
            is Matrix -> rows.any { row -> row.any { it.mentionsPi } }
        }

    fun involvesMatrix(bound: Set<String> = emptySet()): Boolean = when (this) {
        is Matrix -> true
        is Symbol -> name in bound
        is Number, is Constant, Infinity -> false
        is Negate -> operand.involvesMatrix(bound)
        is Postfix -> operand.involvesMatrix(bound)
        is Binary -> left.involvesMatrix(bound) || right.involvesMatrix(bound)
        is Call -> function.isMatrixFunction || arguments.any { it.involvesMatrix(bound) }
        is Radical -> (index?.involvesMatrix(bound) == true) || radicand.involvesMatrix(bound)
    }

    fun letterCounts(): Map<String, Int> {
        val counts = LinkedHashMap<String, Int>()
        collectLetters(counts)
        return counts
    }

    private fun collectLetters(counts: MutableMap<String, Int>) {
        when (this) {
            is Symbol -> counts[name] = (counts[name] ?: 0) + 1
            is Number, is Constant, Infinity -> Unit
            is Negate -> operand.collectLetters(counts)
            is Postfix -> operand.collectLetters(counts)
            is Binary -> {
                left.collectLetters(counts)
                // The `T` of `A^T` marks matrix transpose rather than a variable.
                if (!(op == BinaryOperator.Power && right is Symbol && right.name == "T")) {
                    right.collectLetters(counts)
                }
            }
            is Call -> arguments.forEach { it.collectLetters(counts) }
            is Radical -> {
                index?.collectLetters(counts)
                radicand.collectLetters(counts)
            }
            is Matrix -> rows.forEach { row -> row.forEach { it.collectLetters(counts) } }
        }
    }
}

enum class BinaryOperator {
    Add, Subtract, Multiply, Divide, Power
}

enum class PostfixOperator {
    Factorial, Percent, Degree
}

enum class FunctionName(val rawName: String) {
    Sin("sin"), Cos("cos"), Tan("tan"), Asin("asin"), Acos("acos"), Atan("atan"),
    Cot("cot"), Sec("sec"), Csc("csc"),
    Acot("acot"), Asec("asec"), Acsc("acsc"),
    Sinh("sinh"), Cosh("cosh"), Tanh("tanh"), Asinh("asinh"), Acosh("acosh"), Atanh("atanh"),
    Coth("coth"), Sech("sech"), Csch("csch"), Acoth("acoth"), Asech("asech"), Acsch("acsch"),
    Ln("ln"), Log("log"),
    Sqrt("sqrt"), Cbrt("cbrt"), Root("root"), Exp("exp"),
    Abs("abs"), Floor("floor"), Ceil("ceil"), Round("round"),
    NCr("nCr"), NPr("nPr"), Gcd("gcd"), Lcm("lcm"),
    Mod("mod"), Min("min"), Max("max"),
    Sign("sign"),
    Re("re"), Im("im"), Conj("conj"), Arg("arg"),
    Diff("diff"), Int_("int"), Lim("lim"), Sum("sum"),
    Det("det"), Inverse("inverse"), Transpose("transpose"), Trace("trace"), Rank("rank"),
    Rref("rref"), Dot("dot"), Cross("cross"), Norm("norm"), Identity("identity"),
    Eigvals("eigvals"), Eigvecs("eigvecs"),
    Count("count"), Total("total"), Sumsq("sumsq"), Mean("mean"), Median("median"), Mode("mode"),
    Range("range"), Sort("sort"), Variance("variance"), Stdev("stdev"), Varp("varp"), Stdevp("stdevp"), Iqr("iqr"),
    Quartile("quartile"), Percentile("percentile"),
    Cov("cov"), Covp("covp"), Corr("corr"), Slope("slope"), Intercept("intercept"),
    Stats("stats"), Linreg("linreg"), Polyreg("polyreg"), Expreg("expreg"), Powreg("powreg"), Logreg("logreg"),
    Binompdf("binompdf"), Binomcdf("binomcdf"), Binominv("binominv"),
    Poissonpdf("poissonpdf"), Poissoncdf("poissoncdf"), Poissoninv("poissoninv"),
    Geompdf("geompdf"), Geomcdf("geomcdf"), Geominv("geominv"),
    Hyperpdf("hyperpdf"), Hypercdf("hypercdf"),
    Uniformpdf("uniformpdf"), Uniformcdf("uniformcdf"), Uniforminv("uniforminv"),
    Exponentialpdf("exponentialpdf"), Exponentialcdf("exponentialcdf"), Exponentialinv("exponentialinv"),
    Normalpdf("normalpdf"), Normalcdf("normalcdf"), Normalinv("normalinv"),
    Erf("erf"), Erfc("erfc"), Probit("probit"),
    Tpdf("tpdf"), Tcdf("tcdf"), Tinv("tinv"),
    Chisqpdf("chisqpdf"), Chisqcdf("chisqcdf"), Chisqinv("chisqinv"),
    Fpdf("fpdf"), Fcdf("fcdf"), Finv("finv"),
    Gamma("gamma"), Beta("beta"), Gammainc("gammainc"), Gammaincinv("gammaincinv"),
    Betainc("betainc"), Betaincinv("betaincinv");

    val isCalculus: Boolean
        get() = when (this) {
            Diff, Int_, Lim, Sum -> true
            else -> false
        }

    val isMatrixFunction: Boolean
        get() = when (this) {
            Det, Inverse, Transpose, Trace, Rank, Rref, Dot, Cross, Norm, Identity, Eigvals, Eigvecs -> true
            else -> isStatisticsFunction && !isScalarStatistic
        }

    val isStatisticsFunction: Boolean
        get() = when (this) {
            Count, Total, Sumsq, Mean, Median, Mode, Range, Sort, Variance, Stdev, Varp, Stdevp, Iqr,
            Quartile, Percentile, Cov, Covp, Corr, Slope, Intercept, Stats, Linreg, Polyreg, Expreg, Powreg,
            Logreg -> true
            else -> false
        }

    val isDistribution: Boolean
        get() = when (this) {
            Binompdf, Binomcdf, Binominv, Poissonpdf, Poissoncdf, Poissoninv, Geompdf, Geomcdf, Geominv,
            Hyperpdf, Hypercdf, Uniformpdf, Uniformcdf, Uniforminv, Exponentialpdf, Exponentialcdf, Exponentialinv,
            Normalpdf, Normalcdf, Normalinv, Tpdf, Tcdf, Tinv, Chisqpdf, Chisqcdf, Chisqinv, Fpdf, Fcdf,
            Finv -> true
            else -> false
        }

    val isScalarStatistic: Boolean
        get() = when (this) {
            Mode, Sort, Stats, Linreg, Polyreg, Expreg, Powreg, Logreg -> false
            else -> isStatisticsFunction
        }

    val isReport: Boolean
        get() = when (this) {
            Stats, Linreg, Polyreg, Expreg, Powreg, Logreg -> true
            else -> false
        }

    val isRegression: Boolean
        get() = isReport && this != Stats

    val needsParenthesis: Boolean
        get() = when (this) {
            Mod, Min, Max, Sign, Re, Im, Conj, Arg -> true
            Erf, Erfc, Probit, Gamma, Beta, Gammainc, Gammaincinv, Betainc, Betaincinv -> true
            else -> isMatrixFunction || isStatisticsFunction || isDistribution
        }

    val arities: IntRange
        get() = when (this) {
            Log, Atan -> 1..2
            Diff -> 1..3
            Int_ -> 1..4
            Lim -> 3..4
            Sum -> 4..4
            Min, Max -> 1..MAX_ARGUMENTS
            Root, NCr, NPr, Gcd, Lcm, Mod, Dot, Cross, Quartile, Percentile -> 2..2
            Count, Total, Sumsq, Mean, Median, Mode, Range, Sort, Variance, Stdev, Varp, Stdevp, Iqr,
            Stats -> 1..MAX_ARGUMENTS
            Binompdf, Binomcdf, Binominv, Uniformpdf, Uniformcdf, Uniforminv -> 3..3
            Poissonpdf, Poissoncdf, Poissoninv, Geompdf, Geomcdf, Geominv, Exponentialpdf, Exponentialcdf,
            Exponentialinv -> 2..2
            Hyperpdf, Hypercdf -> 4..4
            Normalpdf, Normalcdf, Normalinv -> 1..3
            Tpdf, Tcdf, Tinv, Chisqpdf, Chisqcdf, Chisqinv, Beta, Gammainc, Gammaincinv -> 2..2
            Fpdf, Fcdf, Finv, Betainc, Betaincinv -> 3..3
            Cov, Covp, Corr, Slope, Intercept, Linreg, Expreg, Powreg, Logreg -> 1..2
            Polyreg -> 2..3
            else -> 1..1
        }

    companion object {
        const val MAX_ARGUMENTS: Int = 100

        val aliases: Map<String, FunctionName> = mapOf(
            "inv" to Inverse,
            "eigenvalues" to Eigvals,
            "eigenvectors" to Eigvecs,
            "arcsin" to Asin,
            "arccos" to Acos,
            "arctan" to Atan,
            "arcsinh" to Asinh,
            "arccosh" to Acosh,
            "arctanh" to Atanh,
            "arsinh" to Asinh,
            "arcosh" to Acosh,
            "artanh" to Atanh,
        )

        val spellings: List<Pair<String, FunctionName>> =
            (entries.map { it.rawName to it } + aliases.entries.map { it.key to it.value })
                .sortedByDescending { it.first.length }
    }
}

enum class RelationOperator {
    Equal, NotEqual, Less, LessOrEqual, Greater, GreaterOrEqual
}

data class RelationLink(val op: RelationOperator, val operand: Syntax)

data class RelationChain(val first: Syntax, val links: List<RelationLink>)

sealed class Statement {
    data class Expression(val syntax: Syntax) : Statement()
    data class Relation(val chain: RelationChain) : Statement()
    data class System(val parts: List<Statement>) : Statement()

    val involvesMatrix: Boolean
        get() = when (this) {
            is Expression -> syntax.involvesMatrix()
            is Relation -> chain.first.involvesMatrix() || chain.links.any { it.operand.involvesMatrix() }
            is System -> parts.any { it.involvesMatrix }
        }
}

sealed class ParseErrorReason {
    data object Empty : ParseErrorReason()
    data class UnexpectedCharacter(val character: Char) : ParseErrorReason()
    data class InvalidNumber(val text: String) : ParseErrorReason()
    data class UnexpectedToken(val token: String) : ParseErrorReason()
    data object UnexpectedEnd : ParseErrorReason()
    data object MissingClosingParenthesis : ParseErrorReason()
    data object MissingClosingBar : ParseErrorReason()
    data class WrongArgumentCount(val function: String, val expected: String) : ParseErrorReason()

    /** Nested or chained further than the app can work through (see `Parser.MAXIMUM_NESTING`). */
    data object TooDeep : ParseErrorReason()
}

data class ParseError(val reason: ParseErrorReason, val offset: Int)

class ParseException(
    val error: ParseError,
    message: String = "${error.reason} at offset ${error.offset}",
) : Exception(message)
