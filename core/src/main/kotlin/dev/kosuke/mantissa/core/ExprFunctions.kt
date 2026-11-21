package dev.kosuke.mantissa.core

/** Applying functions to canonical [Expr] arguments: exact special values, symmetries, and domain checks. */

private const val INCOMPLETE_TERM_LIMIT = 500

fun Expr.Companion.apply(function: MathFunction, arguments: List<Expr>): Expr {
    require(arguments.size == function.arity) { "${function.rawName} takes ${function.arity} argument(s)" }
    val x = arguments[0]
    return when (function) {
        MathFunction.Sin, MathFunction.Cos, MathFunction.Tan -> trigonometric(function, x)
        MathFunction.Asin, MathFunction.Acos, MathFunction.Atan -> inverseTrigonometric(function, x)
        MathFunction.Sinh, MathFunction.Cosh, MathFunction.Tanh,
        MathFunction.Asinh, MathFunction.Acosh, MathFunction.Atanh -> hyperbolic(function, x)
        MathFunction.Ln -> naturalLogarithm(x)
        MathFunction.Log -> logarithm(x, arguments[1])
        MathFunction.Abs -> absoluteValue(x)
        MathFunction.Floor, MathFunction.Ceil, MathFunction.Round -> rounding(function, x)
        MathFunction.Factorial -> factorial(x)
        MathFunction.Combinations, MathFunction.Permutations -> counting(function, x, arguments[1])
        MathFunction.Gcd, MathFunction.Lcm -> gcdOrLcm(function, x, arguments[1])
        MathFunction.Erf, MathFunction.Erfc, MathFunction.Probit -> errorFunction(function, x)
        MathFunction.Gamma, MathFunction.Gammainc, MathFunction.Gammaincinv,
        MathFunction.Betainc, MathFunction.Betaincinv -> gammaAndBeta(function, arguments)
    }
}

private fun gammaAndBeta(function: MathFunction, x: List<Expr>): Expr = when (function) {
    MathFunction.Gamma -> gammaFunction(x[0])
    MathFunction.Gammainc -> {
        if (x[0].numericSign?.let { it <= 0 } == true || x[1].numericSign?.let { it < 0 } == true) {
            throw MathException(MathError.Domain)
        }
        if (x[1].isZero) Expr.ZERO else lowerIncompleteGamma(x[0], x[1])
    }
    MathFunction.Gammaincinv -> {
        if (x[0].numericSign?.let { it <= 0 } == true) throw MathException(MathError.Domain)
        requireOpenProbability(x[1])
        Expr.Function(MathFunction.Gammaincinv, x)
    }
    MathFunction.Betainc -> {
        if (x[1].numericSign?.let { it <= 0 } == true || x[2].numericSign?.let { it <= 0 } == true) {
            throw MathException(MathError.Domain)
        }
        val side = x[0].numericSign
        if (side != null) {
            if (side < 0 || (x[0] - Expr.ONE).numericSign?.let { it > 0 } == true) {
                throw MathException(MathError.Domain)
            }
            if (side == 0) return Expr.ZERO
            if ((x[0] - Expr.ONE).numericSign == 0) return Expr.ONE
        }
        incompleteBeta(x[0], x[1], x[2])
    }
    else -> {
        if (x[1].numericSign?.let { it <= 0 } == true || x[2].numericSign?.let { it <= 0 } == true) {
            throw MathException(MathError.Domain)
        }
        requireOpenProbability(x[0])
        Expr.Function(MathFunction.Betaincinv, x)
    }
}

private fun requireOpenProbability(value: Expr) {
    val sign = value.numericSign ?: return
    val above = (Expr.ONE - value).numericSign ?: throw MathException(MathError.Domain)
    if (sign <= 0 || above <= 0) throw MathException(MathError.Domain)
}

