package dev.kosuke.mantissa.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Port of iOS `MatrixTests.swift`. */
class MatrixTests {
    private fun entries(text: String): List<List<String>> {
        val result = Calculator().compute(text)
        assertTrue(result is Computation.MatrixValue, "$text is not a matrix: $result")
        return (result as Computation.MatrixValue).matrix.rows.map { row -> row.map { it.toString() } }
    }

    private fun number(text: String): String {
        val result = Calculator().compute(text)
        assertTrue(result is Computation.Number, "$text is not a number: $result")
        return (result as Computation.Number).evaluation.exact.toString()
    }

    private fun failure(text: String): MathError? = try {
        Calculator().compute(text)
        null
    } catch (e: CalculatorException) {
        (e.error as? CalculatorError.Math)?.error
    }

    @Test
    fun readingArithmeticAndPowers() {
        assertEquals(listOf(listOf("1", "2"), listOf("3", "4")), entries("[[1,2],[3,4]]"))
        assertEquals(listOf(listOf("1", "2"), listOf("3", "4")), entries("{{1,2},{3,4}}"))
        assertEquals(listOf(listOf("1", "-2", "3")), entries("[[1, -2, 3]]"))
        assertEquals(listOf(listOf("2", "1/2"), listOf("2", "1/2")), entries("[[1+1, 2/4],[√4, 0.5]]"))
        assertEquals("9", number("[[1+2]*3]"))
        assertEquals("9", number("[1+2]*3"))
        assertEquals("5", number("[[5]]"))
        assertThrows(Exception::class.java) { Calculator().compute("[[1,2],[3]]") }

        assertEquals(listOf(listOf("6", "8"), listOf("10", "12")), entries("[[1,2],[3,4]]+[[5,6],[7,8]]"))
        assertEquals(listOf(listOf("4", "4"), listOf("4", "4")), entries("[[5,6],[7,8]]-[[1,2],[3,4]]"))
        assertEquals(listOf(listOf("2", "4"), listOf("6", "8")), entries("2[[1,2],[3,4]]"))
        assertEquals(listOf(listOf("3", "6"), listOf("9", "12")), entries("[[1,2],[3,4]]*3"))
        assertEquals(listOf(listOf("1/2", "1"), listOf("3/2", "2")), entries("[[1,2],[3,4]]/2"))
        assertEquals(listOf(listOf("-1", "2")), entries("-[[1,-2]]"))
        assertEquals(listOf(listOf("19", "22"), listOf("43", "50")), entries("[[1,2],[3,4]][[5,6],[7,8]]"))
        assertEquals(listOf(listOf("7"), listOf("16")), entries("[[1,2,3],[4,5,6]]*[[1],[0],[2]]"))
        assertEquals("32", number("[[1,2,3]]*[[4],[5],[6]]"))
        assertEquals(listOf(listOf("23", "34"), listOf("31", "46")), entries("[[5,6],[7,8]][[1,2],[3,4]]"))

        assertEquals(listOf(listOf("89", "55"), listOf("55", "34")), entries("[[1,1],[1,0]]^10"))
        assertEquals(listOf(listOf("1", "0"), listOf("0", "1")), entries("[[1,1],[1,0]]^0"))
        assertEquals(listOf(listOf("7", "10"), listOf("15", "22")), entries("[[1,2],[3,4]]^2"))
        assertEquals(listOf(listOf("-2", "1"), listOf("3/2", "-1/2")), entries("[[1,2],[3,4]]^(-1)"))
        assertEquals(listOf(listOf("11/2", "-5/2"), listOf("-15/4", "7/4")), entries("[[1,2],[3,4]]^(-2)"))
        assertEquals(listOf(listOf("1"), listOf("2"), listOf("3")), entries("[[1,2,3]]^T"))
        assertEquals(listOf(listOf("1", "3"), listOf("2", "4")), entries("transpose([[1,2],[3,4]])"))
        assertEquals("3486784401", entries("[[2,0],[0,3]]^20")[1][1])
        assertEquals(MathError.Unsupported, failure("[[1,2],[3,4]]^(1/2)"))
        assertEquals(MathError.DimensionMismatch, failure("[[1,2,3]]^2"))
    }

