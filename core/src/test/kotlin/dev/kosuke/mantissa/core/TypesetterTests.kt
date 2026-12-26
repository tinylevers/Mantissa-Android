package dev.kosuke.mantissa.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Port of iOS `TypesetterTests.swift`. */
class TypesetterTests {
    private fun exact(text: String): Expr = Calculator().evaluate(text).exact

    private fun digits(text: String): List<MathNode> = text.map { MathNode.Symbol(it.toString()) }

    private fun flat(nodes: List<MathNode>): String = nodes.joinToString("") { node ->
        when (node) {
            is MathNode.Symbol -> node.text
            is MathNode.Superscript -> "^${flat(node.content)}"
            else -> "?"
        }
    }

    private fun plain(text: String): String = Typesetter.nodes(Calculator().evaluate(text).exact).plainText

    private fun nodes(text: String): List<MathNode> = Typesetter.nodes(Calculator().evaluate(text).exact)

    @Test
    fun layout() {
        assertEquals(digits("7"), Typesetter.nodes(exact("7")))
        assertEquals(listOf(MathNode.Symbol("−")) + digits("7"), Typesetter.nodes(exact("-7")))
        assertEquals(listOf(MathNode.Fraction(digits("3"), digits("4"))), Typesetter.nodes(exact("3/4")))
        assertEquals(
            listOf(MathNode.Symbol("−"), MathNode.Fraction(digits("3"), digits("4"))),
            Typesetter.nodes(exact("-3/4")),
        )
        assertEquals(digits("2") + listOf(MathNode.Radical(null, digits("3"))), Typesetter.nodes(exact("√12")))
        assertEquals(listOf(MathNode.Radical(null, digits("6"))), Typesetter.nodes(exact("√2*√3")))
        assertEquals(listOf(MathNode.Symbol("x"), MathNode.Superscript(digits("2"))), Typesetter.nodes(exact("x^2")))
        assertEquals(
            listOf(MathNode.Fraction(digits("1"), listOf(MathNode.Symbol("x")))),
            Typesetter.nodes(exact("1/x")),
        )
        assertEquals(
            listOf(MathNode.Fraction(listOf(MathNode.Symbol("π")), digits("6"))),
            Typesetter.nodes(exact("π/6")),
        )
        assertEquals(
            listOf(MathNode.Fraction(listOf(MathNode.Radical(null, digits("2"))), digits("2"))),
            Typesetter.nodes(exact("√2/2")),
        )
        assertEquals(
            digits("2") + listOf(MathNode.Symbol("x"), MathNode.Symbol("+")) + digits("3"),
            Typesetter.nodes(exact("2x+3")),
        )
        assertEquals(
            listOf(MathNode.Symbol("x"), MathNode.Superscript(digits("2")), MathNode.Symbol("−")) +
                digits("3") + listOf(MathNode.Symbol("x"), MathNode.Symbol("+")) + digits("2"),
            Typesetter.nodes(exact("x^2-3x+2")),
        )
        assertEquals(
            digits("2") + listOf(MathNode.Symbol("−"), MathNode.Radical(null, digits("3"))),
            Typesetter.nodes(exact("2-√3")),
        )
        assertEquals(
            listOf(MathNode.Function("sin", listOf(MathNode.Symbol("x")))),
            Typesetter.nodes(exact("sin(x)")),
        )
    }

    @Test
    fun parenthesesWhereNeeded() {
        val sumSquared = (Expr.Symbol("x") + Expr.ONE).raisedTo(Expr.integer(2))
        assertEquals(
            listOf(
                MathNode.Group(listOf(MathNode.Symbol("x"), MathNode.Symbol("+"), MathNode.Symbol("1"))),
                MathNode.Superscript(digits("2")),
            ),
            Typesetter.nodes(sumSquared),
        )
        val negativeBase = Expr.integer(-2).raisedTo(Expr.Symbol("x"))
        assertEquals(
            listOf(
                MathNode.Group(listOf(MathNode.Symbol("−"), MathNode.Symbol("2"))),
                MathNode.Superscript(listOf(MathNode.Symbol("x"))),
            ),
            Typesetter.nodes(negativeBase),
        )
    }

