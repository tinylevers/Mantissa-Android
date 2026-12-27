package dev.kosuke.mantissa

import dev.kosuke.mantissa.core.MathNode
import dev.kosuke.mantissa.core.AngleUnit
import dev.kosuke.mantissa.core.Calculator
import dev.kosuke.mantissa.core.CalculatorSettings
import dev.kosuke.mantissa.core.CalculusKind
import dev.kosuke.mantissa.core.parserText
import dev.kosuke.mantissa.core.plainText
import dev.kosuke.mantissa.core.plotContent
import dev.kosuke.mantissa.core.text
import dev.kosuke.mantissa.model.AppLanguage
import dev.kosuke.mantissa.model.AppModel
import dev.kosuke.mantissa.model.HistoryStore
import dev.kosuke.mantissa.model.InMemorySettingsStorage
import dev.kosuke.mantissa.model.KeyAction
import dev.kosuke.mantissa.model.KeyboardMode
import dev.kosuke.mantissa.model.ReportCaption
import dev.kosuke.mantissa.model.SolutionsDisplay
import dev.kosuke.mantissa.ui.graph.GraphModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs

@OptIn(ExperimentalCoroutinesApi::class)
class AppModelTests {
    private fun outcome(
        text: String,
        unit: AngleUnit = AngleUnit.Radians,
        digits: Int = 12,
        solveFor: String? = null,
    ): AppModel.Outcome = AppModel.computeOutcome(
        text = text,
        calculator = Calculator(CalculatorSettings(angleUnit = unit)),
        digits = digits,
        solveFor = solveFor,
    )

    @Test
    fun arithmeticFractionsAntiderivativesAndOtherForms() {
        val sum = outcome("2+3") as AppModel.Outcome.AnswerValue
        assertEquals("5", sum.answer.exact.plainText)
        assertNull(sum.answer.decimal)

        val frac = outcome("1/3") as AppModel.Outcome.AnswerValue
        assertNotNull(frac.answer.decimal)
        assertTrue(frac.answer.decimal!!.plainText.startsWith("0.33333333333"))

        val antideriv = outcome("int(x^2,x)") as AppModel.Outcome.AnswerValue
        assertTrue(antideriv.answer.exact.plainText.endsWith("+ C"), antideriv.answer.exact.plainText)

        val poly = outcome("(x+1)^2") as AppModel.Outcome.AnswerValue
        assertTrue(poly.answer.forms.any { it.kind == AppModel.Answer.Form.Kind.Expanded })

        // Lone plain number says what was typed -> Empty.
        assertEquals(AppModel.Outcome.Empty, outcome("42"))
    }

    @Test
    fun equationsInequalitiesSystemsMatricesAndReports() {
        val eq = outcome("x^2-5x+6=0") as AppModel.Outcome.SolutionsValue
        assertEquals(SolutionsDisplay.Kind.Values, eq.solutions.kind)
        assertEquals(2, eq.solutions.lines.size)
        assertEquals("x = 2, x = 3", eq.solutions.summary().plainText)

        val multi = outcome("a*x+b=0") as AppModel.Outcome.SolutionsValue
        assertTrue(multi.solutions.choices.containsAll(listOf("x", "a", "b")))
        val solvedForA = outcome("a*x+b=0", solveFor = "a") as AppModel.Outcome.SolutionsValue
        assertEquals("a", solvedForA.solutions.chosen)

        val ineq = outcome("x^2<4") as AppModel.Outcome.SolutionsValue
        assertEquals(SolutionsDisplay.Kind.Intervals, ineq.solutions.kind)
        assertNotNull(ineq.solutions.notation)

        val truth = outcome("5!=120") as AppModel.Outcome.SolutionsValue
        assertEquals(SolutionsDisplay.Kind.Truth(true), truth.solutions.kind)

        val matrixInv = outcome("[[1,2],[3,4]]^(-1)") as AppModel.Outcome.AnswerValue
        assertEquals("[[−2, 1], [3/2, −1/2]]", matrixInv.answer.exact.plainText)
        assertNotNull(matrixInv.answer.decimal)

        val stats = outcome("stats(2,4,4,4,5,5,7,9)") as AppModel.Outcome.SolutionsValue
        assertEquals(SolutionsDisplay.Kind.Report, stats.solutions.kind)
        assertTrue(stats.solutions.lines.any { it.caption == ReportCaption.Mean })
        assertNotNull(stats.solutions.reportText())

        val linreg = outcome("linreg([[1,2],[2,4],[3,5],[4,4],[5,5]])") as AppModel.Outcome.SolutionsValue
        assertEquals(SolutionsDisplay.Kind.Report, linreg.solutions.kind)
        assertNotNull(linreg.solutions.heading)
    }

