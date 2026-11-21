package dev.kosuke.mantissa.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Port of iOS `MultivariateAlgebraTests.swift` and `FactoredFormTests` from `ExprTests.swift`. */
class MultivariateAlgebraTests {
    private fun factoredParserText(text: String): String? {
        val exact = Calculator().evaluate(text).exact
        return exact.factorization()?.parserText
    }

    private fun factoredText(text: String): String? {
        for (form in Calculator().evaluate(text).otherForms) {
            if (form is ExpressionForm.Factored) return form.factorization.plainText
        }
        return null
    }

    private fun polynomial(text: String, names: List<String>): MultiPolynomial {
        val expression = Calculator().evaluate(text).exact
        val result = MultiPolynomial(expression, PolynomialRing(names = names, budget = 1_000_000))
        assertNotNull(result, "Expected MultiPolynomial for $text")
        return result!!
    }

    @Test
    fun univariateFactoredPolynomialsAndFractions() {
        val polyCases = listOf(
            "x^2-5x+6" to "(x−2)(x−3)",
            "x^2-1" to "(x+1)(x−1)",
            "2x+2" to "2(x+1)",
            "x^3-x" to "x(x+1)(x−1)",
            "6x^2+x-2" to "(2x−1)(3x+2)",
            "-x^2+4" to "−(x+2)(x−2)",
            "4x^2-9" to "(2x+3)(2x−3)",
            "x^4-16" to "(x+2)(x−2)(x^(2)+4)",
            "x^3-3x^2+3x-1" to "(x−1)^(3)",
            "x^2+2x+1" to "(x+1)^(2)",
            "3x^2" to "3x^(2)",
            "x^2+x+1" to "x^(2)+x+1",
            "x^2/2-x/2" to "((x(x−1))/(2))",
        )
        for ((input, expected) in polyCases) {
            assertEquals(expected, factoredParserText(input), input)
        }

        val fractionCases = listOf(
            "(x^2-1)/(x-1)" to "x+1",
            "(x+1)/(x^2-1)" to "((1)/(x−1))",
            "x^2/(x^2+x)" to "((x)/(x+1))",
            "(x^2-4)/(x^2-x-2)" to "((x+2)/(x+1))",
            "1/(x^2-1)" to "((1)/((x+1)(x−1)))",
        )
        for ((input, expected) in fractionCases) {
            assertEquals(expected, factoredParserText(input), input)
        }
    }

    @Test
    fun factoredFormMultipliesBackAndOtherForms() {
        val inputs = listOf("x^2-5x+6", "6x^2+x-2", "x^3-x", "x^4-16", "-3x^3+12x", "(x^2-4)/(x^2-x-2)", "x^3-3x^2+3x-1")
        for (text in inputs) {
            val original = Calculator().evaluate(text).exact
            val factorization = original.factorization()!!
            var product: Expr = Expr.Number(factorization.coefficient)
            for (factor in factorization.numerator) {
                product *= makePower(factor.base, Expr.integer(factor.power))
            }
            for (factor in factorization.denominator) {
                product *= makePower(factor.base, Expr.integer(-factor.power))
            }
            for (point in listOf("0.3", "1.7", "-2.4", "5.1")) {
                val x = requireDecimal(point)
                val a = original.approximation(precision = 40, values = mapOf("x" to x))
                val b = product.approximation(precision = 40, values = mapOf("x" to x))
                val scale = if (a.magnitude > BigDecimal(1)) a.magnitude else BigDecimal(1)
                assertTrue((a - b).magnitude <= BigDecimal(BigInt.ONE, -30) * scale, "$text at $point")
            }
        }

        fun forms(text: String): List<String> = Calculator().evaluate(text).otherForms.map { form ->
            when (form) {
                is ExpressionForm.Expanded -> "expanded " + form.expr.parserText
                is ExpressionForm.Factored ->
                    (if (form.factorization.cancelled) "simplified " else "factored ") + form.factorization.parserText
                is ExpressionForm.Combined -> "combined " + form.expr.parserText
            }
        }

        assertEquals(listOf("expanded x^(2)+3x+2"), forms("(x+1)(x+2)"))
        assertEquals(listOf("factored (x−2)(x−3)"), forms("x^2-5x+6"))
        assertEquals(listOf("expanded x^(2)+2x+1"), forms("(x+1)^2"))
        assertEquals(listOf("simplified x+1"), forms("(x^2-1)/(x-1)"))
        assertTrue(forms("x+1").isEmpty())
        assertTrue(forms("x^2+x+1").isEmpty())
        assertTrue(forms("5").isEmpty())
    }

