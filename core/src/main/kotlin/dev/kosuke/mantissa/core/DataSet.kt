package dev.kosuke.mantissa.core

/**
 * One-variable statistical data: distinct ascending exact real values with positive frequencies.
 * Sums, means, variances, order statistics, quantiles, and standard deviations are computed exactly.
 */
class DataSet private constructor(
    val values: List<Expr>,
    val frequencies: List<Int>,
    val count: Int,
    private val cumulative: IntArray,
) {
    /** The sum of the data, Σx. */
    val total: Expr
        get() = makeSum(values.indices.map { Expr.integer(frequencies[it]) * values[it] }).expanded()

    /** The sum of the squares of the data, Σx². */
    val sumOfSquares: Expr
        get() = makeSum(values.indices.map { Expr.integer(frequencies[it]) * values[it] * values[it] }).expanded()

    val mean: Expr
        get() = total.dividedBy(Expr.integer(count)).expanded()

    /** Σ(x − x̄)², the sum of squared deviations from the mean. */
    val sumOfSquaredDeviations: Expr
        get() {
            val sum = total
            val correction = (sum * sum).dividedBy(Expr.integer(count))
            return (sumOfSquares - correction).expanded()
        }

    val minimum: Expr
        get() = values[0]

    val maximum: Expr
        get() = values[values.lastIndex]

    val range: Expr
        get() = (maximum - minimum).expanded()

    /** The middle of the data from the [low]-th to the [high]-th smallest: middle value or mean of middle two. */
    private fun middle(low: Int, high: Int): Expr {
        val size = high - low + 1
        val upper = valueAtRank(low + size / 2)
        if (size % 2 == 1) return upper
        val lower = valueAtRank(low + size / 2 - 1)
        return ((lower + upper) * Expr.fraction(1, 2)).expanded()
    }

    val median: Expr
        get() = middle(1, count)

    /**
     * The values that occur most often, ascending; `null` when every distinct value occurs equally often
     * and there is more than one distinct value (no mode).
     */
    val modes: List<Expr>?
        get() {
            val highest = frequencies.maxOrNull() ?: return null
            val winners = values.indices.filter { frequencies[it] == highest }
            if (winners.size == values.size && values.size > 1) return null
            return winners.map { values[it] }
        }

    /** The [rank]-th smallest datum, counting from 1. */
    fun valueAtRank(rank: Int): Expr {
        require(rank in 1..count) { "Rank $rank out of bounds 1..$count" }
        var low = 0
        var high = values.size - 1
        while (low < high) {
            val middle = (low + high) ushr 1
            if (cumulative[middle] >= rank) high = middle else low = middle + 1
        }
        return values[low]
    }

    /**
     * The first, second, or third quartile: median of the lower half, full data, or upper half;
     * for odd count, the middle datum belongs to neither half. A single datum returns itself for all three.
     */
    fun quartile(k: Int): Expr {
        if (k !in 1..3) throw MathException(MathError.Domain)
        if (k == 2 || count == 1) return median
        val half = count / 2
        return if (k == 1) middle(1, half) else middle(count - half + 1, count)
    }

    /**
     * The [p]-th percentile (`0 <= p <= 100`): linear interpolation at position `1 + (n - 1) * p / 100`.
     */
    fun percentile(p: Rational): Expr {
        if (p.isNegative || p > Rational(100)) throw MathException(MathError.Domain)
        val position = Rational(count - 1) * p / Rational(100)
        val whole = position.numerator.floorDividedBy(position.denominator)
        val index = whole.asInt ?: throw MathException(MathError.Overflow)
        val fraction = position - Rational(whole)
        val lower = valueAtRank(index + 1)
        if (fraction.isZero || index + 1 >= count) return lower
        val upper = valueAtRank(index + 2)
        return (lower + Expr.Number(fraction) * (upper - lower)).expanded()
    }

    /** The variance: sum of squared deviations divided by `n - 1` (sample) or `n` (population). */
    fun variance(population: Boolean): Expr {
        val divisor = if (population) count else count - 1
        if (divisor <= 0) throw MathException(MathError.InsufficientData)
        return sumOfSquaredDeviations.dividedBy(Expr.integer(divisor)).expanded()
    }

    /** The standard deviation, the principal square root of the variance. */
    fun deviation(population: Boolean): Expr =
        variance(population).raisedTo(Expr.fraction(1, 2))

    override fun equals(other: Any?): Boolean =
        other is DataSet && values == other.values && frequencies == other.frequencies

    override fun hashCode(): Int = 31 * values.hashCode() + frequencies.hashCode()

    companion object {
        const val MAX_COUNT: Int = 1_000_000_000

        /**
         * Builds a [DataSet] from [values] and optional non-negative [frequencies] (each 1 when omitted).
         * Equal values are merged, zero-frequency entries are dropped, and at least one positive-frequency
         * datum is required.
         */
        operator fun invoke(values: List<Expr>, frequencies: List<Int>? = null): DataSet {
            val freqs = frequencies ?: List(values.size) { 1 }
            if (values.size != freqs.size) throw MathException(MathError.DimensionMismatch)
            for (value in values) requireReal(value)
            if (freqs.any { it < 0 }) throw MathException(MathError.Domain)

            // Stable merge sort on indices using isLess avoids TimSort contract failures on subtle irrationals.
            val order = IntArray(values.size) { it }
            stableMergeSort(order, values)

            val merged = ArrayList<Expr>(values.size)
            val counts = ArrayList<Int>(values.size)
            var total = 0L
            for (index in order) {
                val freq = freqs[index]
                if (freq <= 0) continue
                val sum = total + freq.toLong()
                if (sum > MAX_COUNT.toLong()) throw MathException(MathError.Overflow)
                total = sum
                if (merged.isNotEmpty() && isEqual(merged[merged.lastIndex], values[index])) {
                    counts[counts.lastIndex] += freq
                } else {
                    merged.add(values[index])
                    counts.add(freq)
                }
            }
            if (total <= 0L) throw MathException(MathError.InsufficientData)

            val cumulative = IntArray(counts.size)
            var running = 0
            for (i in counts.indices) {
                running += counts[i]
                cumulative[i] = running
            }
            return DataSet(
                values = merged,
                frequencies = counts,
                count = total.toInt(),
                cumulative = cumulative,
            )
        }

        private fun stableMergeSort(indices: IntArray, values: List<Expr>) {
            val n = indices.size
            if (n <= 1) return
            val temp = IntArray(n)
            fun sort(left: Int, right: Int) {
                if (right - left <= 1) return
                val mid = (left + right) ushr 1
                sort(left, mid)
                sort(mid, right)
                var i = left
                var j = mid
                var k = left
                while (i < mid && j < right) {
                    if (isLess(values[indices[j]], values[indices[i]])) {
                        temp[k++] = indices[j++]
                    } else {
                        temp[k++] = indices[i++]
                    }
                }
                while (i < mid) temp[k++] = indices[i++]
                while (j < right) temp[k++] = indices[j++]
                System.arraycopy(temp, left, indices, left, right - left)
            }
            sort(0, n)
        }

        private fun differenceSign(a: Expr, b: Expr): Int? {
            if (a == b) return 0
            val diff = a - b
            val sign30 = diff.numericSign ?: return null
            if (sign30 != 0) return sign30
            // When two distinct expressions agree to 30 digits, probe 150 digits to separate tiny offsets.
            return try {
                val high = diff.approximation(150)
                when {
                    high.isZero -> 0
                    high.isNegative -> -1
                    else -> 1
                }
            } catch (_: MathException) {
                0
            }
        }

        /** Verifies that [value] is a finite real number with no free symbols. */
        fun requireReal(value: Expr) {
            if (value.freeSymbols.isNotEmpty() || value.containsImaginaryUnit || value.containsInfinity) {
                throw MathException(MathError.Unsupported)
            }
            if (value.rational == null && value.numericSign == null) {
                throw MathException(MathError.Unsupported)
            }
        }

        /** Whether [a] is less than [b]: exact comparison for rationals, numeric sign otherwise. */
        fun isLess(a: Expr, b: Expr): Boolean {
            val x = a.rational
            val y = b.rational
            if (x != null && y != null) return x < y
            return differenceSign(a, b)?.let { it < 0 } ?: false
        }

        /** Whether [a] and [b] represent the same real value. */
        fun isEqual(a: Expr, b: Expr): Boolean {
            if (a == b) return true
            if (a.rational != null && b.rational != null) return false
            return differenceSign(a, b) == 0
        }
    }
}
