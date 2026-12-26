package dev.kosuke.mantissa

import dev.kosuke.mantissa.core.Calculator
import dev.kosuke.mantissa.core.CalculatorSettings
import dev.kosuke.mantissa.core.MAX_EDITOR_NESTING
import dev.kosuke.mantissa.core.MathNode
import dev.kosuke.mantissa.core.nestsDeeperThan
import dev.kosuke.mantissa.core.plainText
import dev.kosuke.mantissa.model.AppModel
import dev.kosuke.mantissa.model.HistoryFile
import dev.kosuke.mantissa.model.HistoryStore
import dev.kosuke.mantissa.model.InMemorySettingsStorage
import dev.kosuke.mantissa.model.KeyAction
import dev.kosuke.mantissa.model.OutcomeWords
import dev.kosuke.mantissa.model.ReportCaption
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class RobustnessTests {
    @Test
    fun aHistoryLargerThanTheImportLimitIsStillLoaded(@TempDir folder: File) {
        val file = File(folder, "history.json")
        HistoryStore(file).record(
            lines = listOf(listOf(MathNode.Symbol("1"))),
            exact = List(1_000_000) { MathNode.Symbol("7") },
            decimal = null,
        )
        assertTrue(file.length() > HistoryFile.SIZE_LIMIT, "only ${file.length()} bytes")

        assertEquals(1, HistoryStore(file).entries.size)
        assertEquals(listOf("history.json"), folder.list()!!.toList())
    }

    @Test
    fun anExpressionTooDeepToWalkIsAnErrorNotACrash() {
        var outcome: Result<AppModel.Outcome>? = null
        val worker = Thread(null, {
            outcome = runCatching {
                AppModel.computeOutcome("1+".repeat(100_000) + "1", Calculator(CalculatorSettings()), 12)
            }
        }, "shallow", 256L * 1024)
        worker.start()
        worker.join()
        assertEquals(AppModel.Outcome.FailureValue(AppModel.Failure.TooComplex), outcome!!.getOrThrow())
    }

    @Test
    fun typingStopsAtTheNestingLimit() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val model = AppModel(scope = TestScope(dispatcher), computeDispatcher = dispatcher)
        repeat(MAX_EDITOR_NESTING + 10) { model.press(KeyAction.SquareRoot) }
        advanceUntilIdle()
        val line = model.editor.lines.single()
        assertFalse(line.nestsDeeperThan(MAX_EDITOR_NESTING))
        assertTrue(line.nestsDeeperThan(MAX_EDITOR_NESTING - 1))
    }

    @Test
    fun historyAndCopyUseTheWordsOnScreen() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val history = HistoryStore(file = null)
        val model = AppModel(
            history = history,
            storage = InMemorySettingsStorage(),
            scope = TestScope(dispatcher),
            computeDispatcher = dispatcher,
        )
        model.outcomeWords = OutcomeWords(
            noSolution = "解なし",
            trueText = "正しい",
            captions = mapOf(ReportCaption.Count to "個数"),
        )

        assertTrue(model.paste("1<2"))
        advanceUntilIdle()
        assertEquals("正しい", model.copyable?.exact)
        assertEquals("正しい", history.entries.first().exact.plainText)

        model.clearAll()
        assertTrue(model.paste("x=x+1"))
        advanceUntilIdle()
        assertEquals("解なし", history.entries.first().exact.plainText)
        assertEquals(history.entries, model.uiState.value.historyEntries)
    }
}
