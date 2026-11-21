package dev.kosuke.mantissa.core

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin

/** Exact and high-precision numeric roots of a univariate [RationalPolynomial]. */
object PolynomialRoots {
    data class Roots(
        val exact: List<Expr> = emptyList(),
        val numeric: List<ComplexDecimal> = emptyList(),
    )

    fun solve(input: RationalPolynomial): Roots {
        if (input.degree < 1) return Roots()
        val exact = ArrayList<Expr>()
        val numeric = ArrayList<ComplexDecimal>()
        var polynomial = input.squarefree

        if (polynomial[0].isZero) {
            exact.add(Expr.ZERO)
            polynomial = RationalPolynomial(polynomial.coefficients.drop(1))
        }

        val (rational, rest) = polynomial.rationalRoots()
        for (r in rational) exact.add(Expr.Number(r))
        polynomial = rest

        when {
            polynomial.degree < 1 -> return Roots(exact = exact, numeric = numeric)
            polynomial.degree == 1 -> {
                exact.add(Expr.Number(-polynomial[0] / polynomial[1]))
                return Roots(exact = exact, numeric = numeric)
            }
            polynomial.degree == 2 -> {
                exact.addAll(quadratic(polynomial[2], polynomial[1], polynomial[0]))
                return Roots(exact = exact, numeric = numeric)
            }
        }

        val sub = polynomial.substitution
        if (sub != null && 24 % sub.first == 0) {
            val (k, inner) = sub
            val solved = solve(inner)
            if (solved.numeric.isEmpty()) {
                for (u in solved.exact) {
                    exact.addAll(kthRoots(u, k))
                }
                return Roots(exact = exact, numeric = numeric)
            }
        }

        NumericRoots.roots(polynomial)?.let { numeric.addAll(it) }
        return Roots(exact = exact, numeric = numeric)
    }

    fun quadratic(a: Rational, b: Rational, c: Rational): List<Expr> {
        val discriminant = b * b - Rational(4) * a * c
        val scale = Expr.Number(Rational.ONE / (Rational(2) * a))
        if (discriminant.isZero) return listOf(Expr.Number(-b / (Rational(2) * a)))
        val root = makePower(Expr.Number(discriminant), Expr.fraction(1, 2))
        return listOf(
            makeProduct(listOf(scale, makeSum(listOf(Expr.Number(-b), root)))),
            makeProduct(listOf(scale, makeSum(listOf(Expr.Number(-b), -root)))),
        )
    }

    fun kthRoots(u: Expr, k: Int): List<Expr> {
        val principal = makePower(u, Expr.fraction(1, k))
        return (0 until k).map { j ->
            val turn = makeProduct(listOf(Expr.Number(Rational(2 * j, k)), Expr.PI, Expr.I))
            makeProduct(listOf(principal, makePower(Expr.E, turn)))
        }
    }
}

/** Aberth-Ehrlich + extended-precision Newton root finder for univariate [RationalPolynomial]s. */
object NumericRoots {
    private data class Complex(
        val re: Double,
        val im: Double,
    ) {
        operator fun plus(other: Complex): Complex = Complex(re + other.re, im + other.im)
        operator fun minus(other: Complex): Complex = Complex(re - other.re, im - other.im)
        operator fun times(other: Complex): Complex =
            Complex(re * other.re - im * other.im, re * other.im + im * other.re)
        operator fun div(other: Complex): Complex {
            val norm = other.re * other.re + other.im * other.im
            return Complex(
                re = (re * other.re + im * other.im) / norm,
                im = (im * other.re - re * other.im) / norm,
            )
        }
        val magnitude: Double get() = hypot(re, im)
    }

