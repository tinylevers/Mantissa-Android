package dev.kosuke.mantissa

import dev.kosuke.mantissa.core.MathEditor
import dev.kosuke.mantissa.core.MathNode
import dev.kosuke.mantissa.core.paste
import dev.kosuke.mantissa.core.plainText
import dev.kosuke.mantissa.core.text
import dev.kosuke.mantissa.model.HistoryEntry
import dev.kosuke.mantissa.model.HistoryFile
import dev.kosuke.mantissa.model.HistoryFilter
import dev.kosuke.mantissa.model.HistoryImportError
import dev.kosuke.mantissa.model.HistoryImportException
import dev.kosuke.mantissa.model.HistoryImportResult
import dev.kosuke.mantissa.model.HistoryKind
import dev.kosuke.mantissa.model.HistorySearch
import dev.kosuke.mantissa.model.HistoryStore
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.UUID

/**
 * Port of iOS `HistoryOrganisationTests.swift`: kinds, v1->v2 migration and safe set-aside,
 * notes & lists, field-by-field normalized search, combined filters, text sharing, and JSON backup merge.
 */
class HistoryOrganisationTests {
    private fun nodes(text: String): List<MathNode> {
        val editor = MathEditor()
        assertTrue(editor.paste(text), text)
        return editor.lines[0]
    }

    private fun lines(text: String): List<List<MathNode>> = listOf(nodes(text))

    private fun key(problem: String): String = MathEditor(lines(problem)).text

    private fun record(
        store: HistoryStore,
        problem: String,
        exact: String? = null,
        decimal: String? = null,
        atSeconds: Long,
    ) {
        store.record(
            lines = lines(problem),
            exact = exact?.let(::nodes) ?: emptyList(),
            decimal = decimal?.let(::nodes),
            timestampMillis = atSeconds * 1000L,
        )
    }

    private fun entry(store: HistoryStore, problem: String): HistoryEntry =
        requireNotNull(store.entries.firstOrNull { it.text == key(problem) }) { "Missing $problem" }

    private val written = listOf(
        "2+3",
        "x^2-5x+6=0",
        "sin(30°)",
        "int(x^2,x)",
        "det([[1,2],[3,4]])",
        "mean(1,2,3,4)",
        "gcd(12,18)",
        "sin(x)",
    )

    private fun sampleStore(file: File? = null): HistoryStore {
        val store = HistoryStore(file = file)
        record(store, "2+3", exact = "5", atSeconds = 100)
        record(store, "x^2-5x+6=0", exact = "x=2, x=3", atSeconds = 200)
        record(store, "sin(30°)", exact = "1/2", decimal = "0.5", atSeconds = 300)
        record(store, "int(x^2,x)", exact = "x^3/3+C", atSeconds = 400)
        record(store, "det([[1,2],[3,4]])", exact = "-2", atSeconds = 500)
        record(store, "mean(1,2,3,4)", exact = "5/2", decimal = "2.5", atSeconds = 600)
        record(store, "gcd(12,18)", exact = "6", atSeconds = 700)
        record(store, "sin(x)", atSeconds = 800) // graph only
        return store
    }

    private fun texts(store: HistoryStore, filter: HistoryFilter): List<String> =
        store.entries(matching = filter).map { e -> written.firstOrNull { key(it) == e.text } ?: e.text }

    @Test
    fun everyProblemIsRecordedWithItsKind() {
        val store = sampleStore()
        assertEquals(HistoryKind.Arithmetic, entry(store, "2+3").kind)
        assertEquals(HistoryKind.Algebra, entry(store, "x^2-5x+6=0").kind)
        assertEquals(HistoryKind.Functions, entry(store, "sin(30°)").kind)
        assertEquals(HistoryKind.Calculus, entry(store, "int(x^2,x)").kind)
        assertEquals(HistoryKind.Matrices, entry(store, "det([[1,2],[3,4]])").kind)
        assertEquals(HistoryKind.Statistics, entry(store, "mean(1,2,3,4)").kind)
        assertEquals(HistoryKind.NumberTheory, entry(store, "gcd(12,18)").kind)
        assertEquals(HistoryKind.Graph, entry(store, "sin(x)").kind)
    }

