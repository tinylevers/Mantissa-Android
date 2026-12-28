package dev.kosuke.mantissa.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Port of iOS `CalculusTests.swift` (DerivativeTests, IntegralTests, LimitsAndSumsTests, GaussianAndSecantTests, QuadraticRadicalIntegralTests). */
class CalculusTests {
    private fun exact(text: String): String =
        Calculator().evaluate(text).exact.toString()

    private fun eval(text: String): Evaluation =
        Calculator().evaluate(text)

    @Test
    fun derivativesAndHigherOrder() {
        val cases = listOf(
            "diff(x^2)" to "2x",
            "diff(x^3+2x)" to "3x^2 + 2",
            "diff(5)" to "0",
            "diff(sin(x))" to "cos(x)",
            "diff(cos(x))" to "-sin(x)",
            "diff(e^x)" to "e^x",
            "diff(ln(x))" to "1/x",
            "diff(1/x)" to "-1/x^2",
            "diff(√x)" to "1/(2√x)",
            "diff((x^2+1)^3)" to "6x(x^2 + 1)^2",
            "diff(x^x)" to "x^x(ln(x) + 1)",
            "diff(tan(x))" to "1/cos(x)^2",
            "diff(atan(x))" to "1/(x^2 + 1)",
            "diff(asin(x))" to "1/√(1 - x^2)",
            "diff(sin(2x))" to "2cos(2x)",
            "diff(e^(x^2))" to "2xe^(x^2)",
            "diff(2^x)" to "2^x ln(2)",
            "diff(x*e^x)" to "xe^x + e^x",
            "diff(ln(x^2+1))" to "2x/(x^2 + 1)",
            "diff(x^(1/3))" to "1/(3x^(2/3))",
            "diff(log(x,2))" to "1/(x ln(2))",
            "diff(sinh(x))" to "cosh(x)",
            "diff(cosh(2x))" to "2sinh(2x)",
            "diff(x/(x+1))" to "1/(x + 1)^2",
            "diff(sin(x)/x)" to "(x cos(x) - sin(x))/x^2",
            "diff(a*x^2,x)" to "2ax",
            "diff(a*x^2,a)" to "x^2",
            "diff(√(1-x^2))" to "-x/√(1 - x^2)",
            "diff(abs(x))" to "x/abs(x)",
        )
        for ((input, expected) in cases) {
            assertEquals(expected, exact(input), input)
        }

        assertEquals("2", exact("diff(x^2,x,2)"))
        assertEquals("12x^2", exact("diff(x^4,x,2)"))
        assertEquals("sin(x)", exact("diff(sin(x),x,4)"))
        assertEquals("3y^2", exact("diff(y^3)"))
        assertEquals("y", exact("diff(x*y)"))
        assertEquals("0", exact("diff(7,x)"))
    }

    @Test
    fun derivativesAgreeWithNumericalDifferentiation() {
        val generator = SyntaxGenerator(seed = 777uL).apply {
            includesUnknown = true
        }
        val builder = Builder(angleUnit = AngleUnit.Radians)
        var checked = 0
        repeat(400) {
            val syntax = generator.make(depth = 3)
            val expression = try {
                builder.build(syntax)
            } catch (_: MathException) {
                return@repeat
            }
            if (!expression.contains("x")) return@repeat
            val slope = try {
                expression.derivative("x")
            } catch (_: MathException) {
                return@repeat
            }
            for (point in listOf("0.7", "1.3", "-0.4", "2.1")) {
                val x = requireDecimal(point)
                val h = BigDecimal(BigInt.ONE, -20)
                val above = try {
                    expression.approximation(precision = 60, values = mapOf("x" to x + h))
                } catch (_: MathException) {
                    continue
                }
                val below = try {
                    expression.approximation(precision = 60, values = mapOf("x" to x - h))
                } catch (_: MathException) {
                    continue
                }
                val measured = try {
                    (above - below).dividedBy(h.doubled, 40)
                } catch (_: MathException) {
                    continue
                }
                val computed = try {
                    slope.approximation(precision = 40, values = mapOf("x" to x))
                } catch (_: MathException) {
                    continue
                }
                val scale = maxOf(BigDecimal(1), computed.magnitude, measured.magnitude)
                assertTrue(
                    (computed - measured).magnitude <= scale * BigDecimal(BigInt.ONE, -25),
                    "d/dx $expression at $point",
                )
                checked += 1
            }
        }
        assertTrue(checked > 200, "Only $checked numerical derivative comparisons")
    }