private fun gammaFunction(x: Expr): Expr {
    val number = x.rational ?: return Expr.Function(MathFunction.Gamma, listOf(x))
    if (number.isInteger) {
        if (number.signum <= 0) throw MathException(MathError.Domain)
        val n = number.numerator.asInt ?: return Expr.Function(MathFunction.Gamma, listOf(x))
        val factorial = NumberTheory.factorial(n - 1) ?: return Expr.Function(MathFunction.Gamma, listOf(x))
        return Expr.Number(Rational(factorial))
    }
    if (number.denominator != BigInt(2)) return Expr.Function(MathFunction.Gamma, listOf(x))
    val twice = number.numerator.asInt ?: return Expr.Function(MathFunction.Gamma, listOf(x))
    val root = makePower(Expr.PI, Expr.fraction(1, 2))
    val k = (twice - 1) / 2
    if (k >= 0) {
        val numerator = NumberTheory.factorial(2 * k) ?: return Expr.Function(MathFunction.Gamma, listOf(x))
        val denominator = NumberTheory.factorial(k) ?: return Expr.Function(MathFunction.Gamma, listOf(x))
        return makeProduct(listOf(Expr.Number(Rational(numerator, denominator * BigInt(4).power(k))), root))
    }
    val n = -k
    val numerator = NumberTheory.factorial(n) ?: return Expr.Function(MathFunction.Gamma, listOf(x))
    val denominator = NumberTheory.factorial(2 * n) ?: return Expr.Function(MathFunction.Gamma, listOf(x))
    return makeProduct(listOf(Expr.Number(Rational(BigInt(-4).power(n) * numerator, denominator)), root))
}

private fun lowerIncompleteGamma(a: Expr, x: Expr): Expr {
    val order = a.rational ?: return Expr.Function(MathFunction.Gammainc, listOf(a, x))
    val place = x.numericSign
    val probability = if (place != null && place > 0) smallestLowerValue(a, x) else null
    if (probability == null || !(probability > 1e-8)) {
        return Expr.Function(MathFunction.Gammainc, listOf(a, x))
    }
    val decay = Expr.E.raisedTo(-x)
    if (order.isInteger) {
        val m = order.numerator.asInt
        if (m != null && m <= INCOMPLETE_TERM_LIMIT) {
            val terms = ArrayList<Expr>(m)
            for (j in 0 until m) {
                val factorial = NumberTheory.factorial(j) ?: return Expr.Function(MathFunction.Gammainc, listOf(a, x))
                terms.add(makeProduct(listOf(Expr.Number(Rational(BigInt.ONE, factorial)), x.raisedTo(Expr.integer(j)))))
            }
            return Expr.ONE - makeProduct(listOf(decay, makeSum(terms)))
        }
    }
    if (order.denominator == BigInt(2)) {
        val twice = order.numerator.asInt
        if (twice != null && twice >= 1 && twice / 2 <= INCOMPLETE_TERM_LIMIT) {
            val m = twice / 2
            val terms = ArrayList<Expr>(m)
            for (j in 0 until m) {
                val gammaValue = gammaFunction(Expr.Number(Rational(2 * j + 3, 2)))
                terms.add(x.raisedTo(Expr.Number(Rational(2 * j + 1, 2))).dividedBy(gammaValue))
            }
            val root = x.raisedTo(Expr.fraction(1, 2))
            return Expr.apply(MathFunction.Erf, listOf(root)) - makeProduct(listOf(decay, makeSum(terms)))
        }
    }
    return Expr.Function(MathFunction.Gammainc, listOf(a, x))
}

private fun smallestLowerValue(a: Expr, x: Expr): Double? = try {
    val da = a.approximation(20).doubleValue
    val dx = x.approximation(20).doubleValue
    SpecialDouble.gamma(da, dx).first
} catch (_: MathException) {
    null
}

private fun incompleteBeta(x: Expr, a: Expr, b: Expr): Expr {
    val kept = Expr.Function(MathFunction.Betainc, listOf(x, a, b))
    fun series(first: Expr, y: Expr, count: Int): Expr {
        val terms = ArrayList<Expr>(count)
        var rising: Expr = Expr.ONE
        for (j in 0 until count) {
            val factorial = NumberTheory.factorial(j) ?: throw MathException(MathError.Overflow)
            terms.add(makeProduct(listOf(Expr.Number(Rational(BigInt.ONE, factorial)), rising, y.raisedTo(Expr.integer(j)))))
            rising = makeProduct(listOf(rising, first + Expr.integer(j)))
        }
        return makeSum(terms)
    }
    try {
        val m = b.rational
        if (m != null && m.isInteger) {
            val count = m.numerator.asInt
            if (count != null && count in 1..INCOMPLETE_TERM_LIMIT) {
                return makeProduct(listOf(x.raisedTo(a), series(a, Expr.ONE - x, count)))
            }
        }
        val n = a.rational
        if (n != null && n.isInteger) {
            val count = n.numerator.asInt
            if (count != null && count in 1..INCOMPLETE_TERM_LIMIT) {
                val dx = try { x.approximation(20).doubleValue } catch (_: MathException) { null }
                val da = try { a.approximation(20).doubleValue } catch (_: MathException) { null }
                val db = try { b.approximation(20).doubleValue } catch (_: MathException) { null }
                if (dx != null && da != null && db != null &&
                    SpecialDouble.beta(dx, 1.0 - dx, da, db).first > 1e-8
                ) {
                    return Expr.ONE - makeProduct(listOf((Expr.ONE - x).raisedTo(b), series(b, x, count)))
                }
            }
        }
    } catch (e: MathException) {
        if (e.error == MathError.Overflow) return kept
        throw e
    }
    return kept
}

