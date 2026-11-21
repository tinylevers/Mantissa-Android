package dev.kosuke.mantissa.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs

/** Port of iOS `SystemAndInequalityTests.swift`. */
class SystemAndInequalityTests {
    private fun describe(value: SolvedValue): String {
        value.exact?.let { return it.toString() }
        val z = value.approximation!!
        return "≈" + if (z.isReal) {
            z.real.roundedToSignificantDigits(5).toString()
        } else {
            z.roundedToSignificantDigits(5).toString()
        }
    }

    private fun tuples(text: String): List<String> = when (val s = Calculator().solve(text)) {
        is Solved.Tuples -> s.rows.map { row ->
            s.variables.zip(row).joinToString(", ") { (v, value) -> "$v=${describe(value)}" }
        }
        is Solved.Values -> s.values.map { "${s.variable}=${describe(it)}" }
        else -> throw AssertionError("$text did not give solutions: $s")
    }

    private fun describeBound(bound: SolvedBound?, lower: Boolean): String {
        if (bound == null) return if (lower) "(-∞" else "∞)"
        val text = describe(bound.value)
        return if (lower) {
            (if (bound.isClosed) "[" else "(") + text
        } else {
            text + (if (bound.isClosed) "]" else ")")
        }
    }

    private fun set(text: String): String = when (val s = Calculator().solve(text)) {
        is Solved.None -> "∅"
        is Solved.Everything -> "ℝ"
        is Solved.Truth -> if (s.value) "true" else "false"
        is Solved.Intervals -> s.intervals.joinToString(" ∪ ") { interval ->
            if (interval.isPoint) {
                "{${describe(interval.lower!!.value)}}"
            } else {
                describeBound(interval.lower, lower = true) + ", " + describeBound(interval.upper, lower = false)
            }
        }
        else -> throw AssertionError("$text did not give a set: $s")
    }

    @Test
    fun linearAndNonlinearSystems() {
        val linearCases = listOf(
            "x+y=3, x-y=1" to listOf("x=2, y=1"),
            "2x+3y=7, x-y=1" to listOf("x=2, y=1"),
            "2x+y=10, x+2y=8" to listOf("x=4, y=2"),
            "x+y+z=6, x-y=0, z=3" to listOf("x=3/2, y=3/2, z=3"),
            "x/2+y/3=1, x-y=2" to listOf("x=2, y=0"),
            "a+b=3, a-b=1" to listOf("a=2, b=1"),
            "x+y=1/2, x-y=1/3" to listOf("x=5/12, y=1/12"),
            "x+y=2, x-y=0, x+2y=3" to listOf("x=1, y=1"),
            "x+1=3, x-1=1" to listOf("x=2"),
            "y=x, y=-x+4" to listOf("x=2, y=2"),
            "3x-2y=4\nx+y=7" to listOf("x=18/5, y=17/5"),
        )
        for ((input, expected) in linearCases) {
            assertEquals(expected, tuples(input), input)
        }

        val productCases = listOf(
            "x^2+y^2=10, xy=3" to listOf("x=-3, y=-1", "x=-1, y=-3", "x=1, y=3", "x=3, y=1"),
            "xy=2, x^2+y^2=5" to listOf("x=-2, y=-1", "x=-1, y=-2", "x=1, y=2", "x=2, y=1"),
            "x^2+y^2=25, xy=12" to listOf("x=-4, y=-3", "x=-3, y=-4", "x=3, y=4", "x=4, y=3"),
            "xy=-6, x-y=5" to listOf("x=2, y=-3", "x=3, y=-2"),
            "xy=0, x+y=3" to listOf("x=0, y=3", "x=3, y=0"),
            "xy=1, x+y=2" to listOf("x=1, y=1"),
            "xy=z, x=2, y=3" to listOf("x=2, y=3, z=6"),
        )
        for ((input, expected) in productCases) {
            assertEquals(expected, tuples(input), input)
        }

        assertEquals(Solved.None("x"), Calculator().solve("x+y=1, x+y=2"))
        assertEquals(Solved.None("x"), Calculator().solve("x+y=2, x-y=0, x=5"))
        assertEquals(Solved.None("x"), Calculator().solve("x=1, x=2"))

        val dep1 = Calculator().solve("x+y=5, 2x+2y=10") as Solved.Dependent
        assertEquals(listOf("y"), dep1.free)
        assertEquals(listOf("x=5 - y"), dep1.assignments.map { "${it.variable}=${it.value.exact!!}" })

        val dep2 = Calculator().solve("x+y+z=3, x-y=0") as Solved.Dependent
        assertEquals(listOf("z"), dep2.free)
        assertEquals(listOf("x=3/2 - z/2", "y=3/2 - z/2"), dep2.assignments.map { "${it.variable}=${it.value.exact!!}" })

        val nonlinearCases = listOf(
            "x+y=7, x*y=12" to listOf("x=3, y=4", "x=4, y=3"),
            "x²+y²=25, x+y=7" to listOf("x=3, y=4", "x=4, y=3"),
            "y=x², y=2x+3" to listOf("x=-1, y=1", "x=3, y=9"),
            "x²+y²=1, x=y" to listOf("x=-√2/2, y=-√2/2", "x=√2/2, y=√2/2"),
            "x²=4, x=2" to listOf("x=2"),
            "x²+y=3, x-y=3" to listOf("x=-3, y=-6", "x=2, y=-1"),
            "x²+y²=2, x+y=0" to listOf("x=-1, y=1", "x=1, y=-1"),
            "x²+y²=-2, x=y" to listOf("x=-i, y=-i", "x=i, y=i"),
            "x+y=2, x*y=2" to listOf("x=1 - i, y=1 + i", "x=1 + i, y=1 - i"),
        )
        for ((input, expected) in nonlinearCases) {
            assertEquals(expected, tuples(input), input)
        }
    }

