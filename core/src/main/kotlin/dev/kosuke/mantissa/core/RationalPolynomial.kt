package dev.kosuke.mantissa.core

/** A univariate polynomial with [Rational] coefficients (`coefficients[k]` multiplies `x^k`). */
class RationalPolynomial(rawCoefficients: List<Rational>) {
    val coefficients: List<Rational> = run {
        val trimmed = rawCoefficients.toMutableList()
        while (trimmed.lastOrNull()?.isZero == true) {
            trimmed.removeAt(trimmed.lastIndex)
        }
        trimmed
    }

    operator fun get(index: Int): Rational =
        if (index in coefficients.indices) coefficients[index] else Rational.ZERO

    val degree: Int
        get() = coefficients.size - 1

    val isZero: Boolean
        get() = coefficients.isEmpty()

    val leading: Rational
        get() = coefficients.lastOrNull() ?: Rational.ZERO

    fun evaluate(x: Rational): Rational {
        var result = Rational.ZERO
        for (i in coefficients.indices.reversed()) {
            result = result * x + coefficients[i]
        }
        return result
    }

    val derivative: RationalPolynomial
        get() {
            if (coefficients.size <= 1) return RationalPolynomial(emptyList())
            return RationalPolynomial((1 until coefficients.size).map { coefficients[it] * Rational(it) })
        }

    fun quotientAndRemainder(divisor: RationalPolynomial): Pair<RationalPolynomial, RationalPolynomial> {
        require(!divisor.isZero) { "Division by the zero polynomial" }
        val remainder = coefficients.toMutableList()
        if (degree < divisor.degree) return RationalPolynomial(emptyList()) to this
        val quotient = MutableList(degree - divisor.degree + 1) { Rational.ZERO }
        while (remainder.size >= divisor.coefficients.size) {
            val factor = remainder.last() / divisor.leading
            val shift = remainder.size - divisor.coefficients.size
            quotient[shift] = factor
            for (index in divisor.coefficients.indices) {
                remainder[index + shift] = remainder[index + shift] - factor * divisor.coefficients[index]
            }
            remainder.removeAt(remainder.lastIndex)
            while (remainder.lastOrNull()?.isZero == true) {
                remainder.removeAt(remainder.lastIndex)
            }
        }
        return RationalPolynomial(quotient) to RationalPolynomial(remainder)
    }

    val squarefree: RationalPolynomial
        get() {
            if (degree < 2) return this
            val common = gcd(this, derivative)
            return if (common.degree >= 1) quotientAndRemainder(common).first else this
        }

    fun deflated(root: Rational): RationalPolynomial {
        if (degree < 1) return this
        val quotient = MutableList(degree) { Rational.ZERO }
        var carry = Rational.ZERO
        for (index in degree downTo 1) {
            carry = coefficients[index] + carry * root
            quotient[index - 1] = carry
        }
        return RationalPolynomial(quotient)
    }

    val primitiveIntegerCoefficients: List<BigInt>
        get() {
            var multiple = BigInt.ONE
            for (coefficient in coefficients) {
                multiple = multiple / BigInt.gcd(multiple, coefficient.denominator) * coefficient.denominator
            }
            val integers = coefficients.map { it.numerator * (multiple / it.denominator) }
            var divisor = BigInt.ZERO
            for (integer in integers) {
                divisor = BigInt.gcd(divisor, integer)
            }
            return if (divisor.isZero) integers else integers.map { it / divisor }
        }

    val substitution: Pair<Int, RationalPolynomial>?
        get() {
            var common = 0
            for ((index, coefficient) in coefficients.withIndex()) {
                if (index > 0 && !coefficient.isZero) {
                    common = if (common == 0) index else (BigInt.gcd(BigInt(common), BigInt(index)).asInt ?: 1)
                }
            }
            if (common <= 1) return null
            return common to RationalPolynomial((0 until coefficients.size step common).map { coefficients[it] })
        }

