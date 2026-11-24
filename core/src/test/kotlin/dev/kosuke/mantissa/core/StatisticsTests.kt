package dev.kosuke.mantissa.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assertions.fail
import org.junit.jupiter.api.Test
import kotlin.math.abs
import kotlin.math.max

/**
 * Port of iOS `StatisticsTests.swift`: one- and two-variable statistics, regressions,
 * discrete and continuous distributions, and 100% parity across all sections of
 * `docs/reference-vectors/statistics-vectors.json`.
 */
class StatisticsTests {
    private fun loadVectors(): JsonValue.Obj =
        TestResources.loadJsonObject("statistics-vectors.json")

    private fun JsonValue.Obj.optionalIntList(key: String): List<Int>? =
        when (val v = fields[key]) {
            null, JsonValue.Null -> null
            is JsonValue.Arr -> v.items.map { (it as JsonValue.Num).raw.toInt() }
            else -> error("Field '$key' is not an int array: $v")
        }

    private fun JsonValue.Obj.optionalStringList(key: String): List<String>? =
        when (val v = fields[key]) {
            null, JsonValue.Null -> null
            is JsonValue.Arr -> v.items.map { (it as JsonValue.Str).value }
            else -> error("Field '$key' is not a string array: $v")
        }

    private fun JsonValue.Obj.requireStringList(key: String): List<String> =
        requireArray(key).map { (it as JsonValue.Str).value }

    private fun value(text: String): Expr = try {
        Calculator().evaluate(text).exact
    } catch (e: Exception) {
        fail("$text failed with $e")
    }

    private fun decimal(text: String): BigDecimal {
        val approx = Calculator().evaluate(text).approximation
        assertNotNull(approx, "$text has no decimal")
        return approx!!
    }

    private fun column(text: String): List<Expr> = when (val result = Calculator().compute(text)) {
        is Computation.MatrixValue -> result.matrix.entries
        is Computation.Number -> listOf(result.evaluation.exact)
        else -> fail("$text is not a column: $result")
    }

    private fun failure(text: String): CalculatorError? = try {
        Calculator().compute(text)
        null
    } catch (e: CalculatorException) {
        e.error
    }

    private fun vector(items: List<String>, row: Boolean = false): String =
        if (row) "[[${items.joinToString(",")}]]" else "[${items.joinToString(",") { "[$it]" }}]"

    private fun table(xs: List<String>, ys: List<String>): String =
        "[${xs.zip(ys).joinToString(",") { (x, y) -> "[$x,$y]" }}]"

    private fun report(text: String): Map<Report.Label, List<Expr>> {
        val result = Calculator().compute(text)
        assertTrue(result is Computation.ReportValue, "$text is not a report: $result")
        return (result as Computation.ReportValue).report.rows.associate { it.label to it.values }
    }

    private fun decimals(text: String, label: Report.Label): List<BigDecimal> {
        val result = Calculator().compute(text) as? Computation.ReportValue ?: return emptyList()
        return result.report.rows.firstOrNull { it.label == label }?.approximations ?: emptyList()
    }

    private fun agree(a: BigDecimal, b: BigDecimal, digits: Int = 45): Boolean {
        val tolerance = BigDecimal(BigInt.ONE, -digits)
        return (a - b).magnitude <= if (b.isZero) tolerance else b.magnitude * tolerance
    }

    // MARK: By hand

    @Test
    fun textbook() {
        val data = "2, 4, 4, 4, 5, 5, 7, 9"
        assertEquals(Expr.integer(8), value("count($data)"))
        assertEquals(Expr.integer(40), value("total($data)"))
        assertEquals(Expr.integer(232), value("sumsq($data)"))
        assertEquals(Expr.integer(5), value("mean($data)"))
        assertEquals(Expr.fraction(9, 2), value("median($data)"))
        assertEquals(Expr.integer(4), value("varp($data)"))
        assertEquals(Expr.integer(2), value("stdevp($data)"))
        assertEquals(Expr.fraction(32, 7), value("variance($data)"))
        assertEquals(Expr.fraction(32, 7).raisedTo(Expr.fraction(1, 2)), value("stdev($data)"))
        assertEquals(Expr.integer(2), value("min($data)"))
        assertEquals(Expr.integer(9), value("max($data)"))
        assertEquals(Expr.integer(7), value("range($data)"))
        assertEquals(listOf(Expr.integer(4)), column("mode($data)"))
    }

    @Test
    fun quartiles() {
        assertEquals(Expr.fraction(5, 2), value("quartile([[1],[2],[3],[4],[5],[6],[7],[8]], 1)"))
        assertEquals(Expr.fraction(9, 2), value("quartile([[1],[2],[3],[4],[5],[6],[7],[8]], 2)"))
        assertEquals(Expr.fraction(13, 2), value("quartile([[1],[2],[3],[4],[5],[6],[7],[8]], 3)"))
        assertEquals(Expr.fraction(5, 2), value("quartile([[1],[2],[3],[4],[5],[6],[7],[8],[9]], 1)"))
        assertEquals(Expr.fraction(15, 2), value("quartile([[1],[2],[3],[4],[5],[6],[7],[8],[9]], 3)"))
        assertEquals(Expr.integer(5), value("iqr(1,2,3,4,5,6,7,8,9)"))
        assertEquals(Expr.integer(7), value("quartile([[7]], 1)"))
        assertEquals(Expr.integer(9), value("quartile([[7],[9]], 3)"))
        assertEquals(Expr.integer(15), value("quartile([[7],[15],[36],[39],[40],[41]], 1)"))
        assertEquals(Expr.integer(40), value("quartile([[7],[15],[36],[39],[40],[41]], 3)"))
    }

    @Test
    fun percentiles() {
        assertEquals(Expr.fraction(5, 2), value("percentile([[1],[2],[3],[4]], 50)"))
        assertEquals(Expr.fraction(7, 4), value("percentile([[1],[2],[3],[4]], 25)"))
        assertEquals(Expr.integer(1), value("percentile([[1],[2],[3],[4]], 0)"))
        assertEquals(Expr.integer(4), value("percentile([[1],[2],[3],[4]], 100)"))
        assertEquals(Expr.fraction(45, 4), value("percentile([[10],[20]], 12.5)"))
    }