    @Test
    fun basicAndTechniqueIntegralsAndRoundTrip() {
        val basicCases = listOf(
            "int(x^2)" to "x^3/3",
            "int(x^3-2x+1)" to "x^4/4 - x^2 + x",
            "int(1/x)" to "ln(abs(x))",
            "int(1/x^2)" to "-1/x",
            "int(√x)" to "2x^(3/2)/3",
            "int(e^x)" to "e^x",
            "int(e^(2x))" to "e^(2x)/2",
            "int(2^x)" to "2^x/ln(2)",
            "int(sin(x))" to "-cos(x)",
            "int(cos(x))" to "sin(x)",
            "int(sin(2x))" to "-cos(2x)/2",
            "int(tan(x))" to "-ln(abs(cos(x)))",
            "int(ln(x))" to "x ln(x) - x",
            "int(atan(x))" to "x atan(x) - ln(x^2 + 1)/2",
            "int(asin(x))" to "√(1 - x^2) + x asin(x)",
            "int((x+1)^5)" to "(x + 1)^6/6",
            "int(1/(2x+1))" to "ln(abs(2x + 1))/2",
            "int(sin(3x+1))" to "-cos(3x + 1)/3",
            "int(e^(-x))" to "-e^(-x)",
            "int(5)" to "5x",
            "int(a*x)" to "ax^2/2",
        )
        for ((input, expected) in basicCases) {
            assertEquals(expected, exact(input), input)
        }

        val techniqueCases = listOf(
            "int(x*e^x)" to "xe^x - e^x",
            "int(x*sin(x))" to "sin(x) - x cos(x)",
            "int(x^2*sin(x))" to "-x^2cos(x) + 2x sin(x) + 2cos(x)",
            "int(x*ln(x))" to "x^2ln(x)/2 - x^2/4",
            "int(e^x*sin(x))" to "e^x(sin(x) - cos(x))/2",
            "int(2x*e^(x^2))" to "e^(x^2)",
            "int(ln(x)/x)" to "ln(x)^2/2",
            "int(x/(x^2+1))" to "ln(x^2 + 1)/2",
            "int(1/(x^2+1))" to "atan(x)",
            "int(1/(x^2+4))" to "atan(x/2)/2",
            "int(1/(x^2-1))" to "ln(abs(x - 1))/2 - ln(abs(x + 1))/2",
            "int(1/(x*(x+1)))" to "ln(abs(x)) - ln(abs(x + 1))",
            "int((x+1)/(x^2+x-2))" to "ln(abs(x + 2))/3 + 2ln(abs(x - 1))/3",
            "int((2x+1)/(x^2+x+1))" to "ln(x^2 + x + 1)",
            "int(x^3/(x^2+1))" to "x^2/2 - ln(x^2 + 1)/2",
            "int(sin(x)^2)" to "x/2 - sin(2x)/4",
            "int(cos(x)^2)" to "x/2 + sin(2x)/4",
            "int(sin(x)^3)" to "cos(3x)/12 - 3cos(x)/4",
            "int(tan(x)^2)" to "tan(x) - x",
            "int(1/(1+e^x))" to "x - ln(e^x + 1)",
            "int(ln(x)^2)" to "-2x ln(x) + 2x + x ln(x)^2",
            "int(1/√(1-x^2))" to "asin(x)",
            "int(x/√(x^2+1))" to "√(x^2 + 1)",
        )
        for ((input, expected) in techniqueCases) {
            assertEquals(expected, exact(input), input)
        }

        val integrands = listOf(
            "x^4-3x^2+7", "1/x^3", "x^(2/3)", "e^(3x+1)", "3^x", "cos(4x)", "tan(2x)", "x*cos(x)", "x^3*e^(2x)",
            "e^(2x)*cos(3x)", "x^2*atan(x)", "1/(x^2+2x+5)", "(3x+2)/(x^2-4)", "1/(x^3+x)", "(x^2+3)/(x^3-x)",
            "x^2/(x^2+1)", "sin(x)^4", "sin(x)^2*cos(x)", "sin(x)*cos(x)^3", "cos(2x)*sin(3x)", "e^x/(1+e^x)",
            "cos(x)/(1+sin(x)^2)", "x*√(1-x^2)", "(2x+1)^(1/3)", "√(x+1)/x", "1/(x*(x+1)^2)", "ln(3x+2)", "x*ln(x+1)",
            "sinh(2x)*cosh(2x)", "2^x*3^x", "x^2*e^(-x)",
        )
        for (text in integrands) {
            val integrand = Calculator().evaluate(text).exact
            val antiderivative = integrand.antiderivative("x")
            assertNotNull(antiderivative, "No antiderivative found for $text")
            val slope = antiderivative!!.derivative("x")
            var compared = 0
            for (point in listOf("0.21", "1.37", "2.55", "-0.66", "3.4")) {
                val x = requireDecimal(point)
                val wanted = try {
                    integrand.approximation(precision = 40, values = mapOf("x" to x))
                } catch (_: MathException) {
                    continue
                }
                val got = try {
                    slope.approximation(precision = 40, values = mapOf("x" to x))
                } catch (_: MathException) {
                    continue
                }
                val scale = maxOf(BigDecimal(1), wanted.magnitude)
                assertTrue((wanted - got).magnitude <= scale * BigDecimal(BigInt.ONE, -25), "$text at $point")
                compared += 1
            }
            assertTrue(compared >= 2, "$text compared at too few points")
        }

        val ex1 = assertThrows(CalculatorException::class.java) { Calculator().evaluate("int(e^(x^2))") }
        assertEquals(CalculatorError.Math(MathError.Unsupported), ex1.error)
        val ex2 = assertThrows(CalculatorException::class.java) { Calculator().evaluate("int(sin(x)/x)") }
        assertEquals(CalculatorError.Math(MathError.Unsupported), ex2.error)
    }

