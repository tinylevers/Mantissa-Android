package dev.kosuke.mantissa.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Port of iOS `PasteTests.swift`. */
class PasteTests {
    private fun text(source: String): String? =
        MathEditor.linesFromText(source)?.let { MathEditor(it).text }

    @Test
    fun layout() {
        val cases = listOf(
            "2x^2+sqrt(3)" to "2x^(2)+√(3)",
            "1/3" to "((1)/(3))",
            "x^2+y^2=25" to "x^(2)+y^(2)=25",
            "0.25" to "0.25",
            "-(a+b)" to "−(a+b)",
            "a-(b-c)" to "a−(b−c)",
            "a+-b" to "a−b",
            "x*y" to "x*y",
            "2*3" to "2×3",
            "2(3+4)" to "2(3+4)",
            "sin(x)cos(x)" to "sin(x)cos(x)",
            "(a+b)^2" to "(a+b)^(2)",
            "(a^b)^c" to "(a^(b))^(c)",
            "a^b^c" to "a^(b^(c))",
            "5!" to "5!",
            "(x^2)!" to "(x^(2))!",
            "x<=3" to "x≤3",
            "1<x<5" to "1<x<5",
            "|x-1|" to "abs(x−1)",
            "log(8,2)" to "log(8,2)",
            "log(100)" to "log(100)",
            "root(8,3)" to "root(8,3)",
            "cbrt(8)" to "root(8,3)",
            "2e^x" to "2e^(x)",
            "1/2/3" to "((((1)/(2)))/(3))",
            "x%" to "x%",
            "30°" to "30°",
            "∞" to "∞",
            "π" to "π",
            "-3^2" to "−3^(2)",
            "2^-1" to "2^(−1)",
            "arcsin(x)" to "asin(x)",
            "1.5E3" to "1500",
            "3.2e5" to "320000", "x+1e+3" to "x+1000", "2e-x" to "2e−x", "2e - 3" to "2e−3", "2e" to "2e",
        )
        for ((source, expected) in cases) {
            assertEquals(expected, text(source), source)
        }
    }

    @Test
    fun calculus() {
        assertEquals("int(x^(2),x)", text("int(x^2,x)"))
        assertEquals("int(x^(2),x,0,1)", text("int(x^2,x,0,1)"))
        assertEquals("sum(((1)/(k^(2))),k,1,∞)", text("sum(1/k^2,k,1,∞)"))
        assertEquals("lim(((sin(x))/(x)),x,0)", text("lim(sin(x)/x,x,0)"))
        assertEquals("lim(((1)/(x)),x,0,1)", text("lim(1/x,x,0,1)"))
        assertEquals("lim(((1)/(x)),x,0,-1)", text("lim(1/x,x,0,-1)"))
        assertEquals("diff(x^(3),x)", text("diff(x^3)"))
        assertEquals("diff(x^(3),x)", text("diff(x^3,x)"))

        val integral = MathEditor.linesFromText("int(x^2,x,0,1)")?.firstOrNull()?.firstOrNull() as? MathNode.Calculus
        assertTrue(integral != null && integral.kind == CalculusKind.Integral)
        assertEquals(4, integral!!.slots.size)
        assertEquals(listOf(MathNode.Symbol("x")), integral.slots[1])
        assertEquals(listOf(MathNode.Symbol("0")), integral.slots[2])
        assertEquals(listOf(MathNode.Symbol("1")), integral.slots[3])

        val limit = MathEditor.linesFromText("lim(1/x,x,0,1)")?.firstOrNull()?.firstOrNull() as? MathNode.Calculus
        assertTrue(limit != null && limit.kind == CalculusKind.Limit)
        assertEquals(listOf(MathNode.Symbol("0"), MathNode.Symbol("⁺")), limit!!.slots[2])
    }

    @Test
    fun systemsAndErrors() {
        assertEquals(2, MathEditor.linesFromText("x+y=5\nx-y=1")?.size)
        assertEquals(2, MathEditor.linesFromText("x+y=5, x-y=1")?.size)
        for (bad in listOf("", "2+", "(1", "sin(", "x=", "2 3", "1/", "%%")) {
            assertNull(MathEditor.linesFromText(bad), bad)
        }
    }

    @Test
    fun pasting() {
        val editor = MathEditor()
        editor.insert("5")
        editor.insert("+")
        assertTrue(editor.paste("2x"))
        assertEquals("5+2x", editor.text)
        assertTrue(editor.isValid)
        editor.insert("+")
        editor.insert("1")
        assertEquals("5+2x+1", editor.text)

        val system = MathEditor()
        assertTrue(system.paste("x+y=5\nx-y=1"))
        assertEquals(2, system.lines.size)
        assertTrue(system.isValid)
        assertEquals("x+y=5\nx−y=1", system.text)

        val unchanged = MathEditor()
        unchanged.insert("7")
        assertFalse(unchanged.paste("2+"))
        assertEquals("7", unchanged.text)
    }