    @Test
    fun frequencies() {
        assertEquals(Expr.fraction(3, 2), value("mean([[1],[2],[3]], [[3],[0],[1]])"))
        assertEquals(Expr.integer(4), value("count([[1],[2],[3]], [[3],[0],[1]])"))
        assertEquals(Expr.integer(1), value("median([[1],[2],[3]], [[3],[0],[1]])"))
        assertEquals(listOf(Expr.integer(1)), column("mode([[1],[2],[3]], [[3],[0],[1]])"))
        assertEquals(Expr.integer(10_000_060), value("total([[10],[20]], [[1000000],[3]])"))
    }

    @Test
    fun modes() {
        assertEquals(listOf(Expr.integer(1), Expr.integer(3)), column("mode(3,1,3,1,2)"))
        assertEquals(listOf(Expr.integer(5)), column("mode(5,5,5)"))
        assertEquals(listOf(Expr.integer(7)), column("mode(7)"))
        assertEquals(CalculatorError.Math(MathError.NoMode), failure("mode(1,2,3)"))
        assertEquals(CalculatorError.Math(MathError.NoMode), failure("mode(1,1,2,2)"))
    }

    @Test
    fun sorting() {
        assertEquals(
            listOf(Expr.integer(1), Expr.integer(1), Expr.integer(2), Expr.integer(3)),
            column("sort(3,1,2,1)"),
        )
        assertEquals(
            listOf(Expr.integer(1), Expr.integer(2), Expr.integer(2)),
            column("sort([[2],[1]], [[2],[1]])"),
        )
        assertEquals(Expr.integer(4), value("mean(sort(4,2,6))"))
    }

    @Test
    fun exactData() {
        assertEquals(Expr.fraction(2, 3), value("mean(1/3, 2/3, 1)"))
        assertEquals(Expr.fraction(1, 5), value("mean(0.1, 0.2, 0.3)"))
        assertEquals(Expr.fraction(5, 4), value("varp(1, 2, 3, 4)"))
        assertEquals(
            Expr.fraction(3, 2) * Expr.integer(2).raisedTo(Expr.fraction(1, 2)),
            value("mean(√2, 2√2)"),
        )
        assertEquals(Expr.integer(2).raisedTo(Expr.fraction(1, 2)), value("median(√2, 3/2, 1)"))
        assertEquals(Expr.fraction(3, 2), value("max(√2, 3/2)"))
    }

    // MARK: Against the oracle

    @Test
    fun oneVariableOracle() {
        for (raw in loadVectors().requireArray("one")) {
            val item = raw as JsonValue.Obj
            val data = item.requireStringList("data")
            val frequencies = item.optionalIntList("frequencies")
            val forms = mutableListOf<String>()
            if (frequencies != null) {
                val counts = frequencies.map { it.toString() }
                forms.add("${vector(data)},${vector(counts)}")
                if (data.size <= Matrix.MAX_COLUMNS) {
                    forms.add("${vector(data, row = true)},${vector(counts, row = true)}")
                }
            } else {
                forms.add(data.joinToString(","))
                forms.add(vector(data))
                if (data.size <= Matrix.MAX_COLUMNS) {
                    forms.add(vector(data, row = true))
                }
            }
            val varianceExpected = item.optionalString("variance")
            val modesExpected = item.optionalStringList("modes")
            for (arguments in forms) {
                fun same(fn: String, expected: String) {
                    val got = value("$fn($arguments)")
                    val want = value(expected)
                    assertEquals(want, got, "$fn($arguments) = $got, expected $expected")
                }
                same("count", item.requireInt("count").toString())
                same("total", item.requireString("total"))
                same("sumsq", item.requireString("sumsq"))
                same("mean", item.requireString("mean"))
                same("median", item.requireString("median"))
                same("min", item.requireString("min"))
                same("max", item.requireString("max"))
                same("range", item.requireString("range"))
                same("varp", item.requireString("varp"))
                same("iqr", "(${item.requireString("q3")})-(${item.requireString("q1")})")
                if (varianceExpected != null) same("variance", varianceExpected)

                val popDev = value("stdevp($arguments)")
                assertEquals(value(item.requireString("varp")).raisedTo(Expr.fraction(1, 2)), popDev)
                if (varianceExpected != null) {
                    assertEquals(
                        value(varianceExpected).raisedTo(Expr.fraction(1, 2)),
                        value("stdev($arguments)"),
                    )
                } else {
                    assertEquals(CalculatorError.Math(MathError.InsufficientData), failure("stdev($arguments)"))
                }
                if (modesExpected != null) {
                    assertEquals(modesExpected.map { value(it) }, column("mode($arguments)"))
                } else {
                    assertEquals(CalculatorError.Math(MathError.NoMode), failure("mode($arguments)"))
                }
            }
            if (frequencies == null) {
                val vec = vector(data)
                assertEquals(value(item.requireString("q1")), value("quartile($vec, 1)"))
                assertEquals(value(item.requireString("median")), value("quartile($vec, 2)"))
                assertEquals(value(item.requireString("q3")), value("quartile($vec, 3)"))
                for (rawP in item.requireArray("percentiles")) {
                    val pObj = rawP as JsonValue.Obj
                    val p = pObj.requireString("p")
                    val expected = pObj.requireString("value")
                    assertEquals(
                        value(expected),
                        value("percentile($vec, $p)"),
                        "percentile $p of $data",
                    )
                }
            }
        }
    }

    @Test
    fun twoVariableOracle() {
        for (raw in loadVectors().requireArray("two")) {
            val item = raw as JsonValue.Obj
            val xs = item.requireStringList("x")
            val ys = item.requireStringList("y")
            val tbl = table(xs, ys)
            val separate = "${vector(xs)},${vector(ys)}"
            for (arguments in listOf(tbl, separate)) {
                assertEquals(value(item.requireString("cov")), value("cov($arguments)"))
                assertEquals(value(item.requireString("covp")), value("covp($arguments)"))
                assertEquals(value(item.requireString("slope")), value("slope($arguments)"))
                assertEquals(value(item.requireString("intercept")), value("intercept($arguments)"))
                val r = value("corr($arguments)")
                assertEquals(value(item.requireString("determination")), (r * r).expanded())
                assertEquals(item.requireInt("correlationSign"), r.numericSign)
            }
        }
    }

