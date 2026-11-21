package dev.kosuke.mantissa.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Port of iOS `MoreFunctionTests.swift` (derived functions, turns, trigonometric simplification/reduction, combined fractions, denesting). */
class MoreFunctionTests {
    private fun exact(text: String, unit: AngleUnit = AngleUnit.Radians): String =
        Calculator(CalculatorSettings(angleUnit = unit)).evaluate(text).exact.toString()

    private fun canonical(text: String): Expr {
        val statement = Parser.parse(text) as Statement.Expression
        return Builder(angleUnit = AngleUnit.Radians).build(statement.syntax)
    }

    private fun plain(input: String): String =
        Calculator().evaluate(input).exact.plainText

    @Test
    fun moduloExtremesSignAndComplexParts() {
        val modCases = listOf(
            "mod(17,5)" to "2", "mod(-7,3)" to "2", "mod(7,-3)" to "-2", "mod(5.5,2)" to "3/2", "mod(10,5)" to "0",
            "mod(0,4)" to "0", "mod(-1,5)" to "4", "mod(1/2,1/3)" to "1/6", "mod(2π,π)" to "0", "mod(2^100,7)" to "2",
        )
        for ((input, expected) in modCases) {
            assertEquals(expected, exact(input), input)
        }
        assertEquals(
            "0.1415926536",
            Calculator().evaluate("mod(π,1)").approximation?.roundedToSignificantDigits(10)?.toString(),
        )

        val extremeCases = listOf(
            "max(1,2)" to "2", "min(1,2)" to "1", "max(3,1,2)" to "3", "min(-1,-5,0)" to "-5", "max(√2,3/2)" to "3/2",
            "min(√2,3/2)" to "√2", "max(π,3)" to "π", "min(1/3,0.3)" to "3/10", "max(2,2)" to "2", "max(-1,-2)" to "-1",
            "min(e,2.7)" to "27/10", "max(√3,√2,1)" to "√3",
        )
        for ((input, expected) in extremeCases) {
            assertEquals(expected, exact(input), input)
        }

        val signCases = listOf(
            "sign(-5)" to "-1", "sign(0)" to "0", "sign(7/2)" to "1", "sign(√2-1)" to "1", "sign(1-√2)" to "-1",
            "sign(-π)" to "-1", "sign(x)" to "x/abs(x)", "sign(3+4i)" to "(3 + 4i)/5",
        )
        for ((input, expected) in signCases) {
            assertEquals(expected, exact(input), input)
        }

        val atan2Cases = listOf(
            "atan(1,1)" to "π/4", "atan(1,-1)" to "3π/4", "atan(-1,-1)" to "-3π/4", "atan(-1,1)" to "-π/4",
            "atan(0,-1)" to "π", "atan(0,5)" to "0", "atan(1,0)" to "π/2", "atan(-1,0)" to "-π/2", "atan(√3,1)" to "π/3",
            "atan(1,-√3)" to "5π/6",
        )
        for ((input, expected) in atan2Cases) {
            assertEquals(expected, exact(input), input)
        }
        assertEquals("135", exact("atan(1,-1)", AngleUnit.Degrees))
        assertEquals("-135", exact("atan(-1,-1)", AngleUnit.Degrees))

        val complexCases = listOf(
            "re(2+3i)" to "2", "im(2+3i)" to "3", "conj(2+3i)" to "2 - 3i", "conj(i)" to "-i", "re(5)" to "5", "im(5)" to "0",
            "arg(1+i)" to "π/4", "arg(-1)" to "π", "arg(i)" to "π/2", "arg(-i)" to "-π/2", "arg(1)" to "0",
            "arg(-1-i)" to "-3π/4", "arg(√3+i)" to "π/6", "re(x+yi)" to "x", "im(x+yi)" to "y", "conj(1-2i)" to "1 + 2i",
            "re((1+i)^2)" to "0", "im((1+i)^2)" to "2", "conj(2)" to "2",
        )
        for ((input, expected) in complexCases) {
            assertEquals(expected, exact(input), input)
        }
        assertEquals("45", exact("arg(1+i)", AngleUnit.Degrees))
        assertEquals("180", exact("arg(-1)", AngleUnit.Degrees))
    }

