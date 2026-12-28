package dev.kosuke.mantissa.core

/**
 * What drawing one part of an expression costs next to one digit of a number: a part takes objects of its own to lay
 * out, while the digits of a number are one run of text.
 */
private const val PART_SIZE = 10L

/**
 * Whether the expression written out is larger than [limit], counting one for every digit and [PART_SIZE] for every
 * part. An exact answer far past what a screen can hold takes more memory to draw than an app is given.
 */
fun Expr.isWrittenLargerThan(limit: Int): Boolean = writtenSize(limit.toLong()) > limit

/** The same for the entries of a matrix taken together. */
fun Matrix.isWrittenLargerThan(limit: Int): Boolean {
    var size = 0L
    for (entry in entries) {
        size += entry.writtenSize(limit - size)
        if (size > limit) return true
    }
    return false
}

/** The size, given up on as soon as it passes [room]. */
private fun Expr.writtenSize(room: Long): Long {
    fun digits(number: BigInt): Long = number.bitWidth * 30103L / 100_000 + 1
    fun all(parts: List<Expr>): Long {
        var size = PART_SIZE
        for (part in parts) {
            if (size > room) break
            size += part.writtenSize(room - size)
        }
        return size
    }
    return when (this) {
        is Expr.Number ->
            PART_SIZE + digits(value.numerator) + if (value.isInteger) 0 else digits(value.denominator)
        is Expr.Constant, is Expr.Symbol -> PART_SIZE
        is Expr.Sum -> all(terms)
        is Expr.Product -> all(factors)
        is Expr.Function -> all(arguments)
        is Expr.Power -> all(listOf(base, exponent))
    }
}