    @Test
    fun definiteIntegralsLimitsAndSums() {
        val definiteCases = listOf(
            "int(x^2,x,0,1)" to "1/3",
            "int(sin(x),x,0,π)" to "2",
            "int(1/x,x,1,e)" to "1",
            "int(e^x,x,0,1)" to "-1 + e",
            "int(1/(1+x^2),x,0,1)" to "π/4",
            "int(x*e^x,x,0,1)" to "1",
            "int(1/√x,x,0,1)" to "2",
            "int(1/x^2,x,1,∞)" to "1",
            "int(e^(-x),x,0,∞)" to "1",
            "int(1/(1+x^2),x,-∞,∞)" to "π",
            "int(ln(x),x,0,1)" to "-1",
            "int(x^2,x,1,3)" to "26/3",
            "int(cos(x)^2,x,0,2π)" to "π",
            "int(abs(x),x,-1,1)" to "1",
            "int(x,x,a,b)" to "b^2/2 - a^2/2",
            "int(x*e^(-x^2),x,0,∞)" to "1/2",
            "int(1/(x^2+1),x,0,∞)" to "π/2",
        )
        for ((input, expected) in definiteCases) {
            assertEquals(expected, exact(input), input)
        }

        for (text in listOf("int(1/x,x,1,∞)", "int(1/x,x,-1,1)", "int(1/x^2,x,-1,1)", "int(x,x,0,∞)")) {
            val ex = assertThrows(CalculatorException::class.java) { Calculator().evaluate(text) }
            assertEquals(CalculatorError.Math(MathError.Undefined), ex.error, text)
        }

        val limitCases = listOf(
            "lim(sin(x)/x,x,0)" to "1",
            "lim((1-cos(x))/x^2,x,0)" to "1/2",
            "lim((e^x-1)/x,x,0)" to "1",
            "lim((x^2-1)/(x-1),x,1)" to "2",
            "lim(x*ln(x),x,0,1)" to "0",
            "lim(1/x,x,0,1)" to "∞",
            "lim(1/x,x,0,-1)" to "-∞",
            "lim(1/x^2,x,0)" to "∞",
            "lim((1+1/x)^x,x,∞)" to "e",
            "lim(x*sin(1/x),x,∞)" to "1",
            "lim((3x^2+1)/(x^2-5),x,∞)" to "3",
            "lim(e^x/x^2,x,∞)" to "∞",
            "lim(e^(-x),x,∞)" to "0",
            "lim(ln(x),x,∞)" to "∞",
            "lim(atan(x),x,∞)" to "π/2",
            "lim(√(x^2+x)-x,x,∞)" to "1/2",
            "lim(sin(x)/x,x,∞)" to "0",
            "lim(x^2,x,3)" to "9",
            "lim((1+x)^(1/x),x,0)" to "e",
            "lim(tan(x),x,π/2,-1)" to "∞",
            "lim(x^x,x,0,1)" to "1",
            "lim((x^3-8)/(x-2),x,2)" to "12",
            "lim(√x,x,0)" to "0",
            "lim((sin(x)-x)/x^3,x,0)" to "-1/6",
            "lim(x^2,x,-∞)" to "∞",
            "lim(x^3,x,-∞)" to "-∞",
            "lim(1/x,x,-∞)" to "0",
            "lim((2x+1)/(x-3),x,∞)" to "2",
            "lim(ln(x)/x,x,∞)" to "0",
            "lim(x*e^(-x),x,∞)" to "0",
            "lim((x^2-4)/(x^2-x-2),x,2)" to "4/3",
            "lim(2^x,x,-∞)" to "0",
            "lim(x^(1/x),x,∞)" to "1",
            "lim((1-1/x)^x,x,∞)" to "1/e",
            "lim(tan(x)/x,x,0)" to "1",
            "lim((√(1+x)-1)/x,x,0)" to "1/2",
            "lim(x^2*sin(1/x),x,0)" to "0",
        )
        for ((input, expected) in limitCases) {
            assertEquals(expected, exact(input), input)
        }

        for (text in listOf("lim(1/x,x,0)", "lim(sin(1/x),x,0)", "lim(abs(x)/x,x,0)", "lim(sin(x),x,∞)")) {
            val ex = assertThrows(CalculatorException::class.java) { Calculator().evaluate(text) }
            assertEquals(CalculatorError.Math(MathError.Undefined), ex.error, text)
        }

        val finiteSums = listOf(
            "sum(k,k,1,100)" to "5050",
            "sum(k,k,1,1000)" to "500500",
            "sum(k^3,k,1,10)" to "3025",
            "sum(2^k,k,0,10)" to "2047",
            "sum(k,k,1,n)" to "n^2/2 + n/2",
            "sum(k^2,k,1,n)" to "n^3/3 + n^2/2 + n/6",
            "sum(2k+1,k,0,n)" to "n^2 + 2n + 1",
            "sum(1/k,k,1,4)" to "25/12",
            "sum(k^2,k,1,10000)" to "333383335000",
            "sum(3,k,1,n)" to "3n",
            "sum(k,k,5,3)" to "0",
        )
        for ((input, expected) in finiteSums) {
            assertEquals(expected, exact(input), input)
        }

        val infiniteSums = listOf(
            "sum(1/2^k,k,0,∞)" to "2",
            "sum((1/2)^k,k,1,∞)" to "1",
            "sum(3*(2/3)^k,k,0,∞)" to "9",
            "sum(k*(1/2)^k,k,1,∞)" to "2",
            "sum(k^2*(1/3)^k,k,1,∞)" to "3/2",
            "sum(1/(k*(k+1)),k,1,∞)" to "1",
            "sum(1/(k^2-1),k,2,∞)" to "3/4",
            "sum(1/(k*(k+2)),k,1,∞)" to "3/4",
            "sum(1/k^2,k,1,∞)" to "π^2/6",
            "sum(1/k^4,k,1,∞)" to "π^4/90",
            "sum(1/k^2,k,2,∞)" to "-1 + π^2/6",
            "sum((-1)^k/k,k,1,∞)" to "-ln(2)",
            "sum((-1)^k/k^2,k,1,∞)" to "-π^2/12",
            "sum(1/k!,k,0,∞)" to "e",
            "sum(2^k/k!,k,0,∞)" to "e^2",
            "sum(1/k!,k,1,∞)" to "-1 + e",
        )
        for ((input, expected) in infiniteSums) {
            assertEquals(expected, exact(input), input)
        }

        for (text in listOf("sum(1/k,k,1,∞)", "sum(2^k,k,0,∞)", "sum(k,k,1,∞)", "sum((-1)^k,k,0,∞)")) {
            val ex = assertThrows(CalculatorException::class.java) { Calculator().evaluate(text) }
            assertEquals(CalculatorError.Math(MathError.Undefined), ex.error, text)
        }
    }