    @Test
    fun textbookMultivariateFactorizations() {
        val cases = listOf(
            "a^2-b^2" to "(a − b)(a + b)",
            "a^2+2ab+b^2" to "(a + b)^2",
            "a^2-2ab+b^2" to "(a − b)^2",
            "a^3-b^3" to "(a − b)(a^2 + ab + b^2)",
            "a^3+b^3" to "(a + b)(a^2 − ab + b^2)",
            "x^2+xy-2y^2" to "(x − y)(x + 2y)",
            "6x^2+5xy-6y^2" to "(2x + 3y)(3x − 2y)",
            "ax+ay+bx+by" to "(a + b)(x + y)",
            "x^2-y^2+x+y" to "(x + y)(x − y + 1)",
            "a^2-4b^2+a+2b" to "(a + 2b)(a − 2b + 1)",
            "x^2+2xy+y^2-z^2" to "(x + y − z)(x + y + z)",
            "x^4-y^4" to "(x − y)(x + y)(x^2 + y^2)",
            "x^3+x^2y-xy^2-y^3" to "(x − y)(x + y)^2",
            "x^4+4y^4" to "(x^2 − 2xy + 2y^2)(x^2 + 2xy + 2y^2)",
            "x^4+x^2y^2+y^4" to "(x^2 − xy + y^2)(x^2 + xy + y^2)",
            "2x^2y-8y" to "2y(x − 2)(x + 2)",
            "(a+b)^2-(a-b)^2" to "4ab",
        )
        for ((input, expected) in cases) {
            assertEquals(expected, factoredText(input), input)
        }
    }

    @Test
    fun fractionsInSeveralUnknownsCancel() {
        val cases = listOf(
            "(a^2-b^2)/(a-b)" to "a + b",
            "(x^3-y^3)/(x-y)" to "x^2 + xy + y^2",
            "(x^2-y^2)/(x^2+2xy+y^2)" to "(x − y)/(x + y)",
            "(x^2+xy)/(xy+y^2)" to "x/y",
            "(a^2-b^2)/(b-a)" to "−(a + b)",
            "(a^2-b^2)/(a^2+2ab+b^2)" to "(a − b)/(a + b)",
        )
        for ((input, expected) in cases) {
            assertEquals(expected, factoredText(input), input)
        }
    }

