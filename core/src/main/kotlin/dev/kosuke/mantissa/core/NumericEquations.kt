package dev.kosuke.mantissa.core

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Real solutions of an equation that has no closed form (`e^x = x + 2`, `x = cos x`, `2^x = x²`), as decimals.
 *
 * The function is sampled between −100 and 100, a sign change or a touching of zero is spotted and located in `Double`
 * (the same machinery that marks the roots of a graph), and each root is refined by Newton's method in 60 digits. A root
 * that is a simple fraction is given as that fraction. It is also sampled, more coarsely, out to ±10⁴ and ±10⁸, so that a
 * root beyond the window is not left out of the list (`ln x > x/1000` ends at 9118). An equation with no root found is
 * not reported as having none, and one with very many, or one that repeats for ever, is not solved: a list would be only
 * a part of the answer; so is one that the poles of Γ give solutions without end ([hasSolutionsAtEveryPole]). Where
 * going far out would take practically for ever ([isCostlyFarOut]), only the window is sampled.
 */
internal object NumericEquations {
    const val WINDOW: Double = 100.0

    /** The stretches beyond the window, on either side, each sampled as finely as the window. */
    private val farther = listOf(100.0 to 1e4, 1e4 to 1e8)
    private const val MAX_ROOTS: Int = 30
    private const val SAMPLES: Int = 8000
    private const val POLE = "pole"

    fun solve(expression: Expr, variable: String): List<SolvedValue>? {
        val plotted = if (variable == "x") {
            expression
        } else {
            expression.substituting(variable, Expr.Symbol("x"))
        } ?: return null
        if (plotted.freeSymbols != setOf("x") || repeats(plotted) || hasSolutionsAtEveryPole(plotted)) return null

        val function = PlotFunction(plotted)
        val points = PlotAnalysis.points(listOf(function), from = -WINDOW, to = WINDOW, samples = SAMPLES)
        val found = points.filter { it.kind == PlotPoint.Kind.Root }.map { it.x }.toMutableList()
        val turns = points.filter { it.kind == PlotPoint.Kind.Minimum || it.kind == PlotPoint.Kind.Maximum }.map { it.x }
        for (x in hiddenRoots(DoubleCompiler.compile(plotted), turns)) {
            if (found.none { abs(it - x) < 1e-7 * max(abs(it), abs(x)) + 1e-14 }) found.add(x)
        }
        for ((near, far) in if (isCostlyFarOut(plotted)) emptyList() else farther) {
            for ((from, to) in listOf(-far to -near, near to far)) {
                if (found.size > MAX_ROOTS) break
                val beyond = PlotAnalysis.points(listOf(function), from = from, to = to, samples = SAMPLES)
                    .filter { it.kind == PlotPoint.Kind.Root && abs(it.x) > near }
                    .map { it.x }
                found.addAll(beyond.filter { x -> found.none { abs(it - x) < 1e-7 * abs(x) } })
            }
        }
        if (found.isEmpty() || found.size > MAX_ROOTS) return null

        val values = ArrayList<SolvedValue>()
        for (x in found) {
            val start = BigDecimal.parse(x.toString()) ?: continue
            val refined = refine(expression, variable, start = start) ?: continue
            val value = simpleFraction(refined, expression, variable)
                ?: SolvedValue(exact = null, approximation = ComplexDecimal(real = refined))
            if (TranscendentalSolver.verifies(value, expression, variable)) {
                values.add(value)
            }
        }
        return if (values.isEmpty()) null else EquationSolver.sortedAndDistinct(values)
    }

    /**
     * Whether `x` is a shape of an incomplete gamma or beta function. One value of those costs more the larger the shape
     * (`gammaincinv(x, 1/2)` near 10⁶ takes seconds), so thousands of samples far out would not finish.
     */
    private fun isCostlyFarOut(expression: Expr): Boolean = expression.collectAll { part ->
        part is Expr.Function && when (part.function) {
            MathFunction.Gammainc, MathFunction.Gammaincinv -> part.arguments[0].contains("x")
            MathFunction.Betainc, MathFunction.Betaincinv -> part.arguments.drop(1).any { it.contains("x") }
            else -> false
        }
    }.isNotEmpty()