    @Test
    fun version1FileIsReadWithKindsAndOldBytesAreKeptBesideNewFile(@TempDir tempDir: File) {
        val file = File(tempDir, "history.json")
        val id1 = UUID.randomUUID().toString()
        val id2 = UUID.randomUUID().toString()
        val v1Json = """[{"id":"$id1","timestampMillis":1700000000000,"lines":[${MathNode.encodeList(nodes("x^2-4=0"))}],"exact":${MathNode.encodeList(nodes("x=2, x=-2"))},"decimal":null,"isSaved":false},{"id":"$id2","timestampMillis":1700000100000,"lines":[${MathNode.encodeList(nodes("1/3"))}],"exact":[],"decimal":${MathNode.encodeList(nodes("0.333"))},"isSaved":true}]"""
        val v1Bytes = v1Json.toByteArray(Charsets.UTF_8)
        file.writeBytes(v1Bytes)

        val store = HistoryStore(file = file)
        assertEquals(listOf(id1, id2), store.entries.map { it.id })
        assertEquals(listOf(false, true), store.entries.map { it.isSaved })
        assertEquals(listOf(HistoryKind.Algebra, HistoryKind.Arithmetic), store.entries.map { it.kind })
        assertTrue(store.lists.isEmpty())

        // Nothing is written until something changes.
        assertEquals(v1Json, file.readText(Charsets.UTF_8))
        val v1Copy = File(tempDir, "history-v1.json")
        assertFalse(v1Copy.exists())

        store.toggleSaved(store.entries[0].id)
        assertTrue(v1Copy.exists())
        assertEquals(v1Json, v1Copy.readText(Charsets.UTF_8))
        assertTrue(file.readText(Charsets.UTF_8).contains("\"version\":2"))

        // Copy is written once: later writes do not overwrite it.
        store.toggleSaved(store.entries[0].id)
        assertEquals(v1Json, v1Copy.readText(Charsets.UTF_8))
    }

    @Test
    fun kindsNotesAndListsPersistBetweenLaunches(@TempDir tempDir: File) {
        val file = File(tempDir, "history.json")
        val first = sampleStore(file)
        val list = requireNotNull(first.createList("Exam 1"))
        val target = entry(first, "gcd(12,18)")
        first.assign(target.id, list.id)
        first.setNote("check the sign", target.id)

        val second = HistoryStore(file = file)
        assertEquals(first.lists, second.lists)
        assertEquals(first.entries.map { it.kind }, second.entries.map { it.kind })
        val again = entry(second, "gcd(12,18)")
        assertEquals(list.id, again.listId)
        assertEquals("check the sign", again.note)
        assertTrue(again.isSaved)
    }

    @Test
    fun unreadableAndNewerVersionFilesAreSetAsideNeverOverwritten(@TempDir tempDir: File) {
        val dir1 = File(tempDir, "unreadable").apply { mkdirs() }
        val file1 = File(dir1, "history.json")
        val junk = "{ this is not a history"
        file1.writeText(junk, Charsets.UTF_8)
        val store1 = HistoryStore(file = file1)
        assertTrue(store1.entries.isEmpty())
        val aside1 = File(dir1, "history-unreadable.json")
        assertTrue(aside1.exists())
        assertEquals(junk, aside1.readText(Charsets.UTF_8))
        record(store1, "1+1", exact = "2", atSeconds = 1)
        assertEquals(listOf("1+1"), HistoryStore(file = file1).entries.map { it.text })
        assertEquals(junk, aside1.readText(Charsets.UTF_8))

        val dir2 = File(tempDir, "newer").apply { mkdirs() }
        val file2 = File(dir2, "history.json")
        val future = """{"version": 9, "entries": [], "lists": [], "somethingNew": true}"""
        file2.writeText(future, Charsets.UTF_8)
        assertTrue(HistoryStore(file = file2).entries.isEmpty())
        val aside2 = File(dir2, "history-from-a-newer-version.json")
        assertTrue(aside2.exists())
        assertEquals(future, aside2.readText(Charsets.UTF_8))
    }

    @Test
    fun missingListIdIsClearedOnLoad(@TempDir tempDir: File) {
        val file = File(tempDir, "history.json")
        val lonelyId = UUID.randomUUID().toString()
        val missingList = UUID.randomUUID().toString()
        val json = """{"version":2,"entries":[{"id":"$lonelyId","timestampMillis":5000,"lines":[${MathNode.encodeList(nodes("1+1"))}],"exact":${MathNode.encodeList(nodes("2"))},"decimal":null,"isSaved":true,"kind":"arithmetic","listId":"$missingList"}],"lists":[]}"""
        file.writeText(json, Charsets.UTF_8)
        assertNull(HistoryStore(file = file).entries[0].listId)
    }

