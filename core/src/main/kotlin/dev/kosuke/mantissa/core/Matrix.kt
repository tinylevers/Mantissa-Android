package dev.kosuke.mantissa.core

/** Rectangular array of exact [Expr] entries (matrix or vector). */
class Matrix internal constructor(
    val rowCount: Int,
    val columnCount: Int,
    val entries: List<Expr>,
) {
    init {
        require(rowCount > 0 && columnCount > 0 && entries.size == rowCount * columnCount)
    }

    operator fun get(row: Int, column: Int): Expr {
        require(row in 0 until rowCount && column in 0 until columnCount) {
            "Matrix index ($row, $column) out of bounds for ${rowCount}x$columnCount"
        }
        return entries[row * columnCount + column]
    }

    fun row(index: Int): List<Expr> {
        require(index in 0 until rowCount) {
            "Matrix row $index out of bounds for $rowCount rows"
        }
        val start = index * columnCount
        return entries.subList(start, start + columnCount).toList()
    }

    val rows: List<List<Expr>>
        get() = (0 until rowCount).map(::row)

    val isSquare: Boolean
        get() = rowCount == columnCount

    val isVector: Boolean
        get() = rowCount == 1 || columnCount == 1

    val freeSymbols: Set<String>
        get() = buildSet {
            for (entry in entries) {
                addAll(entry.freeSymbols)
            }
        }

    fun mapped(transform: (Expr) -> Expr): Matrix =
        Matrix(rowCount = rowCount, columnCount = columnCount, entries = entries.map(transform))

    internal val weight: Int
        get() = entries.fold(0L) { acc, entry -> acc + entry.nodeCount }
            .coerceAtMost(Int.MAX_VALUE.toLong())
            .toInt()

    fun approximations(precision: Int): List<BigDecimal>? {
        require(precision >= 1) { "Precision must be at least 1" }
        val values = ArrayList<BigDecimal>(entries.size)
        for (entry in entries) {
            if (entry.freeSymbols.isNotEmpty() || entry.containsInfinity) return null
            val value = try {
                entry.approximation(precision = precision)
            } catch (_: MathException) {
                return null
            }
            values.add(value)
        }
        return values
    }

    val plainText: String
        get() = rows.joinToString(prefix = "[", postfix = "]", separator = ", ") { row ->
            row.joinToString(prefix = "[", postfix = "]", separator = ", ") { it.plainText }
        }

    override fun equals(other: Any?): Boolean =
        other is Matrix && rowCount == other.rowCount && columnCount == other.columnCount && entries == other.entries

    override fun hashCode(): Int {
        var result = rowCount
        result = 31 * result + columnCount
        result = 31 * result + entries.hashCode()
        return result
    }

    companion object {
        const val MAX_DIMENSION: Int = 10
        const val MAX_COLUMNS: Int = 10
        const val MAX_ROWS: Int = 200
        const val MAX_PRODUCT_ENTRIES: Int = 10_000
        internal const val WEIGHT_LIMIT: Int = 100_000

        fun fromRows(rows: List<List<Expr>>): Matrix? {
            val first = rows.firstOrNull() ?: return null
            if (first.isEmpty() || rows.size > MAX_ROWS || first.size > MAX_COLUMNS) return null
            if (rows.any { it.size != first.size }) return null
            return Matrix(rowCount = rows.size, columnCount = first.size, entries = rows.flatten())
        }

        fun scalar(value: Expr): Matrix = Matrix(rowCount = 1, columnCount = 1, entries = listOf(value))

        fun identity(size: Int): Matrix {
            require(size > 0) { "Identity matrix size must be positive" }
            val entries = MutableList(size * size) { Expr.ZERO }
            for (index in 0 until size) {
                entries[index * size + index] = Expr.ONE
            }
            return Matrix(rowCount = size, columnCount = size, entries = entries)
        }

        fun generated(rows: Int, columns: Int, body: (Int, Int) -> Expr): Matrix {
            require(rows > 0 && columns > 0) { "Matrix dimensions must be positive" }
            val entries = ArrayList<Expr>(rows * columns)
            for (row in 0 until rows) {
                for (column in 0 until columns) {
                    entries.add(body(row, column))
                }
            }
            return Matrix(rowCount = rows, columnCount = columns, entries = entries)
        }
    }
}
