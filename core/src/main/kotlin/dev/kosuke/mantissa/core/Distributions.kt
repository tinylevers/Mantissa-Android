package dev.kosuke.mantissa.core

/**
 * Exact probability distributions (binomial, Poisson, geometric, hypergeometric, uniform, exponential)
 * and continuous statistical distributions (normal, Student's t, chi-squared, Fisher's F).
 */
object Distributions {
    const val MAX_COUNT: Int = 2000

    fun evaluate(function: FunctionName, x: List<Expr>): Expr = when (function) {
        FunctionName.Binompdf, FunctionName.Binomcdf, FunctionName.Binominv -> binomial(function, x)
        FunctionName.Poissonpdf, FunctionName.Poissoncdf, FunctionName.Poissoninv -> poisson(function, x)
        FunctionName.Geompdf, FunctionName.Geomcdf, FunctionName.Geominv -> geometric(function, x)
        FunctionName.Hyperpdf, FunctionName.Hypercdf -> hypergeometric(function, x)
        FunctionName.Uniformpdf, FunctionName.Uniformcdf, FunctionName.Uniforminv -> uniform(function, x)
        FunctionName.Exponentialpdf, FunctionName.Exponentialcdf, FunctionName.Exponentialinv -> exponential(function, x)
        else -> throw MathException(MathError.Unsupported)
    }

    private fun rational(value: Expr): Rational =
        value.rational ?: throw MathException(MathError.Unsupported)

    private fun whole(value: Expr, range: IntRange): Int {
        val number = rational(value)
        if (!number.isInteger) throw MathException(MathError.Domain)
        val integer = number.numerator.asLong ?: throw MathException(MathError.Domain)
        if (integer < range.first.toLong() || integer > range.last.toLong()) {
            if (integer > range.last.toLong() && range.last == MAX_COUNT) {
                throw MathException(MathError.Overflow)
            }
            throw MathException(MathError.Domain)
        }
        return integer.toInt()
    }

    private fun probability(value: Expr): Rational {
        val number = rational(value)
        if (number.isNegative || number > Rational.ONE) throw MathException(MathError.Domain)
        return number
    }

    private fun floorAt(value: Expr, upper: Int): Int {
        val number = rational(value)
        if (number.isNegative) return -1
        val integer = number.numerator.floorDividedBy(number.denominator).asLong ?: return upper
        return minOf(integer, upper.toLong()).toInt()
    }

    private fun wholeAt(value: Expr): Long? {
        val number = rational(value)
        if (!number.isInteger) return null
        return number.numerator.asLong
    }

    // Binomial

    /**
     * The numbers of ways of `0…k` successes, each as a whole multiple of `1 / b^n` for `p = a / b`: adding them over one
     * denominator reduces once, where adding the fractions term by term takes minutes.
     */
    private fun binomialNumerators(n: Int, p: Rational): Sequence<BigInt> {
        val success = p.numerator
        val failure = p.denominator - p.numerator
        if (failure.isZero) return sequence { for (k in 0..n) yield(if (k == n) success.power(n) else BigInt.ZERO) }
        return sequence {
            var term = failure.power(n)
            for (k in 0..n) {
                yield(term)
                term = term * BigInt(n - k) * success / (BigInt(k + 1) * failure)
            }
        }
    }

    private fun combinations(n: Int, k: Int): BigInt =
        NumberTheory.combinations(n, k) ?: throw MathException(MathError.Overflow)

    private fun binomialMass(n: Int, k: Int, p: Rational): Rational {
        if (k !in 0..n) return Rational.ZERO
        return Rational(combinations(n, k)) * p.power(k) * (Rational.ONE - p).power(n - k)
    }

