package dev.kosuke.mantissa.model

import dev.kosuke.mantissa.core.JsonReader
import dev.kosuke.mantissa.core.MathEditor
import dev.kosuke.mantissa.core.MathNode
import dev.kosuke.mantissa.core.TypedOn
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
import java.text.BreakIterator
import java.time.DateTimeException
import java.util.Locale
import java.util.UUID

/**
 * One solved or graphed calculation stored locally on device.
 */
data class HistoryEntry(
    val id: String = newHistoryId(),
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
 * The history, kept in a small JSON file in the app's own storage, in the form the iOS app keeps and exports it: a backup
 * made by one is read by the other. Nothing leaves the device, except what the person exports.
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

    /**
     * Remembers a solved problem, newest first, and gives its id when it is a new entry.
     *
     * [replacing] is the entry made for this formula while it was only half typed: it gives way if it has been
     * typed on and nothing has been done to it since (no star, no note, not moved into a list).
     */
    fun record(
        lines: List<List<MathNode>>,
        exact: List<MathNode>,
        decimal: List<MathNode>?,
        timestampMillis: Long = System.currentTimeMillis(),
        replacing: String? = null,
    ): String? {
        synchronized(lock) {
            val copiedLines = lines.map { it.toList() }
            val copiedExact = exact.toList()
            val copiedDecimal = decimal?.toList()
            val halfTyped = _entries.indexOfFirst { it.id == replacing }
            if (halfTyped >= 0) {
                val old = _entries[halfTyped]
                if (!old.isSaved && old.note == null && old.listId == null &&
                    TypedOn.isTypedOn(old.lines, copiedLines)
                ) {
                    _entries.removeAt(halfTyped)
                }
            }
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
            return if (existingIndex < 0) entry.id else null
        }
    }

    fun toggleSaved(id: String) {
        synchronized(lock) {
            val index = _entries.indexOfFirst { it.id == id }
            if (index < 0) return
            val current = _entries[index]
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
                // Taken out of a list, it is saved, so that the move cannot cost it its place in the history.
                if (current.listId == null) return
                _entries[index] = current.copy(listId = null, isSaved = true)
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
                    _entries[i] = _entries[i].copy(listId = null, isSaved = true)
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
                if (matching.savedOnly && !entry.isSaved) return@filter false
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
            // A list is matched by its name, and made when there is none.
            val listMap = HashMap<String, String>()
            var listsAdded = 0
            for (incList in parsed.lists) {
                val cleanedName = cleaned(incList.name, LIST_NAME_LIMIT) ?: continue
                val existing = _lists.firstOrNull { it.name.equals(cleanedName, ignoreCase = true) }
                if (existing != null) {
                    listMap[incList.id] = existing.id
                } else {
                    val resolvedId = if (_lists.any { it.id == incList.id }) newHistoryId() else incList.id
                    _lists.add(HistoryList(id = resolvedId, name = cleanedName))
                    listMap[incList.id] = resolvedId
                    listsAdded += 1
                }
            }

            // A problem that is already there, by its text in the same list (or with one of the two in none), stays as it
            // is, with the later date, a star it has in either, and the note and the list of whichever has one (this
            // history's first). The same problem in two lists stays two. Nothing is removed.
            val merged = ArrayList(_entries)
            val byText = HashMap<String, MutableList<Int>>()
            merged.forEachIndexed { index, entry -> byText.getOrPut(entry.text) { mutableListOf() }.add(index) }
            val known = _entries.mapTo(HashSet()) { it.id }
            val addedIds = HashSet<String>()
            var alreadyThere = 0
            for (inc in parsed.entries) {
                val text = inc.text
                val note = cleaned(inc.note, NOTE_LIMIT)
                val listId = inc.listId?.let { listMap[it] }
                val same = byText[text].orEmpty()
                val index = same.firstOrNull { merged[it].listId == listId }
                    ?: same.firstOrNull { merged[it].listId == null || listId == null }
                if (index != null) {
                    val existing = merged[index]
                    merged[index] = existing.copy(
                        timestampMillis = maxOf(existing.timestampMillis, inc.timestampMillis),
                        isSaved = existing.isSaved || inc.isSaved,
                        note = existing.note ?: note,
                        listId = existing.listId ?: listId,
                    )
                    alreadyThere += 1
                } else {
                    val id = if (inc.id in known || inc.id in addedIds) newHistoryId() else inc.id
                    byText.getOrPut(text) { mutableListOf() }.add(merged.size)
                    merged.add(
                        inc.copy(
                            id = id,
                            kind = inc.kind ?: HistoryKind.of(text, inc.isGraphOnly),
                            note = note,
                            listId = listId,
                        ),
                    )
                    addedIds.add(id)
                }
            }

            _entries.clear()
            _entries.addAll(merged)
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
            if (repairedKind != entry.kind || repairedListId != entry.listId) {
                _entries[i] = entry.copy(kind = repairedKind, listId = repairedListId)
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
            return clampCharacters(collapsed, limit).ifEmpty { null }
        }
    }
}

/** The first [limit] characters as a person counts them (an emoji is one), which is what the iOS app's limits count. */
internal fun clampCharacters(text: String, limit: Int): String {
    if (limit <= 0) return ""
    if (text.length <= limit) return text
    val boundaries = BreakIterator.getCharacterInstance()
    boundaries.setText(text)
    val end = boundaries.next(limit)
    return if (end == BreakIterator.DONE) text else text.substring(0, end)
}

private val UUID_FORM = Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")

/** Ids are written as the iOS app writes them, which reads a file only if every id in it is a UUID. */
internal fun newHistoryId(): String = UUID.randomUUID().toString().uppercase(Locale.ROOT)

/** An id read from a file; one that is not a UUID is replaced, the same way every time so that references still meet. */
private fun historyId(raw: String): String =
    if (UUID_FORM.matches(raw)) raw
    else UUID.nameUUIDFromBytes(raw.toByteArray(Charsets.UTF_8)).toString().uppercase(Locale.ROOT)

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

    // Writing. The keys are those of the iOS app: `date` in ISO 8601 to the second, `listID`, and `lists` for the folders.

    fun encodeLines(lines: List<List<MathNode>>): String = StringBuilder().also { appendLines(it, lines) }.toString()

    fun encodeContainer(entries: List<HistoryEntry>, lists: List<HistoryList>, pretty: Boolean): String {
        val out = StringBuilder()
        val gap = if (pretty) "\n  " else ""
        out.append('{').append(gap).append("\"version\":").append(HistoryFile.CURRENT_VERSION)
        out.append(',').append(gap).append("\"entries\":")
        appendArray(out, entries, pretty) { appendEntry(out, it) }
        out.append(',').append(gap).append("\"lists\":")
        appendArray(out, lists, pretty) { list ->
            out.append("{\"id\":")
            JsonReader.appendString(out, list.id)
            out.append(",\"name\":")
            JsonReader.appendString(out, list.name)
            out.append('}')
        }
        if (pretty) out.append('\n')
        out.append('}')
        return out.toString()
    }

    private fun <T> appendArray(out: StringBuilder, items: List<T>, pretty: Boolean, append: (T) -> Unit) {
        out.append('[')
        for ((index, item) in items.withIndex()) {
            if (index > 0) out.append(',')
            if (pretty) out.append("\n    ")
            append(item)
        }
        if (pretty && items.isNotEmpty()) out.append("\n  ")
        out.append(']')
    }

    private fun appendLines(out: StringBuilder, lines: List<List<MathNode>>) {
        appendArray(out, lines, pretty = false) { out.append(MathNode.encodeList(it)) }
    }

    private fun appendEntry(out: StringBuilder, entry: HistoryEntry) {
        out.append("{\"id\":")
        JsonReader.appendString(out, entry.id)
        out.append(",\"date\":")
        JsonReader.appendString(out, Instant.ofEpochSecond(Math.floorDiv(entry.timestampMillis, 1000L)).toString())
        out.append(",\"lines\":")
        appendLines(out, entry.lines)
        out.append(",\"exact\":").append(MathNode.encodeList(entry.exact))
        entry.decimal?.let { out.append(",\"decimal\":").append(MathNode.encodeList(it)) }
        out.append(",\"isSaved\":").append(entry.isSaved)
        entry.kind?.let {
            out.append(",\"kind\":")
            JsonReader.appendString(out, it.rawValue)
        }
        entry.note?.let {
            out.append(",\"note\":")
            JsonReader.appendString(out, it)
        }
        entry.listId?.let {
            out.append(",\"listID\":")
            JsonReader.appendString(out, it)
        }
        out.append('}')
    }

    // Reading. Besides the iOS form, what earlier versions of this app wrote (`timestampMillis`, `listId`) is read.

    fun decodeLines(input: String): List<List<MathNode>> {
        val reader = JsonReader(input)
        val lines = reader.readList { MathNode.readList(reader) }
        reader.expectEnd()
        return lines
    }

    fun decodeFile(input: String): FileDecodeResult = try {
        val reader = JsonReader(input)
        when (reader.peek()) {
            '[' -> {
                val entries = reader.readList { readEntry(reader) }
                reader.expectEnd()
                FileDecodeResult.Legacy(entries)
            }
            '{' -> when (val container = decodeContainer(input)) {
                is BackupDecodeResult.Valid -> FileDecodeResult.Current(container.entries, container.lists)
                BackupDecodeResult.NewerVersion -> FileDecodeResult.Newer
                BackupDecodeResult.Invalid -> FileDecodeResult.Unreadable
            }
            else -> FileDecodeResult.Unreadable
        }
    } catch (_: IllegalArgumentException) {
        FileDecodeResult.Unreadable
    }

    /** A backup: the history file of the current form, or the bare array of problems of version 1. */
    fun decodeBackup(input: String): BackupDecodeResult = when (val decoded = decodeFile(input)) {
        is FileDecodeResult.Current -> BackupDecodeResult.Valid(decoded.entries, decoded.lists)
        is FileDecodeResult.Legacy -> BackupDecodeResult.Valid(decoded.entries, emptyList())
        FileDecodeResult.Newer -> BackupDecodeResult.NewerVersion
        FileDecodeResult.Unreadable -> BackupDecodeResult.Invalid
    }

    private fun decodeContainer(input: String): BackupDecodeResult {
        return try {
            val reader = JsonReader(input)
            var version: String? = null
            var entriesAt: Int? = null
            var listsAt: Int? = null
            // The version is looked at first: a file of a newer one need not read as this one's.
            reader.readObject { key ->
                when (key) {
                    "version" -> version = reader.readNumber()
                    "entries" -> {
                        entriesAt = reader.position
                        reader.skipValue()
                    }
                    "lists" -> {
                        listsAt = reader.position
                        reader.skipValue()
                    }
                    else -> reader.skipValue()
                }
            }
            reader.expectEnd()
            val number = version?.toIntOrNull() ?: return BackupDecodeResult.Invalid
            if (number > HistoryFile.CURRENT_VERSION) return BackupDecodeResult.NewerVersion
            if (number != HistoryFile.CURRENT_VERSION) return BackupDecodeResult.Invalid
            reader.position = entriesAt ?: return BackupDecodeResult.Invalid
            val entries = reader.readList { readEntry(reader) }
            val lists = listsAt?.let {
                reader.position = it
                if (reader.consumeNull()) emptyList() else reader.readList { readHistoryList(reader) }
            } ?: emptyList()
            BackupDecodeResult.Valid(entries, lists)
        } catch (_: IllegalArgumentException) {
            BackupDecodeResult.Invalid
        }
    }

    private fun readHistoryList(reader: JsonReader): HistoryList {
        var id: String? = null
        var name: String? = null
        reader.readObject { key ->
            when (key) {
                "id" -> id = reader.readString()
                "name" -> name = reader.readString()
                else -> reader.skipValue()
            }
        }
        return HistoryList(
            id = historyId(requireNotNull(id?.takeIf { it.isNotBlank() }) { "A list has no id" }),
            name = requireNotNull(name) { "A list has no name" },
        )
    }

    private fun readEntry(reader: JsonReader): HistoryEntry {
        var id: String? = null
        var millis: Long? = null
        var lines: List<List<MathNode>>? = null
        var exact: List<MathNode>? = null
        var decimal: List<MathNode>? = null
        var isSaved = false
        var kind: HistoryKind? = null
        var note: String? = null
        var listId: String? = null

        fun optionalString(): String? = if (reader.consumeNull()) null else reader.readString()

        reader.readObject { key ->
            when (key) {
                "id" -> id = reader.readString()
                "timestampMillis" -> millis = requireNotNull(reader.readNumber().toLongOrNull()) { "Bad time" }
                "date" -> millis = dateMillis(reader.readString())
                "lines" -> lines = reader.readList { MathNode.readList(reader) }
                "exact" -> exact = MathNode.readList(reader)
                "decimal" -> decimal = if (reader.consumeNull()) null else MathNode.readList(reader)
                "isSaved" -> isSaved = reader.readBoolean()
                "kind" -> kind = HistoryKind.fromRawValue(optionalString())
                "note" -> note = HistoryStore.cleaned(optionalString(), HistoryStore.NOTE_LIMIT)
                "listID", "listId" -> listId = optionalString()
                else -> reader.skipValue()
            }
        }

        return HistoryEntry(
            id = historyId(requireNotNull(id?.takeIf { it.isNotBlank() }) { "A problem has no id" }),
            timestampMillis = requireNotNull(millis) { "A problem has no date" },
            lines = requireNotNull(lines) { "A problem has no lines" },
            exact = requireNotNull(exact) { "A problem has no answer" },
            decimal = decimal,
            isSaved = isSaved,
            kind = kind,
            note = note,
            listId = listId?.let(::historyId),
        )
    }

    private fun dateMillis(raw: String): Long = try {
        Instant.parse(raw).toEpochMilli()
    } catch (_: DateTimeException) {
        try {
            OffsetDateTime.parse(raw).toInstant().toEpochMilli()
        } catch (_: DateTimeException) {
            throw IllegalArgumentException("Not a date: $raw")
        }
    }
}
