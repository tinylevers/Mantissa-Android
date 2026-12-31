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

    /** A root nearer 0 than this is given only when its digits are shown to be right beside its own size. */
    private val tiny = BigDecimal(BigInt.ONE, -25)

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
        val missed = ArrayList<Double>()
        var unsure = false
        fun root(from: BigDecimal): SolvedValue? = root(expression, variable, from) { unsure = true }
        // A root at 0 is found only to the accuracy of the bisection. From there Newton's method gains 25 digits a step,
        // too few for a root such as that of x·eˣ = 10⁻⁸⁰⁰, so it starts at 0 where there is a value at 0.
        val zeroHasValue = valueAt(expression, variable, BigDecimal(0), precision = 60) != null
        for (x in found) {
            val start = if (abs(x) < 1e-14 && zeroHasValue) BigDecimal(0) else BigDecimal.parse(x.toString()) ?: continue
            val value = root(start)
            if (value != null) {
                values.add(value)
                // At a turn the curve may cross twice, so close together that the samples saw one zero: the other root is
                // looked for as far on the other side.
                val first = value.approximation?.real
                if (first != null && turns.any { abs(it - x) <= 1e-9 * max(1.0, abs(x)) }) {
                    root(start + start - first)?.let(values::add)
                }
                continue
            }
            // Newton's method flies off from the very turn of a curve that only comes close to the axis: start beside it,
            // on either side.
            val beside = if (valueAt(expression, variable, start, precision = 60) == null) {
                emptyList()
            } else {
                val aside = BigDecimal(BigInt.ONE, -7) * maxOf(BigDecimal(1), start.magnitude)
                listOf(start + aside, start - aside).mapNotNull(::root)
            }
            if (beside.isEmpty()) missed.add(x) else values.addAll(beside)
        }
        // Where the curve crosses at a value too small or too large to work out (`e^(3628800(x−e)) = x/7` just above 0)
        // there is a root that cannot be given, and a list without it would be only a part of the answer.
        val inDoubles = DoubleCompiler.compile(plotted)
        if (missed.any { x -> crosses(expression, variable, inDoubles, x) && values.none { isNear(it, x) } }) return null
        // Something is zero, or close to it, next to 0, and no root there could be given: a list would be only a part of
        // the answer.
        if (unsure && values.none { it.approximation?.real?.let { real -> real.magnitude < tiny } == true }) return null
        return if (values.isEmpty()) null else EquationSolver.sortedAndDistinct(values)
    }

    /** Whether the value has opposite signs on either side of [x], both in `Double` and where it can be worked out. */
    private fun crosses(expression: Expr, variable: String, inDoubles: RealFunction, x: Double): Boolean {
        val aside = 1e-9 * max(1.0, abs(x))
        val low = inDoubles(x - aside)
        val high = inDoubles(x + aside)
        if (!(low < 0 && high > 0 || low > 0 && high < 0)) return false
        fun value(at: Double): BigDecimal? =
            BigDecimal.parse(at.toString())?.let { valueAt(expression, variable, it, precision = 60) }
        val below = value(x - aside) ?: return true
        val above = value(x + aside) ?: return true
        return below.isZero || above.isZero || below.isNegative != above.isNegative
    }

    private fun isNear(value: SolvedValue, x: Double): Boolean {
        val approximation = value.approximation?.real ?: return false
        return abs(approximation.doubleValue - x) <= 1e-6 * max(1.0, abs(x))
    }

    /**
     * The root that Newton's method reaches from [start], or `null` when it reaches none. [onUnsure] is told when it ends so
     * near 0 that its digits cannot be told (`cosh x = 1 + 10⁻⁷⁰`).
     */
    private fun root(expression: Expr, variable: String, start: BigDecimal, onUnsure: () -> Unit): SolvedValue? {
        val newton = refine(expression, variable, start = start) ?: return null
        var refined = newton.root
        var exact: SolvedValue? = null
        if (!newton.settled) {
            val touched = touching(expression, variable, refined)
            if (touched != null) {
                refined = touched
            } else {
                // Still on the way somewhere, or in a tail that only comes close to the axis, however close: not a root,
                // unless a fraction beside it solves the equation exactly or the value changes sign there.
                exact = simpleFraction(refined, expression, variable)
                if (exact == null && !changesSign(expression, variable, refined)) return null
            }
        }
        val solved = exact
            ?: simpleFraction(refined, expression, variable)
            ?: SolvedValue(exact = null, approximation = ComplexDecimal(real = refined))
        // An underflow looks like zero to every check: a point where the value cannot be worked out is not a root.
        val at = solved.approximation?.real ?: return null
        if (valueAt(expression, variable, at, precision = 60) == null) return null
        if (!TranscendentalSolver.verifies(solved, expression, variable)) return null
        // Next to 0 a small value is no sign of a root: the value has to change sign within a part in a million of it.
        if (solved.exact == null && at.magnitude < tiny &&
            (hasGamma(expression) || !changesSignBeside(expression, variable, at))
        ) {
            onUnsure()
            return null
        }
        return solved
    }

    /**
     * Whether a gamma or beta function is in the expression. They are not worked out to the hundreds of digits that a root
     * next to 0 takes (`Γ(x + 1) − 1 + x = 10⁻³⁰⁰`).
     */
    private fun hasGamma(expression: Expr): Boolean = expression.collectAll { part ->
        part is Expr.Function && part.function in setOf(
            MathFunction.Gamma, MathFunction.Gammainc, MathFunction.Gammaincinv,
            MathFunction.Betainc, MathFunction.Betaincinv,
        )
    }.isNotEmpty()

    /** Whether the value has opposite signs, neither of them zero, a part in a million below and above [x]. */
    private fun changesSignBeside(expression: Expr, variable: String, x: BigDecimal): Boolean {
        if (x.isZero) return false
        val step = BigDecimal(BigInt.ONE, -6) * x
        val below = valueAt(expression, variable, x.adding(-step, precision = 70), precision = 60) ?: return false
        val above = valueAt(expression, variable, x.adding(step, precision = 70), precision = 60) ?: return false
        return !below.isZero && !above.isZero && below.isNegative != above.isNegative
    }

    /** Whether the value is zero at [x] or has opposite signs just below and just above it. */
    private fun changesSign(expression: Expr, variable: String, x: BigDecimal): Boolean {
        val step = BigDecimal(BigInt.ONE, -30) * maxOf(BigDecimal(1), x.magnitude)
        val below = valueAt(expression, variable, x.adding(-step, precision = 70), precision = 60) ?: return false
        val above = valueAt(expression, variable, x.adding(step, precision = 70), precision = 60) ?: return false
        return below.isZero || above.isZero || below.isNegative != above.isNegative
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

    /**
     * The value at [x] to [precision] digits. A value of astronomical size (e^3628800·x) is no use to Newton's method, and
     * subtracting two of them exactly would build an integer with millions of digits, so such a value is given up on.
     */
    private fun valueAt(expression: Expr, variable: String, x: BigDecimal, precision: Int): BigDecimal? {
        // Next to 0 the number is lost in a sum with larger ones (`ln(1 + x)`, `cos x − 1`) unless there are digits to
        // hold it, twice over for what goes with its square.
        var digits = precision
        var limit = 1000
        val size = x.decimalOrder
        if (!x.isZero && x.magnitude < tiny && size != null) {
            digits += 2 * min(-size, 600)
            // What is left over beside a root that small (x³ beside 10⁻⁴⁰⁰) is that much smaller itself.
            limit += 3 * min(-size, 600)
        }
        val result = try {
            expression.approximation(precision = digits, values = mapOf(variable to x))
        } catch (_: MathException) {
            return null
        }
        val order = result.decimalOrder
        return if (order != null && abs(order) > limit) null else result
    }

    private data class Refined(
        val root: BigDecimal,
        /** False when the steps were still not small at the end. */
        val settled: Boolean,
    )

    /** Newton's method with a numerical derivative. */
    private fun refine(expression: Expr, variable: String, start: BigDecimal): Refined? {
        fun value(x: BigDecimal): BigDecimal? = valueAt(expression, variable, x, precision = 60)

        var x = start
        // Enough to come down to a pair of roots 10⁻¹⁵ apart from 10⁻⁷ beside it; a simple root takes two or three.
        repeat(30) {
            val f = value(x) ?: return null
            if (f.isZero) return Refined(x, settled = true)
            val step = BigDecimal(BigInt.ONE, -25) * maxOf(BigDecimal(1), x.magnitude)
            val f1 = value(x.adding(step, precision = 70)) ?: return Refined(x, settled = false)
            val slope = try {
                f1.adding(-f, precision = 70).dividedBy(step, precision = 60)
            } catch (_: MathException) {
                return Refined(x, settled = false)
            }
            if (slope.isZero) return Refined(x, settled = false)
            val change = try {
                f.dividedBy(slope, precision = 60)
            } catch (_: MathException) {
                return Refined(x, settled = false)
            }
            val next = x.adding(-change, precision = 70)
            val moved = next.adding(-x, precision = 70).magnitude
            if (moved < BigDecimal(BigInt.ONE, -45) * maxOf(BigDecimal(1), x.magnitude)) {
                // Next to 0 so small a step says little: `x + x³ + sin x = 10⁻¹⁰⁰` is still a thousand times away there.
                // The step has to be small beside the number itself.
                if (next.magnitude >= tiny || moved <= next.magnitude * BigDecimal(BigInt.ONE, -20)) {
                    return Refined(next.roundedToSignificantDigits(50), settled = true)
                }
                // Each step leaves a smaller remainder of nothing: the root is 0 itself.
                if (next.magnitude <= x.magnitude * BigDecimal(BigInt.ONE, -20) &&
                    isExactRoot(Expr.Number(Rational(0)), expression, variable)
                ) {
                    return Refined(BigDecimal(0), settled = true)
                }
            }
            x = next
        }
        return Refined(x.roundedToSignificantDigits(50), settled = false)
    }

    /**
     * A root where the curve only touches the axis (`ln(x/π) = x/π − 1`), which Newton's method only crawls toward: it is
     * taken of f/f′, which has a simple zero there, with more digits. Kept only if f and its slope are zero there to far
     * more digits than near a curve that merely comes close, or crosses twice.
     */
    private fun touching(expression: Expr, variable: String, start: BigDecimal): BigDecimal? {
        val precision = 130
        fun value(x: BigDecimal): BigDecimal? = valueAt(expression, variable, x, precision = precision)
        val step = BigDecimal(BigInt.ONE, -40)
        val scale = maxOf(BigDecimal(1), start.magnitude)
        var x = start
        for (iteration in 0 until 30) {
            val f = value(x) ?: return null
            if (f.isZero) break
            val above = value(x.adding(step, precision = precision + 40)) ?: return null
            val below = value(x.adding(-step, precision = precision + 40)) ?: return null
            val change = try {
                val slope = above.adding(-below, precision = precision).dividedBy(step + step, precision = precision)
                val bend = above.adding(below, precision = precision)
                    .adding(-(f + f), precision = precision)
                    .dividedBy(step * step, precision = precision)
                val denominator = (slope * slope).adding(-(f * bend), precision = precision)
                if (denominator.isZero) return null
                (f * slope).dividedBy(denominator, precision = precision)
            } catch (_: MathException) {
                return null
            }
            x = x.adding(-change, precision = precision)
            if (change.magnitude < BigDecimal(BigInt.ONE, -55) * scale) break
        }
        if ((x - start).magnitude > BigDecimal(BigInt.ONE, -4) * scale) return null
        val f = value(x) ?: return null
        if (!f.isZero && (f.decimalOrder ?: Int.MIN_VALUE) >= -80) return null
        val above = value(x.adding(step, precision = precision + 40)) ?: return null
        val below = value(x.adding(-step, precision = precision + 40)) ?: return null
        val rise = above.adding(-below, precision = precision)
        if (!rise.isZero && (rise.decimalOrder ?: Int.MIN_VALUE) >= -90) return null
        return x.roundedToSignificantDigits(50)
    }

    private fun simpleFraction(root: BigDecimal, expression: Expr, variable: String): SolvedValue? {
        for (denominator in 1..24) {
            val scaled = root * BigDecimal(denominator)
            val nearest = scaled.roundedToPlaces(0)
            // Where the curve only touches the axis (`e^x = x + 1`) the root may come out to few digits, so anything close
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