    // MARK: Regressions

    @Test
    fun polynomialOracle() {
        for (raw in loadVectors().requireArray("polynomials")) {
            val item = raw as JsonValue.Obj
            val xs = item.requireStringList("x")
            val ys = item.requireStringList("y")
            val degree = item.requireInt("degree")
            val coefficients = item.requireStringList("coefficients")
            val determination = item.optionalString("determination")
            val rows = report("polyreg(${table(xs, ys)}, $degree)")
            coefficients.forEachIndexed { power, expected ->
                assertEquals(
                    listOf(value(expected)),
                    rows[Report.Label.Coefficient(power)],
                    "degree $degree, coefficient of x^$power",
                )
            }
            if (determination != null) {
                assertEquals(
                    listOf(value(determination)),
                    rows[Report.Label.Determination],
                    "R² of degree $degree",
                )
            } else {
                assertNull(rows[Report.Label.Determination])
            }
            assertEquals(listOf(Expr.integer(xs.size)), rows[Report.Label.Count])
        }
    }

    @Test
    fun transformedOracle() {
        val kindToFn = mapOf(
            "exponential" to "expreg",
            "power" to "powreg",
            "logarithmic" to "logreg",
        )
        for (raw in loadVectors().requireArray("transformed")) {
            val item = raw as JsonValue.Obj
            val kind = item.requireString("kind")
            val fn = kindToFn.getValue(kind)
            val xs = item.requireStringList("x")
            val ys = item.requireStringList("y")
            val text = "$fn(${table(xs, ys)})"
            val expected = listOf(
                Report.Label.ParameterA to item.requireString("a"),
                Report.Label.ParameterB to item.requireString("b"),
                Report.Label.Correlation to item.requireString("r"),
                Report.Label.Determination to item.requireString("determination"),
            )
            for ((label, digits) in expected) {
                val got = decimals(text, label)
                val want = requireDecimal(digits)
                assertTrue(
                    got.size == 1 && agree(got[0], want),
                    "$kind $label: $got against $digits",
                )
            }
        }
    }

    @Test
    fun exactCurves() {
        val tol = BigDecimal(BigInt.ONE, -50)
        fun near(got: List<BigDecimal>, want: Int): Boolean =
            got.size == 1 && (got[0] - BigDecimal(want)).magnitude < tol

        val exponential = "expreg([[0,2],[1,6],[2,18],[3,54]])"
        assertTrue(near(decimals(exponential, Report.Label.ParameterA), 2))
        assertTrue(near(decimals(exponential, Report.Label.ParameterB), 3))
        assertTrue(near(decimals(exponential, Report.Label.Determination), 1))

        val power = "powreg([[1,3],[2,12],[4,48],[5,75]])"
        assertTrue(near(decimals(power, Report.Label.ParameterA), 3))
        assertTrue(near(decimals(power, Report.Label.ParameterB), 2))

        val logarithm = "logreg([[1,1],[2,1+2ln(2)],[4,1+4ln(2)],[8,1+6ln(2)]])"
        assertTrue(near(decimals(logarithm, Report.Label.ParameterA), 1))
        assertTrue(near(decimals(logarithm, Report.Label.ParameterB), 2))

        val parabola = report("polyreg([[0,3],[1,2],[2,3],[3,6]], 2)")
        assertEquals(listOf(Expr.integer(1)), parabola[Report.Label.Coefficient(2)])
        assertEquals(listOf(Expr.integer(-2)), parabola[Report.Label.Coefficient(1)])
        assertEquals(listOf(Expr.integer(3)), parabola[Report.Label.Coefficient(0)])
        assertEquals(listOf(Expr.integer(1)), parabola[Report.Label.Determination])
        assertEquals(listOf(value("x^2-2x+3")), parabola[Report.Label.Equation])

        // Verify Builder.regression directly produces evaluable curves and points (PlotContent wiring is in M1-4).
        val stmtLin = Parser.parse("linreg([[1,2],[2,4],[3,5],[4,4],[5,5]])") as Statement.Expression
        val callLin = stmtLin.syntax as Syntax.Call
        val builder = Builder()
        val (valsLin, vecsLin) = builder.quantities(callLin.arguments)
        val regLin = builder.regression(callLin.function, valsLin, vectors = vecsLin)
        assertEquals(5, regLin.data.count)
        val yAt3 = regLin.curve.substituting("x", Expr.integer(3))!!.approximation(20).doubleValue
        assertTrue(abs(yAt3 - (0.6 * 3.0 + 2.2)) < 1e-12)

        val stmtExp = Parser.parse("expreg([[0,2],[1,6],[2,18]])") as Statement.Expression
        val callExp = stmtExp.syntax as Syntax.Call
        val (valsExp, vecsExp) = builder.quantities(callExp.arguments)
        val regExp = builder.regression(callExp.function, valsExp, vectors = vecsExp)
        assertEquals(3, regExp.data.count)
        val expAt3 = regExp.curve.substituting("x", Expr.integer(3))!!.approximation(20).doubleValue
        assertTrue(abs(expAt3 - 54.0) < 1e-9)
    }

    @Test
    fun regressionErrors() {
        assertEquals(CalculatorError.Math(MathError.Domain), failure("expreg([[1,2],[2,0],[3,5]])"))
        assertEquals(CalculatorError.Math(MathError.Domain), failure("expreg([[1,2],[2,-1],[3,5]])"))
        assertEquals(CalculatorError.Math(MathError.Domain), failure("powreg([[0,2],[1,3],[2,5]])"))
        assertEquals(CalculatorError.Math(MathError.Domain), failure("logreg([[-1,2],[1,3],[2,5]])"))
        assertEquals(CalculatorError.Math(MathError.Domain), failure("polyreg([[1,2],[2,3],[3,5]], 7)"))
        assertEquals(CalculatorError.Math(MathError.Domain), failure("polyreg([[1,2],[2,3],[3,5]], 0)"))
        assertEquals(CalculatorError.Math(MathError.InsufficientData), failure("polyreg([[1,2],[2,3],[3,5]], 3)"))
        assertEquals(CalculatorError.Math(MathError.DegenerateData), failure("polyreg([[1,2],[1,3],[1,5],[1,7]], 2)"))
        assertNotNull(failure("polyreg([[1,2],[2,3],[3,5]])"))
        assertEquals(CalculatorError.Math(MathError.DegenerateData), failure("expreg([[2,2],[2,3],[2,5]])"))

        val flat = Calculator().compute("expreg([[1,5],[2,5],[3,5]])")
        assertTrue(flat is Computation.ReportValue, "no report")
        val report = (flat as Computation.ReportValue).report
        assertNull(report.rows.firstOrNull { it.label == Report.Label.Correlation })
        assertEquals(Report.Model.Exponential, report.model)
    }