    @Test
    fun polynomialRationalAndGeneralInequalities() {
        val polyCases = listOf(
            "x>2" to "(2, ∞)",
            "x≥2" to "[2, ∞)",
            "x<2" to "(-∞, 2)",
            "2x+1≤x-3" to "(-∞, -4]",
            "x²<4" to "(-2, 2)",
            "x²≤4" to "[-2, 2]",
            "x²>4" to "(-∞, -2) ∪ (2, ∞)",
            "x²≥4" to "(-∞, -2] ∪ [2, ∞)",
            "x²-5x+6<0" to "(2, 3)",
            "x²-5x+6≥0" to "(-∞, 2] ∪ [3, ∞)",
            "(x-1)(x-2)(x-3)≥0" to "[1, 2] ∪ [3, ∞)",
            "x²+1>0" to "ℝ",
            "x²+1<0" to "∅",
            "x²≤0" to "{0}",
            "x²>0" to "(-∞, 0) ∪ (0, ∞)",
            "x²<x" to "(0, 1)",
            "x²-2>0" to "(-∞, -√2) ∪ (√2, ∞)",
            "x≠2" to "(-∞, 2) ∪ (2, ∞)",
            "(x-1)²≥0" to "ℝ",
            "(x-1)²>0" to "(-∞, 1) ∪ (1, ∞)",
            "x³-x>0" to "(-1, 0) ∪ (1, ∞)",
            "-x²+4x-3>0" to "(1, 3)",
            "x>x" to "∅",
            "x≤x" to "ℝ",
        )
        for ((input, expected) in polyCases) {
            assertEquals(expected, set(input), input)
        }

        val fractionCases = listOf(
            "(x-1)/(x+2)>0" to "(-∞, -2) ∪ (1, ∞)",
            "(x-1)/(x+2)≥0" to "(-∞, -2) ∪ [1, ∞)",
            "(x-1)/(x+2)<0" to "(-2, 1)",
            "1/x<1" to "(-∞, 0) ∪ (1, ∞)",
            "1/x>0" to "(0, ∞)",
            "(x²-1)/(x-1)≥0" to "[-1, 1) ∪ (1, ∞)",
            "1<x≤5" to "(1, 5]",
            "-1<x²<4" to "(-2, 2)",
            "0<x<x²" to "(1, ∞)",
            "1<2" to "true",
            "3≤2" to "false",
            "1<2<3" to "true",
            "1<2<2" to "false",
            "√2<1.5" to "true",
            "x³-2x-5>0" to "(≈2.0946, ∞)",
        )
        for ((input, expected) in fractionCases) {
            assertEquals(expected, set(input), input)
        }

        val ex = assertThrows(CalculatorException::class.java) { Calculator().solve("x+y>2") }
        assertEquals(CalculatorError.Unsupported(CalculatorError.UnsupportedKind.Equation), ex.error)

        val generalCases = listOf(
            "√x>2" to "(4, ∞)",
            "√(x+1)≥x-1" to "[-1, 3]",
            "|x-1|<3" to "(-2, 4)",
            "|x|≥2" to "(-∞, -2] ∪ [2, ∞)",
            "|x-2|+|x+1|≤5" to "[-2, 3]",
            "ln(x)<1" to "(0, e)",
            "e^x>2" to "(ln(2), ∞)",
            "2^x≤8" to "(-∞, 3]",
            "ln(x)>0" to "(1, ∞)",
            "|x²-4|<3" to "(-√7, -1) ∪ (1, √7)",
            "1/√x<1" to "(1, ∞)",
            "√x≤x" to "{0} ∪ [1, ∞)",
            "|x|>-1" to "ℝ",
            "|x|<0" to "∅",
            "√x≥0" to "[0, ∞)",
            "ln(x)≥ln(2)" to "[2, ∞)",
        )
        for ((input, expected) in generalCases) {
            assertEquals(expected, set(input), input)
        }
    }

