package dev.kosuke.mantissa.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

internal fun MathEditor.type(text: String) {
    for (ch in text) insert(ch.toString())
}

private fun MathEditor.positionsGoingRight(): List<MathCursor> {
    val editor = copy()
    for (i in 0 until 10_000) {
        val before = editor.cursor
        editor.moveLeft()
        if (editor.cursor == before) break
    }
    val positions = mutableListOf(editor.cursor)
    for (i in 0 until 10_000) {
        val before = editor.cursor
        editor.moveRight()
        if (editor.cursor == before) break
        positions.add(editor.cursor)
    }
    return positions
}

private fun MathEditor.positionsGoingLeft(): List<MathCursor> {
    val editor = copy()
    for (i in 0 until 10_000) {
        val before = editor.cursor
        editor.moveRight()
        if (editor.cursor == before) break
    }
    val positions = mutableListOf(editor.cursor)
    for (i in 0 until 10_000) {
        val before = editor.cursor
        editor.moveLeft()
        if (editor.cursor == before) break
        positions.add(editor.cursor)
    }
    return positions
}

/** Port of iOS `MathEditorTests.swift`. */
class MathEditorTests {
    @Test
    fun theClosingKeyEndsParenthesesFromInsideWhatIsInThem() {
        val power = MathEditor()
        power.type("(x")
        power.insertPower()
        power.type("2)+1")
        assertEquals("(x^(2))+1", power.text)
        assertTrue(power.cursor.path.isEmpty())

        val root = MathEditor()
        root.insertFunction("sin")
        root.insertRadical()
        root.type("4)+1")
        assertEquals("sin(√(4))+1", root.text)

        val derivative = MathEditor()
        derivative.insertCalculus(CalculusKind.Derivative)
        derivative.type("x")
        derivative.insertPower()
        derivative.type("2)")
        assertEquals(MathCursor(0, emptyList(), 1), derivative.cursor)

        val nothingOpen = MathEditor()
        nothingOpen.type("x")
        nothingOpen.insertPower()
        nothingOpen.type("2)1")
        assertEquals("x^(21)", nothingOpen.text)

        val base = MathEditor() // the base of a logarithm is not ended by the key
        base.type("(")
        base.insertLogarithm()
        base.type("2)")
        assertEquals(2, base.cursor.path.size)

        val literal = MathEditor()
        literal.insertLiteral("(")
        literal.type("x")
        literal.insertPower()
        literal.type("2)+1")
        assertEquals("(x^(2))+1", literal.text)
    }

    @Test
    fun backspaceAfterEmptyBracketsGoesInsideFirst() {
        val makers: List<Pair<String, (MathEditor) -> Unit>> = listOf(
            "function" to { it.insertFunction("sin") },
            "group" to { it.insertGroup() },
            "absolute value" to { it.insertAbsolute() },
            "logarithm" to { it.insertLogarithm() },
            "derivative" to { it.insertCalculus(CalculusKind.Derivative) },
        )
        for ((name, make) in makers) {
            val editor = MathEditor()
            editor.type("2")
            make(editor)
            while (editor.cursor.path.isNotEmpty()) editor.moveRight()
            editor.backspace()
            assertEquals(2, editor.lines[0].size, "$name was removed")
            assertTrue(editor.cursor.path.isNotEmpty(), name)
            editor.backspace()
            assertEquals(listOf(listOf<MathNode>(MathNode.Symbol("2"))), editor.lines, "$name is still there")
        }
    }

    @Test
    fun backspaceKeepsTheEndsOfAnIntegralWithAnEmptyIntegrand() {
        val editor = MathEditor()
        editor.insertCalculus(CalculusKind.Integral)
        repeat(3) { editor.moveRight() }
        editor.type("0")
        editor.moveRight()
        editor.type("5")
        editor.moveRight()
        assertEquals("int(,x,0,5)", editor.text)
        editor.backspace()
        editor.backspace()
        assertEquals("int(,x,0,)", editor.text)
        editor.moveRight()
        editor.backspace()
        editor.backspace()
        assertEquals("int(,x)", editor.text)
        editor.moveRight()
        editor.moveRight()
        editor.backspace()
        assertTrue(editor.isEmpty)
    }