    // MARK: Distributions

    @Test
    fun discreteOracle() {
        val all = loadVectors().requireObj("distributions")
        for (raw in all.requireArray("binomial")) {
            val item = raw as JsonValue.Obj
            val n = item.requireInt("n")
            val p = item.requireString("p")
            val k = item.requireInt("k")
            val q = item.requireString("q")
            val args = "$n, $p"
            assertEquals(value(item.requireString("pdf")), value("binompdf($args, $k)"), "binompdf $args, $k")
            assertEquals(value(item.requireString("cdf")), value("binomcdf($args, $k)"), "binomcdf $args, $k")
            assertEquals(Expr.integer(item.requireInt("inv")), value("binominv($args, $q)"), "binominv $args, $q")
        }
        for (raw in all.requireArray("geometric")) {
            val item = raw as JsonValue.Obj
            val p = item.requireString("p")
            val k = item.requireInt("k")
            val q = item.requireString("q")
            assertEquals(value(item.requireString("pdf")), value("geompdf($p, $k)"), "geompdf $p, $k")
            assertEquals(value(item.requireString("cdf")), value("geomcdf($p, $k)"), "geomcdf $p, $k")
            assertEquals(Expr.integer(item.requireInt("inv")), value("geominv($p, $q)"), "geominv $p, $q")
        }
        for (raw in all.requireArray("hypergeometric")) {
            val item = raw as JsonValue.Obj
            val args = "${item.requireInt("population")}, ${item.requireInt("successes")}, " +
                "${item.requireInt("drawn")}, ${item.requireInt("k")}"
            assertEquals(value(item.requireString("pdf")), value("hyperpdf($args)"), "hyperpdf $args")
            assertEquals(value(item.requireString("cdf")), value("hypercdf($args)"), "hypercdf $args")
        }
    }

    @Test
    fun poissonOracle() {
        val poisson = loadVectors().requireObj("distributions").requireArray("poisson")
        for (raw in poisson) {
            val item = raw as JsonValue.Obj
            val lambda = item.requireString("lambda")
            val k = item.requireInt("k")
            val q = item.requireString("q")
            val decay = "exp(-$lambda)"
            assertEquals(
                value("$decay*(${item.requireString("pdfFactor")})"),
                value("poissonpdf($lambda, $k)"),
                "poissonpdf $lambda, $k",
            )
            assertEquals(
                value("$decay*(${item.requireString("cdfFactor")})"),
                value("poissoncdf($lambda, $k)"),
                "poissoncdf $lambda, $k",
            )
            val pdf = decimal("poissonpdf($lambda, $k)")
            val cdf = decimal("poissoncdf($lambda, $k)")
            assertTrue(agree(pdf, requireDecimal(item.requireString("pdf"))), "pdf digits, $lambda, $k")
            assertTrue(agree(cdf, requireDecimal(item.requireString("cdf"))), "cdf digits, $lambda, $k")
            assertEquals(Expr.integer(item.requireInt("inv")), value("poissoninv($lambda, $q)"), "poissoninv $lambda, $q")
        }
    }

    @Test
    fun continuousOracle() {
        val all = loadVectors().requireObj("distributions")
        for (raw in all.requireArray("uniform")) {
            val item = raw as JsonValue.Obj
            val a = item.requireString("a")
            val b = item.requireString("b")
            val x = item.requireString("x")
            val p = item.requireString("p")
            val args = "$x, $a, $b"
            assertEquals(value(item.requireString("pdf")), value("uniformpdf($args)"), "uniformpdf $args")
            assertEquals(value(item.requireString("cdf")), value("uniformcdf($args)"), "uniformcdf $args")
            assertEquals(value(item.requireString("inv")), value("uniforminv($p, $a, $b)"), "uniforminv $p")
        }
        for (raw in all.requireArray("exponential")) {
            val item = raw as JsonValue.Obj
            val lambda = item.requireString("lambda")
            val checks = listOf(
                Triple("exponentialpdf", item.requireString("x"), item.requireString("pdf")),
                Triple("exponentialcdf", item.requireString("x"), item.requireString("cdf")),
                Triple("exponentialinv", item.requireString("p"), item.requireString("inv")),
            )
            for ((fn, arg, expected) in checks) {
                val text = "$fn($arg, $lambda)"
                val want = requireDecimal(expected)
                if (expected == "0" || want.isZero) {
                    assertTrue(decimal(text).isZero, text)
                } else {
                    assertTrue(agree(decimal(text), want), "$text against $expected")
                }
            }
        }
    }