    @Test
    fun inverseAndHyperbolicReciprocalsAndTurns() {
        val invCases = listOf(
            "acot(1)" to "π/4", "acot(-1)" to "3π/4", "acot(0)" to "π/2", "acot(√3)" to "π/6", "asec(2)" to "π/3",
            "asec(1)" to "0", "asec(-2)" to "2π/3", "acsc(2)" to "π/6", "acsc(-1)" to "-π/2", "acsc(√2)" to "π/4",
            "coth(x)" to "cosh(x)/sinh(x)", "sech(x)" to "1/cosh(x)", "csch(x)" to "1/sinh(x)", "sech(0)" to "1",
            "acoth(2)" to "atanh(1/2)", "asech(1)" to "0", "acsch(1)" to "asinh(1)", "acsch(-1)" to "-asinh(1)",
        )
        for ((input, expected) in invCases) {
            assertEquals(expected, exact(input), input)
        }

        val shiftCases = listOf(
            "sin(x+π)" to "-sin(x)", "sin(x+π/2)" to "cos(x)", "cos(x+π/2)" to "-sin(x)", "cos(x+π)" to "-cos(x)",
            "sin(x+3π/2)" to "-cos(x)", "cos(x+3π/2)" to "sin(x)", "sin(π-x)" to "sin(x)", "cos(π-x)" to "-cos(x)",
            "sin(π/2-x)" to "cos(x)", "cos(π/2-x)" to "sin(x)", "sin(x+2π)" to "sin(x)", "cos(x-2π)" to "cos(x)",
            "sin(x+7π/3)" to "sin(x + π/3)", "sin(x-7π/3)" to "sin(x - π/3)", "sin(x+5π/3)" to "sin(x - π/3)",
            "tan(x+π)" to "tan(x)", "tan(x+3π/4)" to "tan(x - π/4)", "sin(2x+π)" to "-sin(2x)",
            "sin(-x-π/2)" to "-cos(x)", "sin(x+π/3)" to "sin(x + π/3)", "sin(x+π/4)" to "sin(x + π/4)",
            "sin(x+11π/2)" to "-cos(x)", "cos(x-π/2)" to "sin(x)",
            "tan(x+π/2)" to "-cos(x)/sin(x)", "tan(x-π/2)" to "-cos(x)/sin(x)",
        )
        for ((input, expected) in shiftCases) {
            assertEquals(expected, exact(input), input)
        }

        assertEquals("abs(x)", exact("sqrt(x^2)"))
        assertEquals("x^2", exact("(x^4)^(1/2)"))
        assertEquals("abs(x)^3", exact("(x^2)^(3/2)"))
        assertEquals("abs(x)^(2/3)", exact("(x^2)^(1/3)"))
        assertEquals("abs(x - 1)", exact("sqrt((x-1)^2)"))
        assertEquals("x^2", exact("abs(x)^2"))
        assertEquals("x^4", exact("abs(x)^4"))
        assertEquals("abs(x)^3", exact("abs(x)^3"))
        assertEquals("1/x^2", exact("abs(x)^(-2)"))
        assertEquals("√(x^3)", exact("sqrt(x^3)"))
        assertEquals("e", exact("sqrt(e^2)"))
    }

