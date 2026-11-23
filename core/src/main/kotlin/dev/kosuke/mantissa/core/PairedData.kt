package dev.kosuke.mantissa.core

/**
 * Two-variable paired statistical data `(x, y)` for covariance, correlation, and least-squares regression.
 * All intermediate sums and linear regression parameters are exact.
 */
class PairedData private constructor(
    val xs: List<Expr>,
    val ys: List<Expr>,
) {
    override fun equals(other: Any?): Boolean =
        other is PairedData && xs == other.xs && ys == other.ys

    override fun hashCode(): Int = 31 * xs.hashCode() + ys.hashCode()

    val count: Int
        get() = xs.size

    val sumX: Expr
        get() = sum(xs)

    val sumY: Expr
        get() = sum(ys)

    val sumXX: Expr
        get() = sum(xs.map { it * it })

    val sumYY: Expr
        get() = sum(ys.map { it * it })

    val sumXY: Expr
        get() = sum(xs.zip(ys) { x, y -> x * y })

    private fun centered(squares: Expr, first: Expr, second: Expr): Expr {
        val correction = (first * second).dividedBy(Expr.integer(count))
        return (squares - correction).expanded()
    }

    /** Σ(x − x̄)². */
    val sxx: Expr
        get() = centered(sumXX, sumX, sumX)

    /** Σ(y − ȳ)². */
    val syy: Expr
        get() = centered(sumYY, sumY, sumY)

    /** Σ(x − x̄)(y − ȳ). */
    val sxy: Expr
        get() = centered(sumXY, sumX, sumY)

    val meanX: Expr
        get() = sumX.dividedBy(Expr.integer(count)).expanded()

    val meanY: Expr
        get() = sumY.dividedBy(Expr.integer(count)).expanded()

    /** The covariance: `Σ(x - x̄)(y - ȳ)` over `n - 1` (sample) or `n` (population). */
    fun covariance(population: Boolean): Expr =
        sxy.dividedBy(Expr.integer(if (population) count else count - 1)).expanded()

    /** Pearson's correlation coefficient `r = Sxy / √(Sxx Syy)`. */
    fun correlation(): Expr {
        val vx = sxx
        val vy = syy
        if (vx.isZeroEntry || vy.isZeroEntry) throw MathException(MathError.DegenerateData)
        return sxy.dividedBy((vx * vy).expanded().raisedTo(Expr.fraction(1, 2)))
    }

    /** The coefficient of determination `r² = Sxy² / (Sxx Syy)`. */
    fun determination(): Expr {
        val vx = sxx
        val vy = syy
        val vxy = sxy
        if (vx.isZeroEntry || vy.isZeroEntry) throw MathException(MathError.DegenerateData)
        return (vxy * vxy).expanded().dividedBy((vx * vy).expanded()).expanded()
    }

    /** The slope `a` of the least-squares line `y = a x + b`. */
    fun slope(): Expr {
        val vx = sxx
        if (vx.isZeroEntry) throw MathException(MathError.DegenerateData)
        return sxy.dividedBy(vx).expanded()
    }

    /** The intercept `b` of the least-squares line `y = a x + b`. */
    fun intercept(): Expr =
        (meanY - slope() * meanX).expanded()

    companion object {
        private fun sum(terms: List<Expr>): Expr = makeSum(terms).expanded()

        /** Validates at least two real `(x, y)` pairs of equal length. */
        operator fun invoke(xs: List<Expr>, ys: List<Expr>): PairedData {
            if (xs.size != ys.size) throw MathException(MathError.DimensionMismatch)
            if (xs.size < 2) throw MathException(MathError.InsufficientData)
            for (value in xs) DataSet.requireReal(value)
            for (value in ys) DataSet.requireReal(value)
            return PairedData(xs, ys)
        }
    }
}