    /**
     * Whether Γ of the unknown gives solutions without end (`gamma(x) = 1`). Beside each of its poles Γ takes every large
     * value of either sign, so there is a root by every pole far out at which the rest of the equation can be met by some
     * value of Γ. Such pairs are closer to the pole than the samples, which would list only the first few.
     */
    private fun hasSolutionsAtEveryPole(expression: Expr): Boolean {
        val atoms = expression.collect { part ->
            part is Expr.Function && part.function == MathFunction.Gamma && part.arguments[0].contains("x")
        }
        val atom = atoms.singleOrNull() as? Expr.Function ?: return false
        val argument = atom.arguments[0].polynomial("x") ?: return false
        if (argument.degree != 1) return false
        val offset = argument.coefficients[0].realValue?.doubleValue ?: return false
        val slope = argument.coefficients[1].realValue?.doubleValue ?: return false
        val rest = expression.replacing { if (it == atom) Expr.Symbol(POLE) else null } ?: return false
        if (rest.contains("x") && rest.freeSymbols != setOf("x", POLE)) return false
        val atValue = DoubleCompiler.compilePlane(rest, x = "x", y = POLE)
        val sizes = listOf(-12.0, -6.0, -3.0, -1.0, 0.0, 1.0, 3.0, 6.0, 12.0, 30.0, 100.0).map { 10.0.pow(it) }
        return listOf(100, 101, 1000, 1001).any { pole ->
            val x = (-pole - offset) / slope
            // Negative and positive values apart: a change of sign through 0 may be a pole of `1/Γ`, not a root.
            listOf(sizes.map { -it }, sizes).any { values ->
                val results = values.map { atValue(x, it) }.filter { it.isFinite() }
                results.any { it < 0 } && results.any { it > 0 } || results.any { it == 0.0 }
            }
        }
    }

    /** Whether `x` appears only inside sines, cosines and tangents: whatever is true somewhere is true again and again. */
    private fun repeats(expression: Expr): Boolean {
        val outside = expression.replacing { part ->
            if (part !is Expr.Function ||
                part.function !in setOf(MathFunction.Sin, MathFunction.Cos, MathFunction.Tan) ||
                part.arguments[0].polynomial("x")?.degree != 1
            ) {
                return@replacing null
            }
            Expr.Symbol("periodic")
        }
        return outside != null && !outside.contains("x")
    }

    /**
     * The roots that even sampling steps over: close to where the function starts to be defined (`ln²x + 8 ln x + 1` is
     * zero at 0.00035), close to zero, and two of them on either side of a turn. Looked for at distances that shrink by
     * powers of ten.
     */
    private fun hiddenRoots(f: RealFunction, turns: List<Double>): List<Double> {
        val step = 2 * WINDOW / (SAMPLES - 1)
        val centres = ArrayList<Double>()
        centres.add(0.0)
        centres.addAll(turns)
        var previous = -WINDOW
        var isDefined = f(previous).isFinite()
        for (index in 1 until SAMPLES) {
            if (centres.size >= 100) break
            val x = -WINDOW + index * step
            if (f(x).isFinite() != isDefined) {
                var inside = if (isDefined) previous else x
                var outside = if (isDefined) x else previous
                repeat(100) {
                    val middle = (inside + outside) / 2
                    if (f(middle).isFinite()) inside = middle else outside = middle
                }
                centres.add(inside)
                isDefined = !isDefined
            }
            previous = x
        }

        val roots = ArrayList<Double>()
        for (centre in centres.take(100)) {
            for (side in doubleArrayOf(-1.0, 1.0)) {
                // From one step away down to 10⁻¹⁵ of a step, four points to each power of ten.
                var outer = Sample(centre + side * step, f(centre + side * step))
                var before = outer
                var distance = step
                repeat(60) {
                    distance *= 0.5623413251903491
                    val inner = Sample(centre + side * distance, f(centre + side * distance))
                    if (outer.y.isFinite() && inner.y.isFinite() && outer.y * inner.y < 0) {
                        bisected(f, outer, inner)?.let { roots.add(it) }
                    }
                    // A dip toward zero between samples of one sign may cross it twice.
                    if (before.y * outer.y > 0 && outer.y * inner.y > 0 && abs(outer.y) < abs(before.y) &&
                        abs(outer.y) < abs(inner.y)
                    ) {
                        val across = crossing(f, before.x, inner.x, if (outer.y < 0) -1.0 else 1.0)
                        if (across != null) {
                            bisected(f, before, across)?.let { roots.add(it) }
                            bisected(f, across, inner)?.let { roots.add(it) }
                        }
                    }
                    before = outer
                    outer = inner
                }
            }
        }
        return roots
    }