    @Test
    fun errorsAndIncompleteMapping() {
        assertEquals(AppModel.Outcome.FailureValue(AppModel.Failure.DivisionByZero), outcome("1/0"))
        assertEquals(AppModel.Outcome.FailureValue(AppModel.Failure.NoInverse), outcome("inverse([[1,2],[2,4]])"))
        assertEquals(AppModel.Outcome.FailureValue(AppModel.Failure.SizesDoNotFit), outcome("[[1,2]]+[[1],[2]]"))
        assertEquals(AppModel.Outcome.FailureValue(AppModel.Failure.NoMode), outcome("mode(1,2,3)"))
        assertEquals(AppModel.Outcome.FailureValue(AppModel.Failure.NeedsMoreData), outcome("stdev(5)"))
        assertEquals(AppModel.Outcome.FailureValue(AppModel.Failure.NoSpread), outcome("corr([[1],[2]],[[5],[5]])"))
        assertEquals(AppModel.Outcome.Incomplete, outcome("2+"))
    }

    @Test
    fun asyncEvaluationDebounceHistoryAndActions() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val storage = InMemorySettingsStorage()
        val history = HistoryStore(file = null)
        val model = AppModel(
            history = history,
            storage = storage,
            scope = TestScope(dispatcher),
            computeDispatcher = dispatcher,
            incompleteDelayMs = 700L,
            recordDelayMs = 1200L,
        )

        // Typing an incomplete formula clears immediately, shows Incomplete only after debounce.
        model.press(KeyAction.Symbol("2"))
        model.press(KeyAction.Symbol("+"))
        advanceTimeBy(300L)
        assertEquals(AppModel.Outcome.Empty, model.uiState.value.outcome)
        advanceTimeBy(500L)
        assertEquals(AppModel.Outcome.Incomplete, model.uiState.value.outcome)

        // Completing the formula cancels incomplete and computes result + records after 1.2s.
        model.press(KeyAction.Symbol("3"))
        advanceTimeBy(200L)
        val ans = model.uiState.value.outcome as AppModel.Outcome.AnswerValue
        assertEquals("5", ans.answer.exact.plainText)
        assertEquals(0, model.uiState.value.historyEntries.size)
        advanceTimeBy(1300L)
        assertEquals(1, model.uiState.value.historyEntries.size)
        assertEquals("2+3", model.uiState.value.historyEntries[0].text)

        // Use answer as input replaces editor content.
        model.useAnswerAsInput()
        advanceUntilIdle()
        assertEquals("5", model.editor.text)

        // Launch extras paste input, switch keyboard mode & angle unit.
        model.applyLaunchExtras(
            input = "x^2-5x+6=0",
            keyboardMode = "statistics",
            angleUnit = "degrees",
        )
        advanceUntilIdle()
        assertEquals(KeyboardMode.Statistics, model.uiState.value.keyboardMode)
        assertEquals(AngleUnit.Degrees, model.uiState.value.angleUnit)
        assertTrue(model.uiState.value.outcome is AppModel.Outcome.SolutionsValue)
        assertNotNull(model.uiState.value.graph)

        // Calculus action inserts integral cleanly.
        model.clearAll()
        model.press(KeyAction.Calculus(CalculusKind.Integral))
        model.press(KeyAction.Symbol("x"))
        model.press(KeyAction.Exponent("2"))
        advanceUntilIdle()
        assertEquals("int(x^(2),x)", model.editor.text)