    @Test
    fun randomLinearSystemsAndRandomInequalities() {
        fun rank(matrix: List<List<Int>>): Int {
            val rows = matrix.map { row -> row.map { Rational(it) }.toMutableList() }.toMutableList()
            var r = 0
            val cols = rows.firstOrNull()?.size ?: 0
            for (column in 0 until cols) {
                val pivot = (r until rows.size).firstOrNull { !rows[it][column].isZero } ?: continue
                val tmp = rows[r]
                rows[r] = rows[pivot]
                rows[pivot] = tmp
                for (other in rows.indices) {
                    if (other != r) {
                        val factor = rows[other][column] / rows[r][column]
                        for (index in rows[other].indices) {
                            rows[other][index] -= factor * rows[r][index]
                        }
                    }
                }
                r += 1
            }
            return r
        }

        val random = SplitMix64(5150uL)
        fun int(range: IntRange): Int =
            random.next().mod((range.last - range.first + 1).toULong()).toInt() + range.first
        val names = listOf("x", "y", "z")
        var solved = 0
        repeat(100) {
            val n = int(2..3)
            val solution = (0 until n).map { Rational(int(-6..6), int(1..3)) }
            val equations = ArrayList<String>()
            val matrix = ArrayList<List<Int>>()
            repeat(n + int(0..1)) {
                val row = (0 until n).map { int(-5..5) }
                matrix.add(row)
                var right = Rational.ZERO
                val left = StringBuilder()
                for ((index, coefficient) in row.withIndex()) {
                    right += Rational(coefficient) * solution[index]
                    left.append(if (coefficient < 0) "-" else "+").append(abs(coefficient)).append("*").append(names[index])
                }
                equations.add("$left=$right")
            }
            val result = Calculator().solve(equations.joinToString(", "))
            val r = rank(matrix)
            when (result) {
                is Solved.Tuples -> {
                    assertEquals(n, r, "$equations")
                    assertEquals(names.take(n), result.variables)
                    assertEquals(1, result.rows.size)
                    assertEquals(solution.map { Expr.Number(it) }, result.rows[0].map { it.exact })
                    solved += 1
                }
                is Solved.Dependent -> {
                    assertTrue(r < n, "$equations")
                    assertEquals(n, result.assignments.size + result.free.size)
                    val values = LinkedHashMap<String, Expr>()
                    for ((index, name) in names.take(n).withIndex()) {
                        if (result.free.contains(name)) values[name] = Expr.Number(solution[index])
                    }
                    for (assignment in result.assignments) {
                        var value = assignment.value.exact!!
                        for ((name, freeVal) in values) {
                            value = value.substituting(name, freeVal)!!
                        }
                        val index = names.indexOf(assignment.variable)
                        assertEquals(Expr.Number(solution[index]), value)
                    }
                }
                else -> throw AssertionError("Unexpected result for $equations: $result")
            }
        }
        assertTrue(solved > 25)

        val randomIneq = SplitMix64(8_675_309uL)
        fun intIneq(range: IntRange): Int =
            randomIneq.next().mod((range.last - range.first + 1).toULong()).toInt() + range.first
        val operators = listOf(
            "<" to RelationOperator.Less,
            "≤" to RelationOperator.LessOrEqual,
            ">" to RelationOperator.Greater,
            "≥" to RelationOperator.GreaterOrEqual,
        )
        var checked = 0
        for (round in 0 until 80) {
            val coefficients: List<Int> = if (round % 2 == 0) {
                var coeffs = listOf(intIneq(1..2) * (if (intIneq(0..1) == 0) 1 else -1))
                repeat(intIneq(1..4)) {
                    val root = intIneq(-4..4)
                    val next = IntArray(coeffs.size + 1)
                    for ((power, coefficient) in coeffs.withIndex()) {
                        next[power + 1] += coefficient
                        next[power] -= root * coefficient
                    }
                    coeffs = next.toList()
                }
                coeffs
            } else {
                val coeffs = (0..intIneq(1..4)).map { intIneq(-6..6) }.toMutableList()
                if (coeffs.last() == 0) coeffs[coeffs.lastIndex] = intIneq(1..6)
                coeffs
            }
            val (symbol, op) = operators[intIneq(0..3)]
            val sb = StringBuilder()
            for ((power, coefficient) in coefficients.withIndex()) {
                if (coefficient != 0) {
                    sb.append(if (coefficient < 0) "-" else "+").append(abs(coefficient)).append("*x^").append(power)
                }
            }
            val text = sb.toString()
            if (text.isEmpty()) continue
            val result = Calculator().solve("$text${symbol}0")

            for (step in -25..25) {
                val x = Rational(step, 5) + Rational(1, 97)
                var value = Rational.ZERO
                for (coefficient in coefficients.reversed()) {
                    value = value * x + Rational(coefficient)
                }
                val truth = when (op) {
                    RelationOperator.Less -> value.signum < 0
                    RelationOperator.LessOrEqual -> value.signum <= 0
                    RelationOperator.Greater -> value.signum > 0
                    else -> value.signum >= 0
                }
                val inside = when (result) {
                    is Solved.None -> false
                    is Solved.Everything -> true
                    is Solved.Intervals -> {
                        val point = BigDecimal.fromRational(x, 50)
                        result.intervals.any { interval ->
                            val aboveLower = interval.lower?.let { bound ->
                                val lower = bound.value.approximation!!.real
                                if (bound.isClosed) point >= lower else point > lower
                            } ?: true
                            val belowUpper = interval.upper?.let { bound ->
                                val upper = bound.value.approximation!!.real
                                if (bound.isClosed) point <= upper else point < upper
                            } ?: true
                            aboveLower && belowUpper
                        }
                    }
                    else -> throw AssertionError("Unexpected result for $text${symbol}0: $result")
                }
                assertEquals(truth, inside, "$text${symbol}0 at $x")
            }
            checked += 1
        }
        assertTrue(checked > 50)
    }