    @Test
    fun gaussianSecantAndQuadraticRadicalIntegrals() {
        val gaussianCases = listOf(
            "int(e^(-x^2),x,-∞,∞)" to "√π",
            "int(e^(-x^2),x,0,∞)" to "√π/2",
            "int(e^(-x^2),x,-∞,0)" to "√π/2",
            "int(e^(-2x^2),x,-∞,∞)" to "√π√2/2",
            "int(x^2*e^(-x^2),x,-∞,∞)" to "√π/2",
            "int(x^4*e^(-x^2),x,-∞,∞)" to "3√π/4",
            "int(x*e^(-x^2),x,-∞,∞)" to "0",
            "int(x*e^(-x^2),x,0,∞)" to "1/2",
            "int(3e^(-x^2),x,-∞,∞)" to "3√π",
            "int(e^(-x^2-1),x,-∞,∞)" to "√π/e",
            "int(x^2*e^(-x^2),x,0,∞)" to "√π/4",
            "int(e^(-x^2/2),x,-∞,∞)" to "√π√2",
        )
        for ((input, expected) in gaussianCases) {
            assertEquals(expected, eval(input).exact.toString(), input)
        }

        val shifted = eval("int(e^(-x^2+2x),x,-∞,∞)").approximation!!
        val reference = eval("e*sqrt(π)").approximation!!
        assertTrue((shifted - reference).magnitude < BigDecimal(BigInt.ONE, -40))
        val mean = eval("int(x*e^(-x^2+2x),x,-∞,∞)").approximation!!
        assertTrue((mean - reference).magnitude < BigDecimal(BigInt.ONE, -40))

        assertThrows(CalculatorException::class.java) { Calculator().evaluate("int(e^(x^2),x,-∞,∞)") }
        assertThrows(CalculatorException::class.java) { Calculator().evaluate("int(e^(-x^2),x,0,1)") }

        for (input in listOf("int(1/cos(x),x)", "int(1/sin(x),x)", "int(sec(x),x)", "int(csc(x),x)", "int(1/cos(2x),x)", "int(1/sin(3x+1),x)")) {
            val answer = eval(input)
            assertTrue(answer.isAntiderivative, input)
            val integrand = input.removePrefix("int(").removeSuffix(",x)")
            val derivative = eval("diff(${answer.exact},x)")
            for (point in listOf("0.3", "0.9", "-0.4")) {
                val values = mapOf("x" to requireDecimal(point))
                val a = derivative.exact.approximation(precision = 40, values = values)
                val b = eval(integrand).exact.approximation(precision = 40, values = values)
                assertTrue((a - b).magnitude < BigDecimal(BigInt.ONE, -25), "$input at $point")
            }
        }

        val secDefinite = eval("int(sec(x),x,0,π/4)").approximation!!
        val secExpected = eval("ln(1+sqrt(2))").approximation!!
        assertTrue((secDefinite - secExpected).magnitude < BigDecimal(BigInt.ONE, -40))

        val quadCases = listOf(
            "int(sqrt(x^2+1),x)" to "x√(x^2 + 1)/2 + asinh(x)/2",
            "int(x^2/sqrt(1-x^2),x)" to "asin(x)/2 − x√(1 − x^2)/2",
            "int(1/(x^2+1)^(3/2),x)" to "x/√(x^2 + 1)",
            "int(1/(x^2*sqrt(x^2+1)),x)" to "−√(x^2 + 1)/x",
            "int(x*sqrt(x^2+1),x)" to "√(x^2 + 1)·(x^2/3 + 1/3)",
            "int(1/sqrt(3-2x-x^2),x)" to "asin(x/2 + 1/2)",
            "int(sinh(x)^2,x)" to "sinh(2x)/4 − x/2",
            "int(cosh(x)^2,x)" to "x/2 + sinh(2x)/4",
            "int(acosh(x),x)" to "xacosh(x) − √(x^2 − 1)",
        )
        for ((input, expected) in quadCases) {
            assertEquals(expected, eval(input).exact.plainText, input)
        }

        val existsInputs = listOf(
            "int(sqrt(x^2-1),x)", "int(x*asin(x),x)", "int(x*acos(x),x)", "int(x*asinh(x),x)", "int(x^2*sqrt(1-x^2),x)",
            "int(sqrt(x^2+4x+5),x)", "int(sqrt(x^2-4x),x)", "int(x^3/sqrt(x^2+1),x)", "int(x^2/(x^2+1)^(3/2),x)",
            "int(1/(x*sqrt(x^2-1)),x)", "int(1/(x*sqrt(1-x^2)),x)", "int(1/(x*sqrt(x^2+x+1)),x)", "int(sqrt(x^2+1)/x,x)",
            "int(sqrt(4-x^2)/x^2,x)", "int(sqrt(4-x^2)/x,x)", "int((x+1)/(x*sqrt(x^2+1)),x)", "int(atanh(x),x)",
            "int(x*atanh(x),x)", "int(acot(x),x)",
        )
        for (input in existsInputs) {
            assertTrue(eval(input).isAntiderivative, input)
        }

        val quadDefinite = listOf(
            "int(sqrt(1-x^2),x,0,1)" to "π/4",
            "int(x^2*sqrt(1-x^2),x,0,1)" to "π/16",
            "int(sqrt(4-x^2),x,0,2)" to "π",
            "int(1/(x^2*sqrt(x^2-1)),x,1,2)" to "√3/2",
        )
        for ((input, expected) in quadDefinite) {
            assertEquals(expected, eval(input).exact.plainText, input)
        }
    }