    @Test
    fun workBudgetAndHigherDegreeFactors() {
        val everyday = listOf(
            "a^2-b^2", "a^3-b^3", "x^2+xy-2y^2", "6x^2+5xy-6y^2", "ax+ay+bx+by", "x^2-y^2+x+y",
            "x^2+2xy+y^2-z^2", "x^4-y^4", "x^3+x^2y-xy^2-y^3", "x^4+4y^4", "x^4+x^2y^2+y^4", "2x^2y-8y",
        )
        for (input in everyday) {
            val names = listOf("x", "y", "z", "a", "b").filter { input.contains(it) }.sorted()
            val ring = PolynomialRing(names = names, budget = 1_000_000)
            val source = MultiPolynomial(Calculator().evaluate(input).exact, ring)!!
            source.factored()
            assertTrue(ring.spent < 5_000, "$input used ${ring.spent}")
        }

        val forms = Calculator().evaluate("(a^2-b^2)/(a-b)").otherForms
        val cancelled = forms.mapNotNull { (it as? ExpressionForm.Factored)?.factorization?.cancelled }
        assertEquals(listOf(true), cancelled)

        assertEquals("(x^2 − 2x + 2)(x^2 + 2x + 2)", factoredText("x^4+4"))
        assertEquals("(x^2 − x + 1)(x^2 + x + 1)", factoredText("x^4+x^2+1"))
        assertEquals("(x + 1)(x − 1)(x^2 − x + 1)(x^2 + x + 1)", factoredText("x^6-1"))
        assertEquals("(x + 1)(x − 1)(x^2 + 1)(x^4 + 1)", factoredText("x^8-1"))

        assertNull(factoredText("x^2+y^2"))
        assertNull(factoredText("x^2+x+1"))
        assertNull(factoredText("x^2y+1"))

        assertEquals("(y − x)/(xy)", factoredText("1/x-1/y"))
        assertEquals("2x/((x − y)(x + y))", factoredText("1/(x+y)+1/(x-y)"))
    }

    @Test
    fun multiPolynomialProperties() {
        val names = listOf("a", "b", "c")
        fun makeRing(budget: Int = Int.MAX_VALUE / 2): PolynomialRing = PolynomialRing(names = names, budget = budget)

        fun randomPolynomial(ring: PolynomialRing, generator: SplitMix64, terms: Int = 3): MultiPolynomial {
            var result = MultiPolynomial(ring)
            repeat(terms) {
                val monomial = ring.names.map { generator.next().mod(3uL).toInt() }
                var coefficient = generator.next().mod(7uL).toInt() - 3
                if (coefficient == 0) coefficient = 1
                result += MultiPolynomial(ring, mapOf(monomial to Rational(coefficient)))
            }
            return result
        }

        val gen1 = SplitMix64(2024uL)
        var gaveUp = 0
        var checked = 0
        repeat(60) {
            val ring = makeRing(Factoring.WORK_BUDGET)
            var product = MultiPolynomial.constant(Rational.ONE, ring)
            val count = 2 + gen1.next().mod(2uL).toInt()
            repeat(count) {
                product *= randomPolynomial(ring, gen1, terms = 2)
            }
            if (!product.isZero) {
                val (coefficient, factors) = product.factored()
                if (ring.isExhausted) {
                    gaveUp += 1
                } else {
                    checked += 1
                    val checking = makeRing()
                    fun moved(p: MultiPolynomial): MultiPolynomial = MultiPolynomial(checking, p.terms)
                    var rebuilt = MultiPolynomial.constant(coefficient, checking)
                    for ((base, power) in factors) {
                        assertFalse(base.isConstant, "Constant listed as factor of ${product.expression}")
                        assertEquals(base.normalized, base, "Factor ${base.expression} is not normalized")
                        rebuilt *= moved(base).power(power)
                    }
                    assertEquals(moved(product), rebuilt, "${product.expression}")
                }
            }
        }
        assertTrue(checked >= 30, "Only $checked factored in budget; $gaveUp given up on")

        val gen2 = SplitMix64(99uL)
        var gcdChecked = 0
        repeat(60) {
            val ring = makeRing(Factoring.WORK_BUDGET)
            val common = randomPolynomial(ring, gen2, terms = 2)
            val first = randomPolynomial(ring, gen2, terms = 2) * common
            val second = randomPolynomial(ring, gen2, terms = 2) * common
            if (!common.isZero && !first.isZero && !second.isZero) {
                val divisor = MultiPolynomial.gcd(first, second)
                if (!ring.isExhausted) {
                    gcdChecked += 1
                    assertNotNull(first.dividedExactly(divisor), "${divisor.expression} does not divide ${first.expression}")
                    assertNotNull(second.dividedExactly(divisor), "${divisor.expression} does not divide ${second.expression}")
                    assertNotNull(divisor.dividedExactly(common.normalized), "${common.expression} not in gcd")
                }
            }
        }
        assertTrue(gcdChecked >= 40, "Only $gcdChecked gcd cases checked")

        val gen3 = SplitMix64(7uL)
        repeat(60) {
            val root = randomPolynomial(makeRing(), gen3, terms = 3)
            if (!root.isZero) {
                val found = (root * root).exactSquareRoot()
                assertTrue(found == root || found == -root, "${root.expression}")
            }
        }
        assertNull(polynomial("x^2+1", listOf("x")).exactSquareRoot())

        val source = polynomial("x^2*(x+1)^3*(y-1)", listOf("x", "y"))
        val (coefficient, factors) = source.squarefreeDecomposition()
        assertEquals(Rational.ONE, coefficient)
        assertEquals(3, factors.size)
        val powers = factors.associate { it.base.expression.toString() to it.power }
        assertEquals(2, powers["x"])
        assertEquals(3, powers["x + 1"])
        assertEquals(1, powers["y - 1"])
    }

