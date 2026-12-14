package dev.kosuke.mantissa.model

import dev.kosuke.mantissa.core.ProblemKind
import java.util.Locale
import java.util.UUID

/**
 * Category assigned to a calculation in history, combining [ProblemKind] with graph-only entries.
 */
enum class HistoryKind(val rawValue: String) {
    Arithmetic("arithmetic"),
    Algebra("algebra"),
    Functions("functions"),
    Calculus("calculus"),
    Matrices("matrices"),
    Statistics("statistics"),
    NumberTheory("numberTheory"),
    Graph("graph");

    companion object {
        fun fromRawValue(value: String?): HistoryKind? =
            entries.firstOrNull { it.rawValue == value }

        fun fromProblemKind(kind: ProblemKind): HistoryKind = when (kind) {
            ProblemKind.Arithmetic -> Arithmetic
            ProblemKind.Algebra -> Algebra
            ProblemKind.Functions -> Functions
            ProblemKind.Calculus -> Calculus
            ProblemKind.Matrices -> Matrices
            ProblemKind.Statistics -> Statistics
            ProblemKind.NumberTheory -> NumberTheory
        }

        fun of(text: String, isGraphOnly: Boolean): HistoryKind =
            if (isGraphOnly) {
                Graph
            } else {
                ProblemKind.classify(text)?.let(::fromProblemKind) ?: Arithmetic
            }
    }
}

/**
 * Section grouping mode for the history list.
 */
enum class HistoryGrouping(val storageKey: String) {
    Day("day"),
    Kind("kind");

    companion object {
        fun fromStorageKey(value: String?): HistoryGrouping =
            entries.firstOrNull { it.storageKey == value } ?: Day
    }
}

/**
 * User-created folder/list for organising saved history entries.
 */
data class HistoryList(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
)

/**
 * Active search & filter criteria for querying [HistoryStore].
 */
data class HistoryFilter(
    val text: String = "",
    val kind: HistoryKind? = null,
    val savedOnly: Boolean = false,
    val listId: String? = null,
) {
    val isActive: Boolean
        get() = HistorySearch.terms(text).isNotEmpty() || kind != null || savedOnly || listId != null
}

/**
 * Locale-independent field normalization and whitespace term splitting for history search.
 */
object HistorySearch {
    internal fun isSearchSpace(ch: Char): Boolean =
        ch.isWhitespace() || Character.isSpaceChar(ch)

    fun normalized(text: String): String {
        val lowered = text.lowercase(Locale.ROOT)
        val sb = StringBuilder(lowered.length)
        for (ch in lowered) {
            when {
                isSearchSpace(ch) || ch == '(' || ch == ')' -> Unit
                ch == '−' || ch == '–' || ch == '—' -> sb.append('-')
                ch == '×' || ch == '·' || ch == '⋅' -> sb.append('*')
                ch == '÷' -> sb.append('/')
                ch == '²' -> sb.append("^2")
                ch == '³' -> sb.append("^3")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun terms(query: String): List<String> {
        if (query.isEmpty()) return emptyList()
        val chunks = ArrayList<String>()
        var start = -1
        for (i in query.indices) {
            if (isSearchSpace(query[i])) {
                if (start >= 0) {
                    chunks.add(query.substring(start, i))
                    start = -1
                }
            } else if (start < 0) {
                start = i
            }
        }
        if (start >= 0) {
            chunks.add(query.substring(start))
        }
        return chunks.map(::normalized).filter { it.isNotEmpty() }
    }
}

/**
 * Summary returned after importing a history JSON backup.
 */
data class HistoryImportResult(
    val added: Int = 0,
    val alreadyThere: Int = 0,
    val listsAdded: Int = 0,
)

enum class HistoryImportError {
    NotAHistory,
    NewerVersion,
    TooLarge,
}

class HistoryImportException(val error: HistoryImportError) : Exception(error.name)

/**
 * Version and safety limits for the version 2 JSON history format.
 */
object HistoryFile {
    const val CURRENT_VERSION: Int = 2
    const val SIZE_LIMIT: Int = 20_000_000
    const val ENTRY_LIMIT: Int = 20_000
}