    @Test
    fun functions() {
        assertEquals(listOf(MathNode.Symbol("x"), MathNode.Symbol("!")), Typesetter.nodes(exact("x!")))
        assertEquals(listOf(MathNode.Absolute(listOf(MathNode.Symbol("x")))), Typesetter.nodes(exact("|x|")))
        assertEquals(listOf(MathNode.Logarithm(digits("3"), digits("5"))), Typesetter.nodes(exact("log(5,3)")))
        assertEquals(
            listOf(MathNode.Logarithm(digits("2"), listOf(MathNode.Symbol("x")))),
            Typesetter.nodes(exact("log(x,2)")),
        )
        assertEquals(listOf(MathNode.Function("log", listOf(MathNode.Symbol("x")))), Typesetter.nodes(exact("log(x)")))
        assertEquals(listOf(MathNode.Function("ln", listOf(MathNode.Symbol("x")))), Typesetter.nodes(exact("log(x,e)")))
    }

    @Test
    fun decimals() {
        val cases = listOf(
            Triple("0.5", 10, "0.5"),
            Triple("3.14159265358979323846", 10, "3.141592654"),
            Triple("-2.5", 10, "−2.5"),
            Triple("100", 10, "100"),
            Triple("0.000123", 10, "0.000123"),
            Triple("123456789012345", 10, "123456789000000"),
            Triple("0", 10, "0"),
            Triple("0.1", 3, "0.1"),
            Triple("1234.5678", 6, "1234.57"),
            Triple("0.0000001", 10, "1×10^−7"),
            Triple("1e30", 10, "1×10^30"),
            Triple("1.5e30", 10, "1.5×10^30"),
            Triple("-6.02214076e23", 10, "−6.02214076×10^23"),
            Triple("1e16", 10, "1×10^16"),
            Triple("9.99999", 3, "10"),
            Triple("1e15", 10, "1000000000000000"),
            Triple("0.000001", 10, "0.000001"),
        )
        for ((input, sig, expected) in cases) {
            val value = requireDecimal(input)
            assertEquals(expected, flat(Typesetter.nodes(value, sig)), "$input to $sig digits")
        }
    }

    @Test
    fun roundTrip() {
        val sampleCount = 800
        for (angleUnit in listOf(AngleUnit.Radians, AngleUnit.Degrees)) {
            val generator = SyntaxGenerator(seed = if (angleUnit == AngleUnit.Radians) 31UL else 62UL)
            val builder = Builder(angleUnit = angleUnit)
            var checked = 0
            val failures = mutableListOf<String>()
            for (i in 0 until sampleCount) {
                val built = try {
                    builder.build(generator.make(depth = 3))
                } catch (_: MathException) {
                    continue
                }
                val text = Typesetter.nodes(built).parserText
                try {
                    val stmt = Parser.parse(text)
                    if (stmt !is Statement.Expression) {
                        failures.add("$text is not an expression")
                        continue
                    }
                    val again = Builder(angleUnit = AngleUnit.Radians).build(stmt.syntax)
                    if (again != built) failures.add("$built came back as $again via $text")
                } catch (e: Exception) {
                    failures.add("$built typeset as $text, which failed with $e")
                }
                checked++
            }
            assertTrue(checked > sampleCount / 2)
            assertTrue(failures.isEmpty(), "${failures.size} failures; first: ${failures.take(5)}")
        }
    }