    private fun evaluate(editor: MathEditor, unit: AngleUnit = AngleUnit.Radians): String =
        Calculator(CalculatorSettings(angleUnit = unit)).evaluate(editor.text).exact.toString()

    @Test
    fun typing() {
        val editor = MathEditor()
        assertTrue(editor.isEmpty)
        editor.type("12+3")
        assertEquals("12+3", editor.text)
        assertFalse(editor.isEmpty)
        assertEquals("15", evaluate(editor))
        editor.clear()
        assertTrue(editor.isEmpty && editor.text.isEmpty())
    }

    @Test
    fun fractionOfANumber() {
        val editor = MathEditor()
        editor.type("12")
        editor.insertFraction()
        editor.type("5")
        assertEquals(
            listOf(listOf(MathNode.Fraction(listOf(MathNode.Symbol("1"), MathNode.Symbol("2")), listOf(MathNode.Symbol("5"))))),
            editor.lines,
        )
        assertEquals("((12)/(5))", editor.text)
        editor.moveRight()
        editor.type("+1")
        assertEquals("((12)/(5))+1", editor.text)
        assertEquals("17/5", evaluate(editor))
    }

    @Test
    fun emptyFraction() {
        val editor = MathEditor()
        editor.insertFraction()
        editor.type("1")
        editor.moveRight()
        editor.type("2")
        assertEquals("((1)/(2))", editor.text)
        assertEquals("1/2", evaluate(editor))

        val incomplete = MathEditor()
        incomplete.insertFraction()
        assertThrows(ParseException::class.java) { Parser.parse(incomplete.text) }
    }

    @Test
    fun fractionOperands() {
        val power = MathEditor()
        power.type("x")
        power.insertPower()
        power.type("2")
        power.moveRight()
        power.insertFraction()
        assertEquals(
            listOf(listOf(MathNode.Fraction(listOf(MathNode.Symbol("x"), MathNode.Superscript(listOf(MathNode.Symbol("2")))), emptyList()))),
            power.lines,
        )

        val group = MathEditor()
        group.type("(1+2)")
        group.insertFraction()
        assertEquals(
            listOf(listOf(MathNode.Fraction(listOf(MathNode.Group(listOf(MathNode.Symbol("1"), MathNode.Symbol("+"), MathNode.Symbol("2")))), emptyList()))),
            group.lines,
        )

        val afterOperator = MathEditor()
        afterOperator.type("3+")
        afterOperator.insertFraction()
        assertEquals(
            listOf(listOf(MathNode.Symbol("3"), MathNode.Symbol("+"), MathNode.Fraction(emptyList(), emptyList()))),
            afterOperator.lines,
        )
        assertEquals(0, afterOperator.cursor.path.lastOrNull()?.slot)

        val decimal = MathEditor()
        decimal.type("2+3.25")
        decimal.insertFraction()
        assertEquals("2+((3.25)/())", decimal.text)

        val scaled = MathEditor()
        scaled.type("2x")
        scaled.insertFraction()
        scaled.type("3")
        assertEquals("2x/3", evaluate(scaled))
    }

    @Test
    fun fractionAsDivisor() {
        val editor = MathEditor()
        editor.type("x÷")
        editor.insertFraction()
        editor.type("1")
        editor.moveRight()
        editor.type("2")
        assertEquals("2x", evaluate(editor))
    }