    /**
     * A point between [a] and [b] where a function of the sign [sign] at both has the other one, found by closing in on
     * its extremum.
     */
    private fun crossing(f: RealFunction, a: Double, b: Double, sign: Double): Sample? {
        var low = min(a, b)
        var high = max(a, b)
        repeat(100) {
            val first = low + (high - low) / 3
            val second = high - (high - low) / 3
            val u = f(first) * sign
            val v = f(second) * sign
            if (!u.isFinite() || !v.isFinite()) return null
            if (u < 0) return Sample(first, u * sign)
            if (v < 0) return Sample(second, v * sign)
            if (u < v) high = second else low = first
        }
        return null
    }

    /** The zero between two points of opposite signs, or `null` when the sign changes at a pole. */
    private fun bisected(f: RealFunction, a: Sample, b: Sample): Double? {
        var low = a.x
        var lowValue = a.y
        var high = b.x
        for (step in 0 until 200) {
            val middle = (low + high) / 2
            val value = f(middle)
            if (value == 0.0) return middle
            if (!value.isFinite()) return null
            if ((value < 0) == (lowValue < 0)) {
                low = middle
                lowValue = value
            } else {
                high = middle
            }
        }
        val x = (low + high) / 2
        return if (abs(f(x)) <= 1e-6 * max(abs(a.y), abs(b.y))) x else null
    }

    /**
     * A fraction that the numbers only come very close to is not a root: what is left over does not go away with more
     * digits (`e^x = x + 200` leaves `e^−200` at −200).
     */
    private fun isExactRoot(value: Expr, expression: Expr, variable: String): Boolean {
        val substituted = expression.substituting(variable, value) ?: return false
        if (substituted.isZero) return true
        fun leftOver(precision: Int): BigDecimal? = try {
            substituted.approximation(precision = precision)
        } catch (_: MathException) {
            null
        }
        val fine = leftOver(80) ?: return false
        val finer = leftOver(160) ?: return false
        val order = finer.decimalOrder ?: return true
        return order < (fine.decimalOrder ?: -100) - 40
    }

    private data class Sample(
        val x: Double,
        val y: Double,
    )

    private fun refine(expression: Expr, variable: String, start: BigDecimal): BigDecimal? {
        fun value(x: BigDecimal): BigDecimal? {
            val result = try {
                expression.approximation(precision = 60, values = mapOf(variable to x))
            } catch (_: MathException) {
                return null
            }
            val order = result.decimalOrder
            if (order != null && abs(order) > 1000) return null
            return result
        }

        var x = start
        repeat(10) {
            val f = value(x) ?: return null
            if (f.isZero) return x
            val step = BigDecimal(BigInt.ONE, -25) * maxOf(BigDecimal(1), x.magnitude)
            val f1 = value(x.adding(step, precision = 70)) ?: return x
            val slope = try {
                f1.adding(-f, precision = 70).dividedBy(step, precision = 60)
            } catch (_: MathException) {
                return x
            }
            if (slope.isZero) return x
            val change = try {
                f.dividedBy(slope, precision = 60)
            } catch (_: MathException) {
                return x
            }
            val next = x.adding(-change, precision = 70)
            if (next.adding(-x, precision = 70).magnitude <
                BigDecimal(BigInt.ONE, -45) * maxOf(BigDecimal(1), x.magnitude)
            ) {
                return next.roundedToSignificantDigits(50)
            }
            x = next
        }
        return x.roundedToSignificantDigits(50)
    }

    private fun simpleFraction(root: BigDecimal, expression: Expr, variable: String): SolvedValue? {
        for (denominator in 1..24) {
            val scaled = root * BigDecimal(denominator)
            val nearest = scaled.roundedToPlaces(0)
            // Where the curve only touches the axis (`e^x = x + 1`) the root comes out to few digits, so anything close
            // is tried: what decides is whether the fraction solves the equation exactly.
            if ((scaled - nearest).magnitude >= BigDecimal(BigInt.ONE, -6)) continue
            val exactRational = Rational(nearest.floor, BigInt(denominator))
            val exact = Expr.Number(exactRational)
            val candidate = SolvedValue(
                exact = exact,
                approximation = ComplexDecimal(real = BigDecimal.fromRational(exactRational, precision = 50)),
            )
            if (TranscendentalSolver.verifies(candidate, expression, variable) &&
                isExactRoot(exact, expression, variable)
            ) {
                return candidate
            }
        }
        return null
    }
}
