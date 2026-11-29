package dev.kosuke.mantissa.model

import dev.kosuke.mantissa.core.MathEditor
import dev.kosuke.mantissa.core.MathNode
import dev.kosuke.mantissa.core.plainText
import dev.kosuke.mantissa.core.text
import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

/**
 * One solved or graphed calculation stored locally on device.
 */
data class HistoryEntry(
    val id: String = UUID.randomUUID().toString(),
    val timestampMillis: Long = System.currentTimeMillis(),
    val lines: List<List<MathNode>>,
    val exact: List<MathNode>,
    val decimal: List<MathNode>? = null,
    val isSaved: Boolean = false,
) {
    val text: String
        get() = MathEditor(lines).text
}

/**
 * On-device JSON history store using [MathNode.encodeList] and [MathNode.decodeList].
 * Nothing leaves the device.
 */
class HistoryStore(
    private val file: File? = null,
    private val limit: Int = 300,
) {
    private val lock = Any()
    private val _entries: MutableList<HistoryEntry> = mutableListOf()
    val entries: List<HistoryEntry>
        get() = synchronized(lock) { _entries.toList() }

    init {
        load()
    }

    fun record(
        lines: List<List<MathNode>>,
        exact: List<MathNode>,
        decimal: List<MathNode>?,
        timestampMillis: Long = System.currentTimeMillis(),
    ) {
        synchronized(lock) {
            val copiedLines = lines.map { it.toList() }
            val text = MathEditor(copiedLines).text
            val existingIndex = _entries.indexOfFirst { it.text == text }
            val entry = if (existingIndex >= 0) {
                val previous = _entries.removeAt(existingIndex)
                HistoryEntry(
                    id = previous.id,
                    timestampMillis = timestampMillis,
                    lines = copiedLines,
                    exact = exact.toList(),
                    decimal = decimal?.toList(),
                    isSaved = previous.isSaved,
                )
            } else {
                HistoryEntry(
                    timestampMillis = timestampMillis,
                    lines = copiedLines,
                    exact = exact.toList(),
                    decimal = decimal?.toList(),
                )
            }
            _entries.add(0, entry)
            trim()
            save()
        }
    }

    fun toggleSaved(id: String) {
        synchronized(lock) {
            val index = _entries.indexOfFirst { it.id == id }
            if (index < 0) return
            _entries[index] = _entries[index].copy(isSaved = !_entries[index].isSaved)
            save()
        }
    }

    fun delete(ids: Collection<String>) {
        if (ids.isEmpty()) return
        synchronized(lock) {
            val idSet = ids.toSet()
            if (_entries.removeAll { it.id in idSet }) {
                save()
            }
        }
    }

    fun clear(keepingSaved: Boolean = true) {
        synchronized(lock) {
            if (keepingSaved) {
                _entries.retainAll { it.isSaved }
            } else {
                _entries.clear()
            }
            save()
        }
    }

    fun filtered(query: String, savedOnly: Boolean): List<HistoryEntry> {
        val snapshot = entries
        val trimmed = query.trim()
        return snapshot.filter { entry ->
            if (savedOnly && !entry.isSaved) return@filter false
            if (trimmed.isEmpty()) return@filter true
            entry.text.contains(trimmed, ignoreCase = true) ||
                entry.lines.joinToString("\n") { it.plainText }.contains(trimmed, ignoreCase = true) ||
                entry.exact.plainText.contains(trimmed, ignoreCase = true) ||
                (entry.decimal?.plainText?.contains(trimmed, ignoreCase = true) == true)
        }
    }

    private fun trim() {
        val effectiveLimit = limit.coerceAtLeast(0)
        var unsaved = 0
        val kept = ArrayList<HistoryEntry>(_entries.size)
        for (entry in _entries) {
            if (entry.isSaved) {
                kept.add(entry)
            } else {
                unsaved += 1
                if (unsaved <= effectiveLimit) {
                    kept.add(entry)
                }
            }
        }
        _entries.clear()
        _entries.addAll(kept)
    }

    private fun load() {
        synchronized(lock) {
            val target = file ?: return
            if (!target.exists() || !target.isFile) {
                _entries.clear()
                return
            }
            val loaded = try {
                val raw = target.readText(Charsets.UTF_8)
                if (raw.isBlank()) {
                    emptyList()
                } else {
                    HistoryJson.decodeEntries(raw)
                }
            } catch (_: Exception) {
                emptyList()
            }
            _entries.clear()
            _entries.addAll(loaded)
        }
    }

    private fun save() {
        val target = file ?: return
        try {
            val parent = target.absoluteFile.parentFile
            if (parent != null && !parent.exists()) {
                parent.mkdirs()
            }
            val json = HistoryJson.encodeEntries(_entries)
            val tempFile = File.createTempFile(".history-", ".tmp", parent)
            try {
                tempFile.writeText(json, Charsets.UTF_8)
                try {
                    Files.move(
                        tempFile.toPath(),
                        target.toPath(),
                        StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE,
                    )
                } catch (_: AtomicMoveNotSupportedException) {
                    Files.move(
                        tempFile.toPath(),
                        target.toPath(),
                        StandardCopyOption.REPLACE_EXISTING,
                    )
                }
            } finally {
                if (tempFile.exists()) {
                    tempFile.delete()
                }
            }
        } catch (_: IOException) {
            // Persistence failure must not crash calculator operations.
        } catch (_: SecurityException) {
            // Ignore unpermitted file locations gracefully.
        }
    }
}