    private fun binomial(function: FunctionName, x: List<Expr>): Expr {
        val n = whole(x[0], 0..MAX_COUNT)
        val p = probability(x[1])
        return when (function) {
            FunctionName.Binompdf -> {
                val k = wholeAt(x[2])
                if (k == null || k < 0L || k > n.toLong()) return Expr.ZERO
                Expr.Number(binomialMass(n, k.toInt(), p))
            }
            FunctionName.Binomcdf -> {
                val k = floorAt(x[2], upper = n)
                if (k < 0) return Expr.ZERO
                var sum = BigInt.ZERO
                for (numerator in binomialNumerators(n, p).take(k + 1)) sum += numerator
                Expr.Number(Rational(sum, p.denominator.power(n)))
            }
            else -> {
                val q = probability(x[2])
                val reached = q.numerator * p.denominator.power(n)
                var sum = BigInt.ZERO
                binomialNumerators(n, p).forEachIndexed { k, numerator ->
                    sum += numerator
                    if (sum * q.denominator >= reached) return Expr.integer(k)
                }
                Expr.integer(n)
            }
        }
    }

    // Hypergeometric

    private fun hypergeometric(function: FunctionName, x: List<Expr>): Expr {
        val population = whole(x[0], 0..MAX_COUNT)
        val successes = whole(x[1], 0..population)
        val drawn = whole(x[2], 0..population)
        val low = maxOf(0, drawn - (population - successes))
        val high = minOf(drawn, successes)
        fun mass(k: Int): Rational {
            if (k !in low..high) return Rational.ZERO
            val ways = combinations(successes, k) * combinations(population - successes, drawn - k)
            return Rational(ways, combinations(population, drawn))
        }
        if (function == FunctionName.Hyperpdf) {
            val k = wholeAt(x[3])
            if (k == null || k < low.toLong() || k > high.toLong()) return Expr.ZERO
            return Expr.Number(mass(k.toInt()))
        }
        val k = floorAt(x[3], upper = high)
        var sum = Rational.ZERO
        if (k >= low) {
            for (j in low..k) {
                sum += mass(j)
            }
        }
        return Expr.Number(sum)
    }

    // Poisson

    private fun poissonTerm(rate: Rational, j: Int): Rational {
        val factorial = NumberTheory.factorial(j) ?: throw MathException(MathError.Overflow)
        return rate.power(j) / Rational(factorial)
    }

    private fun poisson(function: FunctionName, x: List<Expr>): Expr {
        val rate = rational(x[0])
        if (rate.isNegative) throw MathException(MathError.Domain)
        val decay = Expr.E.raisedTo(Expr.Number(-rate))
        return when (function) {
            FunctionName.Poissonpdf -> {
                val k = wholeAt(x[1]) ?: return Expr.ZERO
                if (k < 0L) return Expr.ZERO
                if (k > MAX_COUNT.toLong()) throw MathException(MathError.Overflow)
                decay * Expr.Number(poissonTerm(rate, k.toInt()))
            }
            FunctionName.Poissoncdf -> {
                val k = floorAt(x[1], upper = MAX_COUNT)
                if (k < 0) return Expr.ZERO
                // Σ λ^j / j! over the one denominator b^k k!, for λ = a / b.
                var term = rate.denominator.power(k) * (NumberTheory.factorial(k) ?: throw MathException(MathError.Overflow))
                val denominator = term
                var sum = term
                for (j in 0 until k) {
                    term = term * rate.numerator / (rate.denominator * BigInt(j + 1))
                    sum += term
                }
                decay * Expr.Number(Rational(sum, denominator))
            }
            else -> {
                val q = probability(x[1])
                if (q >= Rational.ONE) throw MathException(MathError.Domain)
                if (rate.isZero || q.isZero) return Expr.ZERO
                // Smallest k with e^-λ Σ λ^j/j! >= q at 70 digits (irrational cdf is never equal to rational q).
                val digits = 70
                val lambda = BigDecimal.fromRational(rate, precision = digits)
                val threshold = BigDecimal.fromRational(q, precision = digits) * lambda.exp(precision = digits)
                var term = BigDecimal(1)
                var sum = BigDecimal(1)
                var k = 0
                while (sum < threshold) {
                    k += 1
                    if (k > MAX_COUNT * 5) throw MathException(MathError.Overflow)
                    term = (term * lambda).dividedBy(BigDecimal(k), precision = digits)
                    sum += term
                }
                Expr.integer(k)
            }
        }
    }