    @Test
    fun determinantInverseRankRrefAndVectors() {
        assertEquals("-2", number("det([[1,2],[3,4]])"))
        assertEquals("18", number("det([[2,0,1],[1,3,2],[1,1,4]])"))
        assertEquals("-2", number("|[[1,2],[3,4]]|"))
        assertEquals("400", number("det([[1,2,3,4],[0,5,6,7],[0,0,8,9],[0,0,0,10]])"))
        assertEquals("-400", number("det([[0,5,6,7],[1,2,3,4],[0,0,8,9],[0,0,0,10]])"))
        assertEquals("0", number("det([[1,2,3],[4,5,6],[7,8,9]])"))
        assertEquals("ad - bc", number("det([[a,b],[c,d]])"))
        assertEquals("abc", number("det([[a,0,0],[0,b,0],[0,0,c]])"))
        assertEquals("1", number("det(identity(5))"))
        assertEquals("5", number("trace([[1,2],[3,4]])"))
        assertEquals(MathError.DimensionMismatch, failure("det([[1,2,3]])"))
        assertEquals("-3", number("2det([[1,2],[3,4]])+1"))

        assertEquals(listOf(listOf("-2", "1"), listOf("3/2", "-1/2")), entries("inverse([[1,2],[3,4]])"))
        assertEquals(listOf(listOf("1/2", "0"), listOf("0", "1/4")), entries("inv([[2,0],[0,4]])"))
        assertEquals(MathError.Singular, failure("inverse([[1,2],[2,4]])"))
        assertEquals(MathError.Singular, failure("[[1,2],[2,4]]^(-1)"))
        assertEquals(MathError.DimensionMismatch, failure("inverse([[1,2,3]])"))
        assertEquals("1/x", number("inverse(x)"))
        assertEquals("1/4", number("inverse(4)"))
        assertEquals(MathError.Singular, failure("inverse(0)"))
        assertEquals(listOf(listOf("√2/2", "0"), listOf("0", "√2/2")), entries("inverse([[√2,0],[0,√2]])"))

        val symbolic = (Calculator().compute("inverse([[a,b],[c,d]])") as Computation.MatrixValue).matrix
        val subs = mapOf("a" to Expr.integer(1), "b" to Expr.integer(2), "c" to Expr.integer(3), "d" to Expr.integer(4))
        val filled = symbolic.entries.map { entry ->
            subs.entries.fold(entry) { acc, (k, v) -> acc.substituting(k, v) ?: acc }
        }
        assertEquals(listOf("-2", "1", "3/2", "-1/2"), filled.map { it.toString() })

        val generator = SplitMix64(77uL)
        for (size in 1..6) {
            val rows = (0 until size).map {
                "[" + (0 until size).joinToString(",") { (generator.next().mod(19uL).toInt() - 9).toString() } + "]"
            }
            val text = "[" + rows.joinToString(",") + "]"
            if (number("det($text)") == "0") continue
            if (size == 1) {
                assertEquals("1", number("${text}inverse($text)"), text)
            } else {
                assertEquals(entries("identity($size)"), entries("${text}inverse($text)"), text)
            }
        }

        assertEquals("2", number("rank([[1,2,3],[4,5,6],[7,8,9]])"))
        assertEquals("4", number("rank(identity(4))"))
        assertEquals("0", number("rank([[0,0],[0,0]])"))
        assertEquals("1", number("rank([[1,2,3],[2,4,6]])"))
        assertEquals(
            listOf(listOf("1", "0", "-1"), listOf("0", "1", "2"), listOf("0", "0", "0")),
            entries("rref([[1,2,3],[4,5,6],[7,8,9]])"),
        )
        assertEquals(listOf(listOf("1", "2"), listOf("0", "0")), entries("rref([[2,4],[1,2]])"))
        assertEquals(listOf(listOf("1", "0", "-4"), listOf("0", "1", "9/2")), entries("rref([[1,2,5],[3,4,6]])"))
        assertEquals(MathError.Unsupported, failure("rank([[a,b],[c,d]])"))

        assertEquals("32", number("dot([[1],[2],[3]],[[4],[5],[6]])"))
        assertEquals("32", number("dot([[1,2,3]],[[4],[5],[6]])"))
        assertEquals(listOf(listOf("0"), listOf("0"), listOf("1")), entries("cross([[1],[0],[0]],[[0],[1],[0]])"))
        assertEquals(listOf(listOf("-3"), listOf("6"), listOf("-3")), entries("cross([[1],[2],[3]],[[4],[5],[6]])"))
        assertEquals(listOf(listOf("0", "0", "1")), entries("cross([[1,0,0]],[[0,1,0]])"))
        assertEquals("5", number("norm([[3],[4]])"))
        assertEquals("5", number("|[[3],[4]]|"))
        assertEquals("√2", number("norm([[1,1]])"))
        assertEquals("3", number("norm([[1],[2],[2]])"))
        assertEquals("√2", number("norm([[i],[1]])"))
        assertEquals(MathError.DimensionMismatch, failure("dot([[1,2]],[[1,2,3]])"))
        assertEquals(MathError.DimensionMismatch, failure("cross([[1],[2]],[[3],[4]])"))
        assertEquals("0", number("dot(cross([[1],[2],[3]],[[4],[5],[6]]),[[1],[2],[3]])"))
    }