    @Test
    fun plainTextAnswers() {
        val cases = listOf(
            "sin(15°)" to "(√6 − √2)/4",
            "1/2" to "1/2",
            "π/6" to "π/6",
            "x^2-5x+6" to "x^2 − 5x + 6",
            "3√3" to "3√3",
            "1/(1+√2)" to "−1 + √2",
            "e^(2x)" to "e^(2x)",
            "e^(x+3)" to "e^3·e^x",
            "x^(y+1)" to "x^(y + 1)",
            "x/(2y)" to "x/(2y)",
            "√(2x)" to "√x·√2",
            "√(x+1)" to "√(x + 1)",
            "x^(a)" to "x^a",
            "sin(x)^2" to "sin(x)^2",
            "x^3*e^x" to "x^3·e^x",
            "2^x*x^2" to "x^2 × 2^x",
            "sin(x)*x^2*e^x" to "x^2·e^x·sin(x)",
            "1/sin(x)" to "1/sin(x)",
            "log(5,3)" to "log₃(5)",
            "log(x,10)" to "log(x)",
            "2/3" to "2/3",
            "-5/4" to "−5/4",
            "x/(x+1)" to "x/(x + 1)",
            "2^(1/3)" to "2^(1/3)",
            "|x|" to "|x|",
            "1/√2" to "√2/2",
            "(1+2i)*(3-i)" to "5 + 5i",
            "x^3/3" to "x^3/3",
            "3x^2" to "3x^2",
        )
        for ((input, expected) in cases) {
            assertEquals(expected, plain(input), input)
        }
    }

    @Test
    fun plainTextEquationsAndStructures() {
        val eq = listOf(
            MathNode.Symbol("x"), MathNode.Symbol("="), MathNode.Symbol("−"), MathNode.Symbol("2"),
            MathNode.Symbol(","), MathNode.Symbol("x"), MathNode.Symbol("="), MathNode.Symbol("2"),
        )
        assertEquals("x = −2, x = 2", eq.plainText)
        val interval = listOf(
            MathNode.Symbol("x"), MathNode.Symbol("<"), MathNode.Symbol("−"), MathNode.Symbol("2"),
            MathNode.Symbol("≤"), MathNode.Symbol("3"),
        )
        assertEquals("x < −2 ≤ 3", interval.plainText)
        assertEquals("", emptyList<MathNode>().plainText)
        val pair = listOf(
            MathNode.Symbol("("), MathNode.Symbol("−"), MathNode.Symbol("∞"), MathNode.Symbol(","),
            MathNode.Symbol(" "), MathNode.Symbol("−"), MathNode.Symbol("2"), MathNode.Symbol(")"),
        )
        assertEquals("(−∞, −2)", pair.plainText)

        val root = MathNode.Radical(
            listOf(MathNode.Symbol("3")),
            listOf(MathNode.Symbol("x"), MathNode.Symbol("+"), MathNode.Symbol("1")),
        )
        assertEquals("root(x + 1, 3)", listOf(root).plainText)
        val integral = MathNode.Calculus(
            CalculusKind.Integral,
            listOf(listOf(MathNode.Symbol("x")), listOf(MathNode.Symbol("x")), listOf(MathNode.Symbol("0")), listOf(MathNode.Symbol("1"))),
        )
        assertEquals("int(x, x, 0, 1)", listOf(integral).plainText)
    }

    @Test
    fun randomAnswersReadBack() {
        for (angleUnit in listOf(AngleUnit.Radians, AngleUnit.Degrees)) {
            val generator = SyntaxGenerator(
                seed = if (angleUnit == AngleUnit.Radians) 7919UL else 104_729UL,
                includesUnknown = true,
                includesDerivedFunctions = true,
            )
            val builder = Builder(angleUnit = angleUnit)
            var compared = 0
            val failures = mutableListOf<String>()
            for (i in 0 until 350) {
                val built = try {
                    builder.build(generator.make(depth = 4))
                } catch (_: MathException) {
                    continue
                }
                val text = Typesetter.nodes(built).plainText
                val again = try {
                    val stmt = Parser.parse(text) as? Statement.Expression ?: throw MathException(MathError.Unsupported)
                    Builder(angleUnit = AngleUnit.Radians).build(stmt.syntax)
                } catch (_: Exception) {
                    failures.add("did not read back: $text from $built")
                    continue
                }
                compared++
                for (point in listOf(BigDecimal(BigInt(13), -1), BigDecimal(BigInt(-7), -1))) {
                    val values = mapOf("x" to point)
                    val a = try { built.approximation(40, values) } catch (_: MathException) { null }
                    val b = try { again.approximation(40, values) } catch (_: MathException) { null }
                    when {
                        a != null && b != null -> {
                            val scale = if (a.magnitude > BigDecimal(1)) a.magnitude else BigDecimal(1)
                            if ((a - b).magnitude > scale * BigDecimal(BigInt.ONE, -30)) {
                                failures.add("$text: $a became $b")
                            }
                        }
                        a == null && b == null -> Unit
                        else -> failures.add("$text: $a became $b")
                    }
                }
            }
            assertTrue(compared > 120, "only $compared compared")
            assertTrue(failures.isEmpty(), "${failures.size} failures; first: ${failures.take(4)}")
        }
    }