    @Test
    fun adversarialEdgeCasesForSeriesLimitsAndPoles() {
        assertEquals("1/e^2", exact("sum((-1)^k*2^k/k!,k,0,∞)"))
        assertEquals("e^(-x)", exact("sum((-1)^k*x^k/k!,k,0,∞)"))
        assertEquals("e^6", exact("sum(2^k*3^k/k!,k,0,∞)"))

        val startNanos = System.nanoTime()
        assertThrows(CalculatorException::class.java) { Calculator().evaluate("lim((x-10^48)*x^20000000,x,∞)") }
        assertThrows(CalculatorException::class.java) { Calculator().evaluate("lim(floor(x),x,10^100000001)") }
        assertThrows(CalculatorException::class.java) { Calculator().evaluate("lim(floor(x),x,10^500000)") }

        val pole1 = assertThrows(CalculatorException::class.java) { Calculator().evaluate("int(1/((x-10^50)^2),x,0,10^51)") }
        assertEquals(CalculatorError.Math(MathError.Undefined), pole1.error)
        val pole2 = assertThrows(CalculatorException::class.java) { Calculator().evaluate("int(1/(x-10^50),x,0,10^51)") }
        assertEquals(CalculatorError.Math(MathError.Undefined), pole2.error)
        val pole3 = assertThrows(CalculatorException::class.java) { Calculator().evaluate("int(1/(x-10^100000001),x,0,10^100000002)") }
        // A pole this far out cannot be approached from its two sides, so there is no answer rather than a claim.
        assertEquals(CalculatorError.Math(MathError.Unsupported), pole3.error)

        // Removable singularities still evaluate cleanly.
        assertEquals("4", exact("int((x^2-1)/(x-1),x,0,2)"))

        val elapsedSeconds = (System.nanoTime() - startNanos) / 1_000_000_000.0
        assertTrue(elapsedSeconds < 5.0, "Adversarial edge cases took too long: ${elapsedSeconds}s")
    }
}