    @Test
    fun listNamesNotesAssignmentTrimmingAndReRecordingRules() {
        val store = HistoryStore(file = null)
        assertNull(store.createList("   "))
        val exam = requireNotNull(store.createList("  Exam 1 "))
        assertEquals("Exam 1", exam.name)
        assertEquals(exam.id, store.createList("exam 1")?.id)
        assertEquals(1, store.lists.size)
        val long = requireNotNull(store.createList("a".repeat(100)))
        assertEquals(HistoryStore.LIST_NAME_LIMIT, long.name.length)

        val lab = requireNotNull(store.createList("Lab"))
        assertTrue(store.renameList(lab.id, "Lab 3"))
        assertEquals("Lab 3", store.list(lab.id)?.name)
        assertFalse(store.renameList(lab.id, "EXAM 1"))
        assertFalse(store.renameList(lab.id, " "))
        assertFalse(store.renameList(UUID.randomUUID().toString(), "Nobody"))

        val s = sampleStore()
        val list = requireNotNull(s.createList("Exam 1"))
        val target = entry(s, "x^2-5x+6=0")
        assertFalse(target.isSaved)
        s.assign(target.id, list.id)
        assertTrue(entry(s, "x^2-5x+6=0").isSaved)
        assertEquals(1, s.countInList(list.id))
        s.assign(target.id, UUID.randomUUID().toString()) // unknown list ignored
        assertEquals(list.id, entry(s, "x^2-5x+6=0").listId)

        s.deleteList(list.id)
        val kept = entry(s, "x^2-5x+6=0")
        assertNull(kept.listId)
        assertTrue(kept.isSaved)
        assertTrue(s.lists.isEmpty())

        // Unassigning from list keeps saved flag.
        val list2 = requireNotNull(s.createList("Exam 2"))
        val t2 = entry(s, "2+3")
        s.assign(t2.id, list2.id)
        s.assign(t2.id, null)
        assertNull(entry(s, "2+3").listId)
        assertTrue(entry(s, "2+3").isSaved)

        // Notes cleaned, newlines collapsed, clamped, blank clears.
        s.setNote("  first line\nsecond line  ", t2.id)
        assertEquals("first line second line", entry(s, "2+3").note)
        s.setNote("n".repeat(500), t2.id)
        assertEquals(HistoryStore.NOTE_LIMIT, entry(s, "2+3").note?.length)
        s.setNote("   ", t2.id)
        assertNull(entry(s, "2+3").note)

        // Problems in a list survive limit and clear; re-recording keeps note, list, star.
        val limited = HistoryStore(file = null, limit = 2)
        val l = requireNotNull(limited.createList("Exam 1"))
        record(limited, "1+1", exact = "2", atSeconds = 1)
        val id1 = entry(limited, "1+1").id
        limited.assign(id1, l.id)
        limited.setNote("careful", id1)
        for (n in 2..6) {
            record(limited, "$n+$n", exact = "${2 * n}", atSeconds = n.toLong())
        }
        assertEquals(listOf("6+6", "5+5", "1+1"), limited.entries.map { it.text })
        limited.clear(keepingSaved = true)
        assertEquals(listOf("1+1"), limited.entries.map { it.text })
        assertEquals(1, limited.lists.size)

        record(limited, "1+1", exact = "2", atSeconds = 99)
        val again = entry(limited, "1+1")
        assertEquals(id1, again.id)
        assertEquals(l.id, again.listId)
        assertEquals("careful", again.note)
        assertTrue(again.isSaved)
        assertEquals(99_000L, again.timestampMillis)
    }