    fun rationalRoots(): Pair<List<Rational>, RationalPolynomial> {
        if (degree < 1 || this[0].isZero) return emptyList<Rational>() to this
        val integers = primitiveIntegerCoefficients
        val constants = divisors(integers.first().magnitude) ?: return emptyList<Rational>() to this
        val leadings = divisors(integers.last().magnitude) ?: return emptyList<Rational>() to this
        if (constants.size.toLong() * leadings.size.toLong() * degree.toLong() > 400_000L) {
            return emptyList<Rational>() to this
        }

        var polynomial = this
        var integerCoefficients = integers
        val roots = ArrayList<Rational>()
        for (numerator in constants) {
            for (denominator in leadings) {
                if (!BigInt.gcd(numerator, denominator).isOne) continue
                for (sign in intArrayOf(1, -1)) {
                    val top = if (sign < 0) -numerator else numerator
                    while (polynomial.degree >= 1 && vanishes(integerCoefficients, top, denominator)) {
                        val candidate = Rational(top, denominator)
                        roots.add(candidate)
                        polynomial = polynomial.deflated(candidate)
                        integerCoefficients = polynomial.primitiveIntegerCoefficients
                    }
                }
            }
        }
        return roots to polynomial
    }

    fun irreducibleFactors(): List<RationalPolynomial> {
        if (degree < 1) return emptyList()
        var rest = RationalPolynomial(positiveIntegers(this))
        val factors = ArrayList<RationalPolynomial>()
        val x = RationalPolynomial(listOf(Rational.ZERO, Rational.ONE))

        while (rest.degree >= 1 && rest[0].isZero) {
            rest = RationalPolynomial(rest.coefficients.drop(1))
            factors.add(x)
        }
        if (rest.degree >= 1) {
            val (roots, remaining) = rest.rationalRoots()
            for (root in roots) {
                factors.add(RationalPolynomial(listOf(Rational(-root.numerator), Rational(root.denominator))))
            }
            rest = remaining
        }
        factors.addAll(rest.factorsWithoutRoots())
        return factors
    }

    fun factorsWithoutRoots(): List<RationalPolynomial> {
        if (degree < 1) return emptyList()
        var rest = RationalPolynomial(positiveIntegers(this))
        val factors = ArrayList<RationalPolynomial>()
        while (rest.degree >= 4) {
            val factor = rest.kroneckerFactor() ?: break
            factors.add(factor)
            rest = RationalPolynomial(positiveIntegers(rest.quotientAndRemainder(factor).first))
        }
        if (rest.degree >= 1) factors.add(rest)
        return factors.sortedWith(
            compareBy<RationalPolynomial> { it.degree }
                .thenBy { it.coefficients.joinToString(",") { c -> c.toString() } },
        )
    }