        // Language & digits update settings storage.
        model.setLanguage(AppLanguage.Japanese)
        model.setDecimalDigits(20)
        assertEquals(AppLanguage.Japanese, storage.language)
        assertEquals(20, storage.decimalDigits)
    }

    @Test
    fun wordsOfAnAnswerAreOneSymbolSoThatTheyStayUpright() {
        fun letters(text: String) = text.map { MathNode.Symbol(it.toString()) }
        val old = SolutionsDisplay.joiningWords(letters("No solution"))
        assertEquals(listOf("No", " ", "solution"), old.map { (it as MathNode.Symbol).text })
        assertEquals(listOf(MathNode.Symbol("True")), SolutionsDisplay.joiningWords(letters("True")))
        assertEquals(letters("2ab"), SolutionsDisplay.joiningWords(letters("2ab")))
    }

    @Test
    fun graphModelPanZoomResetAndTracing() {
        val content = Calculator().plotContent("x^2-5x+6")
        val initial = GraphModel.create(content)
        assertTrue(initial.points.any { it.kind == dev.kosuke.mantissa.core.PlotPoint.Kind.Minimum })

        val panned = initial.panByFraction(0.25, 0.0)
        assertTrue(abs(panned.viewport.xMin - (initial.viewport.xMin + 0.25 * initial.viewport.width)) < 1e-9)

        val zoomed = initial.zoomAboutCenter(2.0)
        assertTrue(abs(zoomed.viewport.width - initial.viewport.width / 2.0) < 1e-9)

        val reset = zoomed.resetView()
        assertEquals(initial.viewport, reset.viewport)

        val traced = initial.tracing(2.5)
        assertNotNull(traced.tracedPoint)
        assertTrue(abs(traced.tracedPoint!!.second + 0.25) < 1e-9)
    }

    @Test
    fun editorStateJsonRoundTripsAcrossProcessDeathAndRejectsCorruptInput() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val model = AppModel(
            history = HistoryStore(file = null),
            storage = InMemorySettingsStorage(),
            scope = TestScope(dispatcher),
            computeDispatcher = dispatcher,
        )

        // Empty editor exports null.
        assertEquals(null, model.exportEditorStateJson())

        // Structured fraction + radical expression survives JSON export/restore verbatim.
        model.press(KeyAction.Fraction)
        model.press(KeyAction.Symbol("1"))
        model.press(KeyAction.Right)
        model.press(KeyAction.SquareRoot)
        model.press(KeyAction.Symbol("2"))
        advanceUntilIdle()
        val exported = model.exportEditorStateJson()
        assertNotNull(exported)

        val restored = AppModel(
            history = HistoryStore(file = null),
            storage = InMemorySettingsStorage(),
            scope = TestScope(dispatcher),
            computeDispatcher = dispatcher,
        )
        assertTrue(restored.restoreEditorStateJson(exported!!))
        advanceUntilIdle()
        assertEquals(model.editor.lines, restored.editor.lines)
        assertTrue(restored.uiState.value.outcome is AppModel.Outcome.AnswerValue)

        // Corrupt or blank JSON fails safely without mutating the editor.
        assertFalse(restored.restoreEditorStateJson(""))
        assertFalse(restored.restoreEditorStateJson("{not valid json"))
        assertEquals(model.editor.lines, restored.editor.lines)
    }

    /** A model whose clock the test sets, with [type] typing and letting the answer stand long enough. */
    private class Recorder(private val test: TestScope) {
        var time = 1_000_000L
        private val dispatcher = StandardTestDispatcher(test.testScheduler)
        val model = AppModel(
            history = HistoryStore(file = null),
            storage = InMemorySettingsStorage(),
            scope = TestScope(dispatcher),
            computeDispatcher = dispatcher,
            now = { time },
        )
        val texts: List<String> get() = model.history.entries.map { it.text }

        fun type(text: String) {
            text.forEach { model.press(KeyAction.Symbol(it.toString())) }
            test.testScheduler.advanceUntilIdle()
        }
    }

    @Test
    fun aFormulaTypedOnReplacesWhatWasRecordedHalfway() = runTest {
        val recorder = Recorder(this)
        recorder.type("8+7")
        recorder.type("5")
        assertEquals(listOf("8+75"), recorder.texts)
        recorder.type("+1")
        assertEquals(listOf("8+75+1"), recorder.texts)
        // Taking something away starts another problem.
        recorder.model.press(KeyAction.Backspace)
        recorder.type("2")
        assertEquals(listOf("8+75+2", "8+75+1"), recorder.texts)
    }

    @Test
    fun whatWasFinishedStaysInTheHistory() = runTest {
        val recorder = Recorder(this)
        recorder.type("8+7")
        recorder.time += 31_000
        recorder.type("5")
        assertEquals(listOf("8+75", "8+7"), recorder.texts)

        // A starred problem and a problem with a note are not replaced.
        recorder.model.history.toggleSaved(recorder.model.history.entries[0].id)
        recorder.type("1")
        assertEquals(listOf("8+751", "8+75", "8+7"), recorder.texts)
        recorder.model.history.setNote("keep", recorder.model.history.entries[0].id)
        recorder.type("2")
        assertEquals(4, recorder.texts.size)

        // Cleared and typed again is another problem.
        recorder.model.clearAll()
        recorder.type("1+1")
        recorder.model.clearAll()
        recorder.type("1+12")
        assertEquals(listOf("1+12", "1+1"), recorder.texts.take(2))
    }

    @Test
    fun aProblemClearedAtOnceIsKeptAndLookingAtItAgainRecordsNothing() = runTest {
        val recorder = Recorder(this)
        "6×7".forEach { recorder.model.press(KeyAction.Symbol(it.toString())) }
        testScheduler.advanceTimeBy(200)
        testScheduler.runCurrent()
        recorder.model.clearAll()
        assertEquals(listOf("6×7"), recorder.texts)

        recorder.type("1+1")
        val older = recorder.model.history.entries.last()
        recorder.model.open(older)
        testScheduler.advanceUntilIdle()
        recorder.model.press(KeyAction.Left)
        testScheduler.advanceUntilIdle()
        assertEquals(listOf("1+1", "6×7"), recorder.texts)
    }
}