    @Test
    fun searchFindsShownAndParserFormsWithoutMatchingAcrossFields() {
        assertEquals("x-2/3*4", HistorySearch.normalized("x − 2 ÷ 3 × 4"))
        assertEquals("x^2", HistorySearch.normalized("x^(2)"))
        assertEquals("x^2", HistorySearch.normalized("x²"))
        assertEquals(listOf("a", "b"), HistorySearch.terms("  a   B  "))
        assertEquals(emptyList<String>(), HistorySearch.terms("   "))

        val store = sampleStore()
        assertFalse(HistoryFilter().isActive)
        assertFalse(HistoryFilter(text = "   ").isActive)
        assertEquals(listOf("gcd(12,18)"), texts(store, HistoryFilter(text = "gcd")))
        assertEquals(listOf("int(x^2,x)"), texts(store, HistoryFilter(text = "x^3")))
        assertEquals(listOf("sin(30°)"), texts(store, HistoryFilter(text = "0.5")))
        assertEquals(listOf("mean(1,2,3,4)"), texts(store, HistoryFilter(text = "2.5")))
        assertEquals(listOf("int(x^2,x)"), texts(store, HistoryFilter(text = "int x^2")))
        assertEquals(listOf("x^2-5x+6=0"), texts(store, HistoryFilter(text = "x ^ 2 - 5")))
        assertEquals(emptyList<String>(), texts(store, HistoryFilter(text = "int mean")))
        assertEquals(emptyList<String>(), texts(store, HistoryFilter(text = "ＧＣＤ")))

        // Field boundary regression: `int(x^2,x)` + `x^3/3+C` must NOT match `xx`.
        assertEquals(emptyList<String>(), texts(store, HistoryFilter(text = "xx")))
        assertEquals(emptyList<String>(), texts(store, HistoryFilter(text = ",xx")))
        assertEquals(listOf("int(x^2,x)"), texts(store, HistoryFilter(text = "x^2,x")))

        val id = entry(store, "2+3").id
        store.setNote("7", id)
        val list = requireNotNull(store.createList("Exam 1"))
        store.assign(id, list.id)
        assertEquals(emptyList<String>(), texts(store, HistoryFilter(text = "35")))
        assertEquals(emptyList<String>(), texts(store, HistoryFilter(text = "57")))
        assertEquals(emptyList<String>(), texts(store, HistoryFilter(text = "7exam")))
        assertEquals(listOf("2+3"), texts(store, HistoryFilter(text = "2+3 exam 7")))

        // Shown vs parser form (`xx-5=0` shown as `xx−5=0`, parser text `x*x−5=0`).
        val s2 = HistoryStore(file = null)
        record(s2, "xx-5=0", exact = "x=-2, x=2", atSeconds = 100)
        record(s2, "2+3", exact = "5", atSeconds = 200)
        val prob = key("xx-5=0")
        assertTrue(prob.contains("*"), prob)
        fun found(q: String) = s2.entries(matching = HistoryFilter(text = q)).map { it.text }
        assertEquals(listOf(prob), found("xx"))
        assertEquals(listOf(prob), found("XX-5"))
        assertEquals(listOf(prob), found("x*x"))
        assertEquals(listOf(prob), found("xx - 5 = 0"))
        assertEquals(listOf(prob), found("x x"))
        assertEquals(emptyList<String>(), found("xxx"))

        // Multi-line system lines are separate fields (`x+y=3` and `x-y=1` do not form `3x`).
        store.record(
            lines = listOf(nodes("x+y=3"), nodes("x-y=1")),
            exact = nodes("x=2, y=1"),
            decimal = null,
            timestampMillis = 900_000L,
        )
        assertEquals(0, store.entries(matching = HistoryFilter(text = "3x")).size)
        assertEquals(1, store.entries(matching = HistoryFilter(text = "x-y=1")).size)

        // Combined filters.
        store.toggleSaved(entry(store, "sin(30°)").id)
        assertEquals(listOf("sin(30°)"), texts(store, HistoryFilter(kind = HistoryKind.Functions, savedOnly = true)))
        assertEquals(emptyList<String>(), texts(store, HistoryFilter(kind = HistoryKind.Calculus, savedOnly = true)))
        assertEquals(listOf("sin(x)", "sin(30°)"), texts(store, HistoryFilter(text = "sin")))
        assertEquals(listOf("sin(30°)"), texts(store, HistoryFilter(text = "sin", kind = HistoryKind.Functions)))
        assertEquals(listOf("2+3"), texts(store, HistoryFilter(kind = HistoryKind.Arithmetic, listId = list.id)))
    }

    @Test
    fun sharingFormatsLinesAndOptionalTitle() {
        val store = sampleStore()
        assertEquals("2+3 → 5", entry(store, "2+3").shareLine())
        assertEquals(
            "${key("x^2-5x+6=0")} → ${nodes("x=2, x=3").plainText}",
            entry(store, "x^2-5x+6=0").shareLine(),
        )
        store.setNote("check", entry(store, "2+3").id)
        assertEquals("2+3 → 5 — check", entry(store, "2+3").shareLine())
        assertEquals("${key("sin(x)")} (Graph)", entry(store, "sin(x)").shareLine("Graph"))

        val shown = store.entries(matching = HistoryFilter(kind = HistoryKind.Arithmetic))
        assertEquals("Exam 1\n\n2+3 → 5 — check", store.shareText(shown, title = "Exam 1"))
        assertEquals("2+3 → 5 — check", store.shareText(shown))
    }