    @Test
    fun distributionEdges() {
        assertEquals(Expr.ZERO, value("binompdf(5, 0.5, 2.5)"))
        assertEquals(Expr.ZERO, value("binompdf(5, 0.5, 6)"))
        assertEquals(Expr.ZERO, value("binompdf(5, 0.5, -1)"))
        assertEquals(Expr.ZERO, value("binomcdf(5, 0.5, -1)"))
        assertEquals(Expr.ONE, value("binomcdf(5, 0.5, 5)"))
        assertEquals(Expr.ONE, value("binomcdf(5, 0.5, 99)"))
        assertEquals(value("binomcdf(5, 0.5, 2)"), value("binomcdf(5, 0.5, 2.9)"))
        assertEquals(Expr.fraction(11, 16), value("binomcdf(4, 1/2, 2)"))
        assertEquals(Expr.ONE, value("binompdf(10, 0, 0)"))
        assertEquals(Expr.ONE, value("binompdf(10, 1, 10)"))
        assertEquals(Expr.ONE, value("binompdf(0, 0.3, 0)"))
        assertEquals(Expr.ZERO, value("binominv(10, 0.5, 0)"))
        assertEquals(Expr.integer(10), value("binominv(10, 0.5, 1)"))
        assertEquals(Expr.ONE, value("poissonpdf(0, 0)"))
        assertEquals(Expr.ZERO, value("poissonpdf(0, 3)"))
        assertEquals(Expr.ZERO, value("poissoncdf(3, -1)"))
        assertEquals(Expr.ZERO, value("geompdf(0.5, 0)"))
        assertEquals(Expr.ZERO, value("geomcdf(0.5, 0)"))
        assertEquals(Expr.ONE, value("geominv(0.5, 0)"))
        assertEquals(Expr.ZERO, value("hyperpdf(10, 4, 3, 5)"))
        assertEquals(Expr.ZERO, value("uniformpdf(5, 0, 4)"))
        assertEquals(Expr.ZERO, value("uniformcdf(-1, 0, 4)"))
        assertEquals(Expr.ONE, value("uniformcdf(5, 0, 4)"))
        assertEquals(Expr.fraction(1, 4), value("uniformpdf(4, 0, 4)"))
        assertEquals(Expr.ZERO, value("exponentialpdf(-1, 2)"))
        assertEquals(Expr.ZERO, value("exponentialcdf(0, 2)"))
        assertEquals(Expr.ZERO, value("exponentialinv(0, 2)"))

        assertEquals(Expr.fraction(5, 16), value("1 - binomcdf(4, 1/2, 2)"))
        assertEquals(value("1 - exp(-1)"), value("exponentialcdf(1, 1)"))
        assertEquals(Expr.ONE, value("2 * binompdf(2, 1/2, 1)"))

        assertEquals(CalculatorError.Math(MathError.Domain), failure("binompdf(5, 1.5, 2)"))
        assertEquals(CalculatorError.Math(MathError.Domain), failure("binompdf(5, -0.1, 2)"))
        assertEquals(CalculatorError.Math(MathError.Domain), failure("binompdf(-1, 0.5, 0)"))
        assertEquals(CalculatorError.Math(MathError.Domain), failure("binompdf(2.5, 0.5, 0)"))
        assertEquals(CalculatorError.Math(MathError.Overflow), failure("binompdf(2001, 0.5, 0)"))
        assertEquals(CalculatorError.Math(MathError.Unsupported), failure("binompdf(5, √2/2, 2)"))
        assertEquals(CalculatorError.Math(MathError.Domain), failure("binominv(5, 0.5, 1.1)"))
        assertEquals(CalculatorError.Math(MathError.Domain), failure("poissonpdf(-1, 2)"))
        assertEquals(CalculatorError.Math(MathError.Domain), failure("poissoninv(2, 1)"))
        assertEquals(CalculatorError.Math(MathError.Domain), failure("geompdf(0, 1)"))
        assertEquals(CalculatorError.Math(MathError.Domain), failure("geominv(0.5, 1)"))
        assertEquals(CalculatorError.Math(MathError.Domain), failure("hyperpdf(10, 11, 3, 1)"))
        assertEquals(CalculatorError.Math(MathError.Domain), failure("hyperpdf(10, 4, 11, 1)"))
        assertEquals(CalculatorError.Math(MathError.Domain), failure("uniformpdf(1, 2, 2)"))
        assertEquals(CalculatorError.Math(MathError.Domain), failure("uniforminv(1.5, 0, 1)"))
        assertEquals(CalculatorError.Math(MathError.Domain), failure("exponentialpdf(1, 0)"))
        assertEquals(CalculatorError.Math(MathError.Domain), failure("exponentialinv(1, 2)"))
        assertNotNull(failure("binompdf(5, 0.5)"))
        assertEquals(CalculatorError.Math(MathError.Unsupported), failure("binompdf(5, 0.5, x)"))
    }

    // MARK: Error function and normal distribution

    @Test
    fun errorFunctionAndQuantileViaCalculator() {
        val special = loadVectors().requireObj("special")
        for (raw in special.requireArray("erf")) {
            val item = raw as JsonValue.Obj
            val x = item.requireString("x")
            val erf = decimal("erf($x)")
            val erfc = decimal("erfc($x)")
            assertTrue(agree(erf, requireDecimal(item.requireString("erf"))), "erf($x) = $erf")
            assertTrue(agree(erfc, requireDecimal(item.requireString("erfc"))), "erfc($x) = $erfc")
        }
        for (raw in special.requireArray("probit")) {
            val item = raw as JsonValue.Obj
            val p = item.requireString("p")
            val typed = if (p.contains("e-")) "10^(-${p.split("-")[1]})" else p
            val z = decimal("probit($typed)")
            assertTrue(agree(z, requireDecimal(item.requireString("z"))), "probit($p) = $z")
        }
        for ((typed, p) in listOf("0.2" to "0.2", "0.0001" to "0.0001", "0.9" to "0.9", "10^(-40)" to "1e-40")) {
            val there = decimal("normalcdf(normalinv($typed))")
            assertTrue(agree(there, requireDecimal(p)), "Φ(Φ⁻¹($typed))")
        }
    }

    @Test
    fun normalOracle() {
        val special = loadVectors().requireObj("special")
        for (raw in special.requireArray("normal")) {
            val item = raw as JsonValue.Obj
            val x = item.requireString("x")
            val mu = item.requireString("mu")
            val sigma = item.requireString("sigma")
            val p = item.requireString("p")
            val args = "$x, $mu, $sigma"
            assertTrue(agree(decimal("normalpdf($args)"), requireDecimal(item.requireString("pdf"))), "normalpdf($args)")
            assertTrue(agree(decimal("normalcdf($args)"), requireDecimal(item.requireString("cdf"))), "normalcdf($args)")
            assertTrue(
                agree(decimal("normalinv($p, $mu, $sigma)"), requireDecimal(item.requireString("inv"))),
                "normalinv($p, $mu, $sigma)",
            )
        }
    }

