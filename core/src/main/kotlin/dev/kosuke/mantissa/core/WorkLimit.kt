package dev.kosuke.mantissa.core

/**
 * A bound on the terms that one piece of exact arithmetic may build. Elimination over roots and constants can grow out of
 * all proportion, and would run for minutes, run out of memory or never end. Terms are counted, not time, so that every
 * device gives the same answer.
 */
internal object WorkLimit {
    /**
     * For one matrix operation or one system of equations. Ordinary ones build a few thousand terms and the largest that
     * were seen to finish in seconds about two million.
     */
    private const val TERMS = 3_000_000L

    /** Not an arithmetic error: the solvers catch those and try something else, which must not happen here. */
    class Exceeded : RuntimeException()

    private val remaining = ThreadLocal<LongArray>()

    /** Runs [block] within the limit; inside a bounded block the outer limit goes on counting. */
    fun <T> bounded(block: () -> T): T {
        if (remaining.get() != null) return block()
        remaining.set(longArrayOf(TERMS))
        try {
            return block()
        } finally {
            remaining.remove()
        }
    }

    fun spend(terms: Int) {
        val left = remaining.get() ?: return
        left[0] -= terms + 1L
        if (left[0] < 0) throw Exceeded()
    }
}

/** A matrix operation within [WorkLimit]; one that goes past it is too large. */
internal fun <T> boundedMatrixWork(block: () -> T): T =
    try {
        WorkLimit.bounded(block)
    } catch (_: WorkLimit.Exceeded) {
        throw MathException(MathError.Overflow)
    }