    @Test
    fun backupRoundTripMergeRefusalsAndLimit() {
        val source = sampleStore()
        val list = requireNotNull(source.createList("Exam 1"))
        val gcdId = entry(source, "gcd(12,18)").id
        source.assign(gcdId, list.id)
        source.setNote("careful", gcdId)
        val data = source.exportBackup()
        val text = data.toString(Charsets.UTF_8)
        assertTrue(text.contains("\"version\""))
        assertFalse(text.contains("/Users/"))

        val target = HistoryStore(file = null)
        val res = target.importBackup(data)
        assertEquals(HistoryImportResult(added = 8, alreadyThere = 0, listsAdded = 1), res)
        assertEquals(source.entries.map { it.text }, target.entries.map { it.text })
        assertEquals(listOf("Exam 1"), target.lists.map { it.name })
        val imported = entry(target, "gcd(12,18)")
        assertEquals("careful", imported.note)
        assertEquals("Exam 1", target.list(imported.listId)?.name)
        assertTrue(imported.isSaved)

        // Merge rules: keeps existing ID & existing note, takes later date, ORs saved, matches list by name.
        val incoming = HistoryStore(file = null)
        record(incoming, "1+1", exact = "2", atSeconds = 500)
        record(incoming, "9+9", exact = "18", atSeconds = 50)
        val theirs = requireNotNull(incoming.createList("exam 1"))
        incoming.assign(entry(incoming, "1+1").id, theirs.id)
        incoming.setNote("their note", entry(incoming, "1+1").id)
        incoming.toggleSaved(entry(incoming, "9+9").id)

        val mergedStore = HistoryStore(file = null)
        record(mergedStore, "1+1", exact = "2", atSeconds = 100)
        record(mergedStore, "4+4", exact = "8", atSeconds = 200)
        val mine = requireNotNull(mergedStore.createList("Exam 1"))
        mergedStore.setNote("my note", entry(mergedStore, "4+4").id)
        val beforeId = entry(mergedStore, "1+1").id

        val mergeRes = mergedStore.importBackup(incoming.exportBackup())
        assertEquals(HistoryImportResult(added = 1, alreadyThere = 1, listsAdded = 0), mergeRes)
        assertEquals(listOf("1+1", "4+4", "9+9"), mergedStore.entries.map { it.text })
        assertEquals(listOf(mine.id), mergedStore.lists.map { it.id })
        val merged1 = entry(mergedStore, "1+1")
        assertEquals(beforeId, merged1.id)
        assertEquals(500_000L, merged1.timestampMillis)
        assertEquals("their note", merged1.note)
        assertEquals(mine.id, merged1.listId)
        assertTrue(merged1.isSaved)

        // Existing note wins over incoming note when both have one.
        mergedStore.setNote("mine", merged1.id)
        mergedStore.importBackup(incoming.exportBackup())
        assertEquals("mine", entry(mergedStore, "1+1").note)

        // Refusals leave store unchanged.
        val before = target.entries
        assertEquals(
            HistoryImportError.NotAHistory,
            assertThrows(HistoryImportException::class.java) { target.importBackup("not json".toByteArray()) }.error,
        )
        assertEquals(
            HistoryImportError.NotAHistory,
            assertThrows(HistoryImportException::class.java) { target.importBackup("[1,2,3]".toByteArray()) }.error,
        )
        assertEquals(
            HistoryImportError.NewerVersion,
            assertThrows(HistoryImportException::class.java) {
                target.importBackup("""{"version": 9, "entries": [], "lists": []}""".toByteArray())
            }.error,
        )
        assertEquals(
            HistoryImportError.TooLarge,
            assertThrows(HistoryImportException::class.java) {
                target.importBackup(ByteArray(HistoryFile.SIZE_LIMIT + 1))
            }.error,
        )
        assertEquals(before, target.entries)

        // Import respects store limit and counts only retained additions.
        val five = HistoryStore(file = null)
        for (n in 1..5) record(five, "$n+$n", exact = "${2 * n}", atSeconds = n.toLong())
        val capped = HistoryStore(file = null, limit = 3)
        val capRes = capped.importBackup(five.exportBackup())
        assertEquals(listOf("5+5", "4+4", "3+3"), capped.entries.map { it.text })
        assertEquals(3, capRes.added)
        assertNotNull(capped.entries[0].kind)
    }
}
