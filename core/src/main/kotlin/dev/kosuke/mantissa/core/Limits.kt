package dev.kosuke.mantissa.core

import kotlin.math.abs

/** Limit evaluation via continuity substitution and extended-precision asymptotic sampling + constant recognition. */
sealed class LimitPoint {
    data class Finite(val value: Expr) : LimitPoint()
    data object PlusInfinity : LimitPoint()
    data object MinusInfinity : LimitPoint()
}

enum class LimitSide {
    Both,
    Left,
    Right,
}

fun Expr.limit(variable: String, point: LimitPoint, side: LimitSide = LimitSide.Both): Expr =
    LimitEngine(this, variable).limit(point, side)

private val specialFunctions = setOf(
    MathFunction.Factorial, MathFunction.Combinations, MathFunction.Permutations, MathFunction.Erf, MathFunction.Erfc,
    MathFunction.Probit, MathFunction.Gamma, MathFunction.Gammainc, MathFunction.Gammaincinv, MathFunction.Betainc,
    MathFunction.Betaincinv,
)

private class LimitEngine(
    private val expression: Expr,
    private val variable: String,
) {
    private sealed class Behaviour {
        data class Settles(val value: BigDecimal, val error: BigDecimal) : Behaviour()
        data class Grows(val negative: Boolean) : Behaviour()

        /** Still moving one way, too slowly to say where to: not the same as having no limit. */
        data object Creeps : Behaviour()

        /** Values that could not be computed although the expression may well have them. */
        data object OutOfReach : Behaviour()
        data object Unclear : Behaviour()
    }

    fun limit(point: LimitPoint, side: LimitSide): Expr {
        if (point is LimitPoint.Finite) {
            substitution(point.value)?.let { return it }
        }
        if (!expression.freeSymbols.all { it == variable }) throw MathException(MathError.Unsupported)

        return when (point) {
            is LimitPoint.Finite -> {
                val target = decimal(point.value) ?: throw MathException(MathError.Unsupported)
                if (abs(target.exponent.toLong()) > 1_000L || (target.decimalOrder ?: 0) > 350) {
                    throw MathException(MathError.Unsupported)
                }
                val sides = if (side == LimitSide.Both) listOf(LimitSide.Left, LimitSide.Right) else listOf(side)
                val results = ArrayList<Behaviour>()
                for (s in sides) {
                    // A side where the expression is not defined at all does not count (sqrt(x) at 0 is from the right).
                    // Nearer distances are tried where it grows too fast to be computed close in (`e^(1/x)`); a side that
                    // cannot be computed for any reason but its domain is not left out (`sin(e^(1/x))` from the right).
                    val direction = if (s == LimitSide.Right) 1 else -1
                    var behaviour: Behaviour? = null
                    var isOutsideDomain = true
                    for (scales in listOf(listOf(-8, -14, -20, -30), listOf(-2, -3, -4, -5))) {
                        try {
                            val values = sequence(exponents = scales, from = target, direction = direction)
                            behaviour = followed(values, point.value, direction, scaleIsOutward = false)
                            break
                        } catch (e: MathException) {
                            if (e.error != MathError.Domain) isOutsideDomain = false
                        }
                    }
                    if (behaviour != null) {
                        results.add(behaviour)
                    } else if (!isOutsideDomain) {
                        results.add(Behaviour.OutOfReach)
                    }
                }
                if (results.isEmpty()) throw MathException(MathError.Domain)
                combine(results)
            }
            LimitPoint.PlusInfinity, LimitPoint.MinusInfinity -> {
                val sign = if (point is LimitPoint.PlusInfinity) 1 else -1
                // Farther out where the expression allows it; e^(-x^2) overflows beyond ~3e4, so try nearer lists too.
                for (scales in listOf(listOf(6, 12, 24, 48), listOf(3, 5, 7, 8), listOf(1, 2, 3, 4))) {
                    val values = try {
                        sequence(exponents = scales, from = BigDecimal(0), direction = sign, scaleIsOutward = true)
                    } catch (_: MathException) {
                        continue
                    }
                    return combine(listOf(followed(values, Expr.ZERO, sign, scaleIsOutward = true)))
                }
                throw MathException(MathError.Unsupported)
            }
        }
    }

    /**
     * What the values do, looked at much closer in (or farther out) when they are still on their way: `x^(−1/6)` has only
     * come down to 10⁻⁸ at 10⁴⁸, and `1/ln x` not even that.
     */
    private fun followed(
        values: List<BigDecimal>,
        point: Expr,
        direction: Int,
        scaleIsOutward: Boolean,
    ): Behaviour {
        val first = behaviour(values)
        if (first != Behaviour.Unclear) return first
        fun oneWay(lists: List<List<BigDecimal>>): Boolean {
            val steps = lists.flatMap { it.zipWithNext() }
            return steps.all { (a, b) -> a < b } || steps.all { (a, b) -> a > b }
        }
        val sign = if (scaleIsOutward) 1 else -1
        // 1200 digits: at 10^384, `√(x² + x) − x` cancels 384 of them and the square of x takes 768. The point itself
        // needs as many, or the steps would be closer to it than it is known (√2). The special functions take far too
        // long with that many.
        val stopped = if (oneWay(listOf(values))) Behaviour.Creeps else Behaviour.Unclear
        if (hasSpecialFunction) return stopped
        val target = decimal(point, precision = 1250) ?: return stopped
        val farther = try {
            sequence(
                exponents = listOf(96 * sign, 192 * sign, 384 * sign),
                from = target,
                direction = direction,
                scaleIsOutward = scaleIsOutward,
                precision = 1200,
            )
        } catch (_: MathException) {
            return stopped
        }
        val second = behaviour(farther)
        if (second != Behaviour.Unclear) return second
        // Both stretches one way, and the same way: a function that oscillates does not manage that.
        return if (oneWay(listOf(values, farther))) Behaviour.Creeps else Behaviour.Unclear
    }

    private val hasSpecialFunction: Boolean
        get() = expression.collectAll { part ->
            part is Expr.Function && part.function in specialFunctions
        }.isNotEmpty()

    /** The value at [a] when the expression is continuous there. */
    private fun substitution(a: Expr): Expr? {
        val discontinuous = expression.collectAll { part ->
            part is Expr.Function &&
                part.function in setOf(MathFunction.Floor, MathFunction.Ceil, MathFunction.Round)
        }
        if (discontinuous.isNotEmpty()) return null
        val value = expression.substituting(variable, a) ?: return null
        if (value.containsInfinity) return null
        if (value.containsImaginaryUnit && !expression.containsImaginaryUnit && !a.containsImaginaryUnit) return null
        return value
    }

    private fun decimal(value: Expr, precision: Int = 330): BigDecimal? {
        if (value is Expr.Number) return BigDecimal.fromRational(value.value, precision = precision)
        if (value.freeSymbols.isNotEmpty()) return null
        try {
            return value.approximation(precision = precision)
        } catch (_: MathException) {
        }
        return value.realValue
    }

    /** The expression at `target +/- 10^e` (or `+/- 10^|e|`), each to [precision] digits. */
    private fun sequence(
        exponents: List<Int>,
        from: BigDecimal,
        direction: Int,
        scaleIsOutward: Boolean = false,
        precision: Int = 330,
    ): List<BigDecimal> {
        val values = ArrayList<BigDecimal>(exponents.size)
        for (exponent in exponents) {
            val offset = BigDecimal(BigInt.ONE, if (scaleIsOutward) abs(exponent) else exponent)
            if (!scaleIsOutward &&
                // The point is known to 1250 digits on the farther stretch, so its exponent is about that far down.
                (abs(from.exponent.toLong() - offset.exponent.toLong()) > 2_000L || (from.decimalOrder ?: 0) > 350)
            ) {
                throw MathException(MathError.Overflow)
            }
            val point = if (scaleIsOutward) {
                if (direction > 0) offset else -offset
            } else {
                if (direction > 0) from + offset else from - offset
            }
            values.add(expression.approximation(precision = precision, values = mapOf(variable to point)))
        }
        return values
    }

    private fun behaviour(values: List<BigDecimal>): Behaviour {
        if (values.size < 3) return Behaviour.Unclear

        val lastOrder = values.last().decimalOrder
        if (lastOrder != null && lastOrder > 60) {
            val orders = values.map { it.decimalOrder ?: Int.MIN_VALUE }
            val rising = orders.zipWithNext().all { (a, b) -> b > a }
            val sameSign = values.all { it.isNegative == values[0].isNegative }
            return if (rising && sameSign) Behaviour.Grows(negative = values[0].isNegative) else Behaviour.Unclear
        }
        if (lastOrder != null && lastOrder < -60) {
            val orders = values.map { it.decimalOrder ?: Int.MIN_VALUE }
            val falling = orders.zipWithNext().all { (a, b) -> b < a }
            return if (falling) Behaviour.Settles(BigDecimal(0), BigDecimal(BigInt.ONE, -60)) else Behaviour.Unclear
        }

        val tail = values.takeLast(3)
        val scale = maxOf(BigDecimal(1), tail[2].magnitude)
        val step1 = tail[1].adding(-tail[0], precision = 350).magnitude
        val step2 = tail[2].adding(-tail[1], precision = 350).magnitude
        val tolerance = scale * BigDecimal(BigInt.ONE, -9)
        if (step1 <= tolerance && step2 <= tolerance) {
            return Behaviour.Settles(tail[2], maxOf(step2, BigDecimal(BigInt.ONE, -40)))
        }

        val magnitudes = values.map { it.magnitude }
        val rising = magnitudes.zipWithNext().all { (a, b) -> b > a }
        val sameSign = values.all { it.isNegative == values[0].isNegative } && values.all { !it.isZero }
        val large = magnitudes.last() > BigDecimal(30)
        val notSlowing = step2 >= step1 * BigDecimal(BigInt(5), -1)
        if (rising && sameSign && large && notSlowing) {
            return Behaviour.Grows(negative = values[0].isNegative)
        }
        return Behaviour.Unclear
    }

    private fun combine(sides: List<Behaviour>): Expr {
        val finite = ArrayList<Pair<BigDecimal, BigDecimal>>()
        val directions = ArrayList<Boolean>()
        for (side in sides) {
            when (side) {
                is Behaviour.Settles -> finite.add(side.value to side.error)
                is Behaviour.Grows -> directions.add(side.negative)
                Behaviour.Creeps, Behaviour.OutOfReach -> throw MathException(MathError.Unsupported)
                Behaviour.Unclear -> throw MathException(MathError.Undefined)
            }
        }
        if (finite.isNotEmpty() && directions.isNotEmpty()) throw MathException(MathError.Undefined)
        if (directions.isNotEmpty()) {
            if (!directions.all { it == directions[0] }) throw MathException(MathError.Undefined)
            return if (directions[0]) -Expr.INFINITY else Expr.INFINITY
        }

        val first = finite[0].first
        for ((value, error) in finite.drop(1)) {
            val slack = (maxOf(error, finite[0].second) * BigDecimal(10)).adding(BigDecimal(BigInt.ONE, -12), precision = 60)
            if (value.adding(-first, precision = 350).magnitude > slack * maxOf(BigDecimal(1), first.magnitude)) {
                throw MathException(MathError.Undefined)
            }
        }
        return Recognition.exactValue(first, finite[0].second) ?: throw MathException(MathError.Unsupported)
    }
}