    @Test
    fun trigonometricSimplification() {
        val cases = listOf(
            "sin(x)^2+cos(x)^2" to "1", "2sin(x)^2+2cos(x)^2" to "2", "1-sin(x)^2" to "cos(x)^2", "1-cos(x)^2" to "sin(x)^2",
            "cos(x)^2-sin(x)^2" to "cos(2x)", "sin(x)^2-cos(x)^2" to "-cos(2x)", "1-2sin(x)^2" to "cos(2x)",
            "2cos(x)^2-1" to "cos(2x)", "2sin(x)cos(x)" to "sin(2x)", "4sin(x)cos(x)" to "2sin(2x)",
            "x*sin(x)^2+x*cos(x)^2" to "x", "sin(2x)^2+cos(2x)^2" to "1", "sin(x)^2+cos(x)^2+x" to "x + 1",
            "e^(sin(x)^2+cos(x)^2)" to "e", "3-3cos(x)^2" to "3sin(x)^2", "sin(x+1)^2+cos(x+1)^2" to "1",
            "(sin(x)^2+cos(x)^2)^3+x" to "x + 1", "3sin(x)^2+2cos(x)^2" to "sin(x)^2 + 2", "tan(x)^2+1" to "1/cos(x)^2",
        )
        for ((input, expected) in cases) {
            assertEquals(expected, exact(input), input)
        }

        val unchangedInputs = listOf(
            "sin(x)^2+cos(y)^2", "sin(x)cos(y)", "sin(x)^2", "3sin(x)cos(x)", "sin(x)^2+x*cos(x)^2", "(sin(x)+cos(x))^2",
        )
        for (input in unchangedInputs) {
            val value = Calculator().evaluate(input).exact
            assertEquals(canonical(input), value, input)
            assertNull(value.trigonometricallySimplified(), input)
        }

        val random = SplitMix64(1729uL)
        fun <T> pick(items: List<T>): T = items[random.next().mod(items.size.toULong()).toInt()]
        val angles = listOf("x", "2x", "x+1", "3x-2")
        val rests = listOf("1", "x", "y", "x*y", "e^x")
        val coefficients = listOf("1", "2", "-1", "-2", "3", "1/2", "4")
        var changed = 0
        repeat(120) {
            val terms = ArrayList<String>()
            val count = random.next().mod(4uL).toInt() + 2
            repeat(count) {
                val angle = pick(angles)
                val rest = pick(rests)
                val coefficient = pick(coefficients)
                when (random.next().mod(5uL).toInt()) {
                    0 -> terms.add("($coefficient)*($rest)*sin($angle)^2")
                    1, 2 -> terms.add("($coefficient)*($rest)*cos($angle)^2")
                    3 -> terms.add("($coefficient)*($rest)*sin($angle)*cos($angle)")
                    else -> terms.add("($coefficient)*($rest)")
                }
            }
            val text = terms.joinToString("+")
            val typed = canonical(text)
            val answer = Calculator().evaluate(text).exact
            assertTrue(answer.nodeCount <= typed.nodeCount, text)
            if (answer != typed) changed += 1
            for ((x, y) in listOf(Rational(13, 10) to Rational(3, 7), Rational(-7, 10) to Rational(5, 3))) {
                val values = mapOf("x" to BigDecimal.fromRational(x, 40), "y" to BigDecimal.fromRational(y, 40))
                val a = typed.approximation(precision = 40, values = values)
                val b = answer.approximation(precision = 40, values = values)
                val scale = if (a.magnitude > BigDecimal(1)) a.magnitude else BigDecimal(1)
                assertTrue((a - b).magnitude <= BigDecimal(BigInt.ONE, -30) * scale, text)
            }
        }
        assertTrue(changed > 8, "Only $changed sums were simplified")
    }