private fun errorFunction(function: MathFunction, x: Expr): Expr = when (function) {
    MathFunction.Erf -> {
        if (x.isZero) Expr.ZERO
        else negatedIfNegative(x)?.let { -Expr.Function(MathFunction.Erf, listOf(it)) }
            ?: Expr.Function(MathFunction.Erf, listOf(x))
    }
    MathFunction.Erfc -> {
        if (x.isZero) Expr.ONE else Expr.Function(MathFunction.Erfc, listOf(x))
    }
    else -> {
        val number = x.rational
        if (number != null) {
            if (number <= Rational.ZERO || number >= Rational.ONE) throw MathException(MathError.Domain)
            if (number == Rational(1, 2)) return Expr.ZERO
        }
        Expr.Function(MathFunction.Probit, listOf(x))
    }
}

private fun negatedIfNegative(value: Expr): Expr? = when (value) {
    is Expr.Number -> if (value.value.isNegative) Expr.Number(-value.value) else null
    is Expr.Product -> {
        val first = value.factors[0]
        if (first is Expr.Number && first.value.isNegative) -value else null
    }
    else -> null
}

private fun piMultiple(value: Expr): Rational? = when (value) {
    is Expr.Number -> if (value.value.isZero) Rational.ZERO else null
    is Expr.Constant -> if (value.constant == MathConstant.Pi) Rational.ONE else null
    is Expr.Product -> if (value.factors.size == 2 && value.factors[0] is Expr.Number && value.factors[1] == Expr.PI) {
        (value.factors[0] as Expr.Number).value
    } else {
        null
    }
    else -> null
}

private fun twelfthsOfPi(value: Expr): Int? {
    val multiple = piMultiple(value) ?: return null
    val twelfths = multiple * Rational(12)
    if (!twelfths.isInteger) return null
    var remainder = (twelfths.numerator % BigInt(24)).asInt ?: 0
    if (remainder < 0) remainder += 24
    return remainder
}

private fun trigonometric(function: MathFunction, x: Expr): Expr {
    if (function != MathFunction.Cos) {
        negatedIfNegative(x)?.let { return -trigonometric(function, it) }
    } else {
        negatedIfNegative(x)?.let { return trigonometric(function, it) }
    }
    val k = twelfthsOfPi(x) ?: return movedByTurns(function, x) ?: Expr.Function(function, listOf(x))
    return when (function) {
        MathFunction.Sin -> ExactTrigonometry.sine(k)
        MathFunction.Cos -> ExactTrigonometry.sine(k + 6)
        else -> ExactTrigonometry.tangent(k) ?: throw MathException(MathError.NoValue)
    }
}