    @Test
    fun numbers() {
        assertEquals("0.125", text("0.125"))
        assertEquals("100.5", text("100.5"))
        assertEquals("0.001", text("0.001"))
        val third = SyntaxLayout.lines(Statement.Expression(Syntax.Number(Rational(1, 3))))
        assertEquals("((1)/(3))", MathEditor(third).text)
        val negative = SyntaxLayout.lines(Statement.Expression(Syntax.Number(Rational(-5, 4))))
        assertEquals("−1.25", MathEditor(negative).text)
    }

    @Test
    fun randomRoundTrip() {
        for (angleUnit in listOf(AngleUnit.Radians, AngleUnit.Degrees)) {
            val generator = SyntaxGenerator(
                seed = if (angleUnit == AngleUnit.Radians) 8128UL else 496UL,
                includesUnknown = true,
                includesDerivedFunctions = true,
            )
            val builder = Builder(angleUnit = angleUnit)
            var compared = 0
            val failures = mutableListOf<String>()
            for (i in 0 until 350) {
                val syntax = generator.make(depth = 4)
                val original = try {
                    builder.build(syntax)
                } catch (_: MathException) {
                    continue
                }
                val lines = SyntaxLayout.lines(Statement.Expression(syntax))
                val written = MathEditor(lines).text
                val reparsed = try {
                    (Parser.parse(written) as? Statement.Expression)?.syntax
                } catch (_: ParseException) {
                    null
                }
                if (reparsed == null) {
                    failures.add("did not parse: $written")
                    continue
                }
                val again = try {
                    builder.build(reparsed)
                } catch (_: MathException) {
                    failures.add("did not build: $written")
                    continue
                }
                compared++
                for (point in listOf(BigDecimal(BigInt(13), -1), BigDecimal(BigInt(-7), -1))) {
                    val values = mapOf("x" to point)
                    val a = try { original.approximation(40, values) } catch (_: MathException) { null }
                    val b = try { again.approximation(40, values) } catch (_: MathException) { null }
                    when {
                        a != null && b != null -> {
                            val scale = if (a.magnitude > BigDecimal(1)) a.magnitude else BigDecimal(1)
                            if ((a - b).magnitude > scale * BigDecimal(BigInt.ONE, -30)) {
                                failures.add("$written: $a became $b")
                            }
                        }
                        a == null && b == null -> Unit
                        else -> failures.add("$written: $a became $b")
                    }
                }
            }
            assertTrue(compared > 120, "only $compared compared")
            assertTrue(failures.isEmpty(), "${failures.size} failures; first: ${failures.take(4)}")
        }
    }

    /** What copying puts on the clipboard is read back as the same formula. */
    @Test
    fun copiedFormulasCanBePasted() {
        val sources = listOf(
            "int(x^2,x)", "int(√x)", "int(x^2,x,0,1)", "log(8,2)", "log(log(512,2),3)", "log(x+1,x)", "log(8,2.5)",
            "int(log(x,2),x)", "diff(x^2,x)", "sum(k,k,1,9)", "lim(sin(x)/x,x,0)", "root(8,3)", "|x-1|=2",
            "[[1,2],[3,4]]^-1", "5!+log(100)", "(2/3)^2", "a*sin(x)", "s*i*n", "e*x*p", "lim(1/x,x,0,1)",
            "lim(1/x,x,0,-1)", "sum((1/2)^k,k,1,∞)", "3*e+6", "4*e^x+3*e+6*x",
        )
        for (source in sources) {
            val typed = MathEditor.linesFromText(source)!!
            val copied = typed.single().clipboardText
            assertEquals(typed, MathEditor.linesFromText(copied), "$source copied as $copied")
        }
    }

    /** The iOS app, and earlier versions of this one, copy these in forms that are read too. */
    @Test
    fun formsCopiedElsewhereAreRead() {
        val cases = listOf(
            "int(x^2, x, , )" to "int(x^2,x)",
            "log₂(8)" to "log(8,2)",
            "log₁₀(100) + log₂(log₃(9))" to "log(100,10)+log(log(9,3),2)",
            "log_x(8)" to "log(8,x)",
            "log_(x + 1)(8)" to "log(8,x+1)",
            "lim(1/x, x, 0⁺)" to "lim(1/x,x,0,1)",
            "lim(1/x, x, 0⁻)" to "lim(1/x,x,0,-1)",
        )
        for ((copied, typed) in cases) {
            assertEquals(MathEditor.linesFromText(typed), MathEditor.linesFromText(copied), copied)
        }
    }
}