    @Test
    fun powers() {
        val editor = MathEditor()
        editor.type("2")
        editor.insertPower()
        editor.type("3")
        assertEquals("2^(3)", editor.text)
        assertEquals("8", evaluate(editor))

        val group = MathEditor()
        group.type("(x+1)")
        group.insertPower()
        group.type("2")
        assertEquals("(x+1)^(2)", group.text)

        val negative = MathEditor()
        negative.type("2")
        negative.insertPower()
        negative.type("−1")
        assertEquals("1/2", evaluate(negative))

        val fractionPower = MathEditor()
        fractionPower.insertFraction()
        fractionPower.type("1")
        fractionPower.moveRight()
        fractionPower.type("2")
        fractionPower.moveRight()
        fractionPower.insertPower()
        fractionPower.type("2")
        assertEquals("1/4", evaluate(fractionPower))
    }

    @Test
    fun roots() {
        val square = MathEditor()
        square.insertRadical()
        square.type("12")
        assertEquals("√(12)", square.text)
        assertEquals("2√3", evaluate(square))

        val cube = MathEditor()
        cube.insertRadical(withIndex = true)
        cube.type("3")
        cube.moveRight()
        cube.type("8")
        assertEquals("root(8,3)", cube.text)
        assertEquals("2", evaluate(cube))

        val nested = MathEditor()
        nested.insertRadical()
        nested.type("2+")
        nested.insertRadical()
        nested.type("9")
        assertEquals("√5", evaluate(nested))
    }

    @Test
    fun parentheses() {
        val editor = MathEditor()
        editor.type("(1+2)*3")
        assertEquals("(1+2)*3", editor.text)
        assertEquals("9", evaluate(editor))
        assertTrue(editor.cursor.path.isEmpty())

        val stray = MathEditor()
        stray.type("1)")
        assertEquals("1", stray.text)

        val nested = MathEditor()
        nested.type("((1+2)*(3+4))")
        assertEquals("21", evaluate(nested))
        assertTrue(nested.cursor.path.isEmpty())
    }

    @Test
    fun functions() {
        val editor = MathEditor()
        editor.insertFunction("sin")
        editor.type("π")
        editor.type(")")
        editor.type("+1")
        assertEquals("sin(π)+1", editor.text)
        assertEquals("1", evaluate(editor))

        val logarithm = MathEditor()
        logarithm.insertFunction("log")
        logarithm.type("1000")
        assertEquals("3", evaluate(logarithm))

        val bars = MathEditor()
        bars.insertAbsolute()
        bars.type("−5")
        assertEquals("5", evaluate(bars))
    }

    @Test
    fun letters() {
        val word = MathEditor()
        word.type("sin")
        assertEquals("s*i*n", word.text)
        assertEquals("nsi", evaluate(word))

        val product = MathEditor()
        product.type("2x")
        assertEquals("2x", product.text)
        product.type("y")
        assertEquals("2x*y", product.text)

        val beforeFunction = MathEditor()
        beforeFunction.type("a")
        beforeFunction.insertFunction("sin")
        beforeFunction.type("x")
        assertEquals("a*sin(x)", beforeFunction.text)

        val constants = MathEditor()
        constants.type("exp")
        assertEquals("e*x*p", constants.text)
    }

    @Test
    fun lettersThenABracket() {
        val cosine = MathEditor()
        cosine.type("cos(0)+1")
        assertEquals("cos(0)+1", cosine.text)
        assertEquals("2", evaluate(cosine))
        assertTrue(cosine.cursor.path.isEmpty())
        val key = MathEditor()
        key.insertFunction("cos")
        key.type("0)+1")
        assertEquals(key.lines, cosine.lines)

        val product = MathEditor()
        product.type("xsin(0)")
        assertEquals("x*sin(0)", product.text)

        val inverse = MathEditor()
        inverse.type("asin(1)")
        assertEquals("asin(1)", inverse.text)
        assertEquals("π/2", evaluate(inverse))

        val named = MathEditor()
        named.type("nCr(5,2)+mod(7,3)")
        assertEquals("11", evaluate(named))

        val plain = MathEditor()
        plain.type("a(b+c)")
        assertEquals("a(b+c)", plain.text)

        val calculus = MathEditor()
        calculus.type("int(")
        assertTrue(calculus.lines[0].none { it is MathNode.Function })

        val inside = MathEditor()
        inside.insertMatrix(rows = 1, columns = 2)
        inside.type("sin(0),max(1,3)")
        assertEquals("[[sin(0),max(1,3)]]", inside.text)
    }