    @Test
    fun entriesErrorsApiShapeAndEigen() {
        assertEquals(listOf(listOf("2", "0"), listOf("0", "2")), entries("[[√2,0],[0,√2]][[√2,0],[0,√2]]"))
        assertEquals(listOf(listOf("-1", "0"), listOf("0", "-1")), entries("[[i,0],[0,i]]^2"))
        assertEquals(listOf(listOf("1", "3x"), listOf("0", "1")), entries("[[1,x],[0,1]]^3"))
        assertEquals(listOf(listOf("a + c", "b + d")), entries("[[a,b]]+[[c,d]]"))
        assertEquals(listOf(listOf("2π", "2")), entries("2[[π,1]]"))
        assertEquals(listOf(listOf("1", "0")), entries("[[cos(0), sin(0)]]"))
        assertEquals(listOf(listOf("1", "0"), listOf("0", "1")), entries("identity(2)"))

        assertEquals(MathError.DimensionMismatch, failure("[[1,2],[3,4]]+[[1,2,3]]"))
        assertEquals(MathError.DimensionMismatch, failure("[[1,2],[3,4]]+1"))
        assertEquals(MathError.DimensionMismatch, failure("[[1,2,3],[4,5,6]][[1,2,3],[4,5,6]]"))
        assertEquals(MathError.Unsupported, failure("sin([[1,2]])"))
        assertEquals(MathError.Unsupported, failure("[[1,2]]!"))
        assertEquals(MathError.Unsupported, failure("1/[[1,2],[3,4]]"))
        assertEquals(MathError.Unsupported, failure("[[1,2],[3,4]]/[[1,2],[3,4]]"))
        assertEquals(MathError.Unsupported, failure("2^[[1,2],[3,4]]"))
        assertEquals(MathError.Domain, failure("identity(0)"))
        assertEquals(MathError.Domain, failure("identity(11)"))
        assertEquals(MathError.DivisionByZero, failure("[[1,2],[3,4]]/0"))

        assertThrows(CalculatorException::class.java) { Calculator().evaluate("[[1,2]]") }
        assertThrows(CalculatorException::class.java) { Calculator().solve("[[1,2]] = [[1,2]]") }
        val linesResult = Calculator().compute("A = [[1,2]]") as Computation.Lines
        assertEquals(1, linesResult.lines.size)

        assertEquals(listOf(listOf("2"), listOf("3")), entries("eigvals([[2,0],[0,3]])"))
        assertEquals(listOf(listOf("1"), listOf("3")), entries("eigvals([[2,1],[1,2]])"))
        assertEquals(listOf(listOf("1"), listOf("2"), listOf("11")), entries("eigvals([[2,0,0],[0,3,4],[0,4,9]])"))
        assertEquals(listOf(listOf("2"), listOf("2")), entries("eigenvalues([[2,0],[0,2]])"))
        assertEquals(listOf(listOf("1"), listOf("1")), entries("eigvals([[1,1],[0,1]])"))
        assertEquals(listOf(listOf("-i"), listOf("i")), entries("eigvals([[0,-1],[1,0]])"))
        assertEquals("7", number("eigvals(7)"))
        assertEquals(MathError.DimensionMismatch, failure("eigvals([[1,2,3]])"))
        assertEquals(MathError.Unsupported, failure("eigvals([[a,b],[c,d]])"))
        assertEquals(
            MathError.Unsupported,
            failure("eigvals([[0,0,0,0,1],[1,0,0,0,1],[0,1,0,0,0],[0,0,1,0,0],[0,0,0,1,0]])"),
        )

        val fib = (Calculator().compute("eigvals([[1,1],[1,0]])") as Computation.MatrixValue).matrix
        assertEquals(Expr.ONE, (fib.entries[0] + fib.entries[1]).expanded())
        assertEquals(Expr.MINUS_ONE, (fib.entries[0] * fib.entries[1]).expanded())
        assertEquals("(1 - √5)/2", fib.entries[0].toString())
        assertEquals("(1 + √5)/2", fib.entries[1].toString())

        assertEquals(listOf(listOf("1", "1"), listOf("-1", "1")), entries("eigvecs([[2,1],[1,2]])"))
        assertEquals(listOf(listOf("1", "0"), listOf("0", "1")), entries("eigvecs([[2,0],[0,2]])"))
        assertEquals(MathError.Unsupported, failure("eigvecs([[1,1],[0,1]])"))

        for (text in listOf("[[2,1],[1,2]]", "[[1,1],[1,0]]", "[[0,-1],[1,0]]", "[[4,1,0],[1,4,0],[0,0,1]]", "[[2,0,0],[0,3,4],[0,4,9]]")) {
            val a = (Calculator().compute("$text^1") as Computation.MatrixValue).matrix
            val values = a.eigenvalues()
            val vectors = a.eigenvectors()
            val diagonal = Matrix.generated(a.rowCount, a.rowCount) { r, c -> if (r == c) values[r] else Expr.ZERO }
            val left = a.multipliedBy(vectors)
            val right = vectors.multipliedBy(diagonal)
            for ((x, y) in left.entries.zip(right.entries)) {
                assertTrue((x - y).expanded().isZeroEntry, "$text: $x != $y")
            }
        }
    }
}