    @Test
    fun errorFunctionExact() {
        assertEquals(Expr.ZERO, value("erf(0)"))
        assertEquals(Expr.ONE, value("erfc(0)"))
        assertEquals(value("-erf(x)"), value("erf(-x)"))
        assertEquals(Expr.ZERO, value("probit(1/2)"))
        assertEquals(Expr.fraction(1, 2), value("normalcdf(0)"))
        assertEquals(Expr.fraction(1, 2), value("normalcdf(5, 5, 3)"))
        assertEquals(Expr.integer(3), value("normalinv(0.5, 3, 2)"))
        assertEquals(value("1/√(2π)"), value("normalpdf(0)"))
        assertEquals(value("1/(3√(2π))"), value("normalpdf(2, 2, 3)"))

        assertEquals(value("2/√π * e^(-x^2)"), value("diff(erf(x), x)"))
        assertEquals(value("-2/√π * e^(-x^2)"), value("diff(erfc(x), x)"))
        assertEquals(value("4/√π * e^(-4x^2)"), value("diff(erf(2x), x)"))

        assertEquals(1, value("erf(1) + erfc(1)").numericSign)
        assertTrue(agree(decimal("erf(1) + erfc(1)"), BigDecimal(1)))
        assertTrue(agree(decimal("normalcdf(1.3) + normalcdf(-1.3)"), BigDecimal(1)))

        val tail = decimal("normalcdf(-30)")
        assertTrue(tail < requireDecimal("4.91e-198") && tail > requireDecimal("4.90e-198"))

        assertEquals(CalculatorError.Math(MathError.Domain), failure("probit(0)"))
        assertEquals(CalculatorError.Math(MathError.Domain), failure("probit(1)"))
        assertEquals(CalculatorError.Math(MathError.Domain), failure("probit(1.5)"))
        assertEquals(CalculatorError.Math(MathError.Domain), failure("normalcdf(1, 0, 0)"))
        assertEquals(CalculatorError.Math(MathError.Domain), failure("normalcdf(1, 0, -2)"))
        assertEquals(CalculatorError.Math(MathError.Domain), failure("normalinv(0, 0, 1)"))
        assertNull(failure("normalpdf(x)"))
        assertEquals(value("normalpdf(x)"), value("diff(normalcdf(x), x)"))
    }

    // MARK: Student's t, chi-squared, and F

    @Test
    fun studentChiSquaredFisherOracle() {
        val special = loadVectors().requireObj("special")
        val tables = listOf(
            "t" to special.requireArray("t"),
            "chisq" to special.requireArray("chisq"),
            "f" to special.requireArray("f"),
        )
        for ((name, rows) in tables) {
            for (raw in rows) {
                val row = raw as JsonValue.Obj
                val params = row.optionalString("nu")
                    ?: row.optionalString("k")
                    ?: "${row.optionalString("d1") ?: ""}, ${row.optionalString("d2") ?: ""}"
                val x = row.optionalString("x")
                val pdf = row.optionalString("pdf")
                val cdf = row.optionalString("cdf")
                val p = row.optionalString("p")
                val inv = row.optionalString("inv")
                if (x != null && pdf != null && cdf != null) {
                    val args = "$x, $params"
                    for ((kind, expected) in listOf("pdf" to pdf, "cdf" to cdf)) {
                        val got = decimal("$name$kind($args)")
                        val want = requireDecimal(expected)
                        if (want.isZero) {
                            assertTrue(got.isZero, "$name$kind($args)")
                        } else {
                            assertTrue(agree(got, want, digits = 40), "$name$kind($args) = $got, expected $expected")
                        }
                    }
                } else if (p != null && inv != null) {
                    val text = "${name}inv($p, $params)"
                    val got = decimal(text)
                    val want = requireDecimal(inv)
                    if (want.isZero) {
                        assertTrue(got.magnitude < BigDecimal(BigInt.ONE, -40), text)
                    } else {
                        assertTrue(agree(got, want, digits = 40), "$text = $got, expected $inv")
                    }
                }
            }
        }
    }

    @Test
    fun exactContinuous() {
        assertEquals(value("1 - exp(-3/2)"), value("chisqcdf(3, 2)"))
        val chiPlot = Calculator().plotFunctions("chisqcdf(x, 2)")
        assertEquals(1, chiPlot.size)
        assertTrue(abs(chiPlot[0].evaluate(3.0) - (1.0 - kotlin.math.exp(-1.5))) < 1e-14)
        val tail = decimal("chisqcdf(0.001, 30)")
        assertTrue(tail > requireDecimal("2.33e-62") && tail < requireDecimal("2.34e-62"))
        assertEquals(value("1 - exp(-1)*(1 + 1)"), value("chisqcdf(2, 4)"))
        assertEquals(value("erf(1)"), value("chisqcdf(2, 1)"))
        assertEquals(Expr.fraction(3, 4), value("fcdf(3, 2, 2)"))
        assertEquals(Expr.fraction(1, 2), value("fcdf(1, 4, 4)"))
        assertEquals(Expr.fraction(1, 2), value("tcdf(0, 2)"))
        assertEquals(value("1/2 + 1/(2*sqrt(3))"), value("tcdf(1, 2)"))
        assertEquals(value("1/2 - 1/(2*sqrt(3))"), value("tcdf(-1, 2)"))
        assertEquals(Expr.ZERO, value("tinv(0.5, 7)"))
        assertEquals(Expr.ZERO, value("chisqpdf(-1, 3)"))
        assertEquals(Expr.ZERO, value("fpdf(-1, 3, 4)"))
        assertEquals(Expr.ZERO, value("chisqpdf(0, 3)"))
        assertEquals(Expr.fraction(1, 2), value("chisqpdf(0, 2)"))
        assertEquals(Expr.ONE, value("fpdf(0, 2, 5)"))
        assertEquals(Expr.ZERO, value("chisqinv(0, 4)"))
        assertEquals(Expr.ZERO, value("finv(0, 3, 4)"))
        assertEquals(value("1/(π*(1+4))"), value("tpdf(2, 1)"))

        assertEquals(Expr.integer(24), value("gamma(5)"))
        assertEquals(value("√π"), value("gamma(1/2)"))
        assertEquals(value("3√π/4"), value("gamma(5/2)"))
        assertEquals(value("-2√π"), value("gamma(-1/2)"))
        assertEquals(1, value("gamma(1/3)").numericSign)

        for ((cdf, inverse, v) in listOf(
            Triple("tcdf", "tinv", "1.7"),
            Triple("chisqcdf", "chisqinv", "5.5"),
            Triple("fcdf", "finv", "2.2"),
        )) {
            val params = if (cdf == "fcdf") "5.5, 8.25" else "6.5"
            val there = decimal("$inverse($cdf($v, $params), $params)")
            assertTrue(agree(there, requireDecimal(v), digits = 40), "$inverse($cdf($v))")
        }

        assertEquals(CalculatorError.Math(MathError.Domain), failure("tcdf(1, 0)"))
        assertEquals(CalculatorError.Math(MathError.Domain), failure("tcdf(1, -3)"))
        assertEquals(CalculatorError.Math(MathError.Domain), failure("chisqcdf(1, 0)"))
        assertEquals(CalculatorError.Math(MathError.Domain), failure("fcdf(1, 0, 3)"))
        assertEquals(CalculatorError.Math(MathError.Domain), failure("tinv(1, 5)"))
        assertEquals(CalculatorError.Math(MathError.Domain), failure("tinv(0, 5)"))
        assertEquals(CalculatorError.Math(MathError.Domain), failure("chisqinv(1, 5)"))
        assertEquals(CalculatorError.Math(MathError.Domain), failure("finv(-0.1, 2, 3)"))
        assertEquals(CalculatorError.Math(MathError.NoValue), failure("chisqpdf(0, 1)"))
        assertEquals(CalculatorError.Math(MathError.Domain), failure("gamma(0)"))
        assertEquals(CalculatorError.Math(MathError.Domain), failure("gamma(-3)"))
        assertEquals(CalculatorError.Math(MathError.Domain), failure("gammainc(0, 1)"))
        assertEquals(CalculatorError.Math(MathError.Domain), failure("betainc(1.5, 1, 1)"))
    }