    @Test
    fun movement() {
        val editor = MathEditor()
        editor.type("1")
        editor.insertFraction()
        editor.type("2")
        editor.moveRight()
        editor.type("+3")
        assertEquals(MathCursor(line = 0, path = emptyList(), offset = 3), editor.cursor)
        repeat(2) { editor.moveLeft() }
        assertEquals(MathCursor(line = 0, path = emptyList(), offset = 1), editor.cursor)
        editor.moveLeft()
        assertEquals(MathCursor(line = 0, path = listOf(MathCursor.Step(0, 1)), offset = 1), editor.cursor)
        editor.moveLeft()
        editor.moveLeft()
        assertEquals(MathCursor(line = 0, path = listOf(MathCursor.Step(0, 0)), offset = 1), editor.cursor)
        editor.moveLeft()
        editor.moveLeft()
        assertEquals(MathCursor(line = 0, path = emptyList(), offset = 0), editor.cursor)
        editor.moveLeft()
        assertEquals(MathCursor(line = 0, path = emptyList(), offset = 0), editor.cursor)
    }

    @Test
    fun backspace() {
        val editor = MathEditor()
        editor.type("12")
        editor.backspace()
        assertEquals("1", editor.text)

        val fraction = MathEditor()
        fraction.type("1")
        fraction.insertFraction()
        fraction.type("2")
        fraction.backspace()
        assertEquals("((1)/())", fraction.text)
        fraction.backspace()
        assertEquals(listOf(MathCursor.Step(0, 0)), fraction.cursor.path)
        assertEquals(1, fraction.cursor.offset)
        fraction.backspace()
        assertEquals("(()/())", fraction.text)
        fraction.backspace()
        assertTrue(fraction.isEmpty)
        assertEquals(MathCursor(), fraction.cursor)

        val power = MathEditor()
        power.type("2")
        power.insertPower()
        power.type("3")
        power.backspace()
        power.backspace()
        assertEquals("2", power.text)
        assertEquals(MathCursor(line = 0, path = emptyList(), offset = 1), power.cursor)

        val whole = MathEditor()
        whole.type("1+")
        whole.insertFraction()
        whole.type("2")
        whole.moveRight()
        whole.moveRight()
        whole.backspace()
        assertEquals(listOf(MathCursor.Step(2, 1)), whole.cursor.path)
        assertEquals(0, whole.cursor.offset)

        val empty = MathEditor()
        empty.backspace()
        assertTrue(empty.isEmpty)
    }

    @Test
    fun lines() {
        val editor = MathEditor()
        editor.type("x+y=3")
        editor.newLine()
        editor.type("x−y=1")
        assertEquals(2, editor.lines.size)
        assertEquals("x+y=3\nx−y=1", editor.text)
        val ex = assertThrows(CalculatorException::class.java) { Calculator().evaluate(editor.text) }
        assertEquals(CalculatorError.Unsupported(CalculatorError.UnsupportedKind.System), ex.error)

        editor.newLine()
        assertEquals("x+y=3\nx−y=1", editor.text)
        editor.backspace()
        assertEquals(2, editor.lines.size)
        assertEquals(1, editor.cursor.line)

        val moving = MathEditor(listOf(listOf(MathNode.Symbol("a")), listOf(MathNode.Symbol("b"))))
        assertEquals(MathCursor(line = 1, path = emptyList(), offset = 1), moving.cursor)
        moving.moveLeft()
        moving.moveLeft()
        assertEquals(MathCursor(line = 0, path = emptyList(), offset = 1), moving.cursor)
        moving.moveRight()
        assertEquals(MathCursor(line = 1, path = emptyList(), offset = 0), moving.cursor)
    }