    @Test
    fun squareRootSimplificationAndCommonFactors() {
        val rootCases = listOf(
            "sqrt(x^2+2x+1)" to "|x + 1|",
            "sqrt(4x^2+12x+9)" to "|2x + 3|",
            "sqrt(a^2b)" to "|a|√b",
            "sqrt(2x^2+4x+2)" to "|x + 1|√2",
            "sqrt(a^2+2ab+b^2)" to "|a + b|",
            "sqrt(x^2y^2)" to "|x||y|",
            "1/sqrt(x^2-2x+1)" to "1/|x − 1|",
            "sqrt(x^2+y^2)" to "√(x^2 + y^2)",
        )
        for ((input, expected) in rootCases) {
            assertEquals(expected, Calculator().evaluate(input).exact.plainText, input)
        }

        val valueCases = listOf(
            "sqrt(x^2+2x+1)" to "abs(x+1)",
            "sqrt(x^3+2x^2+x)" to "sqrt(x)*abs(x+1)",
            "(x^2-6x+9)^(3/2)" to "abs(x-3)^3",
            "sqrt(9x^2*y)" to "3*abs(x)*sqrt(y)",
        )
        for ((input, reference) in valueCases) {
            val simplified = Calculator().evaluate(input).exact
            val expected = Calculator().evaluate(reference).exact
            for (point in listOf(Rational(13, 10), Rational(5, 2), Rational(7))) {
                val values = mapOf(
                    "x" to BigDecimal.fromRational(point, 40),
                    "y" to BigDecimal.fromRational(point + Rational(1, 3), 40),
                )
                val a = simplified.approximation(precision = 40, values = values)
                val b = expected.approximation(precision = 40, values = values)
                assertTrue((a - b).magnitude < BigDecimal(BigInt.ONE, -30), "$input at $point")
            }
        }

        val commonCases = listOf(
            "x*e^x-e^x" to "e^x·(x − 1)",
            "x*ln(x)-x" to "x(ln(x) − 1)",
            "x*sin(x)+sin(x)" to "sin(x)(x + 1)",
            "2x*e^x+4e^x" to "2e^x·(x + 2)",
            "-x*e^x-e^x" to "−e^x·(x + 1)",
            "x^(3/2)-x^(1/2)" to "√x·(x − 1)",
            "ln(x)/2-ln(x+1)/2" to "(ln(x) − ln(x + 1))/2",
            "x^3*ln(x)+x^2" to "x^2·(x ln(x) + 1)",
        )
        for ((input, expected) in commonCases) {
            val text = factoredText(input)
            assertNotNull(text, "$input has no factored form")
            assertEquals(expected.replace(" ", ""), text!!.replace(" ", ""), input)
        }

        assertNull(factoredText("x+sin(x)"))
        assertNull(factoredText("e^x+x"))
        assertNull(factoredText("sin(x)+cos(x)"))
    }
}
