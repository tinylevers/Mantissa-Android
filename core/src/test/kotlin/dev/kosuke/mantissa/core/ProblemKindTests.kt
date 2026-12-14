package dev.kosuke.mantissa.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * Port of iOS `ProblemKindTests.swift`: 89 hand-written classification rows pinning every rule and
 * precedence order, plus unreadable inputs, spacing/semicolon invariance, and storage raw values.
 */
class ProblemKindTests {
    private data class Row(val text: String, val kind: ProblemKind)

    private val rows: List<Row> = listOf(
        // Arithmetic: numbers only, the four operations, powers and roots, constants, factorials, percentages, and rounding functions.
        Row("2+3", ProblemKind.Arithmetic),
        Row("7/12-1/4", ProblemKind.Arithmetic),
        Row("2^10", ProblemKind.Arithmetic),
        Row("(1+2)*(3-4)/5", ProblemKind.Arithmetic),
        Row("sqrt(2)", ProblemKind.Arithmetic),
        Row("root(3, 27)", ProblemKind.Arithmetic),
        Row("cbrt(8)+1", ProblemKind.Arithmetic),
        Row("pi*2", ProblemKind.Arithmetic),
        Row("e", ProblemKind.Arithmetic),
        Row("5!", ProblemKind.Arithmetic),
        Row("20%", ProblemKind.Arithmetic),
        Row("30°", ProblemKind.Arithmetic),
        Row("abs(-3)", ProblemKind.Arithmetic),
        Row("floor(2.7)+ceil(1.2)", ProblemKind.Arithmetic),
        Row("round(3.14159)", ProblemKind.Arithmetic),
        Row("min(4, 2, 9)", ProblemKind.Arithmetic),
        Row("max(4, 2, 9)", ProblemKind.Arithmetic),
        Row("sign(-5)", ProblemKind.Arithmetic),
        Row("1.5e3", ProblemKind.Arithmetic),

        // Algebra: an equation, an inequality or a system, or an expression with a letter in it.
        Row("x^2-5x+6=0", ProblemKind.Algebra),
        Row("2x+1=7", ProblemKind.Algebra),
        Row("x>1", ProblemKind.Algebra),
        Row("1<x<=5", ProblemKind.Algebra),
        Row("x+y=3\nx-y=1", ProblemKind.Algebra),
        Row("x^2-4", ProblemKind.Algebra),
        Row("(x+1)^2", ProblemKind.Algebra),
        Row("a*b+a*c", ProblemKind.Algebra),
        Row("3=3", ProblemKind.Algebra),
        Row("sin(x)", ProblemKind.Algebra),
        Row("e^x", ProblemKind.Algebra),
        Row("sin(x)=1/2", ProblemKind.Algebra),

        // Functions: transcendental functions and complex numbers of numbers.
        Row("sin(30°)", ProblemKind.Functions),
        Row("cos(pi/3)", ProblemKind.Functions),
        Row("tan(1)", ProblemKind.Functions),
        Row("asin(1/2)", ProblemKind.Functions),
        Row("sinh(1)", ProblemKind.Functions),
        Row("acosh(2)", ProblemKind.Functions),
        Row("cot(1)+sec(2)", ProblemKind.Functions),
        Row("ln(10)", ProblemKind.Functions),
        Row("log(100)", ProblemKind.Functions),
        Row("exp(2)", ProblemKind.Functions),
        Row("i^2", ProblemKind.Functions),
        Row("(1+2i)*(3-i)", ProblemKind.Functions),
        Row("re(3+4i)", ProblemKind.Functions),
        Row("conj(1+i)", ProblemKind.Functions),
        Row("arg(1+i)", ProblemKind.Functions),
        Row("sqrt(-4)+i", ProblemKind.Functions),

        // Calculus.
        Row("diff(x^2, x)", ProblemKind.Calculus),
        Row("int(x^2, x)", ProblemKind.Calculus),
        Row("int(sin(x), x, 0, pi)", ProblemKind.Calculus),
        Row("lim(sin(x)/x, x, 0)", ProblemKind.Calculus),
        Row("sum(k, k, 1, 10)", ProblemKind.Calculus),
        Row("diff(ln(x), x) + 1", ProblemKind.Calculus),

        // Matrices: a matrix or a vector, or a function that makes or takes one, also in a worksheet.
        Row("[[1,2],[3,4]]", ProblemKind.Matrices),
        Row("[[1,2],[3,4]]^(-1)", ProblemKind.Matrices),
        Row("det([[1,2],[3,4]])", ProblemKind.Matrices),
        Row("transpose([[1,2,3]])", ProblemKind.Matrices),
        Row("rank([[1,2],[2,4]])", ProblemKind.Matrices),
        Row("dot([[1],[2]], [[3],[4]])", ProblemKind.Matrices),
        Row("identity(3)", ProblemKind.Matrices),
        Row("eigvals([[2,0],[0,3]])", ProblemKind.Matrices),
        Row("A = [[1,2],[3,4]]\nA^2", ProblemKind.Matrices),

        // Statistics: data, regressions, distributions, and the special functions they are written with.
        Row("mean(1,2,3,4)", ProblemKind.Statistics),
        Row("median(5,1,3)", ProblemKind.Statistics),
        Row("stdev(2,4,4,4,5,5,7,9)", ProblemKind.Statistics),
        Row("stats(2,4,4,4,5,5,7,9)", ProblemKind.Statistics),
        Row("linreg([[1,2],[2,4],[3,5]])", ProblemKind.Statistics),
        Row("corr([[1,2],[2,4],[3,5]])", ProblemKind.Statistics),
        Row("binompdf(10, 0.5, 3)", ProblemKind.Statistics),
        Row("normalcdf(1.96)", ProblemKind.Statistics),
        Row("tinv(0.975, 10)", ProblemKind.Statistics),
        Row("erf(1)", ProblemKind.Statistics),
        Row("gamma(5)", ProblemKind.Statistics),
        Row("betainc(0.5, 2, 3)", ProblemKind.Statistics),

        // Number theory.
        Row("gcd(12, 18)", ProblemKind.NumberTheory),
        Row("lcm(4, 6)", ProblemKind.NumberTheory),
        Row("mod(17, 5)", ProblemKind.NumberTheory),
        Row("nCr(5, 2)", ProblemKind.NumberTheory),
        Row("nPr(5, 2)", ProblemKind.NumberTheory),
        Row("gcd(12, 18) + 5!", ProblemKind.NumberTheory),

        // The order of the rules.
        Row("mean([[1,2],[3,4]])", ProblemKind.Statistics),   // statistics before matrices
        Row("int(det([[x]]), x)", ProblemKind.Calculus),      // calculus before matrices
        Row("diff(sin(x), x)", ProblemKind.Calculus),         // calculus before algebra and functions
        Row("gcd(x, 4)", ProblemKind.NumberTheory),           // number theory before algebra
        Row("mod(x, 3) = 1", ProblemKind.NumberTheory),
        Row("det([[sin(1)]])", ProblemKind.Matrices),         // matrices before functions
        Row("x + sin(1)", ProblemKind.Algebra),               // algebra before functions
        Row("sin(1) + 2", ProblemKind.Functions),             // functions before arithmetic
        Row("normalcdf(sin(1))", ProblemKind.Statistics),
    )

    @Test
    fun problemHasTheKindItsMarksGive() {
        assertEquals(89, rows.size)
        for (row in rows) {
            assertEquals(row.kind, ProblemKind.classify(row.text), row.text)
        }
    }

    @Test
    fun unreadableTextHasNoKind() {
        for (text in listOf("", "2+", "((", "sin(", "x=", "3 3 +")) {
            assertNull(ProblemKind.classify(text), text)
        }
    }

    @Test
    fun spacesAndSemicolonsDoNotMatter() {
        assertEquals(ProblemKind.Algebra, ProblemKind.classify(" x ^ 2 - 5 x + 6 = 0 "))
        assertEquals(ProblemKind.Algebra, ProblemKind.classify("x + y = 3 ; x - y = 1"))
    }

    @Test
    fun tableCoversEveryKind() {
        assertEquals(ProblemKind.entries.toSet(), rows.map { it.kind }.toSet())
    }

    @Test
    fun rawValuesMatchStorageNames() {
        assertEquals(
            listOf("arithmetic", "algebra", "functions", "calculus", "matrices", "statistics", "numberTheory"),
            ProblemKind.entries.map { it.rawValue },
        )
    }
}