    fun roots(polynomial: RationalPolynomial, precision: Int = 50): List<ComplexDecimal>? {
        val degree = polynomial.degree
        if (degree < 1 || degree > 40) return null
        val coefficients = polynomial.coefficients.map { BigDecimal.fromRational(it, precision = 30).doubleValue }
        if (!coefficients.all { it.isFinite() && abs(it) < 1e100 }) return null

        val guesses = aberth(coefficients) ?: return null
        val roots = ArrayList<ComplexDecimal>(guesses.size)
        val working = precision + 15
        val exact = polynomial.coefficients.map { BigDecimal.fromRational(it, precision = working) }
        for (guess in guesses) {
            val start = complexDecimalFromDouble(guess.re, guess.im) ?: return null
            roots.add(start)
        }
        var steps = 0
        var digits = 12
        while (digits < working) {
            digits *= 2
            steps += 1
        }
        for (index in roots.indices) {
            var z = roots[index]
            for (step in 0 until (steps + 2)) {
                val next = newton(exact, z, working) ?: break
                z = next
            }
            roots[index] = z
        }

        return roots.map { root ->
            var cleaned = root
            val imaginary = cleaned.imaginary.decimalOrder
            if (imaginary != null) {
                val size = cleaned.real.decimalOrder ?: imaginary
                if (imaginary < maxOf(size, 0) - precision + 5 || imaginary < -(precision - 5)) {
                    cleaned = ComplexDecimal(real = cleaned.real, imaginary = BigDecimal(0))
                }
            }
            cleaned.roundedToSignificantDigits(precision)
        }
    }

    private fun complexDecimalFromDouble(re: Double, im: Double): ComplexDecimal? {
        if (!re.isFinite() || !im.isFinite()) return null
        val real = BigDecimal.parse(re.toString()) ?: return null
        val imaginary = BigDecimal.parse(im.toString()) ?: return null
        return ComplexDecimal(real = real, imaginary = imaginary)
    }

    private fun newton(coefficients: List<BigDecimal>, z: ComplexDecimal, p: Int): ComplexDecimal? {
        var value = ComplexDecimal(real = BigDecimal(0))
        var slope = ComplexDecimal(real = BigDecimal(0))
        for (i in coefficients.indices.reversed()) {
            slope = slope.multipliedBy(z, p).adding(value, p)
            value = value.multipliedBy(z, p).adding(ComplexDecimal(real = coefficients[i]), p)
        }
        if (value.isZero) return z
        val step = try {
            value.dividedBy(slope, p)
        } catch (_: MathException) {
            return null
        }
        return z.adding(-step, p)
    }

    private fun aberth(coefficients: List<Double>): List<Complex>? {
        val n = coefficients.size - 1
        val radius = abs(coefficients[0] / coefficients[n]).pow(1.0 / n.toDouble())
        val scale = if (radius.isFinite() && radius > 0.0) radius else 1.0
        val z = MutableList(n) { k ->
            val angle = 2.0 * Math.PI * k.toDouble() / n.toDouble() + 0.4
            Complex(re = scale * cos(angle), im = scale * sin(angle))
        }

        repeat(500) {
            var largest = 0.0
            for (k in 0 until n) {
                var value = Complex(0.0, 0.0)
                var slope = Complex(0.0, 0.0)
                for (i in coefficients.indices.reversed()) {
                    slope = slope * z[k] + value
                    value = value * z[k] + Complex(coefficients[i], 0.0)
                }
                if (value.magnitude == 0.0) continue
                val ratio = value / slope
                var sum = Complex(0.0, 0.0)
                for (j in 0 until n) {
                    if (j == k) continue
                    val difference = z[k] - z[j]
                    if (difference.magnitude == 0.0) continue
                    sum = sum + Complex(1.0, 0.0) / difference
                }
                val denominator = Complex(1.0, 0.0) - ratio * sum
                val correction = ratio / denominator
                if (!correction.re.isFinite() || !correction.im.isFinite()) return null
                z[k] = z[k] - correction
                largest = maxOf(largest, correction.magnitude / maxOf(z[k].magnitude, 1e-300))
            }
            if (largest < 1e-15) return z
        }
        return z
    }
}
