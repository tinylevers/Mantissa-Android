package dev.kosuke.mantissa

import dev.kosuke.mantissa.core.JsonReader
import dev.kosuke.mantissa.core.MathEditor
import dev.kosuke.mantissa.core.plainText
import dev.kosuke.mantissa.core.text
import dev.kosuke.mantissa.model.HistoryKind
import dev.kosuke.mantissa.model.HistoryStore
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The files under `resources` were written by the history code of the iOS app at the version in their names, so that what is
 * checked here is what that app really writes, not what this app supposes it writes.
 */
class IosHistoryCompatibilityTests {
    private fun fixture(version: String): ByteArray =
        requireNotNull(javaClass.getResourceAsStream("/ios-$version-history.json")) { "No fixture for $version" }
            .use { it.readBytes() }

    /** The file as plain values, so that two files can be compared whatever their layout and key order. */
    private fun values(json: ByteArray): Any? {
        val reader = JsonReader(String(json, Charsets.UTF_8))
        fun read(): Any? = when (reader.peek()) {
            '{' -> LinkedHashMap<String, Any?>().also { map -> reader.readObject { map[it] = read() } }
            '[' -> reader.readList { read() }
            '"' -> reader.readString()
            't', 'f' -> reader.readBoolean()
            'n' -> null.also { reader.consumeNull() }
            else -> reader.readNumber()
        }
        return read().also { reader.expectEnd() }
    }

    @Suppress("UNCHECKED_CAST")
    private fun byId(json: ByteArray, key: String): Map<String, Map<String, Any?>> =
        ((values(json) as Map<String, Any?>)[key] as List<Map<String, Any?>>).associateBy { it["id"] as String }

    @Test
    fun aBackupMadeByIos130IsReadWhole() {
        val store = HistoryStore(limit = 10_000)
        val result = store.importBackup(fixture("1.3.0"))

        assertEquals(18, result.added)
        assertEquals(0, result.alreadyThere)
        assertEquals(3, result.listsAdded)
        assertEquals(listOf("Exam 1", "実験 \"A\"", "Empty folder"), store.lists.map { it.name })
        // The same problem in two folders stays two.
        assertEquals(2, store.entries.count { it.text == "2+3" })
        assertTrue(store.entries.any { it.note?.endsWith("メモ") == true })
        assertTrue(store.entries.any { it.isSaved } && store.entries.any { it.listId != null && !it.isSaved })
        assertTrue(store.entries.any { it.kind == HistoryKind.Graph })
        assertEquals("int(x^2, x, 0, 1)", store.entries.first { it.text.startsWith("int(x") && it.decimal != null }.lines[0].plainText)
    }

    @Test
    fun whatIsWrittenBackIsWhatTheIosAppWrote() {
        for (version in listOf("1.2.0", "1.3.0")) {
            val original = fixture(version)
            val store = HistoryStore(limit = 10_000)
            store.importBackup(original)
            val written = store.exportBackup()

            assertEquals(byId(original, "lists"), byId(written, "lists"), version)
            assertEquals(byId(original, "entries"), byId(written, "entries"), version)
        }
    }

    /** 1.2.4 and earlier of this app wrote `timestampMillis`, `listId` and nodes with a `type`. */
    @Test
    fun aBackupMadeByAnEarlierAndroidVersionIsReadAndWrittenAnew() {
        val store = HistoryStore(limit = 10_000)
        val result = store.importBackup(requireNotNull(javaClass.getResourceAsStream("/android-1.2.4-history.json")).readBytes())

        assertEquals(6, result.added)
        assertEquals(listOf("Old list"), store.lists.map { it.name })
        assertTrue(store.entries.any { it.note == "old note" })
        assertTrue(store.entries.any { it.listId == store.lists[0].id })
        assertTrue(store.entries.all { MathEditor(it.lines).isValid && it.timestampMillis > 1_790_000_000_000L })

        val written = String(store.exportBackup(), Charsets.UTF_8)
        assertTrue("\"listID\"" in written && "\"date\"" in written)
        assertTrue("timestampMillis" !in written && "\"listId\"" !in written && "\"type\"" !in written)
    }

    @Test
    fun importingTheSameFileAgainChangesNothing() {
        val store = HistoryStore(limit = 10_000)
        store.importBackup(fixture("1.3.0"))
        val once = store.entries

        val again = store.importBackup(fixture("1.3.0"))

        assertEquals(0, again.added)
        assertEquals(18, again.alreadyThere)
        assertEquals(0, again.listsAdded)
        assertEquals(once, store.entries)
    }

    @Test
    fun everyProblemOfAnIosBackupOpensInTheEditor() {
        val store = HistoryStore(limit = 10_000)
        store.importBackup(fixture("1.3.0"))
        for (entry in store.entries) {
            val editor = MathEditor(entry.lines)
            assertTrue(editor.isValid, entry.text)
            assertEquals(entry.text, editor.text)
        }
    }
}