internal fun encodeNodeLines(lines: List<List<MathNode>>): String = HistoryJson.encodeLines(lines)

internal fun decodeNodeLines(input: String): List<List<MathNode>>? {
    if (input.isBlank()) return null
    return try {
        HistoryJson.decodeLines(input).takeIf { lines ->
            lines.isNotEmpty() && lines.any { it.isNotEmpty() }
        }
    } catch (_: Exception) {
        null
    }
}

private object HistoryJson {
    private const val HEX_DIGITS = "0123456789abcdef"
    private const val MAX_JSON_DEPTH = 512

    fun encodeLines(lines: List<List<MathNode>>): String {
        val sb = StringBuilder()
        appendLines(sb, lines)
        return sb.toString()
    }

    fun encodeEntries(entries: List<HistoryEntry>): String {
        val sb = StringBuilder()
        sb.append('[')
        for ((index, entry) in entries.withIndex()) {
            if (index > 0) sb.append(',')
            appendEntry(sb, entry)
        }
        sb.append(']')
        return sb.toString()
    }

    private fun appendLines(sb: StringBuilder, lines: List<List<MathNode>>) {
        sb.append('[')
        for ((index, line) in lines.withIndex()) {
            if (index > 0) sb.append(',')
            sb.append(MathNode.encodeList(line))
        }
        sb.append(']')
    }

    private fun appendEntry(sb: StringBuilder, entry: HistoryEntry) {
        sb.append('{')
        sb.append("\"id\":")
        appendJsonString(sb, entry.id)
        sb.append(",\"timestampMillis\":").append(entry.timestampMillis)
        sb.append(",\"lines\":")
        appendLines(sb, entry.lines)
        sb.append(",\"exact\":").append(MathNode.encodeList(entry.exact))
        sb.append(",\"decimal\":")
        if (entry.decimal == null) {
            sb.append("null")
        } else {
            sb.append(MathNode.encodeList(entry.decimal))
        }
        sb.append(",\"isSaved\":").append(entry.isSaved)
        sb.append('}')
    }

