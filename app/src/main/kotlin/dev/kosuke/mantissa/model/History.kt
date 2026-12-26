package dev.kosuke.mantissa.model

import dev.kosuke.mantissa.core.MathEditor
import dev.kosuke.mantissa.core.MathNode
import dev.kosuke.mantissa.core.parserText
import dev.kosuke.mantissa.core.plainText
import dev.kosuke.mantissa.core.text
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Instant
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException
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
    val kind: HistoryKind? = null,
    val note: String? = null,
    val listId: String? = null,
) {
    val text: String by lazy(LazyThreadSafetyMode.PUBLICATION) {
        MathEditor(lines).text
    }

    val isGraphOnly: Boolean
        get() = exact.isEmpty() && decimal == null

    fun shareLine(graphLabel: String = "Graph"): String {
        val problem = lines.joinToString("; ") { MathEditor(listOf(it)).text }
        val outcome = when {
            exact.isNotEmpty() -> " → ${exact.plainText}"
            decimal != null -> " ≈ ${decimal.plainText}"
            else -> " ($graphLabel)"
        }
        val noteSuffix = note?.takeIf { it.isNotBlank() }?.let { " — $it" } ?: ""
        return "$problem$outcome$noteSuffix"
    }
}

/**
 * On-device versioned JSON history store using [MathNode.encodeList] and [MathNode.decodeList].
 * Nothing leaves the device.
 */