internal object Recognition {
    fun exactValue(value: BigDecimal, error: BigDecimal): Expr? {
        val tolerance = maxOf(error * BigDecimal(100), BigDecimal(BigInt.ONE, -22))
        if (value.magnitude <= tolerance) return Expr.ZERO
        fraction(value, maxDenominator = 100_000, tolerance = tolerance)?.let { return Expr.Number(it) }

        fun approx(expr: Expr): BigDecimal? = try {
            expr.approximation(precision = 50)
        } catch (_: MathException) {
            null
        }
        fun applySafe(fn: MathFunction, arg: Expr): Expr? = try {
            Expr.apply(fn, listOf(arg))
        } catch (_: MathException) {
            null
        }

        val pi2 = Expr.PI * Expr.PI
        val e2 = makePower(Expr.E, Expr.integer(2))
        val eInv = makePower(Expr.E, Expr.MINUS_ONE)
        val ln2 = applySafe(MathFunction.Ln, Expr.integer(2)) ?: Expr.ZERO
        val ln3 = applySafe(MathFunction.Ln, Expr.integer(3)) ?: Expr.ZERO
        val sqrt2 = makePower(Expr.integer(2), Expr.fraction(1, 2))
        val sqrt3 = makePower(Expr.integer(3), Expr.fraction(1, 2))
        val sqrt5 = makePower(Expr.integer(5), Expr.fraction(1, 2))

        val constants = listOf(
            Expr.PI to approx(Expr.PI),
            pi2 to approx(pi2),
            Expr.E to approx(Expr.E),
            e2 to approx(e2),
            eInv to approx(eInv),
            ln2 to try { BigDecimal(2).ln(precision = 50) } catch (_: MathException) { null },
            ln3 to try { BigDecimal(3).ln(precision = 50) } catch (_: MathException) { null },
            sqrt2 to try { BigDecimal(2).squareRoot(precision = 50) } catch (_: MathException) { null },
            sqrt3 to try { BigDecimal(3).squareRoot(precision = 50) } catch (_: MathException) { null },
            sqrt5 to try { BigDecimal(5).squareRoot(precision = 50) } catch (_: MathException) { null },
        )

        for ((constant, decimal) in constants) {
            if (decimal == null || decimal.isZero || constant.isZero) continue
            val ratio = try {
                value.dividedBy(decimal, precision = 50)
            } catch (_: MathException) {
                continue
            }
            val rational = fraction(ratio, maxDenominator = 1_000, tolerance = tolerance * BigDecimal(10))
            if (rational != null) {
                return Expr.Number(rational) * constant
            }
        }
        return null
    }