    @Test
    fun sumAndFractionReading() {
        val frac = nodes("(a^2-b^2)/(a-b)").firstOrNull() as? MathNode.Fraction
        assertTrue(frac != null)
        for (side in listOf(frac!!.numerator, frac.denominator)) {
            assertTrue(side.none { it is MathNode.Group }, "$side")
        }

        val prodFrac = nodes("(a+b)*(c+d)/e").firstOrNull() as? MathNode.Fraction
        assertTrue(prodFrac != null)
        assertEquals(2, prodFrac!!.numerator.count { it is MathNode.Group })

        assertEquals("(−b + √(b^2 − 4ac))/(2a)", nodes("(-b+sqrt(b^2-4a*c))/(2a)").plainText)
        assertEquals("(−b − √(b^2 − 4ac))/(2a)", nodes("(-b-sqrt(b^2-4a*c))/(2a)").plainText)

        val signCases = listOf(
            "-(u-v)/t" to "(v − u)/t",
            "-(a+b)/t" to "−(a + b)/t",
            "(u-v)/t" to "(u − v)/t",
            "(v-u)/t" to "(v − u)/t",
            "-(x-1)/(x+1)" to "(1 − x)/(x + 1)",
            "-x/y" to "−x/y",
        )
        for ((input, expected) in signCases) {
            assertEquals(expected, nodes(input).plainText, input)
        }

        assertEquals("(a + b)^3", nodes("(a+b)^3").plainText)
        val expanded = Calculator().evaluate("(a+b)^3").otherForms.mapNotNull { form ->
            (form as? ExpressionForm.Expanded)?.expr?.let { Typesetter.nodes(it).plainText }
        }
        assertEquals(listOf("a^3 + 3a^2·b + 3ab^2 + b^3"), expanded)
    }
}

/** Port of the iOS suite "Answers in degrees". */
class DegreeTypesettingTests {
    private val settings = CalculatorSettings(angleUnit = AngleUnit.Degrees)

    private fun build(text: String): Expr = Calculator(settings).evaluate(text).exact

    private fun written(expression: Expr, plain: Boolean): String = Typesetter.writingFor(AngleUnit.Degrees) {
        val nodes = Typesetter.nodes(expression)
        if (plain) nodes.plainText else nodes.parserText
    }

    @Test
    fun trigonometryIsWrittenInDegreesAndReadsBack() {
        val cases = listOf(
            "sin(x)" to "sin(x)", "cos(2x)+1" to "cos(2x) + 1", "sin(x+90)" to "cos(x)", "sin(1)" to "sin(1)",
            "asin(x)" to "asin(x)", "asin(1/3)" to "asin(1/3)", "2atan(x)+1" to "2atan(x) + 1",
            "asin(x)*180/π" to "180asin(x)/π",
        )
        for ((input, expected) in cases) {
            val built = build(input)
            val text = written(built, plain = true)
            assertEquals(expected, text, input)
            assertEquals(built, build(text), "$text reads back differently")
        }
    }

    @Test
    fun aRadianAntiderivativeIsConverted() {
        for (input in listOf("int(1/(1+x^2),x)", "int(1/√(1−x^2),x)", "diff(sin(x),x)")) {
            val built = build(input)
            val text = written(built, plain = false)
            assertEquals(built, build(text), "$text reads back differently")
        }
    }
}