private fun movedByTurns(function: MathFunction, x: Expr): Expr? {
    if (x !is Expr.Sum) return null
    var multiple: Rational? = null
    val rest = ArrayList<Expr>(x.terms.size)
    for (term in x.terms) {
        val r = if (multiple == null) piMultiple(term) else null
        if (r != null && !r.isZero) {
            multiple = r
        } else {
            rest.add(term)
        }
    }
    val r = multiple ?: return null
    val remainder = makeSum(rest)
    val halves = r * Rational(2)
    if (halves.isInteger) {
        val quarter = (((halves.numerator % BigInt(4)).asInt ?: 0) + 4) % 4
        return when (function) {
            MathFunction.Sin -> {
                val (fn, sign) = listOf(
                    MathFunction.Sin to 1,
                    MathFunction.Cos to 1,
                    MathFunction.Sin to -1,
                    MathFunction.Cos to -1,
                )[quarter]
                val inner = trigonometric(fn, remainder)
                if (sign < 0) -inner else inner
            }
            MathFunction.Cos -> {
                val (fn, sign) = listOf(
                    MathFunction.Cos to 1,
                    MathFunction.Sin to -1,
                    MathFunction.Cos to -1,
                    MathFunction.Sin to 1,
                )[quarter]
                val inner = trigonometric(fn, remainder)
                if (sign < 0) -inner else inner
            }
            else -> {
                if (quarter % 2 == 0) return trigonometric(MathFunction.Tan, remainder)
                val cosine = trigonometric(MathFunction.Cos, remainder)
                val sine = trigonometric(MathFunction.Sin, remainder)
                -cosine.dividedBy(sine)
            }
        }
    }

    val period = if (function == MathFunction.Tan) Rational.ONE else Rational(2)
    val low = -period / Rational(2)
    val shift = (r - low) / period
    val whole = shift.numerator.floorDividedBy(shift.denominator)
    val adjusted = if (shift.isInteger) whole - BigInt.ONE else whole
    val reduced = r - Rational(adjusted) * period
    if (reduced == r) return null
    return trigonometric(function, makeSum(listOf(remainder, makeProduct(listOf(Expr.Number(reduced), Expr.PI)))))
}

private fun inverseTrigonometric(function: MathFunction, x: Expr): Expr {
    if (function != MathFunction.Acos) {
        negatedIfNegative(x)?.let { return -inverseTrigonometric(function, it) }
    }
    val number = x.rational
    if (number != null && function != MathFunction.Atan && number.magnitude > Rational.ONE) {
        throw MathException(MathError.Domain)
    }
    when (function) {
        MathFunction.Asin -> ExactTrigonometry.twelfthsWhoseSineIs(x)?.let { return ExactTrigonometry.angle(it) }
        MathFunction.Acos -> ExactTrigonometry.twelfthsWhoseSineIs(x)?.let { return ExactTrigonometry.angle(6 - it) }
        else -> ExactTrigonometry.twelfthsWhoseTangentIs(x)?.let { return ExactTrigonometry.angle(it) }
    }
    return Expr.Function(function, listOf(x))
}

private fun hyperbolic(function: MathFunction, x: Expr): Expr {
    negatedIfNegative(x)?.let { positive ->
        if (function == MathFunction.Sinh || function == MathFunction.Tanh ||
            function == MathFunction.Asinh || function == MathFunction.Atanh
        ) {
            return -hyperbolic(function, positive)
        }
        if (function == MathFunction.Cosh) {
            return hyperbolic(function, positive)
        }
    }
    val number = x.rational
    if (number != null) {
        when (function) {
            MathFunction.Acosh -> {
                if (number < Rational.ONE) throw MathException(MathError.Domain)
                if (number == Rational.ONE) return Expr.ZERO
            }
            MathFunction.Atanh -> {
                if (number.magnitude == Rational.ONE) throw MathException(MathError.NoValue)
                if (number.magnitude > Rational.ONE) throw MathException(MathError.Domain)
            }
            else -> Unit
        }
    }
    if (x.isZero) return if (function == MathFunction.Cosh) Expr.ONE else Expr.ZERO
    return Expr.Function(function, listOf(x))
}

private fun naturalLogarithm(x: Expr): Expr {
    val number = x.rational
    if (number != null) {
        if (number.isZero) throw MathException(MathError.NoValue)
        if (number.signum < 0) throw MathException(MathError.Domain)
        if (number == Rational.ONE) return Expr.ZERO
        val pp = primePower(number)
        if (pp != null && pp.second != 1) {
            return makeProduct(listOf(Expr.integer(pp.second), Expr.Function(MathFunction.Ln, listOf(Expr.Number(Rational(pp.first))))))
        }
        return Expr.Function(MathFunction.Ln, listOf(x))
    }
    if (x == Expr.E) return Expr.ONE
    if (x is Expr.Power) {
        if (x.base == Expr.E) return x.exponent
        if (x.base.isKnownPositive && x.exponent.rational != null) {
            return x.exponent * naturalLogarithm(x.base)
        }
    }
    return Expr.Function(MathFunction.Ln, listOf(x))
}

