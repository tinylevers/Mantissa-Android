package dev.kosuke.mantissa.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Port of iOS `WorksheetTests.swift`. */
class WorksheetTests {
    private fun worked(text: String): List<String> {
        val result = Calculator().compute(text)
        assertTrue(result is Computation.Lines, "$text is not a worksheet: $result")
        return (result as Computation.Lines).lines.map { line ->
            val value = when (val q = line.quantity) {
                is Quantity.Scalar -> q.expr.plainText
                is Quantity.MatrixValue -> q.matrix.plainText
                is Quantity.ReportValue -> "report"
            }
            if (line.name != null) "${line.name} = $value" else value
        }
    }

    private fun failure(text: String): CalculatorError? = try {
        Calculator().compute(text)
        null
    } catch (e: CalculatorException) {
        e.error
    }

    @Test
    fun definitionsGivenValuesExpressionsAndOrdering() {
        val lines = worked("A = [[1,2],[3,4]]\nB = [[0,1],[1,0]]\nC = A B")
        assertEquals(listOf("A = [[1, 2], [3, 4]]", "B = [[0, 1], [1, 0]]", "C = [[2, 1], [4, 3]]"), lines)

        val given = (Calculator().compute("A = [[1,2],[-3,4]]\nB = -2\nC = A B\nD = [[1,2]]*3\nA C") as Computation.Lines).lines
        assertEquals(listOf(true, true, false, false, false), given.map { it.isGiven })

        val exprLines = worked("A = [[1,2],[3,4]]\nB = [[0,1],[1,0]]\nA^2 B + A^(-1)\ndet(A)")
        assertEquals("[[8, 8], [47/2, 29/2]]", exprLines[2])
        assertEquals("−2", exprLines[3])

        val reordered = worked("C = A B\nB = [[0,1],[1,0]]\nA = [[1,2],[3,4]]")
        assertEquals(listOf("C = [[2, 1], [4, 3]]", "B = [[0, 1], [1, 0]]", "A = [[1, 2], [3, 4]]"), reordered)
    }

    @Test
    fun unknownMatricesChainsScalarsUnsolvedAndErrors() {
        val ab = "A = [[1,2],[3,4]]\nB = [[5,6],[7,8]]\n"
        assertEquals("X = [[−3, −4], [4, 5]]", worked("${ab}A X = B").last())
        assertEquals("X = [[−1, 2], [−2, 3]]", worked("${ab}X A = B").last())
        assertEquals("X = [[−3, −4], [4, 5]]", worked("${ab}B = A X").last())

        val sum = "A = [[1,2],[3,4]]\nB = [[1,0],[0,1]]\nC = [[4,3],[7,8]]\n"
        assertEquals("X = [[1, 1], [1, 1]]", worked("${sum}A X + B = C").last())
        assertEquals("X = [[−3, −3], [−7, −7]]", worked("${sum}B - X = C").last())
        assertEquals("X = [[1, 3], [2, 4]]", worked("A = [[1,2],[3,4]]\nX^T = A").last())
        assertEquals("X = [[−2, 1], [3/2, −1/2]]", worked("A = [[1,2],[3,4]]\ninverse(X) = A").last())
        assertEquals("X = [[−2, 1], [3/2, −1/2]]", worked("A = [[1,2],[3,4]]\nX^(-1) = A").last())
        assertEquals("X = [[−1, −2], [−3, −4]]", worked("A = [[1,2],[3,4]]\n-X = A").last())
        assertEquals("X = [[1/2, 1], [3/2, 2]]", worked("A = [[1,2],[3,4]]\n2 X = A").last())
        assertEquals("X = [[4, 8], [12, 16]]", worked("A = [[2,4],[6,8]]\nX/2 = A").last())

        val chained = worked("Y = X + A\nA X = B\nA = [[1,2],[3,4]]\nB = [[5,6],[7,8]]")
        assertEquals("Y = [[−2, −2], [7, 9]]", chained[0])
        assertEquals("X = [[−3, −4], [4, 5]]", chained[1])

        assertEquals(listOf("a = 2", "B = [[2, 4]]"), worked("a = 2\nB = a [[1,2]]"))
        assertEquals(listOf("k = 4", "D = [[4, 4]]"), worked("3 k = 12\nD = k [[1,1]]"))
        val calcLines = (Calculator().compute("x = 2\nM = [[1,2]]\nint(x^2, x)") as Computation.Lines).lines
        val integral = (calcLines[2].quantity as Quantity.Scalar).expr
        assertEquals(Expr.integer(9), integral.substituting("x", Expr.integer(3)))

        assertEquals(listOf("A = [[1, 2], [3, 4]]"), worked("A = [[1,2],[3,4]]\nA X = B"))
        assertEquals(listOf("A = [[1, 2], [3, 4]]"), worked("A = [[1,2],[3,4]]\nX^2 = A"))
        assertEquals(listOf("A = [[1, 2], [3, 4]]"), worked("A = [[1,2],[3,4]]\nA X = X"))
        assertEquals(CalculatorError.Unsupported(CalculatorError.UnsupportedKind.Equation), failure("A X = B"))
        assertEquals(CalculatorError.Unsupported(CalculatorError.UnsupportedKind.Equation), failure("A = [[1,2]]\nA < 3"))

        assertEquals(CalculatorError.Math(MathError.Singular), failure("A = [[1,2],[2,4]]\nA X = [[1],[1]]"))
        assertEquals(CalculatorError.Math(MathError.DimensionMismatch), failure("A = [[1,2],[3,4]]\nA X = [[1,2,3]]"))
        assertEquals(CalculatorError.Math(MathError.DimensionMismatch), failure("A = [[1,2],[3,4]]\nB = A + [[1,2,3]]"))

        val checkLines = (Calculator().compute("A = [[2,1],[1,3]]\nB = [[1,2],[3,4]]\nC = A X B - A\nD = [[1,0],[0,2]]\nC = D") as Computation.Lines).lines
        val values = checkLines.mapNotNull { line -> line.name?.let { it to line.quantity } }.toMap()
        val a = (values["A"] as Quantity.MatrixValue).matrix
        val b = (values["B"] as Quantity.MatrixValue).matrix
        val x = (values["X"] as Quantity.MatrixValue).matrix
        val d = (values["D"] as Quantity.MatrixValue).matrix
        assertEquals(d, a.multipliedBy(x).multipliedBy(b).subtracting(a))

        assertEquals(CalculatorError.Unsupported(CalculatorError.UnsupportedKind.Equation), failure("x^2 = 4"))
        assertEquals(CalculatorError.Unsupported(CalculatorError.UnsupportedKind.System), failure("x + y = 3\nx - y = 1"))
    }
}