    fun kroneckerFactor(): RationalPolynomial? {
        if (degree < 4 || degree > 24) return null
        val candidatesLimit = 6_000
        val order = listOf(0, 1, -1, 2, -2, 3, -3, 4, -4, 5, -5, 6, -6)

        for (factorDegree in 2..minOf(degree / 2, 5)) {
            val points = order.take(factorDegree + 1)
            val divisorLists = ArrayList<List<Rational>>(points.size)
            var count = 1L
            var feasible = true
            for ((index, point) in points.withIndex()) {
                val value = evaluate(Rational(point))
                val divs = if (value.isZero) null else divisors(value.numerator.magnitude)
                if (divs == null) {
                    feasible = false
                    break
                }
                val signed = ArrayList<Rational>(divs.size * 2)
                for (d in divs) signed.add(Rational(d))
                if (index > 0) {
                    for (d in divs) signed.add(Rational(-d))
                }
                divisorLists.add(signed)
                count *= signed.size.toLong()
                if (count > candidatesLimit.toLong()) {
                    feasible = false
                    break
                }
            }
            if (!feasible) continue

            val basis = ArrayList<RationalPolynomial>(points.size)
            for ((index, point) in points.withIndex()) {
                var term = RationalPolynomial(listOf(Rational.ONE))
                var denominator = Rational.ONE
                for ((other, otherPoint) in points.withIndex()) {
                    if (other == index) continue
                    term = product(term, RationalPolynomial(listOf(Rational(-otherPoint), Rational.ONE)))
                    denominator *= Rational(point - otherPoint)
                }
                basis.add(RationalPolynomial(term.coefficients.map { it / denominator }))
            }

            val choice = IntArray(points.size)
            search@ while (true) {
                val coefficients = MutableList(factorDegree + 1) { Rational.ZERO }
                for (index in choice.indices) {
                    val value = divisorLists[index][choice[index]]
                    val basisPoly = basis[index]
                    for (power in 0..factorDegree) {
                        coefficients[power] = coefficients[power] + value * basisPoly[power]
                    }
                }
                val candidate = RationalPolynomial(coefficients)
                if (candidate.degree == factorDegree && coefficients.all { it.isInteger }) {
                    val (quotient, remainder) = quotientAndRemainder(candidate)
                    if (remainder.isZero && quotient.degree >= 1) {
                        return RationalPolynomial(positiveIntegers(candidate))
                    }
                }
                var position = choice.size - 1
                while (position >= 0) {
                    choice[position] += 1
                    if (choice[position] < divisorLists[position].size) continue@search
                    choice[position] = 0
                    position -= 1
                }
                break
            }
        }
        return null
    }

    override fun equals(other: Any?): Boolean =
        other is RationalPolynomial && coefficients == other.coefficients

    override fun hashCode(): Int = coefficients.hashCode()

    companion object {
        private fun vanishes(coefficients: List<BigInt>, a: BigInt, b: BigInt): Boolean {
            var result = coefficients.lastOrNull() ?: return true
            var power = BigInt.ONE
            for (index in coefficients.size - 2 downTo 0) {
                power *= b
                result = result * a + coefficients[index] * power
            }
            return result.isZero
        }

        fun gcd(a: RationalPolynomial, b: RationalPolynomial): RationalPolynomial {
            var x = a
            var y = b
            while (!y.isZero) {
                val rem = x.quotientAndRemainder(y).second
                x = y
                y = rem
            }
            if (x.isZero) return x
            return RationalPolynomial(x.coefficients.map { it / x.leading })
        }

        fun divisors(value: BigInt): List<BigInt>? {
            if (value.isOne) return listOf(value)
            if (value.signum <= 0) return null
            val factorization = NumberTheory.factor(value)
            if (!factorization.cofactor.isOne) return null
            var count = 1L
            for (entry in factorization.primes) {
                count *= (entry.exponent + 1).toLong()
                if (count > 50_000L) return null
            }
            var divisors = listOf(BigInt.ONE)
            for (entry in factorization.primes) {
                val next = ArrayList<BigInt>(divisors.size * (entry.exponent + 1))
                var power = BigInt.ONE
                for (e in 0..entry.exponent) {
                    for (divisor in divisors) {
                        next.add(divisor * power)
                    }
                    power *= entry.prime
                }
                divisors = next
            }
            return divisors
        }

        fun positiveIntegers(polynomial: RationalPolynomial): List<Rational> {
            var integers = polynomial.primitiveIntegerCoefficients
            if (integers.lastOrNull()?.isNegative == true) {
                integers = integers.map { -it }
            }
            return integers.map { Rational(it) }
        }

        fun product(a: RationalPolynomial, b: RationalPolynomial): RationalPolynomial {
            if (a.isZero || b.isZero) return RationalPolynomial(emptyList())
            val result = MutableList(a.degree + b.degree + 1) { Rational.ZERO }
            for (i in 0..a.degree) {
                for (j in 0..b.degree) {
                    result[i + j] = result[i + j] + a[i] * b[j]
                }
            }
            return RationalPolynomial(result)
        }
    }
}