    // Geometric

    private fun geometric(function: FunctionName, x: List<Expr>): Expr {
        val p = rational(x[0])
        if (p <= Rational.ZERO || p > Rational.ONE) throw MathException(MathError.Domain)
        val failure = Rational.ONE - p
        return when (function) {
            FunctionName.Geompdf -> {
                val k = wholeAt(x[1]) ?: return Expr.ZERO
                if (k < 1L) return Expr.ZERO
                if (k > (MAX_COUNT * 5).toLong()) throw MathException(MathError.Overflow)
                Expr.Number(failure.power((k - 1L).toInt()) * p)
            }
            FunctionName.Geomcdf -> {
                val k = floorAt(x[1], upper = MAX_COUNT * 5)
                if (k < 1) return Expr.ZERO
                Expr.Number(Rational.ONE - failure.power(k))
            }
            else -> {
                val q = probability(x[1])
                if (q >= Rational.ONE) throw MathException(MathError.Domain)
                if (q.isZero || failure.isZero) return Expr.ONE
                val digits = 80
                val ratio = BigDecimal.fromRational(Rational.ONE - q, precision = digits)
                    .ln(precision = digits)
                    .dividedBy(
                        BigDecimal.fromRational(failure, precision = digits).ln(precision = digits),
                        precision = digits,
                    )
                val nearest = ratio.roundedToPlaces(0)
                if ((ratio - nearest).magnitude >= BigDecimal(BigInt.ONE, -50)) {
                    val floor = ratio.floor.asLong ?: throw MathException(MathError.Overflow)
                    if (floor >= 1_000_000_000L) throw MathException(MathError.Overflow)
                    return Expr.integer(maxOf(1L, floor + 1L))
                }
                val nearestLong = nearest.asLong ?: throw MathException(MathError.Overflow)
                if (nearestLong > (MAX_COUNT * 5).toLong()) throw MathException(MathError.Overflow)
                var k = maxOf(nearestLong.toInt(), 1)
                val target = Rational.ONE - q
                while (k > 1 && failure.power(k - 1) <= target) k -= 1
                while (failure.power(k) > target) k += 1
                Expr.integer(k)
            }
        }
    }

    // Normal

    /** Normal distribution with optional mean (0) and standard deviation (1). */
    fun normal(function: FunctionName, x: List<Expr>): Expr {
        val mean = if (x.size >= 2) x[1] else Expr.ZERO
        val deviation = if (x.size == 3) x[2] else Expr.ONE
        if (sign(deviation) <= 0) throw MathException(MathError.Domain)
        val root2 = Expr.integer(2).raisedTo(Expr.fraction(1, 2))
        return when (function) {
            FunctionName.Normalpdf -> {
                val distance = (x[0] - mean).expanded()
                val exponent = (-(distance * distance)).dividedBy(Expr.integer(2) * deviation * deviation)
                val width = deviation * (Expr.integer(2) * Expr.PI).raisedTo(Expr.fraction(1, 2))
                Expr.E.raisedTo(exponent.expanded()).dividedBy(width)
            }
            FunctionName.Normalcdf -> {
                val z = (x[0] - mean).dividedBy(deviation * root2).expanded()
                val half = Expr.fraction(1, 2)
                val side = z.numericSign ?: return half + half * Expr.apply(MathFunction.Erf, listOf(z))
                if (side < 0) half * Expr.apply(MathFunction.Erfc, listOf(-z))
                else Expr.ONE - half * Expr.apply(MathFunction.Erfc, listOf(z))
            }
            FunctionName.Normalinv -> {
                val z = Expr.apply(MathFunction.Probit, listOf(x[0]))
                (mean + deviation * z).expanded()
            }
            else -> throw MathException(MathError.Unsupported)
        }
    }