    @Test
    fun primePowerLogarithmsCombinedFractionsDenestingAndTrigReduction() {
        val logCases = listOf(
            "ln(8)" to "3ln(2)", "ln(9)" to "2ln(3)", "ln(1/8)" to "-3ln(2)", "ln(1/2)" to "-ln(2)", "ln(2)" to "ln(2)",
            "ln(6)" to "ln(6)", "ln(12)" to "ln(12)", "ln(4/9)" to "ln(4/9)", "ln(4)+ln(2)" to "3ln(2)",
            "ln(81)-ln(9)" to "2ln(3)", "ln(1)" to "0", "ln(125)" to "3ln(5)", "ln(2^10)" to "10ln(2)",
        )
        for ((input, expected) in logCases) {
            assertEquals(expected, exact(input), input)
        }

        fun combined(text: String): Expr? {
            for (form in Calculator().evaluate(text).otherForms) {
                if (form is ExpressionForm.Combined) return form.expr
                if (form is ExpressionForm.Factored && form.factorization.combinesFractions) {
                    return form.factorization.expression
                }
            }
            return null
        }

        val combinedCases = listOf(
            "1/x+1/y" to "(x + y)/(xy)",
            "a/b+c/d" to "(ad + bc)/(bd)",
            "1/x-1/y" to "(y - x)/(xy)",
            "x/y+y/x" to "(x^2 + y^2)/(xy)",
            "1/(x+y)+1/(x-y)" to "2x/((x + y)(x - y))",
        )
        for ((input, expected) in combinedCases) {
            val form = combined(input)
            assertNotNull(form, "$input has no combined form")
            assertEquals(expected.replace(" ", ""), form!!.toString().replace(" ", ""), input)
        }
        assertNull(combined("1/x"))
        assertNull(combined("x+y"))
        assertNotNull(combined("1/x+1/(x+1)"))

        val denestCases = listOf(
            "sqrt(3+2*sqrt(2))" to "1 + √2",
            "sqrt(7+4*sqrt(3))" to "2 + √3",
            "sqrt(5-2*sqrt(6))" to "√3 − √2",
            "sqrt(5+2*sqrt(6))" to "√2 + √3",
            "sqrt(6+2*sqrt(5))" to "1 + √5",
            "sqrt(4+2*sqrt(3))" to "1 + √3",
            "sqrt(9-4*sqrt(5))" to "−2 + √5",
        )
        for ((input, expected) in denestCases) {
            assertEquals(expected, plain(input), input)
        }
        assertEquals("√(1 + √2)", plain("sqrt(1+sqrt(2))"))
        assertEquals("√(1 + √3)·√2", plain("sqrt(2+sqrt(3)*2)"))
        assertEquals("√(5 + 3√2)", plain("sqrt(5+3*sqrt(2))"))

        val reductionCases = listOf(
            "tan(x)*cos(x)" to "sin(x)",
            "1/cos(x)^2-tan(x)^2" to "1",
            "(1+tan(x)^2)*cos(x)^2" to "1",
            "sin(x)^3+sin(x)*cos(x)^2" to "sin(x)",
            "(sin(x)^2)/(1-cos(x))" to "cos(x) + 1",
            "cos(x)^2*tan(x)^2" to "sin(x)^2",
            "tan(x)*cos(x)^2/sin(x)" to "cos(x)",
            "sin(x)^4-cos(x)^4" to "−cos(2x)",
            "(sin(x)+cos(x))^2-1" to "sin(2x)",
            "sec(x)^2-tan(x)^2" to "1",
            "csc(x)^2-cot(x)^2" to "1",
            "1-sin(x)^2-cos(x)^2" to "0",
            "tan(2x)*cos(2x)" to "sin(2x)",
            "tan(x)^2+1" to "1/(cos(x)^2)",
        )
        for ((input, expected) in reductionCases) {
            assertEquals(expected, plain(input), input)
        }

        val expandedForms = Calculator().evaluate("(sin(x)+cos(x))^2").otherForms.mapNotNull {
            (it as? ExpressionForm.Expanded)?.expr?.plainText
        }
        assertEquals(listOf("sin(2x) + 1"), expandedForms)
        assertNull(Calculator().evaluate("ln(x)*tan(x)*cos(x)").exact.trigonometricallyReduced())
    }
}
