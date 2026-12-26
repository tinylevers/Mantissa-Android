package dev.kosuke.mantissa

import dev.kosuke.mantissa.core.AngleUnit
import dev.kosuke.mantissa.core.MathNode
import dev.kosuke.mantissa.model.AppLanguage
import dev.kosuke.mantissa.model.AppLinks
import dev.kosuke.mantissa.model.HistoryGrouping
import dev.kosuke.mantissa.model.HistoryStore
import dev.kosuke.mantissa.model.InMemorySettingsStorage
import dev.kosuke.mantissa.model.KeyboardMode
import dev.kosuke.mantissa.model.SettingsStorage
import dev.kosuke.mantissa.ui.keyboard.KeyboardLayout
import dev.kosuke.mantissa.ui.keyboard.KeyboardPage
import dev.kosuke.mantissa.ui.keyboard.TextPage
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class HistoryAndSettingsTests {
    private fun sym(text: String): List<MathNode> = text.map { MathNode.Symbol(it.toString()) }

    @Test
    fun historyRecordDeduplicateSaveTrimClearAndPersist(@TempDir tempDir: File) {
        val file = File(tempDir, "history.json")
        val store = HistoryStore(file = file, limit = 3)

        store.record(listOf(sym("1+1")), sym("2"), null, timestampMillis = 1000L)
        store.record(listOf(sym("2+2")), sym("4"), null, timestampMillis = 2000L)
        assertEquals(2, store.entries.size)
        assertEquals("2+2", store.entries[0].text)

        // Saving the first entry preserves it across trim and clear(keepingSaved = true).
        val savedId = store.entries[1].id
        store.toggleSaved(savedId)
        assertTrue(store.entries[1].isSaved)

        // Re-recording an existing expression moves it to top while preserving id and saved flag.
        store.record(listOf(sym("1+1")), sym("2"), null, timestampMillis = 3000L)
        assertEquals(2, store.entries.size)
        assertEquals(savedId, store.entries[0].id)
        assertTrue(store.entries[0].isSaved)

        // Exceeding unsaved limit trims oldest unsaved entries, never saved ones.
        store.record(listOf(sym("3+3")), sym("6"), null, timestampMillis = 4000L)
        store.record(listOf(sym("4+4")), sym("8"), null, timestampMillis = 5000L)
        store.record(listOf(sym("5+5")), sym("10"), null, timestampMillis = 6000L)
        assertEquals(4, store.entries.size) // 1 saved + 3 unsaved
        assertTrue(store.entries.any { it.id == savedId })
        assertFalse(store.entries.any { it.text == "2+2" })

        // Filter by query and savedOnly.
        assertEquals(1, store.filtered(query = "4+4", savedOnly = false).size)
        assertEquals(1, store.filtered(query = "", savedOnly = true).size)

        // Reload from JSON file on disk preserves all fields & MathNode trees.
        val reloaded = HistoryStore(file = file, limit = 3)
        assertEquals(store.entries, reloaded.entries)

        // Clear keeping saved leaves only saved entries.
        reloaded.clear(keepingSaved = true)
        assertEquals(1, reloaded.entries.size)
        assertEquals(savedId, reloaded.entries[0].id)

        // Clear all empties everything.
        reloaded.clear(keepingSaved = false)
        assertTrue(reloaded.entries.isEmpty())
    }

    @Test
    fun settingsDefaultsAndClamping() {
        val storage = InMemorySettingsStorage()
        assertEquals(AngleUnit.Radians, storage.angleUnit)
        assertEquals(SettingsStorage.DEFAULT_DIGITS, storage.decimalDigits)
        assertEquals(AppLanguage.System, storage.language)
        assertEquals(KeyboardMode.Standard, storage.keyboardMode)
        assertEquals(HistoryGrouping.Day, storage.historyGrouping)

        storage.historyGrouping = HistoryGrouping.Kind
        assertEquals(HistoryGrouping.Kind, storage.historyGrouping)
        assertEquals(HistoryGrouping.Kind, HistoryGrouping.fromStorageKey("kind"))
        assertEquals(HistoryGrouping.Day, HistoryGrouping.fromStorageKey("unknown"))

        assertEquals("https://github.com/tinylevers/Mantissa-Android", AppLinks.SOURCE)
        assertEquals("https://github.com/tinylevers/Mantissa-Android/blob/main/PRIVACY.md", AppLinks.PRIVACY_POLICY)
        assertEquals("https://github.com/tinylevers/Mantissa-Android/issues", AppLinks.SUPPORT)
        assertTrue(AppLinks.LICENSE_TEXT.startsWith("https://"))

        storage.decimalDigits = 1
        assertEquals(SettingsStorage.MIN_DIGITS, storage.decimalDigits)
        storage.decimalDigits = 999
        assertEquals(SettingsStorage.MAX_DIGITS, storage.decimalDigits)

        assertEquals(AppLanguage.Japanese, AppLanguage.fromStorageKey("japanese"))
        assertEquals(AppLanguage.System, AppLanguage.fromStorageKey("unknown"))
        assertEquals(KeyboardMode.Statistics, KeyboardMode.fromStorageKey("statistics"))
        assertEquals(KeyboardMode.Standard, KeyboardMode.fromStorageKey(null))
    }

    @Test
    fun keyboardLayoutCoversAllSevenPagesAndThreeModes() {
        assertEquals(
            listOf(KeyboardPage.Basic, KeyboardPage.Functions, KeyboardPage.Trigonometry, KeyboardPage.Calculus),
            KeyboardLayout.pagesFor(KeyboardMode.Standard),
        )
        assertEquals(
            listOf(KeyboardPage.Basic, KeyboardPage.Functions, KeyboardPage.Trigonometry, KeyboardPage.Matrix),
            KeyboardLayout.pagesFor(KeyboardMode.Matrix),
        )
        assertEquals(
            listOf(KeyboardPage.Basic, KeyboardPage.Functions, KeyboardPage.Statistics, KeyboardPage.Probability),
            KeyboardLayout.pagesFor(KeyboardMode.Statistics),
        )

        // Every math page has 4 rows of 6 keys.
        for (page in KeyboardPage.entries) {
            val rows = KeyboardLayout.rows(page)
            assertEquals(4, rows.size, "$page should have 4 rows")
            rows.forEachIndexed { r, row ->
                assertEquals(6, row.size, "$page row $r should have 6 keys")
            }
        }

        // Dotted keys on Basic have non-empty alternates (root, power, parentheses, x).
        val basicKeys = KeyboardLayout.rows(KeyboardPage.Basic).flatten()
        assertTrue(basicKeys.count { it.alternates.isNotEmpty() } >= 4)

        // Letters keyboard has 4 rows on every page so keyboard height never shifts.
        for (page in TextPage.entries) {
            assertEquals(4, KeyboardLayout.textRows(page, shifted = false).size, "$page unshifted")
            assertEquals(4, KeyboardLayout.textRows(page, shifted = true).size, "$page shifted")
        }
    }
}