    @Test
    fun endToEnd() {
        val editor = MathEditor()
        editor.insertFunction("sin")
        editor.type("2π")
        editor.insertFraction()
        editor.type("3")
        assertEquals("sin(2((π)/(3)))", editor.text)
        assertEquals("√3/2", evaluate(editor))
    }

    @Test
    fun codable() {
        val nodes = listOf(
            MathNode.Symbol("2"),
            MathNode.Fraction(listOf(MathNode.Symbol("1")), listOf(MathNode.Superscript(listOf(MathNode.Symbol("x"))))),
            MathNode.Radical(listOf(MathNode.Symbol("3")), listOf(MathNode.Group(listOf(MathNode.Symbol("8"))))),
            MathNode.Radical(null, emptyList()),
            MathNode.Function("sin", listOf(MathNode.Absolute(listOf(MathNode.Symbol("π"))))),
            MathNode.Logarithm(listOf(MathNode.Symbol("2")), listOf(MathNode.Symbol("8"))),
            MathNode.Calculus(CalculusKind.Integral, listOf(listOf(MathNode.Symbol("x")), listOf(MathNode.Symbol("x")), emptyList(), emptyList())),
            MathNode.Matrix(1, 2, listOf(listOf(MathNode.Symbol("1")), listOf(MathNode.Symbol("2")))),
        )
        val json = MathNode.encodeList(nodes)
        assertEquals(nodes, MathNode.decodeList(json))
    }

    @Test
    fun randomKeysNeverLeaveImpossibleState() {
        val symbols = listOf("0", "1", "2", "9", "+", "−", "×", "÷", "=", "x", "y", "π", "e", ".", "%", "!", "°", ",")
        val functions = listOf("sin", "ln", "log", "cos")
        for (seed in 1..6) {
            val generator = SplitMix64(seed.toULong() * 1_000_003UL)
            val editor = MathEditor()
            for (step in 0 until 1500) {
                val key = (generator.next() % 17UL).toInt()
                when (key) {
                    0, 1, 2, 3, 4 -> editor.insert(symbols[(generator.next() % symbols.size.toULong()).toInt()])
                    5 -> editor.insertFraction()
                    6 -> editor.insertPower()
                    7 -> editor.insertRadical(withIndex = (generator.next() % 2UL) == 0UL)
                    8 -> editor.insert("(")
                    9 -> editor.insert(")")
                    10 -> editor.insertFunction(functions[(generator.next() % 4UL).toInt()])
                    11 -> editor.insertAbsolute()
                    12 -> editor.moveLeft()
                    13 -> editor.moveRight()
                    14, 15 -> editor.backspace()
                    else -> {
                        if (generator.next() % 6UL == 0UL) editor.newLine()
                        if (generator.next() % 60UL == 0UL) editor.clear()
                    }
                }
                assertTrue(editor.isValid, "invalid cursor after seed=$seed step=$step key=$key: ${editor.cursor}")
                if (step % 25 == 0) {
                    try {
                        Parser.parse(editor.text)
                    } catch (_: ParseException) {
                        // Clean parse rejection is fine.
                    }
                    val right = editor.positionsGoingRight()
                    val left = editor.positionsGoingLeft()
                    assertEquals(left.reversed(), right, "walking right and left disagree at seed=$seed step=$step")
                    assertEquals(right.size, right.toSet().size, "a position was visited twice at seed=$seed step=$step")
                }
            }
        }
    }