private fun primePower(number: Rational): Pair<BigInt, Int>? {
    val integer: BigInt
    val sign: Int
    if (number.numerator.isOne) {
        integer = number.denominator
        sign = -1
    } else if (number.denominator.isOne) {
        integer = number.numerator
        sign = 1
    } else {
        return null
    }
    if (integer.bitWidth > 48) return null
    val factored = NumberTheory.factor(integer)
    if (!factored.cofactor.isOne || factored.primes.size != 1) return null
    return factored.primes[0].prime to (sign * factored.primes[0].exponent)
}

private fun logarithm(x: Expr, base: Expr): Expr {
    val baseRat = base.rational
    if (baseRat != null && (baseRat.signum <= 0 || baseRat == Rational.ONE)) {
        throw MathException(MathError.Domain)
    }
    val xRat = x.rational
    if (xRat != null) {
        if (xRat.signum < 0) throw MathException(MathError.Domain)
        if (xRat.isZero) throw MathException(MathError.NoValue)
    }
    if (base == Expr.E) return naturalLogarithm(x)
    if (xRat != null && baseRat != null) {
        NumberTheory.exactLogarithm(xRat, baseRat)?.let { return Expr.Number(it) }
    }
    if (x == base && base.isKnownPositive) return Expr.ONE
    if (x is Expr.Power && x.base.isKnownPositive && x.exponent.rational != null) {
        val reduced = try {
            logarithm(x.base, base)
        } catch (_: MathException) {
            null
        }
        if (reduced != null && reduced.rational != null) {
            return x.exponent * reduced
        }
    }
    return Expr.Function(MathFunction.Log, listOf(x, base))
}

private fun absoluteValue(x: Expr): Expr {
    negatedIfNegative(x)?.let { return absoluteValue(it) }
    x.rational?.let { return Expr.Number(it.magnitude) }
    if (x.containsImaginaryUnit) {
        x.complexParts()?.let { (real, imaginary) ->
            return makePower(
                makeSum(listOf(makePower(real, Expr.integer(2)), makePower(imaginary, Expr.integer(2)))),
                Expr.fraction(1, 2),
            )
        }
    }
    if (x.isKnownPositive) return x
    if (x is Expr.Product && x.factors[0] is Expr.Number) {
        val coefficient = (x.factors[0] as Expr.Number).value
        val rest = if (x.factors.size == 2) x.factors[1] else Expr.Product(x.factors.drop(1))
        return makeProduct(listOf(Expr.Number(coefficient.magnitude), absoluteValue(rest)))
    }
    if (x is Expr.Function && x.function == MathFunction.Abs) return x
    return Expr.Function(MathFunction.Abs, listOf(x))
}

private fun rounding(function: MathFunction, x: Expr): Expr {
    x.rational?.let { return Expr.Number(Rational(roundedValue(function, it))) }
    if (x.freeSymbols.isNotEmpty()) return Expr.Function(function, listOf(x))
    val value = try {
        x.approximation(60)
    } catch (_: MathException) {
        return Expr.Function(function, listOf(x))
    }
    val order = value.decimalOrder
    if (order != null && order > 55) return Expr.Function(function, listOf(x))
    if (order != null && order < -55) {
        return if (function == MathFunction.Round) Expr.ZERO else Expr.Function(function, listOf(x))
    }
    val tolerance = BigDecimal(BigInt.ONE, -40)
    val fraction = value - BigDecimal(value.floor)
    val boundary = if (function == MathFunction.Round) BigDecimal(BigInt(5), -1) else BigDecimal(0)
    if ((fraction - boundary).magnitude < tolerance ||
        (function != MathFunction.Round && (BigDecimal(1) - fraction) < tolerance)
    ) {
        return Expr.Function(function, listOf(x))
    }
    return Expr.Number(Rational(roundedValue(function, value.rational)))
}

private fun roundedValue(function: MathFunction, number: Rational): BigInt {
    val floor = number.numerator.floorDividedBy(number.denominator)
    return when (function) {
        MathFunction.Floor -> floor
        MathFunction.Ceil -> if (number.isInteger) floor else floor + BigInt.ONE
        else -> {
            val doubled = number.magnitude + Rational(1, 2)
            val magnitude = doubled.numerator.floorDividedBy(doubled.denominator)
            if (number.isNegative) -magnitude else magnitude
        }
    }
}