class HistoryStore(
    private val file: File? = null,
    private val limit: Int = 300,
) {
    private val lock = Any()
    private val _entries: MutableList<HistoryEntry> = mutableListOf()
    private val _lists: MutableList<HistoryList> = mutableListOf()
    private var legacyBytes: ByteArray? = null
    private val searchCache: MutableMap<String, List<String>> = HashMap()

    val entries: List<HistoryEntry>
        get() = synchronized(lock) { _entries.toList() }

    val lists: List<HistoryList>
        get() = synchronized(lock) { _lists.toList() }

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
            val copiedExact = exact.toList()
            val copiedDecimal = decimal?.toList()
            val text = MathEditor(copiedLines).text
            val isGraphOnly = copiedExact.isEmpty() && copiedDecimal == null
            val kind = HistoryKind.of(text, isGraphOnly)
            val existingIndex = _entries.indexOfFirst { it.text == text }
            val entry = if (existingIndex >= 0) {
                val previous = _entries.removeAt(existingIndex)
                HistoryEntry(
                    id = previous.id,
                    timestampMillis = timestampMillis,
                    lines = copiedLines,
                    exact = copiedExact,
                    decimal = copiedDecimal,
                    isSaved = previous.isSaved,
                    kind = kind,
                    note = previous.note,
                    listId = previous.listId,
                )
            } else {
                HistoryEntry(
                    timestampMillis = timestampMillis,
                    lines = copiedLines,
                    exact = copiedExact,
                    decimal = copiedDecimal,
                    kind = kind,
                )
            }
            _entries.add(0, entry)
            trim()
            searchCache.clear()
            save()
        }
    }

    fun toggleSaved(id: String) {
        synchronized(lock) {
            val index = _entries.indexOfFirst { it.id == id }
            if (index < 0) return
            val current = _entries[index]
            if (current.listId != null) {
                if (!current.isSaved) {
                    _entries[index] = current.copy(isSaved = true)
                    searchCache.clear()
                    save()
                }
                return
            }
            _entries[index] = current.copy(isSaved = !current.isSaved)
            searchCache.clear()
            save()
        }
    }

    fun delete(ids: Collection<String>) {
        if (ids.isEmpty()) return
        synchronized(lock) {
            val idSet = ids.toSet()
            if (_entries.removeAll { it.id in idSet }) {
                searchCache.clear()
                save()
            }
        }
    }

    fun clear(keepingSaved: Boolean = true) {
        synchronized(lock) {
            if (keepingSaved) {
                _entries.retainAll { it.isSaved || it.listId != null }
            } else {
                _entries.clear()
            }
            searchCache.clear()
            save()
        }
    }

    fun setNote(note: String?, id: String) {
        synchronized(lock) {
            val index = _entries.indexOfFirst { it.id == id }
            if (index < 0) return
            val cleanedNote = cleaned(note, NOTE_LIMIT)
            if (_entries[index].note == cleanedNote) return
            _entries[index] = _entries[index].copy(note = cleanedNote)
            searchCache.clear()
            save()
        }
    }

    fun assign(id: String, listId: String?) {
        synchronized(lock) {
            val index = _entries.indexOfFirst { it.id == id }
            if (index < 0) return
            val current = _entries[index]
            if (listId != null) {
                if (_lists.none { it.id == listId }) return
                if (current.listId == listId && current.isSaved) return
                _entries[index] = current.copy(listId = listId, isSaved = true)
            } else {
                if (current.listId == null) return
                _entries[index] = current.copy(listId = null)
            }
            searchCache.clear()
            save()
        }
    }

    fun createList(name: String): HistoryList? {
        synchronized(lock) {
            val cleanedName = cleaned(name, LIST_NAME_LIMIT) ?: return null
            val existing = _lists.firstOrNull { it.name.equals(cleanedName, ignoreCase = true) }
            if (existing != null) return existing
            val created = HistoryList(name = cleanedName)
            _lists.add(created)
            searchCache.clear()
            save()
            return created
        }
    }

    fun renameList(id: String, name: String): Boolean {
        synchronized(lock) {
            val index = _lists.indexOfFirst { it.id == id }
            if (index < 0) return false
            val cleanedName = cleaned(name, LIST_NAME_LIMIT) ?: return false
            if (_lists.any { it.id != id && it.name.equals(cleanedName, ignoreCase = true) }) {
                return false
            }
            if (_lists[index].name == cleanedName) return true
            _lists[index] = _lists[index].copy(name = cleanedName)
            searchCache.clear()
            save()
            return true
        }
    }

    fun deleteList(id: String) {
        synchronized(lock) {
            val removed = _lists.removeAll { it.id == id }
            var modifiedEntries = false
            for (i in _entries.indices) {
                if (_entries[i].listId == id) {
                    _entries[i] = _entries[i].copy(listId = null)
                    modifiedEntries = true
                }
            }
            if (removed || modifiedEntries) {
                searchCache.clear()
                save()
            }
        }
    }

    fun list(id: String?): HistoryList? {
        if (id == null) return null
        return synchronized(lock) { _lists.firstOrNull { it.id == id } }
    }

    fun countInList(listId: String): Int =
        synchronized(lock) { _entries.count { it.listId == listId } }

    fun entries(matching: HistoryFilter): List<HistoryEntry> {
        val terms = HistorySearch.terms(matching.text)
        return synchronized(lock) {
            val listNameById = if (terms.isNotEmpty() && _lists.isNotEmpty()) {
                _lists.associate { it.id to it.name }
            } else {
                emptyMap()
            }
            _entries.filter { entry ->
                if (matching.savedOnly && !(entry.isSaved || entry.listId != null)) return@filter false
                if (matching.kind != null && resolvedKind(entry) != matching.kind) return@filter false
                if (matching.listId != null && entry.listId != matching.listId) return@filter false
                if (terms.isEmpty()) return@filter true
                val fields = normalizedFieldsFor(entry, listNameById)
                terms.all { term -> fields.any { field -> field.contains(term) } }
            }
        }
    }

    fun filtered(query: String, savedOnly: Boolean): List<HistoryEntry> =
        entries(HistoryFilter(text = query, savedOnly = savedOnly))

    fun shareText(
        entries: List<HistoryEntry>,
        title: String? = null,
        graphLabel: String = "Graph",
    ): String {
        val body = entries.joinToString("\n") { it.shareLine(graphLabel) }
        val heading = title?.takeIf { it.isNotBlank() }
        return when {
            heading != null && body.isNotEmpty() -> "$heading\n\n$body"
            heading != null -> heading
            else -> body
        }
    }

    fun exportBackup(): ByteArray {
        val snapshotEntries: List<HistoryEntry>
        val snapshotLists: List<HistoryList>
        synchronized(lock) {
            snapshotEntries = _entries.toList()
            snapshotLists = _lists.toList()
        }
        return HistoryJson.encodeContainer(
            entries = snapshotEntries,
            lists = snapshotLists,
            pretty = true,
        ).toByteArray(Charsets.UTF_8)
    }

    fun importBackup(data: ByteArray): HistoryImportResult {
        if (data.size > HistoryFile.SIZE_LIMIT) {
            throw HistoryImportException(HistoryImportError.TooLarge)
        }
        val raw = try {
            decodeUtf8Strict(data)
        } catch (_: CharacterCodingException) {
            throw HistoryImportException(HistoryImportError.NotAHistory)
        }
        val parsed = when (val decoded = HistoryJson.decodeBackup(raw)) {
            is HistoryJson.BackupDecodeResult.Valid -> decoded
            HistoryJson.BackupDecodeResult.NewerVersion ->
                throw HistoryImportException(HistoryImportError.NewerVersion)
            HistoryJson.BackupDecodeResult.Invalid ->
                throw HistoryImportException(HistoryImportError.NotAHistory)
        }
        if (parsed.entries.size > HistoryFile.ENTRY_LIMIT) {
            throw HistoryImportException(HistoryImportError.TooLarge)
        }

        synchronized(lock) {
            val listMap = HashMap<String, String>()
            var listsAdded = 0
            for (incList in parsed.lists) {
                val cleanedName = cleaned(incList.name, LIST_NAME_LIMIT) ?: continue
                val existing = _lists.firstOrNull { it.name.equals(cleanedName, ignoreCase = true) }
                if (existing != null) {
                    listMap[incList.id] = existing.id
                } else {
                    val resolvedId = if (_lists.any { it.id == incList.id }) {
                        UUID.randomUUID().toString()
                    } else {
                        incList.id
                    }
                    val created = HistoryList(id = resolvedId, name = cleanedName)
                    _lists.add(created)
                    listMap[incList.id] = created.id
                    listsAdded += 1
                }
            }

            val existingTexts = _entries.mapTo(HashSet()) { it.text }
            val mergedByText = LinkedHashMap<String, HistoryEntry>(_entries.size + parsed.entries.size)
            val usedIds = HashSet<String>(_entries.size + parsed.entries.size)
            for (entry in _entries) {
                mergedByText[entry.text] = entry
                usedIds.add(entry.id)
            }

            var alreadyThere = 0
            val addedIds = HashSet<String>()
            for (inc in parsed.entries) {
                val incText = inc.text
                val incNote = cleaned(inc.note, NOTE_LIMIT)
                val incListId = inc.listId?.let { listMap[it] }
                val existing = mergedByText[incText]
                if (existing != null) {
                    if (incText in existingTexts) {
                        alreadyThere += 1
                    }
                    val mergedListId = existing.listId ?: incListId
                    val mergedNote = existing.note ?: incNote
                    val mergedSaved = existing.isSaved || inc.isSaved || (mergedListId != null)
                    val mergedTime = maxOf(existing.timestampMillis, inc.timestampMillis)
                    val mergedKind = existing.kind ?: inc.kind ?: HistoryKind.of(incText, existing.isGraphOnly)
                    mergedByText[incText] = existing.copy(
                        timestampMillis = mergedTime,
                        isSaved = mergedSaved,
                        kind = mergedKind,
                        note = mergedNote,
                        listId = mergedListId,
                    )
                } else {
                    val resolvedId = if (inc.id in usedIds) UUID.randomUUID().toString() else inc.id
                    usedIds.add(resolvedId)
                    val resolvedSaved = inc.isSaved || (incListId != null)
                    val resolvedKind = inc.kind ?: HistoryKind.of(incText, inc.isGraphOnly)
                    val created = inc.copy(
                        id = resolvedId,
                        isSaved = resolvedSaved,
                        kind = resolvedKind,
                        note = incNote,
                        listId = incListId,
                    )
                    mergedByText[incText] = created
                    addedIds.add(resolvedId)
                }
            }

            _entries.clear()
            _entries.addAll(mergedByText.values)
            _entries.sortByDescending { it.timestampMillis }
            trim()
            val addedCount = _entries.count { it.id in addedIds }
            searchCache.clear()
            save()
            return HistoryImportResult(
                added = addedCount,
                alreadyThere = alreadyThere,
                listsAdded = listsAdded,
            )
        }
    }

    private fun resolvedKind(entry: HistoryEntry): HistoryKind =
        entry.kind ?: HistoryKind.of(entry.text, entry.isGraphOnly)

    private fun normalizedFieldsFor(
        entry: HistoryEntry,
        listNameById: Map<String, String>,
    ): List<String> {
        searchCache[entry.id]?.let { return it }
        val raw = ArrayList<String>(entry.lines.size * 2 + 4)
        for (line in entry.lines) {
            raw.add(line.plainText)
            raw.add(line.parserText)
        }
        raw.add(entry.exact.plainText)
        entry.decimal?.let { raw.add(it.plainText) }
        entry.note?.let { raw.add(it) }
        if (entry.listId != null) {
            listNameById[entry.listId]?.let { raw.add(it) }
        }
        val normalized = raw.map(HistorySearch::normalized).filter { it.isNotEmpty() }
        searchCache[entry.id] = normalized
        return normalized
    }

    private fun trim() {
        val effectiveLimit = limit.coerceAtLeast(0)
        var unsaved = 0
        val kept = ArrayList<HistoryEntry>(_entries.size)
        for (entry in _entries) {
            if (entry.isSaved || entry.listId != null) {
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

    private fun repair() {
        val validListIds = _lists.mapTo(HashSet()) { it.id }
        for (i in _entries.indices) {
            val entry = _entries[i]
            val repairedKind = entry.kind ?: HistoryKind.of(entry.text, entry.isGraphOnly)
            val repairedListId = entry.listId?.takeIf { it in validListIds }
            val repairedSaved = entry.isSaved || (repairedListId != null)
            if (repairedKind != entry.kind || repairedListId != entry.listId || repairedSaved != entry.isSaved) {
                _entries[i] = entry.copy(
                    isSaved = repairedSaved,
                    kind = repairedKind,
                    listId = repairedListId,
                )
            }
        }
    }

    private fun load() {
        synchronized(lock) {
            _entries.clear()
            _lists.clear()
            legacyBytes = null
            searchCache.clear()

            val target = file ?: return
            if (!target.exists() || !target.isFile) {
                return
            }

            // No size limit here: the limit is for imports. This file is the app's own and may be large.
            val rawBytes = try {
                target.readBytes()
            } catch (_: IOException) {
                return
            } catch (_: SecurityException) {
                return
            } catch (_: OutOfMemoryError) {
                setAside(target, FILE_UNREADABLE)
                return
            }

            if (rawBytes.isEmpty()) {
                return
            }

            // Too large to decode in this process: keep the file under another name rather than fail to start.
            val decoded = try {
                val raw = decodeUtf8Strict(rawBytes)
                if (raw.isBlank()) return
                HistoryJson.decodeFile(raw)
            } catch (_: CharacterCodingException) {
                setAside(target, FILE_UNREADABLE)
                return
            } catch (_: OutOfMemoryError) {
                setAside(target, FILE_UNREADABLE)
                return
            }

            when (decoded) {
                is HistoryJson.FileDecodeResult.Current -> {
                    _entries.addAll(decoded.entries)
                    _lists.addAll(decoded.lists)
                    repair()
                }
                is HistoryJson.FileDecodeResult.Legacy -> {
                    _entries.addAll(decoded.entries)
                    legacyBytes = rawBytes
                    repair()
                }
                HistoryJson.FileDecodeResult.Newer -> {
                    setAside(target, FILE_NEWER_VERSION)
                }
                HistoryJson.FileDecodeResult.Unreadable -> {
                    setAside(target, FILE_UNREADABLE)
                }
            }
        }
    }

    private fun save() {
        val target = file ?: return
        try {
            val parent = target.absoluteFile.parentFile
            if (parent != null && !parent.exists()) {
                parent.mkdirs()
            }
            val pendingLegacy = legacyBytes
            if (pendingLegacy != null && parent != null) {
                val legacyCopy = File(parent, FILE_LEGACY_V1)
                if (!legacyCopy.exists()) {
                    writeBytesAtomically(legacyCopy, pendingLegacy)
                }
                legacyBytes = null
            }
            val json = HistoryJson.encodeContainer(
                entries = _entries,
                lists = _lists,
                pretty = false,
            )
            writeBytesAtomically(target, json.toByteArray(Charsets.UTF_8))
        } catch (_: IOException) {
            // Persistence failure must not crash calculator operations.
        } catch (_: SecurityException) {
            // Ignore unpermitted file locations gracefully.
        }
    }

    private fun writeBytesAtomically(target: File, bytes: ByteArray) {
        val parent = target.absoluteFile.parentFile
        val tempFile = File.createTempFile(".history-", ".tmp", parent)
        try {
            tempFile.writeBytes(bytes)
            moveFile(tempFile, target, replaceExisting = true)
        } finally {
            if (tempFile.exists()) {
                tempFile.delete()
            }
        }
    }

    private fun setAside(target: File, siblingName: String) {
        try {
            val parent = target.absoluteFile.parentFile ?: return
            var dest = File(parent, siblingName)
            if (dest.exists()) {
                val epochSeconds = System.currentTimeMillis() / 1000L
                dest = File(parent, "$epochSeconds-$siblingName")
                var suffix = 1
                while (dest.exists()) {
                    dest = File(parent, "$epochSeconds-$suffix-$siblingName")
                    suffix += 1
                }
            }
            moveFile(target, dest, replaceExisting = false)
        } catch (_: IOException) {
            // Best-effort set-aside must never crash app startup.
        } catch (_: SecurityException) {
            // Ignore unpermitted file locations gracefully.
        }
    }

    private fun moveFile(source: File, destination: File, replaceExisting: Boolean) {
        val options = if (replaceExisting) {
            arrayOf(StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } else {
            arrayOf(StandardCopyOption.ATOMIC_MOVE)
        }
        try {
            Files.move(source.toPath(), destination.toPath(), *options)
        } catch (_: AtomicMoveNotSupportedException) {
            if (replaceExisting) {
                Files.move(source.toPath(), destination.toPath(), StandardCopyOption.REPLACE_EXISTING)
            } else {
                Files.move(source.toPath(), destination.toPath())
            }
        }
    }

    private fun decodeUtf8Strict(bytes: ByteArray): String =
        Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes))
            .toString()

    companion object {
        const val NOTE_LIMIT: Int = 200
        const val LIST_NAME_LIMIT: Int = 60

        private const val FILE_LEGACY_V1 = "history-v1.json"
        private const val FILE_UNREADABLE = "history-unreadable.json"
        private const val FILE_NEWER_VERSION = "history-from-a-newer-version.json"

        fun cleaned(text: String?, limit: Int): String? {
            if (text == null || limit <= 0) return null
            val collapsed = text
                .replace("\r\n", " ")
                .replace('\r', ' ')
                .replace('\n', ' ')
                .trim { HistorySearch.isSearchSpace(it) }
            if (collapsed.isEmpty()) return null
            val clamped = clampPreservingSurrogates(collapsed, limit)
                .trimEnd { HistorySearch.isSearchSpace(it) }
            return clamped.ifEmpty { null }
        }
    }
}

internal fun clampPreservingSurrogates(text: String, limit: Int): String {
    if (limit <= 0 || text.isEmpty()) return ""
    if (text.length <= limit) return text
    var end = limit
    if (end > 0 && Character.isHighSurrogate(text[end - 1])) {
        end -= 1
    }
    return text.substring(0, end)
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

    sealed class FileDecodeResult {
        data class Current(val entries: List<HistoryEntry>, val lists: List<HistoryList>) : FileDecodeResult()
        data class Legacy(val entries: List<HistoryEntry>) : FileDecodeResult()
        data object Newer : FileDecodeResult()
        data object Unreadable : FileDecodeResult()
    }

    sealed class BackupDecodeResult {
        data class Valid(val entries: List<HistoryEntry>, val lists: List<HistoryList>) : BackupDecodeResult()
        data object NewerVersion : BackupDecodeResult()
        data object Invalid : BackupDecodeResult()
    }

    fun encodeLines(lines: List<List<MathNode>>): String {
        val sb = StringBuilder()
        appendLines(sb, lines)
        return sb.toString()
    }

    fun encodeEntries(entries: List<HistoryEntry>): String =
        encodeContainer(entries = entries, lists = emptyList(), pretty = false)

    fun encodeContainer(
        entries: List<HistoryEntry>,
        lists: List<HistoryList>,
        pretty: Boolean,
    ): String {
        val sb = StringBuilder()
        if (!pretty) {
            sb.append("{\"version\":").append(HistoryFile.CURRENT_VERSION)
            sb.append(",\"entries\":")
            appendEntries(sb, entries, pretty = false)
            sb.append(",\"lists\":")
            appendLists(sb, lists, pretty = false)
            sb.append('}')
        } else {
            sb.append("{\n")
            sb.append("  \"version\": ").append(HistoryFile.CURRENT_VERSION).append(",\n")
            sb.append("  \"entries\": ")
            appendEntries(sb, entries, pretty = true)
            sb.append(",\n")
            sb.append("  \"lists\": ")
            appendLists(sb, lists, pretty = true)
            sb.append("\n}")
        }
        return sb.toString()
    }

    private fun appendEntries(sb: StringBuilder, entries: List<HistoryEntry>, pretty: Boolean) {
        if (entries.isEmpty()) {
            sb.append("[]")
            return
        }
        sb.append('[')
        if (pretty) sb.append('\n')
        for ((index, entry) in entries.withIndex()) {
            if (index > 0) {
                sb.append(',')
                if (pretty) sb.append('\n')
            }
            appendEntry(sb, entry, pretty)
        }
        if (pretty) sb.append("\n  ")
        sb.append(']')
    }

    private fun appendLists(sb: StringBuilder, lists: List<HistoryList>, pretty: Boolean) {
        if (lists.isEmpty()) {
            sb.append("[]")
            return
        }
        sb.append('[')
        if (pretty) sb.append('\n')
        for ((index, list) in lists.withIndex()) {
            if (index > 0) {
                sb.append(',')
                if (pretty) sb.append('\n')
            }
            if (pretty) {
                sb.append("    {\n")
                sb.append("      \"id\": ")
                appendJsonString(sb, list.id)
                sb.append(",\n      \"name\": ")
                appendJsonString(sb, list.name)
                sb.append("\n    }")
            } else {
                sb.append("{\"id\":")
                appendJsonString(sb, list.id)
                sb.append(",\"name\":")
                appendJsonString(sb, list.name)
                sb.append('}')
            }
        }
        if (pretty) sb.append("\n  ")
        sb.append(']')
    }

    private fun appendLines(sb: StringBuilder, lines: List<List<MathNode>>) {
        sb.append('[')
        for ((index, line) in lines.withIndex()) {
            if (index > 0) sb.append(',')
            sb.append(MathNode.encodeList(line))
        }
        sb.append(']')
    }

    private fun appendEntry(sb: StringBuilder, entry: HistoryEntry, pretty: Boolean) {
        if (!pretty) {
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
            entry.kind?.let { kind ->
                sb.append(",\"kind\":")
                appendJsonString(sb, kind.rawValue)
            }
            entry.note?.let { note ->
                sb.append(",\"note\":")
                appendJsonString(sb, note)
            }
            entry.listId?.let { listId ->
                sb.append(",\"listId\":")
                appendJsonString(sb, listId)
            }
            sb.append('}')
            return
        }

        sb.append("    {\n")
        sb.append("      \"id\": ")
        appendJsonString(sb, entry.id)
        sb.append(",\n      \"timestampMillis\": ").append(entry.timestampMillis)
        sb.append(",\n      \"lines\": ")
        appendLines(sb, entry.lines)
        sb.append(",\n      \"exact\": ").append(MathNode.encodeList(entry.exact))
        sb.append(",\n      \"decimal\": ")
        if (entry.decimal == null) {
            sb.append("null")
        } else {
            sb.append(MathNode.encodeList(entry.decimal))
        }
        sb.append(",\n      \"isSaved\": ").append(entry.isSaved)
        entry.kind?.let { kind ->
            sb.append(",\n      \"kind\": ")
            appendJsonString(sb, kind.rawValue)
        }
        entry.note?.let { note ->
            sb.append(",\n      \"note\": ")
            appendJsonString(sb, note)
        }
        entry.listId?.let { listId ->
            sb.append(",\n      \"listId\": ")
            appendJsonString(sb, listId)
        }
        sb.append("\n    }")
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

    fun decodeFile(input: String): FileDecodeResult {
        val decoder = Decoder(input)
        return try {
            val firstChar = decoder.peekStartChar()
            when (firstChar) {
                '[' -> FileDecodeResult.Legacy(decoder.parseRoot())
                '{' -> when (val container = decodeContainer(input)) {
                    is BackupDecodeResult.Valid ->
                        FileDecodeResult.Current(container.entries, container.lists)
                    BackupDecodeResult.NewerVersion -> FileDecodeResult.Newer
                    BackupDecodeResult.Invalid -> FileDecodeResult.Unreadable
                }
                else -> FileDecodeResult.Unreadable
            }
        } catch (_: Exception) {
            FileDecodeResult.Unreadable
        }
    }

    fun decodeBackup(input: String): BackupDecodeResult {
        if (input.isBlank()) return BackupDecodeResult.Invalid
        return decodeContainer(input)
    }

    private fun decodeContainer(input: String): BackupDecodeResult {
        return try {
            val raw = Decoder(input).parseContainerObject()
            val versionStr = raw.versionRaw ?: return BackupDecodeResult.Invalid
            val version = parseStrictInt(versionStr) ?: return BackupDecodeResult.Invalid
            if (version > HistoryFile.CURRENT_VERSION) {
                return BackupDecodeResult.NewerVersion
            }
            if (version != HistoryFile.CURRENT_VERSION) {
                return BackupDecodeResult.Invalid
            }
            val entriesRaw = raw.entriesRaw ?: return BackupDecodeResult.Invalid
            val entries = Decoder(entriesRaw).parseRoot()
            val lists = raw.listsRaw?.let { listsSlice ->
                if (listsSlice == "null") emptyList() else Decoder(listsSlice).parseListArrayRoot()
            } ?: emptyList()
            BackupDecodeResult.Valid(entries = entries, lists = lists)
        } catch (_: Exception) {
            BackupDecodeResult.Invalid
        }
    }

    private fun parseStrictInt(raw: String): Int? {
        if (raw.isEmpty()) return null
        if (raw[0] == '0' && raw.length > 1) return null
        if (raw[0] == '-' && (raw.length == 1 || (raw[1] == '0' && raw.length > 2))) return null
        return raw.toIntOrNull()
    }

    fun decodeLines(input: String): List<List<MathNode>> = Decoder(input).parseStandaloneLines()

    private data class RawContainer(
        val versionRaw: String?,
        val entriesRaw: String?,
        val listsRaw: String?,
    )

    private class Decoder(private val input: String) {
        private var pos = 0

        fun peekStartChar(): Char = peekChar()

        fun parseStandaloneLines(): List<List<MathNode>> {
            val lines = parseLines()
            skipWhitespace()
            if (pos != input.length) {
                throw IllegalArgumentException("Unexpected trailing content at index $pos")
            }
            return lines
        }

        fun parseContainerObject(): RawContainer {
            skipWhitespace()
            expectChar('{')
            skipWhitespace()
            if (pos < input.length && input[pos] == '}') {
                pos++
                skipWhitespace()
                if (pos != input.length) {
                    throw IllegalArgumentException("Unexpected trailing content at index $pos")
                }
                return RawContainer(null, null, null)
            }

            var versionRaw: String? = null
            var entriesRaw: String? = null
            var listsRaw: String? = null
            val seenKeys = HashSet<String>()

            while (true) {
                val key = parseString()
                if (!seenKeys.add(key)) {
                    throw IllegalArgumentException("Duplicate container key '$key'")
                }
                expectChar(':')
                when (key) {
                    "version" -> versionRaw = captureAnyValue()
                    "entries" -> entriesRaw = captureAnyValue()
                    "lists" -> listsRaw = captureAnyValue()
                    else -> skipAnyValue(0)
                }
                when (peekChar()) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        break
                    }
                    else -> throw IllegalArgumentException("Expected ',' or '}' at index $pos")
                }
            }
            skipWhitespace()
            if (pos != input.length) {
                throw IllegalArgumentException("Unexpected trailing content at index $pos")
            }
            return RawContainer(versionRaw = versionRaw, entriesRaw = entriesRaw, listsRaw = listsRaw)
        }

        fun parseRoot(): List<HistoryEntry> = parseArrayRoot(::parseEntry)

        fun parseListArrayRoot(): List<HistoryList> = parseArrayRoot(::parseHistoryList)

        private fun <T> parseArrayRoot(parseElement: () -> T): List<T> {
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
            val result = ArrayList<T>()
            while (true) {
                result.add(parseElement())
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

        private fun parseHistoryList(): HistoryList {
            expectChar('{')
            skipWhitespace()
            if (pos < input.length && input[pos] == '}') {
                throw IllegalArgumentException("Empty HistoryList object at index $pos")
            }
            var id: String? = null
            var name: String? = null
            while (true) {
                val key = parseString()
                expectChar(':')
                skipWhitespace()
                when (key) {
                    "id" -> id = parseString()
                    "name" -> name = parseString()
                    else -> skipAnyValue(0)
                }
                when (peekChar()) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        break
                    }
                    else -> throw IllegalArgumentException("Expected ',' or '}' at index $pos")
                }
            }
            val resolvedId = id?.takeIf { it.isNotBlank() }
                ?: throw IllegalArgumentException("Missing 'id' in HistoryList")
            val resolvedName = name ?: throw IllegalArgumentException("Missing 'name' in HistoryList")
            return HistoryList(id = resolvedId, name = resolvedName)
        }

        private fun parseEntry(): HistoryEntry {
            expectChar('{')
            skipWhitespace()
            if (pos < input.length && input[pos] == '}') {
                throw IllegalArgumentException("Empty HistoryEntry object at index $pos")
            }

            var id: String? = null
            var timestampMillis: Long? = null
            var dateMillis: Long? = null
            var lines: List<List<MathNode>>? = null
            var exact: List<MathNode>? = null
            var decimal: List<MathNode>? = null
            var isSaved = false
            var kind: HistoryKind? = null
            var note: String? = null
            var listId: String? = null

            while (true) {
                val key = parseString()
                expectChar(':')
                skipWhitespace()
                when (key) {
                    "id" -> id = parseString()
                    "timestampMillis" -> timestampMillis = parseLong()
                    "date" -> dateMillis = parseIsoDateMillis()
                    "lines" -> lines = parseLines()
                    "exact" -> exact = MathNode.decodeList(captureBalanced('[', ']'))
                    "decimal" -> decimal = if (consumeNull()) {
                        null
                    } else {
                        MathNode.decodeList(captureBalanced('[', ']'))
                    }
                    "isSaved" -> isSaved = parseBoolean()
                    "kind" -> kind = if (consumeNull()) null else HistoryKind.fromRawValue(parseString())
                    "note" -> note = if (consumeNull()) null else HistoryStore.cleaned(parseString(), HistoryStore.NOTE_LIMIT)
                    "listId", "listID" -> listId = if (consumeNull()) null else parseString()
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

            val resolvedId = id?.takeIf { it.isNotBlank() }
                ?: throw IllegalArgumentException("Missing 'id' in HistoryEntry")
            val resolvedTime = timestampMillis ?: dateMillis
                ?: throw IllegalArgumentException("Missing 'timestampMillis' or 'date' in HistoryEntry")
            val resolvedLines = lines ?: throw IllegalArgumentException("Missing 'lines' in HistoryEntry")
            val resolvedExact = exact ?: throw IllegalArgumentException("Missing 'exact' in HistoryEntry")
            return HistoryEntry(
                id = resolvedId,
                timestampMillis = resolvedTime,
                lines = resolvedLines,
                exact = resolvedExact,
                decimal = decimal,
                isSaved = isSaved,
                kind = kind,
                note = note,
                listId = listId,
            )
        }

        private fun parseIsoDateMillis(): Long {
            val raw = parseString()
            return try {
                Instant.parse(raw).toEpochMilli()
            } catch (_: DateTimeParseException) {
                OffsetDateTime.parse(raw).toInstant().toEpochMilli()
            }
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

        private fun captureAnyValue(): String {
            skipWhitespace()
            val start = pos
            skipAnyValue(0)
            return input.substring(start, pos)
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
            if (input[pos] == '0') {
                pos++
                if (pos < input.length && input[pos] in '0'..'9') {
                    throw IllegalArgumentException("Leading zero in number at index $pos")
                }
            } else {
                while (pos < input.length && input[pos] in '0'..'9') pos++
            }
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