    @Test
    fun calculusOperators() {
        val integral = MathEditor()
        integral.insertCalculus(CalculusKind.Integral)
        integral.type("x")
        integral.insertPower()
        integral.type("2")
        assertTrue(integral.isValid)
        assertEquals("int(x^(2),x)", integral.text)

        val derivative = MathEditor()
        derivative.insertCalculus(CalculusKind.Derivative)
        derivative.type("sin")
        assertEquals("diff(s*i*n,x)", derivative.text)

        val limit = MathEditor()
        limit.insertCalculus(CalculusKind.Limit)
        limit.type("x")
        assertEquals("lim(x,x,)", limit.text)

        val sum = MathEditor()
        sum.insertCalculus(CalculusKind.Sum)
        sum.type("k")
        assertEquals("sum(k,k,1,∞)", sum.text)

        val definite = MathEditor()
        definite.insertCalculus(CalculusKind.Integral)
        definite.type("x")
        definite.insertPower()
        definite.type("2")
        repeat(4) { definite.moveRight() }
        definite.type("0")
        definite.moveRight()
        definite.type("3")
        assertTrue(definite.isValid)
        assertEquals("int(x^(2),x,0,3)", definite.text)
        assertEquals("9", evaluate(definite))

        val limVal = MathEditor()
        limVal.insertCalculus(CalculusKind.Limit)
        limVal.type("x")
        limVal.insertPower()
        limVal.type("2")
        repeat(4) { limVal.moveRight() }
        limVal.type("3")
        assertEquals("9", evaluate(limVal))

        val sumVal = MathEditor()
        sumVal.insertCalculus(CalculusKind.Sum)
        sumVal.type("k")
        repeat(6) { sumVal.moveRight() }
        sumVal.backspace()
        sumVal.type("100")
        assertEquals("sum(k,k,1,100)", sumVal.text)
        assertEquals("5050", evaluate(sumVal))

        val derivVal = MathEditor()
        derivVal.insertCalculus(CalculusKind.Derivative)
        derivVal.type("x")
        derivVal.insertPower()
        derivVal.type("3")
        assertEquals("3x^2", evaluate(derivVal))

        val editor = MathEditor()
        editor.type("2")
        editor.insertCalculus(CalculusKind.Integral)
        assertEquals("2int(,x)", editor.text)
        editor.backspace()
        assertEquals(listOf(listOf(MathNode.Symbol("2"))), editor.lines)
        assertTrue(editor.isValid)

        val walk = MathEditor()
        walk.insertCalculus(CalculusKind.Sum)
        walk.type("k")
        repeat(12) {
            walk.moveRight()
            assertTrue(walk.isValid)
        }
        repeat(12) {
            walk.moveLeft()
            assertTrue(walk.isValid)
        }
    }

    @Test
    fun logarithmAndOneSidedLimits() {
        val editor = MathEditor()
        editor.insertLogarithm()
        assertTrue(editor.isValid)
        assertEquals("log(,)", editor.text)
        editor.type("2")
        editor.moveRight()
        editor.type("8")
        assertTrue(editor.isValid)
        assertEquals("log(8,2)", editor.text)
        assertEquals("3", evaluate(editor))
        assertEquals(
            listOf(listOf(MathNode.Logarithm(listOf(MathNode.Symbol("2")), listOf(MathNode.Symbol("8"))))),
            editor.lines,
        )

        val closing = MathEditor()
        closing.insertLogarithm()
        closing.type("1")
        closing.insert(")")
        assertEquals(1, closing.cursor.path.size)
        assertEquals(0, closing.cursor.path[0].slot)
        closing.moveRight()
        closing.type("5")
        closing.insert(")")
        assertTrue(closing.cursor.path.isEmpty())
        closing.type("+1")
        assertEquals("log(5,1)+1", closing.text)
        assertTrue(closing.isValid)

        val walk = MathEditor()
        walk.insertLogarithm()
        walk.type("2")
        walk.moveRight()
        walk.type("9")
        repeat(6) {
            walk.backspace()
            assertTrue(walk.isValid)
        }
        assertTrue(walk.isEmpty)

        val fracLog = MathEditor()
        fracLog.insertLogarithm()
        fracLog.type("2")
        fracLog.moveRight()
        fracLog.type("8")
        fracLog.insert(")")
        fracLog.insertFraction()
        fracLog.type("3")
        assertEquals("((log(8,2))/(3))", fracLog.text)
        assertEquals("1", evaluate(fracLog))

        fun limit(body: String, point: String, side: String): MathEditor {
            val e = MathEditor()
            e.insertCalculus(CalculusKind.Limit)
            e.type(body)
            repeat(3) { e.moveRight() }
            e.type(point)
            if (side.isNotEmpty()) e.insert(side)
            return e
        }
        val above = limit("1/x", "0", "⁺")
        assertTrue(above.isValid)
        assertEquals("lim(1/x,x,0,1)", above.text)
        assertEquals("∞", evaluate(above))
        val below = limit("1/x", "0", "⁻")
        assertEquals("lim(1/x,x,0,-1)", below.text)
        assertEquals("-∞", evaluate(below))
        assertEquals("lim(x,x,3)", limit("x", "3", "").text)
        assertEquals("lim(x,x,,1)", limit("x", "", "⁺").text)
        assertThrows(CalculatorException::class.java) { Calculator().evaluate("lim(x,x,,1)") }
    }