    @Test
    fun powerTower() {
        val started = System.nanoTime()
        assertThrows(Exception::class.java) { Calculator().solve("exp((e^7!))<=0.5") }
        val kept = Calculator().evaluate("exp(e^7!)")
        assertNull(kept.approximation)
        val elapsedSec = (System.nanoTime() - started) / 1e9
        assertTrue(elapsedSec < 20.0, "it should have given up long before this ($elapsedSec s)")
    }

    // MARK: Reports

    @Test
    fun summaryReport() {
        val rows = report("stats(2, 4, 4, 4, 5, 5, 7, 9)")
        assertEquals(listOf(Expr.integer(8)), rows[Report.Label.Count])
        assertEquals(listOf(Expr.integer(5)), rows[Report.Label.Mean])
        assertEquals(listOf(Expr.integer(40)), rows[Report.Label.Sum])
        assertEquals(listOf(Expr.integer(232)), rows[Report.Label.SumOfSquares])
        assertEquals(listOf(Expr.integer(2)), rows[Report.Label.PopulationDeviation])
        assertEquals(listOf(Expr.fraction(32, 7).raisedTo(Expr.fraction(1, 2))), rows[Report.Label.SampleDeviation])
        assertEquals(listOf(Expr.integer(2)), rows[Report.Label.Minimum])
        assertEquals(listOf(Expr.integer(4)), rows[Report.Label.FirstQuartile])
        assertEquals(listOf(Expr.fraction(9, 2)), rows[Report.Label.Median])
        assertEquals(listOf(Expr.integer(6)), rows[Report.Label.ThirdQuartile])
        assertEquals(listOf(Expr.integer(9)), rows[Report.Label.Maximum])
        assertEquals(listOf(Expr.integer(4)), rows[Report.Label.Mode])

        val single = report("stats(5)")
        assertNull(single[Report.Label.SampleDeviation])
        assertEquals(listOf(Expr.integer(5)), single[Report.Label.Mode])
        assertNull(report("stats(1, 2, 3)")[Report.Label.Mode])
    }

    @Test
    fun lineReport() {
        val rows = report("linreg([[1,2],[2,4],[3,5],[4,4],[5,5]])")
        assertEquals(listOf(Expr.fraction(3, 5)), rows[Report.Label.Slope])
        assertEquals(listOf(Expr.fraction(11, 5)), rows[Report.Label.Intercept])
        assertEquals(listOf(Expr.fraction(3, 5) * Expr.Symbol("x") + Expr.fraction(11, 5)), rows[Report.Label.Equation])
        assertEquals(listOf(Expr.fraction(3, 5)), rows[Report.Label.Determination])
        assertEquals(listOf(Expr.integer(5)), rows[Report.Label.Count])
        assertEquals(listOf(Expr.fraction(3, 5).raisedTo(Expr.fraction(1, 2))), rows[Report.Label.Correlation])

        val falling = report("linreg([[1,5],[2,3],[3,2]])")
        assertEquals(listOf(Expr.fraction(-3, 2)), falling[Report.Label.Slope])
        assertEquals(listOf(Expr.fraction(19, 3)), falling[Report.Label.Intercept])
        assertEquals(-1, falling[Report.Label.Correlation]?.firstOrNull()?.numericSign)
    }

    // MARK: Edges

    @Test
    fun errors() {
        assertEquals(CalculatorError.Math(MathError.InsufficientData), failure("stdev(5)"))
        assertEquals(CalculatorError.Math(MathError.InsufficientData), failure("variance(1)"))
        assertEquals(CalculatorError.Math(MathError.InsufficientData), failure("linreg([[1,2]])"))
        assertEquals(CalculatorError.Math(MathError.DegenerateData), failure("slope([[1],[1],[1]], [[1],[2],[3]])"))
        assertEquals(CalculatorError.Math(MathError.DegenerateData), failure("corr([[1],[2],[3]], [[5],[5],[5]])"))
        assertEquals(CalculatorError.Math(MathError.DimensionMismatch), failure("mean([[1,2],[3,4]])"))
        assertEquals(CalculatorError.Math(MathError.DimensionMismatch), failure("cov([[1],[2],[3]], [[1],[2]])"))
        assertEquals(CalculatorError.Math(MathError.DimensionMismatch), failure("mean([[1],[2]], [[1],[2],[3]])"))
        assertEquals(CalculatorError.Math(MathError.Domain), failure("mean([[1],[2]], [[1/2],[1]])"))
        assertEquals(CalculatorError.Math(MathError.Domain), failure("mean([[1],[2]], [[-1],[1]])"))
        assertEquals(CalculatorError.Math(MathError.InsufficientData), failure("mean([[1],[2]], [[0],[0]])"))
        assertEquals(CalculatorError.Math(MathError.Domain), failure("quartile([[1],[2],[3]], 4)"))
        assertEquals(CalculatorError.Math(MathError.Domain), failure("percentile([[1],[2],[3]], 101)"))
        assertEquals(CalculatorError.Math(MathError.Domain), failure("percentile([[1],[2],[3]], -1)"))
        assertEquals(CalculatorError.Math(MathError.Unsupported), failure("mean(x, 2)"))
        assertEquals(CalculatorError.Math(MathError.Unsupported), failure("mean(i, 2)"))
        assertEquals(CalculatorError.Math(MathError.Unsupported), failure("stats(1,2,3) + 1"))
        assertEquals(CalculatorError.Math(MathError.Unsupported), failure("2 * linreg([[1,2],[2,3]])"))
        assertNotNull(failure("mean()"))
    }