    /** The fraction with the smallest denominator (up to [maxDenominator]) within [tolerance] of [value], by continued fractions. */
    fun fraction(value: BigDecimal, maxDenominator: Int, tolerance: BigDecimal): Rational? {
        if (maxDenominator < 1 || tolerance.isNegative) return null
        if (value.magnitude <= tolerance) return Rational.ZERO
        if (abs(value.exponent.toLong()) > 100_000L) return null
        val target = value.rational
        var remainder = target
        var previousNumerator = BigInt.ONE
        var numerator = target.numerator.floorDividedBy(target.denominator)
        var previousDenominator = BigInt.ZERO
        var denominator = BigInt.ONE
        remainder -= Rational(numerator)
        val limit = BigInt(maxDenominator)
        for (i in 0 until 40) {
            val candidate = Rational(numerator, denominator)
            if (BigDecimal.fromRational(candidate, precision = 60).adding(-value, precision = 100).magnitude <= tolerance) {
                return candidate
            }
            if (remainder.isZero) return candidate
            val inverse = remainder.reciprocal
            val step = inverse.numerator.floorDividedBy(inverse.denominator)
            remainder = inverse - Rational(step)
            val nextNumerator = step * numerator + previousNumerator
            previousNumerator = numerator
            numerator = nextNumerator
            val nextDenominator = step * denominator + previousDenominator
            previousDenominator = denominator
            denominator = nextDenominator
            if (denominator > limit) return null
        }
        return null
    }
}