private fun factorial(x: Expr): Expr {
    val number = x.rational ?: return Expr.Function(MathFunction.Factorial, listOf(x))
    if (!number.isInteger || number.isNegative) throw MathException(MathError.Domain)
    val n = number.numerator.asInt ?: throw MathException(MathError.Overflow)
    val value = NumberTheory.factorial(n) ?: throw MathException(MathError.Overflow)
    return Expr.Number(Rational(value))
}

private fun counting(function: MathFunction, n: Expr, r: Expr): Expr {
    val nValue = n.rational ?: return Expr.Function(function, listOf(n, r))
    val rValue = r.rational ?: return Expr.Function(function, listOf(n, r))
    if (!nValue.isInteger || !rValue.isInteger || nValue.isNegative || rValue.isNegative || rValue > nValue) {
        throw MathException(MathError.Domain)
    }
    val nInt = nValue.numerator.asInt ?: throw MathException(MathError.Overflow)
    val rInt = rValue.numerator.asInt ?: throw MathException(MathError.Overflow)
    val result = if (function == MathFunction.Combinations) {
        NumberTheory.combinations(nInt, rInt)
    } else {
        NumberTheory.permutations(nInt, rInt)
    }
    val value = result ?: throw MathException(MathError.Overflow)
    return Expr.Number(Rational(value))
}

private fun gcdOrLcm(function: MathFunction, a: Expr, b: Expr): Expr {
    val x = a.rational ?: return Expr.Function(function, listOf(a, b))
    val y = b.rational ?: return Expr.Function(function, listOf(a, b))
    if (!x.isInteger || !y.isInteger) throw MathException(MathError.Domain)
    val divisor = BigInt.gcd(x.numerator, y.numerator)
    if (function == MathFunction.Gcd) return Expr.Number(Rational(divisor))
    if (divisor.isZero) return Expr.ZERO
    return Expr.Number(Rational((x.numerator * y.numerator).magnitude / divisor))
}

internal object ExactTrigonometry {
    private val sqrt2 = makePower(Expr.integer(2), Expr.fraction(1, 2))
    private val sqrt3 = makePower(Expr.integer(3), Expr.fraction(1, 2))
    private val sqrt6 = makePower(Expr.integer(6), Expr.fraction(1, 2))

    private val sineTable: List<Expr> = listOf(
        Expr.ZERO,
        Expr.fraction(1, 4) * (sqrt6 - sqrt2),
        Expr.fraction(1, 2),
        Expr.fraction(1, 2) * sqrt2,
        Expr.fraction(1, 2) * sqrt3,
        Expr.fraction(1, 4) * (sqrt6 + sqrt2),
        Expr.ONE,
    )

    private val tangentTable: List<Expr> = listOf(
        Expr.ZERO,
        Expr.integer(2) - sqrt3,
        Expr.fraction(1, 3) * sqrt3,
        Expr.ONE,
        sqrt3,
        Expr.integer(2) + sqrt3,
    )

    fun sine(ofTwelfths: Int): Expr {
        var index = ((ofTwelfths % 24) + 24) % 24
        if (index > 12) return -sine(index - 12)
        if (index > 6) index = 12 - index
        return sineTable[index]
    }

    fun tangent(ofTwelfths: Int): Expr? {
        val index = ((ofTwelfths % 12) + 12) % 12
        if (index == 6) return null
        return if (index < 6) tangentTable[index] else -tangentTable[12 - index]
    }

    fun unitVector(ofTwelfths: Int): Expr? =
        sine(ofTwelfths + 6) + makeProduct(listOf(sine(ofTwelfths), Expr.I))

    fun angle(twelfths: Int): Expr =
        if (twelfths == 0) Expr.ZERO else makeProduct(listOf(Expr.Number(Rational(twelfths, 12)), Expr.PI))

    fun twelfthsWhoseSineIs(value: Expr): Int? {
        for (k in 0..6) {
            if (sineTable[k] == value) return k
            if (-sineTable[k] == value) return -k
        }
        return null
    }

    fun twelfthsWhoseTangentIs(value: Expr): Int? {
        for (k in 0..5) {
            if (tangentTable[k] == value) return k
            if (-tangentTable[k] == value) return -k
        }
        return null
    }
}