    // Student's t, χ², and F

    fun continuous(function: FunctionName, x: List<Expr>): Expr = when (function) {
        FunctionName.Tpdf, FunctionName.Tcdf, FunctionName.Tinv -> student(function, x)
        FunctionName.Chisqpdf, FunctionName.Chisqcdf, FunctionName.Chisqinv -> chiSquared(function, x)
        FunctionName.Fpdf, FunctionName.Fcdf, FunctionName.Finv -> fisher(function, x)
        else -> throw MathException(MathError.Unsupported)
    }

    private fun positive(value: Expr) {
        if (sign(value) <= 0) throw MathException(MathError.Domain)
    }

    private fun openProbability(value: Expr) {
        if (sign(value) <= 0 || sign(Expr.ONE - value) <= 0) throw MathException(MathError.Domain)
    }

    private fun student(function: FunctionName, x: List<Expr>): Expr {
        val z = x[0]
        val nu = x[1]
        positive(nu)
        val half = Expr.fraction(1, 2)
        return when (function) {
            FunctionName.Tpdf -> {
                val top = Expr.apply(MathFunction.Gamma, listOf((nu + Expr.ONE) * half))
                val bottom = (nu * Expr.PI).raisedTo(half) * Expr.apply(MathFunction.Gamma, listOf(nu * half))
                val shape = (Expr.ONE + (z * z).dividedBy(nu)).raisedTo(-((nu + Expr.ONE) * half))
                top.dividedBy(bottom) * shape
            }
            FunctionName.Tcdf -> {
                val tail = Expr.apply(MathFunction.Betainc, listOf(nu.dividedBy(nu + z * z), nu * half, half))
                val side = z.numericSign ?: return half +
                    z.dividedBy(Expr.integer(2) * Expr.apply(MathFunction.Abs, listOf(z))) * (Expr.ONE - tail)
                when {
                    side < 0 -> half * tail
                    side == 0 -> half
                    else -> Expr.ONE - half * tail
                }
            }
            else -> {
                openProbability(z)
                val p = z
                val halfSide = (p - half).numericSign ?: throw MathException(MathError.Unsupported)
                if (halfSide == 0) return Expr.ZERO
                val below = halfSide < 0
                val twiceTail = if (below) Expr.integer(2) * p else Expr.integer(2) * (Expr.ONE - p)
                val y = Expr.apply(MathFunction.Betaincinv, listOf(twiceTail, nu * half, half))
                val magnitude = (nu * (Expr.ONE - y)).dividedBy(y).raisedTo(half)
                if (below) -magnitude else magnitude
            }
        }
    }

    private fun chiSquared(function: FunctionName, x: List<Expr>): Expr {
        val z = x[0]
        val k = x[1]
        positive(k)
        val half = Expr.fraction(1, 2)
        return when (function) {
            FunctionName.Chisqpdf -> {
                val side = z.numericSign
                if (side != null) {
                    if (side < 0) return Expr.ZERO
                    if (side == 0) {
                        val order = sign(k - Expr.integer(2))
                        if (order < 0) throw MathException(MathError.NoValue)
                        return if (order == 0) half else Expr.ZERO
                    }
                }
                val scale = Expr.integer(2).raisedTo(k * half) * Expr.apply(MathFunction.Gamma, listOf(k * half))
                (z.raisedTo(k * half - Expr.ONE) * Expr.E.raisedTo(-(z * half))).dividedBy(scale)
            }
            FunctionName.Chisqcdf -> {
                val side = z.numericSign
                if (side != null && side <= 0) return Expr.ZERO
                Expr.apply(MathFunction.Gammainc, listOf(k * half, z * half))
            }
            else -> {
                val p = z
                if (sign(p) < 0 || sign(Expr.ONE - p) <= 0) throw MathException(MathError.Domain)
                if (sign(p) == 0) return Expr.ZERO
                Expr.integer(2) * Expr.apply(MathFunction.Gammaincinv, listOf(k * half, p))
            }
        }
    }