    private fun appendJsonString(sb: StringBuilder, text: String) {
        sb.append('"')
        for (ch in text) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> {
                    val code = ch.code
                    if (code < 0x20) {
                        sb.append("\\u00")
                        sb.append(HEX_DIGITS[(code ushr 4) and 0xF])
                        sb.append(HEX_DIGITS[code and 0xF])
                    } else {
                        sb.append(ch)
                    }
                }
            }
        }
        sb.append('"')
    }

    fun decodeEntries(input: String): List<HistoryEntry> = Decoder(input).parseRoot()

    fun decodeLines(input: String): List<List<MathNode>> = Decoder(input).parseStandaloneLines()

    private class Decoder(private val input: String) {
        private var pos = 0

        fun parseStandaloneLines(): List<List<MathNode>> {
            val lines = parseLines()
            skipWhitespace()
            if (pos != input.length) {
                throw IllegalArgumentException("Unexpected trailing content at index $pos")
            }
            return lines
        }

        fun parseRoot(): List<HistoryEntry> {
            skipWhitespace()
            expectChar('[')
            skipWhitespace()
            if (pos < input.length && input[pos] == ']') {
                pos++
                skipWhitespace()
                if (pos != input.length) {
                    throw IllegalArgumentException("Unexpected trailing content at index $pos")
                }
                return emptyList()
            }
            val result = ArrayList<HistoryEntry>()
            while (true) {
                result.add(parseEntry())
                val next = peekChar()
                when (next) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        break
                    }
                    else -> throw IllegalArgumentException("Expected ',' or ']' at index $pos")
                }
            }
            skipWhitespace()
            if (pos != input.length) {
                throw IllegalArgumentException("Unexpected trailing content at index $pos")
            }
            return result
        }

        private fun parseEntry(): HistoryEntry {
            expectChar('{')
            skipWhitespace()
            if (pos < input.length && input[pos] == '}') {
                throw IllegalArgumentException("Empty HistoryEntry object at index $pos")
            }

            var id: String? = null
            var timestampMillis: Long? = null
            var lines: List<List<MathNode>>? = null
            var exact: List<MathNode>? = null
            var decimal: List<MathNode>? = null
            var isSaved = false

            while (true) {
                val key = parseString()
                expectChar(':')
                skipWhitespace()
                when (key) {
                    "id" -> id = parseString()
                    "timestampMillis" -> timestampMillis = parseLong()
                    "lines" -> lines = parseLines()
                    "exact" -> exact = MathNode.decodeList(captureBalanced('[', ']'))
                    "decimal" -> decimal = if (consumeNull()) {
                        null
                    } else {
                        MathNode.decodeList(captureBalanced('[', ']'))
                    }
                    "isSaved" -> isSaved = parseBoolean()
                    else -> skipAnyValue(0)
                }
                val next = peekChar()
                when (next) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        break
                    }
                    else -> throw IllegalArgumentException("Expected ',' or '}' at index $pos")
                }
            }

            val resolvedId = id ?: throw IllegalArgumentException("Missing 'id' in HistoryEntry")
            val resolvedTime = timestampMillis ?: throw IllegalArgumentException("Missing 'timestampMillis' in HistoryEntry")
            val resolvedLines = lines ?: throw IllegalArgumentException("Missing 'lines' in HistoryEntry")
            val resolvedExact = exact ?: throw IllegalArgumentException("Missing 'exact' in HistoryEntry")
            return HistoryEntry(
                id = resolvedId,
                timestampMillis = resolvedTime,
                lines = resolvedLines,
                exact = resolvedExact,
                decimal = decimal,
                isSaved = isSaved,
            )
        }

        private fun parseLines(): List<List<MathNode>> {
            expectChar('[')
            skipWhitespace()
            if (pos < input.length && input[pos] == ']') {
                pos++
                return emptyList()
            }
            val lines = ArrayList<List<MathNode>>()
            while (true) {
                val rawSlice = captureBalanced('[', ']')
                lines.add(MathNode.decodeList(rawSlice))
                val next = peekChar()
                when (next) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return lines
                    }
                    else -> throw IllegalArgumentException("Expected ',' or ']' at index $pos")
                }
            }
        }

        private fun captureBalanced(open: Char, close: Char): String {
            skipWhitespace()
            if (pos >= input.length || input[pos] != open) {
                throw IllegalArgumentException("Expected '$open' at index $pos")
            }
            val start = pos
            var depth = 0
            while (pos < input.length) {
                val ch = input[pos++]
                when (ch) {
                    '"' -> skipStringBody()
                    open -> {
                        depth++
                        if (depth > MAX_JSON_DEPTH) {
                            throw IllegalArgumentException("JSON nesting exceeds $MAX_JSON_DEPTH")
                        }
                    }
                    close -> {
                        depth--
                        if (depth == 0) {
                            return input.substring(start, pos)
                        }
                    }
                }
            }
            throw IllegalArgumentException("Unterminated JSON block starting at index $start")
        }

        private fun skipStringBody() {
            while (pos < input.length) {
                val ch = input[pos++]
                if (ch == '"') return
                if (ch == '\\') {
                    if (pos >= input.length) {
                        throw IllegalArgumentException("Unterminated escape at index $pos")
                    }
                    pos++
                }
            }
            throw IllegalArgumentException("Unterminated JSON string")
        }

        private fun skipAnyValue(depth: Int) {
            if (depth > MAX_JSON_DEPTH) {
                throw IllegalArgumentException("JSON nesting exceeds $MAX_JSON_DEPTH")
            }
            skipWhitespace()
            if (pos >= input.length) {
                throw IllegalArgumentException("Unexpected end of JSON input")
            }
            when (input[pos]) {
                '"' -> parseString()
                '{' -> {
                    pos++
                    skipWhitespace()
                    if (pos < input.length && input[pos] == '}') {
                        pos++
                        return
                    }
                    while (true) {
                        parseString()
                        expectChar(':')
                        skipAnyValue(depth + 1)
                        when (peekChar()) {
                            ',' -> pos++
                            '}' -> {
                                pos++
                                return
                            }
                            else -> throw IllegalArgumentException("Expected ',' or '}' at index $pos")
                        }
                    }
                }
                '[' -> {
                    pos++
                    skipWhitespace()
                    if (pos < input.length && input[pos] == ']') {
                        pos++
                        return
                    }
                    while (true) {
                        skipAnyValue(depth + 1)
                        when (peekChar()) {
                            ',' -> pos++
                            ']' -> {
                                pos++
                                return
                            }
                            else -> throw IllegalArgumentException("Expected ',' or ']' at index $pos")
                        }
                    }
                }
                't' -> if (!consumeLiteral("true")) throw IllegalArgumentException("Invalid token at $pos")
                'f' -> if (!consumeLiteral("false")) throw IllegalArgumentException("Invalid token at $pos")
                'n' -> if (!consumeLiteral("null")) throw IllegalArgumentException("Invalid token at $pos")
                '-', in '0'..'9' -> skipNumber()
                else -> throw IllegalArgumentException("Unexpected JSON character '${input[pos]}' at index $pos")
            }
        }

        private fun skipNumber() {
            if (input[pos] == '-') pos++
            if (pos >= input.length || input[pos] !in '0'..'9') {
                throw IllegalArgumentException("Invalid number at index $pos")
            }
            while (pos < input.length && input[pos] in '0'..'9') pos++
            if (pos < input.length && input[pos] == '.') {
                pos++
                if (pos >= input.length || input[pos] !in '0'..'9') {
                    throw IllegalArgumentException("Invalid fractional number at index $pos")
                }
                while (pos < input.length && input[pos] in '0'..'9') pos++
            }
            if (pos < input.length && (input[pos] == 'e' || input[pos] == 'E')) {
                pos++
                if (pos < input.length && (input[pos] == '+' || input[pos] == '-')) pos++
                if (pos >= input.length || input[pos] !in '0'..'9') {
                    throw IllegalArgumentException("Invalid exponent at index $pos")
                }
                while (pos < input.length && input[pos] in '0'..'9') pos++
            }
        }

        private fun skipWhitespace() {
            while (pos < input.length) {
                val ch = input[pos]
                if (ch == ' ' || ch == '\t' || ch == '\n' || ch == '\r') {
                    pos++
                } else {
                    break
                }
            }
        }

        private fun expectChar(expected: Char) {
            skipWhitespace()
            if (pos >= input.length || input[pos] != expected) {
                throw IllegalArgumentException("Expected '$expected' at index $pos")
            }
            pos++
        }

        private fun peekChar(): Char {
            skipWhitespace()
            if (pos >= input.length) {
                throw IllegalArgumentException("Unexpected end of JSON input")
            }
            return input[pos]
        }

        private fun consumeNull(): Boolean = consumeLiteral("null")

        private fun consumeLiteral(literal: String): Boolean {
            skipWhitespace()
            if (!input.startsWith(literal, pos)) return false
            val end = pos + literal.length
            if (end < input.length && input[end].isLetterOrDigit()) return false
            pos = end
            return true
        }

        private fun parseBoolean(): Boolean {
            if (consumeLiteral("true")) return true
            if (consumeLiteral("false")) return false
            throw IllegalArgumentException("Expected boolean at index $pos")
        }

        private fun parseLong(): Long {
            skipWhitespace()
            val start = pos
            if (pos < input.length && input[pos] == '-') pos++
            if (pos >= input.length || input[pos] !in '0'..'9') {
                throw IllegalArgumentException("Expected integer at index $start")
            }
            if (input[pos] == '0') {
                pos++
                if (pos < input.length && input[pos] in '0'..'9') {
                    throw IllegalArgumentException("Leading zero in integer at index $start")
                }
            } else {
                while (pos < input.length && input[pos] in '0'..'9') pos++
            }
            return input.substring(start, pos).toLongOrNull()
                ?: throw IllegalArgumentException("Integer out of Long range at index $start")
        }

        private fun parseString(): String {
            expectChar('"')
            val sb = StringBuilder()
            while (pos < input.length) {
                val ch = input[pos++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= input.length) {
                            throw IllegalArgumentException("Unterminated escape sequence at index $pos")
                        }
                        when (val esc = input[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> sb.append(parseHex4())
                            else -> throw IllegalArgumentException("Invalid JSON escape '\\$esc'")
                        }
                    }
                    else -> {
                        if (ch.code < 0x20) {
                            throw IllegalArgumentException("Unescaped control character in JSON string")
                        }
                        sb.append(ch)
                    }
                }
            }
            throw IllegalArgumentException("Unterminated JSON string")
        }

        private fun parseHex4(): Char {
            if (pos + 4 > input.length) {
                throw IllegalArgumentException("Truncated \\u escape at index $pos")
            }
            var value = 0
            repeat(4) {
                val ch = input[pos++]
                val digit = when (ch) {
                    in '0'..'9' -> ch - '0'
                    in 'a'..'f' -> ch - 'a' + 10
                    in 'A'..'F' -> ch - 'A' + 10
                    else -> throw IllegalArgumentException("Invalid hex digit '$ch'")
                }
                value = (value shl 4) or digit
            }
            return value.toChar()
        }
    }
}
