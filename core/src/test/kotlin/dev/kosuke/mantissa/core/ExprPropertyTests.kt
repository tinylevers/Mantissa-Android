package dev.kosuke.mantissa.core

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ExprPropertyTests {
    private val sampleCount: Int = System.getenv("MANTISSA_SAMPLES")?.toIntOrNull() ?: 400
    private val seedOffset: ULong = System.getenv("MANTISSA_SEED")?.toULongOrNull() ?: 0uL

    private fun maxDecimal(vararg values: BigDecimal): BigDecimal =
        values.reduce { a, b -> if (a >= b) a else b }

    @Test
    fun canonicalFormPreservesValueRadians() =
        checkValuesArePreserved(AngleUnit.Radians, 2026uL + seedOffset * 7919uL, derived = false)

    @Test
    fun canonicalFormPreservesValueDegrees() =
        checkValuesArePreserved(AngleUnit.Degrees, 4052uL + seedOffset * 7919uL, derived = false)

    @Test
    fun derivedFunctionsPreserveValueRadians() =
        checkValuesArePreserved(AngleUnit.Radians, 3131uL + seedOffset * 7919uL, derived = true)

    @Test
    fun derivedFunctionsPreserveValueDegrees() =
        checkValuesArePreserved(AngleUnit.Degrees, 6262uL + seedOffset * 7919uL, derived = true)

    private fun checkValuesArePreserved(angleUnit: AngleUnit, seed: ULong, derived: Boolean) {
        val generator = SyntaxGenerator(seed, includesDerivedFunctions = derived)
        val evaluator = NaiveEvaluator(angleUnit)
        val builder = Builder(angleUnit)
        var compared = 0
        var skipped = 0
        val failures = mutableListOf<String>()

        repeat(sampleCount) {
            val syntax = generator.make(depth = 3)
            val naive = try {
                evaluator.evaluate(syntax)
            } catch (_: MathException) {
                skipped++
                return@repeat
            }

            val built = try {
                builder.build(syntax)
            } catch (e: MathException) {
                failures.add("builder threw ${e.error} where naive is $naive: $syntax")
                return@repeat
            }

            try {
                val value = built.approximation(40)
                val scale = maxDecimal(BigDecimal(1), value.magnitude, naive.magnitude)
                val tolerance = scale * BigDecimal(BigInt.ONE, -30)
                if ((value - naive).magnitude > tolerance) {
                    failures.add("value $value but naive $naive for $built from $syntax")
                }
            } catch (e: MathException) {
                failures.add("approximation threw ${e.error} for $built where naive is $naive")
            }
            compared++

            val again = try { built.rebuilt() } catch (_: MathException) { null }
            if (again != null && again != built) {
                failures.add("not stable: $built rebuilds as $again")
            }

            val text = built.toString()
            try {
                val stmt = Parser.parse(text)
                if (stmt !is Statement.Expression) {
                    failures.add("'$text' did not parse as an expression")
                    return@repeat
                }
                val rebuilt = Builder(AngleUnit.Radians).build(stmt.syntax)
                if (rebuilt != built) {
                    failures.add("round trip changed $built into $rebuilt via '$text'")
                }
            } catch (e: Exception) {
                failures.add("round trip of $built failed with $e via '$text'")
            }
        }

        assertTrue(
            compared >= sampleCount * 4 / 10,
            "only $compared expressions were comparable ($skipped skipped)",
        )
        assertTrue(failures.isEmpty(), "${failures.size} failures; first: ${failures.take(6)}")
    }

    @Test
    fun complexValuesArePreserved() {
        val generator = ComplexSyntaxGenerator(6006uL + seedOffset * 104_729uL)
        val evaluator = NaiveComplexEvaluator()
        val builder = Builder(AngleUnit.Radians)
        var compared = 0
        var skipped = 0
        val failures = mutableListOf<String>()

        repeat(sampleCount) {
            val syntax = generator.make(depth = 3)
            val naive = try {
                evaluator.evaluate(syntax)
            } catch (_: MathException) {
                skipped++
                return@repeat
            }

            val built = try {
                builder.build(syntax)
            } catch (e: MathException) {
                failures.add("builder threw ${e.error} where naive is $naive: $syntax")
                return@repeat
            }

            try {
                val value = built.complexApproximation(40)
                val scale = maxDecimal(
                    BigDecimal(1),
                    value.real.magnitude,
                    value.imaginary.magnitude,
                    naive.real.magnitude,
                    naive.imaginary.magnitude,
                )
                val tolerance = scale * BigDecimal(BigInt.ONE, -30)
                if ((value.real - naive.real).magnitude > tolerance ||
                    (value.imaginary - naive.imaginary).magnitude > tolerance
                ) {
                    failures.add("value $value but naive $naive for $built from $syntax")
                }
            } catch (e: MathException) {
                failures.add("approximation threw ${e.error} for $built where naive is $naive")
            }
            compared++

            val again = try { built.rebuilt() } catch (_: MathException) { null }
            if (again != null && again != built) {
                failures.add("not stable: $built rebuilds as $again")
            }

            val text = built.toString()
            try {
                val stmt = Parser.parse(text)
                if (stmt !is Statement.Expression) {
                    failures.add("'$text' did not parse as an expression")
                    return@repeat
                }
                val rebuilt = builder.build(stmt.syntax)
                if (rebuilt != built) {
                    failures.add("round trip changed $built into $rebuilt via '$text'")
                }
            } catch (e: Exception) {
                failures.add("round trip of $built failed with $e via '$text'")
            }
        }

        assertTrue(
            compared >= sampleCount * 6 / 10,
            "only $compared expressions were comparable ($skipped skipped)",
        )
        assertTrue(failures.isEmpty(), "${failures.size} failures; first: ${failures.take(6)}")
    }

    @Test
    fun rulesWithUnknownsKeepValueRadians() =
        checkRulesWithUnknowns(AngleUnit.Radians, 5150uL + seedOffset * 7919uL)

    @Test
    fun rulesWithUnknownsKeepValueDegrees() =
        checkRulesWithUnknowns(AngleUnit.Degrees, 1999uL + seedOffset * 7919uL)

    private fun checkRulesWithUnknowns(angleUnit: AngleUnit, seed: ULong) {
        val generator = SyntaxGenerator(
            seed = seed,
            includesUnknown = true,
            includesDerivedFunctions = true,
            includesPiWithUnknown = true,
        )
        val evaluator = NaiveEvaluator(angleUnit)
        val builder = Builder(angleUnit)
        var compared = 0
        val failures = mutableListOf<String>()

        repeat(sampleCount) {
            val syntax = generator.make(depth = 3)
            val expression = try { builder.build(syntax) } catch (_: MathException) { return@repeat }
            for (point in listOf(Rational(13, 10), Rational(-7, 10), Rational(2))) {
                val naive = try { evaluator.evaluate(substituted(syntax, point)) } catch (_: MathException) { continue }
                val value = try {
                    expression.approximation(40, mapOf("x" to BigDecimal.fromRational(point, 40)))
                } catch (_: MathException) {
                    continue
                }
                compared++
                val tolerance = maxDecimal(BigDecimal(1), value.magnitude, naive.magnitude) * BigDecimal(BigInt.ONE, -18)
                if ((value - naive).magnitude > tolerance) {
                    failures.add("at x = $point: $value but naive $naive for $expression")
                }
            }
        }

        assertTrue(compared >= sampleCount / 2, "only $compared comparisons")
        assertTrue(failures.isEmpty(), "${failures.size} failures; first: ${failures.take(4)}")
    }

    private fun substituted(syntax: Syntax, value: Rational): Syntax = when (syntax) {
        is Syntax.Symbol -> Syntax.Number(value)
        is Syntax.Number, is Syntax.Constant, Syntax.Infinity -> syntax
        is Syntax.Negate -> Syntax.Negate(substituted(syntax.operand, value))
        is Syntax.Binary -> Syntax.Binary(syntax.op, substituted(syntax.left, value), substituted(syntax.right, value))
        is Syntax.Postfix -> Syntax.Postfix(syntax.op, substituted(syntax.operand, value))
        is Syntax.Call -> Syntax.Call(syntax.function, syntax.arguments.map { substituted(it, value) })
        is Syntax.Radical -> Syntax.Radical(syntax.index?.let { substituted(it, value) }, substituted(syntax.radicand, value))
        is Syntax.Matrix -> Syntax.Matrix(syntax.rows.map { row -> row.map { substituted(it, value) } })
    }
}