    @Test
    fun inFormulas() {
        assertEquals(Expr.integer(5), value("2*mean(1,2,3)+1"))
        assertEquals(Expr.integer(4), value("mean(1,2,3)^2"))
        assertEquals(value("√4"), value("√varp(2,4,4,4,5,5,7,9)"))
        assertEquals(Expr.integer(2), value("max(mean(1,3), median(1,2,9))"))
        val letters = Calculator().compute("D = [[1],[2],[6]]\nmean(D)")
        assertTrue(letters is Computation.Lines, "not a worksheet")
        val last = (letters as Computation.Lines).lines.last()
        assertEquals(Quantity.Scalar(Expr.integer(3)), last.quantity)
    }

    @Test
    fun sizes() {
        val long = (1..200).joinToString(",") { "[$it]" }
        assertEquals(Expr.fraction(201, 2), value("mean([$long])"))
        assertEquals(Expr.integer(200), value("count([$long])"))
        val tooLong = (1..201).joinToString(",") { "[$it]" }
        assertNotNull(failure("mean([$tooLong])"))
        assertEquals(CalculatorError.Math(MathError.Overflow), failure("[$long] * [$long]^T"))
        assertEquals(CalculatorError.Math(MathError.DimensionMismatch), failure("det([$long])"))
        val hundred = (1..100).joinToString(",") { it.toString() }
        assertEquals(Expr.integer(100), value("count($hundred)"))
        assertNotNull(failure("count($hundred,101)"))
    }

    @Test
    fun worksheetData() {
        val result = Calculator().compute("X = [[1],[2],[3],[4]]\nY = [[2],[4],[5],[8]]\nslope(X, Y)")
        assertTrue(result is Computation.Lines, "not a worksheet")
        val last = (result as Computation.Lines).lines.last()
        assertEquals(Quantity.Scalar(Expr.fraction(19, 10)), last.quantity)
    }

    @Test
    fun sortingCloseValuesAndFrequencyErrorPrecedence() {
        // Close rational vs nearby irrational must remain ascending and merge equal forms.
        assertEquals(1, value("range(1/3, 1/3 + √2/10^55)").numericSign)
        assertEquals(1, value("range(1, 1 - √2/10^60)").numericSign)
        assertEquals(listOf(Expr.fraction(2, 3)), column("mode(2/3, 2/3 + 10^(-55), 2/3*(sin(1)^2 + cos(1)^2))"))
        assertEquals(listOf(Expr.ONE), column("mode(1, sin(1)^2 + cos(1)^2, 1 + 10^(-120))"))
        assertEquals(listOf(Expr.integer(2).raisedTo(Expr.fraction(1, 2))), column("mode(√2, √2 + 10^(-51), √2)"))

        // Frequency parsing validates all frequencies (Domain) and data (Unsupported) before MAX_COUNT Overflow.
        assertEquals(CalculatorError.Math(MathError.Domain), failure("mean([[1],[2]], [[3000000000],[-1]])"))
        assertEquals(CalculatorError.Math(MathError.Domain), failure("mean([[1],[2]], [[3000000000],[1/2]])"))
        assertEquals(CalculatorError.Math(MathError.Unsupported), failure("mean([[x],[2]], [[3000000000],[1]])"))
        assertEquals(CalculatorError.Math(MathError.Overflow), failure("mean([[1],[2]], [[3000000000],[1]])"))
    }

    @Test
    fun regressionPlot() {
        val content = Calculator().plotContent("linreg([[1,2],[2,4],[3,5],[4,4],[5,5]])")
        assertEquals(5, content.points.size)
        assertEquals(1, content.functions.size)
        assertTrue(abs(content.functions[0].evaluate(3.0) - (0.6 * 3.0 + 2.2)) < 1e-12)
        val window = PlotViewport.fit(content)
        for (point in content.points) {
            assertTrue(window.xMin < point.x && point.x < window.xMax && window.yMin < point.y && point.y < window.yMax)
        }
        val curve = Calculator().plotContent("expreg([[0,2],[1,6],[2,18]])")
        assertEquals(3, curve.points.size)
        assertTrue(abs(curve.functions[0].evaluate(3.0) - 54.0) < 1e-9)
        assertTrue(Calculator().plotContent("expreg([[0,-2],[1,6]])").isEmpty)
        assertTrue(Calculator().plotContent("mean(1,2,3)").isEmpty)
    }

    @Test
    fun normalPlots() {
        val bell = Calculator().plotFunctions("normalpdf(x, 1, 2)")
        assertEquals(1, bell.size)
        assertTrue(abs(bell[0].evaluate(1.0) - 1.0 / (2.0 * kotlin.math.sqrt(2.0 * kotlin.math.PI))) < 1e-15)
        val cdf = Calculator().plotFunctions("normalcdf(x)")
        assertEquals(1, cdf.size)
        assertTrue(abs(cdf[0].evaluate(0.0) - 0.5) < 1e-15)
        assertTrue(abs(cdf[0].evaluate(1.96) - 0.9750021048517795) < 1e-14)
        val quantile = Calculator().plotFunctions("normalinv(x)")
        assertEquals(1, quantile.size)
        assertTrue(abs(quantile[0].evaluate(0.975) - 1.959963984540054) < 1e-12)
        assertTrue(quantile[0].evaluate(1.5).isNaN())
    }
}