    @Test
    fun periodicInequalities() {
        fun describePeriodic(text: String, unit: AngleUnit = AngleUnit.Radians): String {
            val solved = Calculator(CalculatorSettings(angleUnit = unit)).solve(text)
            if (solved !is Solved.PeriodicIntervals) return solved.toString()
            val parts = solved.intervals.map { interval ->
                val low = interval.lower!!
                val high = interval.upper!!
                (if (low.isClosed) "[" else "(") +
                    "${low.value.exact!!}, ${high.value.exact!!}" +
                    (if (high.isClosed) "]" else ")")
            }
            return parts.joinToString(" ") + " period ${solved.period.period}"
        }

        val cases = listOf(
            "sin(x)>1/2" to "(π/6, 5π/6) period 2π",
            "sin(x)>=1/2" to "[π/6, 5π/6] period 2π",
            "cos(x)<0" to "(π/2, 3π/2) period 2π",
            "sin(x)<=-1/2" to "[7π/6, 11π/6] period 2π",
            "tan(x)>1" to "(π/4, π/2) period π",
            "tan(x)<0" to "(π/2, π) period π",
            "sin(x)^2<1/4" to "(5π/6, 7π/6) period π",
            "cos(2x)>0" to "(3π/4, 5π/4) period π",
            "cos(2x)>=0" to "[3π/4, 5π/4] period π",
            "sin(x)<1" to "(π/2, 5π/2) period 2π",
            "sin(x)cos(x)>0" to "(0, π/2) period π",
            "1/sin(x)>0" to "(0, π) period 2π",
            "sin(x)>cos(x)" to "(π/4, 5π/4) period 2π",
            "cos(x)>=1/2" to "[5π/3, 7π/3] period 2π",
        )
        for ((input, expected) in cases) {
            assertEquals(expected, describePeriodic(input), input)
        }

        assertEquals("(30, 150) period 360", describePeriodic("sin(x)>1/2", AngleUnit.Degrees))
        assertEquals("(45, 90) period 180", describePeriodic("tan(x)>1", AngleUnit.Degrees))

        assertEquals(Solved.None("x"), Calculator().solve("sin(x)>2"))
        assertEquals(Solved.Everything("x", emptyList()), Calculator().solve("sin(x)>=-1"))
        assertEquals(Solved.None("x"), Calculator().solve("sin(x)<-1"))
        val periodicRoots = Calculator().solve("sin(x)>=1") as Solved.Periodic
        assertEquals(listOf("π/2 + 2πn"), periodicRoots.families.map { "${it.offset} + ${it.period}n" })

        for (text in listOf("sin(x)>1/3", "cos(x)<=1/4", "tan(x)>=2", "sin(2x)<1/2", "sin(x)^2>=1/2", "cos(x)-sin(x)>0")) {
            val solved = Calculator().solve(text) as Solved.PeriodicIntervals
            val length = solved.period.periodApproximation
            assertNotNull(length, text)
            val chain = (Parser.parse(text) as Statement.Relation).chain
            val builder = Builder(angleUnit = AngleUnit.Radians)
            val expression = builder.build(chain.first) - builder.build(chain.links[0].operand)
            fun holds(x: BigDecimal): Boolean {
                val value = try {
                    expression.approximation(precision = 40, values = mapOf("x" to x))
                } catch (_: MathException) {
                    return false
                }
                return when (chain.links[0].op) {
                    RelationOperator.Greater -> value.signum > 0
                    RelationOperator.GreaterOrEqual -> value.signum >= 0
                    RelationOperator.Less -> value.signum < 0
                    else -> value.signum <= 0
                }
            }
            for (step in -300..300 step 21) {
                val x = BigDecimal(BigInt(step), -2) * length!! * BigDecimal(BigInt(5), -1)
                var inside = false
                for (interval in solved.intervals) {
                    val low = interval.lower!!.value.approximation!!.real
                    val high = interval.upper!!.value.approximation!!.real
                    for (turn in -4..4) {
                        val shift = length * BigDecimal(turn)
                        if (x > low + shift && x < high + shift) inside = true
                    }
                }
                val nearBoundary = solved.intervals.any { interval ->
                    val low = interval.lower!!.value.approximation!!.real
                    val high = interval.upper!!.value.approximation!!.real
                    (-4..4).any { turn ->
                        val shift = length * BigDecimal(turn)
                        (x - low - shift).magnitude < BigDecimal(BigInt.ONE, -3) ||
                            (x - high - shift).magnitude < BigDecimal(BigInt.ONE, -3)
                    }
                }
                if (!nearBoundary) {
                    assertEquals(holds(x), inside, "$text at x = $x")
                }
            }
        }
    }
}