    private fun fisher(function: FunctionName, x: List<Expr>): Expr {
        val z = x[0]
        val d1 = x[1]
        val d2 = x[2]
        positive(d1)
        positive(d2)
        val half = Expr.fraction(1, 2)
        val a = d1 * half
        val b = d2 * half
        return when (function) {
            FunctionName.Fpdf -> {
                val side = z.numericSign
                if (side != null) {
                    if (side < 0) return Expr.ZERO
                    if (side == 0) {
                        val order = sign(d1 - Expr.integer(2))
                        if (order < 0) throw MathException(MathError.NoValue)
                        return if (order == 0) Expr.ONE else Expr.ZERO
                    }
                }
                val beta = (Expr.apply(MathFunction.Gamma, listOf(a)) * Expr.apply(MathFunction.Gamma, listOf(b)))
                    .dividedBy(Expr.apply(MathFunction.Gamma, listOf(a + b)))
                val numerator = (d1 * z).raisedTo(d1) * d2.raisedTo(d2)
                val root = numerator.dividedBy((d1 * z + d2).raisedTo(d1 + d2)).raisedTo(half)
                root.dividedBy(z * beta)
            }
            FunctionName.Fcdf -> {
                val side = z.numericSign
                if (side != null && side <= 0) return Expr.ZERO
                Expr.apply(MathFunction.Betainc, listOf((d1 * z).dividedBy(d1 * z + d2), a, b))
            }
            else -> {
                val p = z
                if (sign(p) < 0 || sign(Expr.ONE - p) <= 0) throw MathException(MathError.Domain)
                if (sign(p) == 0) return Expr.ZERO
                val y = Expr.apply(MathFunction.Betaincinv, listOf(p, a, b))
                (d2 * y).dividedBy(d1 * (Expr.ONE - y))
            }
        }
    }

    // Uniform and exponential

    private fun sign(value: Expr): Int =
        value.numericSign ?: throw MathException(MathError.Unsupported)

    private fun uniform(function: FunctionName, x: List<Expr>): Expr {
        val a = x[1]
        val b = x[2]
        val width = (b - a).expanded()
        if (sign(width) <= 0) throw MathException(MathError.Domain)
        return when (function) {
            FunctionName.Uniformpdf -> {
                val belowStart = sign(x[0] - a)
                val aboveEnd = sign(b - x[0])
                if (belowStart < 0 || aboveEnd < 0) Expr.ZERO else Expr.ONE.dividedBy(width)
            }
            FunctionName.Uniformcdf -> {
                if (sign(x[0] - a) <= 0) return Expr.ZERO
                if (sign(b - x[0]) <= 0) return Expr.ONE
                (x[0] - a).dividedBy(width).expanded()
            }
            else -> {
                val p = x[0]
                if (sign(p) < 0 || sign(Expr.ONE - p) < 0) throw MathException(MathError.Domain)
                (a + p * width).expanded()
            }
        }
    }

    private fun exponential(function: FunctionName, x: List<Expr>): Expr {
        val rate = x[1]
        if (sign(rate) <= 0) throw MathException(MathError.Domain)
        return when (function) {
            FunctionName.Exponentialpdf -> {
                if (sign(x[0]) < 0) Expr.ZERO else rate * Expr.E.raisedTo(-(rate * x[0]))
            }
            FunctionName.Exponentialcdf -> {
                if (sign(x[0]) <= 0) Expr.ZERO else Expr.ONE - Expr.E.raisedTo(-(rate * x[0]))
            }
            else -> {
                val p = x[0]
                if (sign(p) < 0 || sign(Expr.ONE - p) <= 0) throw MathException(MathError.Domain)
                (-Expr.apply(MathFunction.Ln, listOf(Expr.ONE - p))).dividedBy(rate)
            }
        }
    }
}