    @Test
    fun cursorPlacementFactorialAndLoneBrackets() {
        val editor = MathEditor()
        editor.type("12+3")
        assertTrue(editor.moveCursor(MathCursor(line = 0, path = emptyList(), offset = 1)))
        editor.type("9")
        assertEquals("192+3", editor.text)
        assertTrue(editor.isValid)

        val before = editor.copy()
        assertFalse(editor.moveCursor(MathCursor(line = 0, path = emptyList(), offset = 99)))
        assertFalse(editor.moveCursor(MathCursor(line = 3, path = emptyList(), offset = 0)))
        assertFalse(editor.moveCursor(MathCursor(line = 0, path = listOf(MathCursor.Step(1, 0)), offset = 0)))
        assertEquals(before, editor)

        val frac = MathEditor()
        frac.type("1")
        frac.insertFraction()
        frac.type("2")
        frac.moveRight()
        frac.type("+3")
        assertEquals("((1)/(2))+3", frac.text)
        assertTrue(frac.moveCursor(MathCursor(line = 0, path = listOf(MathCursor.Step(0, 0)), offset = 0)))
        frac.type("5")
        assertEquals("((51)/(2))+3", frac.text)
        assertTrue(frac.moveCursor(MathCursor(line = 0, path = listOf(MathCursor.Step(0, 1)), offset = 1)))
        frac.type("0")
        assertEquals("((51)/(20))+3", frac.text)
        assertTrue(frac.isValid)

        val factEq = MathEditor()
        factEq.type("5!=120")
        assertEquals("5! =120", factEq.text)
        assertEquals(Solved.Truth(true), Calculator().solve(factEq.text))
        val factWrong = MathEditor()
        factWrong.type("5!=121")
        assertEquals(Solved.Truth(false), Calculator().solve(factWrong.text))
        val neq = MathEditor()
        neq.type("5≠121")
        assertEquals(Solved.Truth(true), Calculator().solve(neq.text))

        val typed = MathEditor()
        typed.insert("(")
        assertEquals("()", typed.text)

        val literal = MathEditor()
        literal.insertLiteral("(")
        assertEquals("(", literal.text)
        literal.type("1+2")
        literal.insertLiteral(")")
        literal.type("*3")
        assertEquals("(1+2)*3", literal.text)
        assertEquals("9", Calculator().evaluate(literal.text).exact.toString())

        val around = MathEditor()
        around.type("1+2")
        repeat(3) { around.moveLeft() }
        around.insertLiteral("(")
        repeat(3) { around.moveRight() }
        around.insertLiteral(")")
        around.type("*3")
        assertEquals("(1+2)*3", around.text)

        val open = MathEditor()
        open.insertLiteral("(")
        open.type("1+2")
        assertThrows(CalculatorException::class.java) { Calculator().evaluate(open.text) }

        val deleting = MathEditor()
        deleting.insertLiteral("(")
        deleting.type("5")
        deleting.backspace()
        deleting.backspace()
        assertTrue(deleting.text.isEmpty())
    }
}
