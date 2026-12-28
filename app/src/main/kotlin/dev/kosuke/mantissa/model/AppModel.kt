package dev.kosuke.mantissa.model

import dev.kosuke.mantissa.core.AngleUnit
import dev.kosuke.mantissa.core.Calculator
import dev.kosuke.mantissa.core.CalculatorError
import dev.kosuke.mantissa.core.CalculatorException
import dev.kosuke.mantissa.core.CalculatorSettings
import dev.kosuke.mantissa.core.CalculusKind
import dev.kosuke.mantissa.core.Computation
import dev.kosuke.mantissa.core.Evaluation
import dev.kosuke.mantissa.core.ExpressionForm
import dev.kosuke.mantissa.core.MAX_EDITOR_NESTING
import dev.kosuke.mantissa.core.MathCursor
import dev.kosuke.mantissa.core.MathEditor
import dev.kosuke.mantissa.core.MathError
import dev.kosuke.mantissa.core.MathNode
import dev.kosuke.mantissa.core.Matrix
import dev.kosuke.mantissa.core.MatrixChange
import dev.kosuke.mantissa.core.PlotContent
import dev.kosuke.mantissa.core.Typesetter
import dev.kosuke.mantissa.core.WorkedLine
import dev.kosuke.mantissa.core.changeMatrix
import dev.kosuke.mantissa.core.clipboardText
import dev.kosuke.mantissa.core.insertMatrix
import dev.kosuke.mantissa.core.isGaussianInteger
import dev.kosuke.mantissa.core.isInMatrix
import dev.kosuke.mantissa.core.isWrittenLargerThan
import dev.kosuke.mantissa.core.moveToNextCell
import dev.kosuke.mantissa.core.moveToPreviousCell
import dev.kosuke.mantissa.core.nestsDeeperThan
import dev.kosuke.mantissa.core.parserText
import dev.kosuke.mantissa.core.paste
import dev.kosuke.mantissa.core.plainText
import dev.kosuke.mantissa.core.plotContent
import dev.kosuke.mantissa.core.solve
import dev.kosuke.mantissa.core.text
import dev.kosuke.mantissa.core.unknowns
import dev.kosuke.mantissa.ui.graph.GraphModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Every action that a soft keyboard key or hardware key shortcut can dispatch to [AppModel].
 */
sealed class KeyAction {
    data class Symbol(val text: String) : KeyAction()
    data class Literal(val text: String) : KeyAction()
    data class Exponent(val digits: String) : KeyAction()
    data object Fraction : KeyAction()
    data object Power : KeyAction()
    data object SquareRoot : KeyAction()
    data object NthRoot : KeyAction()
    data object Group : KeyAction()
    data object Absolute : KeyAction()
    data object Logarithm : KeyAction()
    data class Function(val name: String) : KeyAction()
    data class Calculus(val kind: CalculusKind) : KeyAction()
    data class Matrix(val rows: Int, val columns: Int) : KeyAction()
    data class MatrixOp(val change: MatrixChange) : KeyAction()
    data object Left : KeyAction()
    data object Right : KeyAction()
    data object NewLine : KeyAction()
    data object Backspace : KeyAction()
    data object NextCell : KeyAction()
    data object PreviousCell : KeyAction()
}

/**
 * Immutable UI snapshot exposed by [AppModel] to Compose screens.
 */
data class CalculatorUiState(
    val lines: List<List<MathNode>> = listOf(emptyList()),
    val cursor: MathCursor = MathCursor(),
    val isEmpty: Boolean = true,
    val isInMatrix: Boolean = false,
    val outcome: AppModel.Outcome = AppModel.Outcome.Empty,
    val graph: GraphModel? = null,
    val angleUnit: AngleUnit = AngleUnit.Radians,
    val decimalDigits: Int = SettingsStorage.DEFAULT_DIGITS,
    val language: AppLanguage = AppLanguage.System,
    val keyboardMode: KeyboardMode = KeyboardMode.Standard,
    val historyEntries: List<HistoryEntry> = emptyList(),
    val historyLists: List<HistoryList> = emptyList(),
    val historyGrouping: HistoryGrouping = HistoryGrouping.Day,
    val isEvaluating: Boolean = false,
)

/**
 * State holder for the Mantissa calculator screen: runs evaluation off the main thread on
 * [computeDispatcher] with latest-input-wins cancellation and debounced history recording.
 */
class AppModel(
    val history: HistoryStore = HistoryStore(),
    private val storage: SettingsStorage = InMemorySettingsStorage(),
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    private val computeDispatcher: CoroutineDispatcher = deepStackDispatcher,
    private val incompleteDelayMs: Long = 700L,
    private val recordDelayMs: Long = 1200L,
    private val now: () -> Long = System::currentTimeMillis,
) {
    data class Answer(
        val exact: List<MathNode>,
        val decimal: List<MathNode>? = null,
        val hasNoRealValue: Boolean = false,
        val forms: List<Form> = emptyList(),
    ) {
        data class Form(
            val kind: Kind,
            val nodes: List<MathNode>,
        ) {
            enum class Kind {
                Expanded,
                Factored,
                Simplified,
                Combined,
            }
        }
    }

    enum class Failure {
        DivisionByZero,
        NoRealAnswer,
        SizesDoNotFit,
        NoInverse,
        TooLarge,
        NotSupportedYet,
        UndefinedHere,
        DoesNotExist,
        NeedsMoreData,
        NoMode,
        NoSpread,
        TooComplex,
    }

    sealed class Outcome {
        data object Empty : Outcome()
        data object Incomplete : Outcome()
        data class AnswerValue(val answer: Answer) : Outcome()
        data class SolutionsValue(val solutions: SolutionsDisplay) : Outcome()
        data class FailureValue(val failure: Failure) : Outcome()
    }

    data class Copyable(
        val exact: String,
        val decimal: String? = null,
        val canBeInput: Boolean = false,
    )

    /** The screen sets this, so history entries and copied answers use the language on screen. */
    @Volatile
    var outcomeWords: OutcomeWords = OutcomeWords()

    private val stateLock = Any()
    private var _editor: MathEditor = MathEditor()
    private var _solveFor: String? = null
    private var evalGeneration: Long = 0L
    private var evaluationJob: Job? = null
    private var recordingJob: Job? = null

    /** A problem and its answer, as the history keeps them. */
    private data class Recording(
        val lines: List<List<MathNode>>,
        val exact: List<MathNode>,
        val decimal: List<MathNode>?,
    )

    /** What waits to be written to the history, and what was written last. */
    private var pendingRecording: Recording? = null
    private var lastRecording: Recording? = null

    /** The text of a problem put back from the history: looking at it again does not record it again. */
    private var reopenedText: String? = null

    /** The entry the last recording made, which the next one replaces if the formula has only been typed on. */
    private var replaceable: String? = null
    private var lastEditMillis = 0L

    /** Keeps two writers of the history in order. Taken before [stateLock], never while holding it. */
    private val recordLock = Any()

    private val _uiState = MutableStateFlow(
        CalculatorUiState(
            lines = _editor.lines,
            cursor = _editor.cursor,
            isEmpty = _editor.isEmpty,
            isInMatrix = _editor.isInMatrix,
            angleUnit = storage.angleUnit,
            decimalDigits = storage.decimalDigits.coerceIn(SettingsStorage.MIN_DIGITS, SettingsStorage.MAX_DIGITS),
            language = storage.language,
            keyboardMode = storage.keyboardMode,
            historyEntries = history.entries,
            historyLists = history.lists,
            historyGrouping = storage.historyGrouping,
        ),
    )
    val uiState: StateFlow<CalculatorUiState> = _uiState.asStateFlow()

    val editor: MathEditor
        get() = synchronized(stateLock) { _editor.copy() }

    /** Working out what to copy reads the formula twice over, and the screen asks each time it is drawn. */
    private val clipboardTexts = object : LinkedHashMap<List<MathNode>, String>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<List<MathNode>, String>?): Boolean = size > 16
    }

    private fun clipboardText(nodes: List<MathNode>): String =
        synchronized(clipboardTexts) { clipboardTexts.getOrPut(nodes) { nodes.clipboardText } }

    val inputText: String
        get() = synchronized(stateLock) {
            _editor.lines.map(::clipboardText).filter { it.isNotEmpty() }.joinToString("\n")
        }

    val copyable: Copyable?
        get() = when (val current = _uiState.value.outcome) {
            is Outcome.AnswerValue -> {
                val nodes = current.answer.exact.ifEmpty {
                    current.answer.forms.firstOrNull()?.nodes ?: emptyList()
                }
                Copyable(
                    exact = if (nodes.isEmpty()) inputText else clipboardText(nodes),
                    decimal = current.answer.decimal?.plainText,
                    canBeInput = nodes.isNotEmpty(),
                )
            }
            is Outcome.SolutionsValue -> {
                val solutions = current.solutions
                Copyable(exact = solutions.copyText(outcomeWords))
            }
            else -> null
        }

    fun press(action: KeyAction) {
        press(listOf(action))
    }

    fun press(actions: List<KeyAction>) {
        if (actions.isEmpty()) return
        val changed = change {
            for (action in actions) {
                keepingNesting(rejected = Unit) { perform(action) }
            }
        }
        // Moving the cursor alone works nothing out again and records nothing.
        if (changed) refresh() else syncEditorSnapshot()
    }

    /** Runs [edit] and notes whether it changed anything but the cursor. */
    private fun change(edit: () -> Unit): Boolean = synchronized(stateLock) {
        val before = _editor.lines.map { it.toList() }
        edit()
        if (_editor.lines == before) return false
        reopenedText = null
        val time = now()
        if (time - lastEditMillis > TYPING_PAUSE_MILLIS) replaceable = null
        lastEditMillis = time
        true
    }

    fun moveCursor(target: MathCursor) {
        val moved = synchronized(stateLock) {
            _editor.moveCursor(target)
        }
        if (moved) {
            syncEditorSnapshot()
        }
    }

    fun clearAll() {
        flushRecording()
        change {
            _editor.clear()
            _solveFor = null
        }
        refresh()
    }

    fun solveFor(letter: String) {
        synchronized(stateLock) {
            _solveFor = letter
        }
        refresh()
    }

    fun open(entry: HistoryEntry) {
        flushRecording()
        synchronized(stateLock) {
            _editor = MathEditor(initialLines = entry.lines)
            _solveFor = null
            reopenedText = _editor.text
            replaceable = null
        }
        refresh()
    }

    fun paste(text: String): Boolean {
        var pasted = false
        change {
            pasted = keepingNesting(rejected = false) { _editor.paste(text) }
        }
        if (pasted) {
            refresh()
        }
        return pasted
    }

    /** Encodes current editor lines as JSON for instance-state restoration, or null if empty. */
    fun exportEditorStateJson(): String? = synchronized(stateLock) {
        if (_editor.isEmpty) null else encodeNodeLines(_editor.lines)
    }

    /**
     * Restores editor lines from a JSON snapshot previously returned by [exportEditorStateJson].
     * Returns false without modifying the editor when [json] is invalid or encodes only empty lines.
     */
    fun restoreEditorStateJson(json: String): Boolean {
        val decodedLines = decodeNodeLines(json) ?: return false
        if (decodedLines.all { it.isEmpty() }) return false
        synchronized(stateLock) {
            _editor = MathEditor(initialLines = decodedLines)
            _solveFor = null
            // The formula brought back was recorded when it was typed.
            reopenedText = _editor.text
        }
        refresh()
        return true
    }

    fun useAnswerAsInput() {
        val current = _uiState.value.outcome as? Outcome.AnswerValue ?: return
        val nodes = current.answer.exact.ifEmpty {
            current.answer.forms.firstOrNull()?.nodes ?: emptyList()
        }
        if (nodes.isEmpty()) return
        flushRecording()
        change {
            _editor = MathEditor(initialLines = listOf(nodes))
            _solveFor = null
        }
        synchronized(stateLock) { replaceable = null }
        refresh()
    }

    fun setAngleUnit(unit: AngleUnit) {
        storage.angleUnit = unit
        val changed = _uiState.value.angleUnit != unit
        _uiState.update { it.copy(angleUnit = unit) }
        if (changed) {
            refresh()
        }
    }

    fun toggleAngleUnit() {
        val next = if (_uiState.value.angleUnit == AngleUnit.Radians) {
            AngleUnit.Degrees
        } else {
            AngleUnit.Radians
        }
        setAngleUnit(next)
    }

    fun setDecimalDigits(digits: Int) {
        val clamped = digits.coerceIn(SettingsStorage.MIN_DIGITS, SettingsStorage.MAX_DIGITS)
        storage.decimalDigits = clamped
        val changed = _uiState.value.decimalDigits != clamped
        _uiState.update { it.copy(decimalDigits = clamped) }
        if (changed) {
            refresh()
        }
    }

    fun setKeyboardMode(mode: KeyboardMode) {
        storage.keyboardMode = mode
        _uiState.update { it.copy(keyboardMode = mode) }
    }

    fun setLanguage(language: AppLanguage) {
        storage.language = language
        _uiState.update { it.copy(language = language) }
    }

    fun toggleHistorySaved(id: String) {
        history.toggleSaved(id)
        syncHistorySnapshot()
    }

    fun deleteHistory(ids: Collection<String>) {
        history.delete(ids)
        syncHistorySnapshot()
    }

    fun clearHistory(keepingSaved: Boolean = true) {
        history.clear(keepingSaved)
        syncHistorySnapshot()
    }

    fun setHistoryGrouping(grouping: HistoryGrouping) {
        storage.historyGrouping = grouping
        _uiState.update { it.copy(historyGrouping = grouping) }
    }

    fun setHistoryNote(note: String?, id: String) {
        history.setNote(note, id)
        syncHistorySnapshot()
    }

    fun assignHistoryToList(id: String, listId: String?) {
        history.assign(id, listId)
        syncHistorySnapshot()
    }

    fun createHistoryList(name: String): HistoryList? {
        val created = history.createList(name)
        syncHistorySnapshot()
        return created
    }

    fun renameHistoryList(id: String, name: String): Boolean {
        val renamed = history.renameList(id, name)
        if (renamed) {
            syncHistorySnapshot()
        }
        return renamed
    }

    fun deleteHistoryList(id: String) {
        history.deleteList(id)
        syncHistorySnapshot()
    }

    fun exportHistoryBackup(): ByteArray = history.exportBackup()

    fun importHistoryBackup(data: ByteArray): HistoryImportResult {
        val result = history.importBackup(data)
        syncHistorySnapshot()
        return result
    }

    private fun syncHistorySnapshot() {
        // Read inside the update: it runs again if another thread changed the state in the meantime.
        _uiState.update {
            it.copy(
                historyEntries = history.entries,
                historyLists = history.lists,
            )
        }
    }

    fun updateGraph(transform: (GraphModel) -> GraphModel) {
        _uiState.update { state ->
            val current = state.graph ?: return@update state
            state.copy(graph = transform(current))
        }
    }

    fun applyLaunchExtras(
        input: String? = null,
        keyboardMode: String? = null,
        angleUnit: String? = null,
    ) {
        var shouldRefresh = false
        keyboardMode?.trim()?.let { rawMode ->
            val parsedMode = KeyboardMode.entries.firstOrNull {
                it.storageKey.equals(rawMode, ignoreCase = true)
            }
            if (parsedMode != null) {
                storage.keyboardMode = parsedMode
                _uiState.update { it.copy(keyboardMode = parsedMode) }
            }
        }
        angleUnit?.trim()?.let { rawUnit ->
            val parsedUnit = when {
                rawUnit.equals("degrees", ignoreCase = true) || rawUnit.equals("deg", ignoreCase = true) ->
                    AngleUnit.Degrees
                rawUnit.equals("radians", ignoreCase = true) || rawUnit.equals("rad", ignoreCase = true) ->
                    AngleUnit.Radians
                else -> null
            }
            if (parsedUnit != null) {
                storage.angleUnit = parsedUnit
                if (_uiState.value.angleUnit != parsedUnit) {
                    shouldRefresh = true
                }
                _uiState.update { it.copy(angleUnit = parsedUnit) }
            }
        }
        if (input != null) {
            val normalized = input.replace("\\n", "\n")
            synchronized(stateLock) {
                val fresh = MathEditor()
                if (normalized.isNotEmpty() && !fresh.paste(normalized)) {
                    for (ch in normalized) {
                        when (ch) {
                            '\n' -> fresh.newLine()
                            '-' -> fresh.insert("−")
                            '*' -> fresh.insert("×")
                            else -> fresh.insert(ch.toString())
                        }
                    }
                }
                _editor = if (fresh.isTooDeep()) MathEditor() else fresh
                _solveFor = null
            }
            shouldRefresh = true
        }
        if (shouldRefresh) {
            refresh()
        }
    }

    private fun MathEditor.isTooDeep(): Boolean = lines.any { it.nestsDeeperThan(MAX_EDITOR_NESTING) }

    /** Runs [change], undoing it when it nests structures past what the app can evaluate and draw. */
    private inline fun <T> keepingNesting(rejected: T, change: () -> T): T {
        val before = _editor.copy()
        val result = change()
        if (!_editor.isTooDeep()) return result
        _editor = before
        return rejected
    }

    private fun perform(action: KeyAction) {
        when (action) {
            is KeyAction.Symbol -> _editor.insert(action.text)
            is KeyAction.Literal -> _editor.insertLiteral(action.text)
            is KeyAction.Exponent -> {
                _editor.insertPower()
                for (ch in action.digits) {
                    _editor.insert(ch.toString())
                }
                _editor.moveRight()
            }
            KeyAction.Fraction -> _editor.insertFraction()
            KeyAction.Power -> _editor.insertPower()
            KeyAction.SquareRoot -> _editor.insertRadical()
            KeyAction.NthRoot -> _editor.insertRadical(withIndex = true)
            KeyAction.Group -> _editor.insertGroup()
            KeyAction.Absolute -> _editor.insertAbsolute()
            KeyAction.Logarithm -> _editor.insertLogarithm()
            is KeyAction.Function -> _editor.insertFunction(action.name)
            is KeyAction.Calculus -> _editor.insertCalculus(action.kind)
            is KeyAction.Matrix -> _editor.insertMatrix(rows = action.rows, columns = action.columns)
            is KeyAction.MatrixOp -> _editor.changeMatrix(action.change)
            KeyAction.Left -> _editor.moveLeft()
            KeyAction.Right -> _editor.moveRight()
            KeyAction.NewLine -> _editor.newLine()
            KeyAction.Backspace -> _editor.backspace()
            KeyAction.NextCell -> _editor.moveToNextCell()
            KeyAction.PreviousCell -> _editor.moveToPreviousCell()
        }
    }

    private fun syncEditorSnapshot() {
        val (linesSnap, cursorSnap, emptySnap, matrixSnap) = synchronized(stateLock) {
            EditorSnapshot(
                lines = _editor.lines.map { it.toList() },
                cursor = _editor.cursor.copy(path = _editor.cursor.path.toList()),
                isEmpty = _editor.isEmpty,
                isInMatrix = _editor.isInMatrix,
            )
        }
        _uiState.update {
            it.copy(
                lines = linesSnap,
                cursor = cursorSnap,
                isEmpty = emptySnap,
                isInMatrix = matrixSnap,
            )
        }
    }

    private fun refresh() {
        val snapshot: RefreshSnapshot
        synchronized(stateLock) {
            evaluationJob?.cancel()
            recordingJob?.cancel()
            evaluationJob = null
            recordingJob = null
            pendingRecording = null
            evalGeneration += 1L
            val currentState = _uiState.value
            snapshot = RefreshSnapshot(
                generation = evalGeneration,
                text = _editor.text,
                lines = _editor.lines.map { it.toList() },
                cursor = _editor.cursor.copy(path = _editor.cursor.path.toList()),
                isEmpty = _editor.isEmpty,
                isInMatrix = _editor.isInMatrix,
                solveFor = _solveFor,
                angleUnit = currentState.angleUnit,
                decimalDigits = currentState.decimalDigits,
                aspectSize = currentState.graph?.aspectSize,
                previousGraph = currentState.graph,
            )

            if (snapshot.text.isEmpty()) {
                lastRecording = null
                replaceable = null
                _uiState.update {
                    it.copy(
                        lines = snapshot.lines,
                        cursor = snapshot.cursor,
                        isEmpty = snapshot.isEmpty,
                        isInMatrix = snapshot.isInMatrix,
                        outcome = Outcome.Empty,
                        graph = null,
                        isEvaluating = false,
                    )
                }
                return
            }

            _uiState.update {
                it.copy(
                    lines = snapshot.lines,
                    cursor = snapshot.cursor,
                    isEmpty = snapshot.isEmpty,
                    isInMatrix = snapshot.isInMatrix,
                    isEvaluating = true,
                )
            }

            evaluationJob = scope.launch {
                val evaluated = withContext(computeDispatcher) {
                    val calculator = Calculator(CalculatorSettings(angleUnit = snapshot.angleUnit))
                    val outcome = try {
                        computeOutcome(
                            text = snapshot.text,
                            calculator = calculator,
                            digits = snapshot.decimalDigits,
                            solveFor = snapshot.solveFor,
                        )
                    } catch (_: OutOfMemoryError) {
                        // A last resort: what the work needed is free again once it has been given up.
                        Outcome.FailureValue(Failure.TooLarge)
                    }
                    val plotContent = try {
                        calculator.plotContent(snapshot.text)
                    } catch (_: StackOverflowError) {
                        PlotContent()
                    }
                    val prebuiltGraph = if (plotContent.isEmpty ||
                        snapshot.previousGraph?.content?.drawsSameAs(plotContent) == true
                    ) {
                        null
                    } else {
                        GraphModel.create(plotContent, aspectSize = snapshot.aspectSize)
                    }
                    EvalResult(outcome = outcome, plotContent = plotContent, prebuiltGraph = prebuiltGraph)
                }

                if (!isActive || !isCurrentGeneration(snapshot.generation)) return@launch

                var answer = evaluated.outcome
                if (!evaluated.plotContent.isEmpty && answer == Outcome.FailureValue(Failure.NotSupportedYet)) {
                    answer = Outcome.Empty
                }

                var updatedGraph: GraphModel? = null
                if (answer == Outcome.Incomplete) {
                    _uiState.update { state ->
                        updatedGraph = resolveNextGraph(state.graph, evaluated.plotContent, evaluated.prebuiltGraph)
                        state.copy(
                            outcome = Outcome.Empty,
                            graph = updatedGraph,
                            isEvaluating = false,
                        )
                    }
                    delay(incompleteDelayMs)
                    if (!isActive || !isCurrentGeneration(snapshot.generation)) return@launch
                    _uiState.update { it.copy(outcome = Outcome.Incomplete) }
                    return@launch
                }

                _uiState.update { state ->
                    updatedGraph = resolveNextGraph(state.graph, evaluated.plotContent, evaluated.prebuiltGraph)
                    state.copy(
                        outcome = answer,
                        graph = updatedGraph,
                        isEvaluating = false,
                    )
                }
                scheduleRecording(
                    generation = snapshot.generation,
                    lines = snapshot.lines,
                    outcome = answer,
                    hasGraph = updatedGraph != null,
                )
            }
        }
    }

    private fun resolveNextGraph(
        current: GraphModel?,
        content: PlotContent,
        prebuilt: GraphModel?,
    ): GraphModel? = when {
        content.isEmpty -> null
        current != null && current.content.drawsSameAs(content) -> current
        prebuilt != null -> {
            val currentAspect = current?.aspectSize
            when {
                currentAspect == null -> prebuilt
                prebuilt.aspectSize == null -> prebuilt.resized(currentAspect.first, currentAspect.second)
                prebuilt.aspectSize != currentAspect -> GraphModel.create(content, aspectSize = currentAspect)
                else -> prebuilt
            }
        }
        else -> GraphModel.create(content, aspectSize = current?.aspectSize)
    }

    private fun isCurrentGeneration(generation: Long): Boolean =
        synchronized(stateLock) { evalGeneration == generation }

    private fun scheduleRecording(
        generation: Long,
        lines: List<List<MathNode>>,
        outcome: Outcome,
        hasGraph: Boolean,
    ) {
        val records = when (outcome) {
            is Outcome.AnswerValue, is Outcome.SolutionsValue -> true
            Outcome.Empty -> hasGraph
            Outcome.Incomplete, is Outcome.FailureValue -> false
        }
        if (!records) return

        val exact = when (outcome) {
            is Outcome.AnswerValue -> outcome.answer.exact.ifEmpty {
                outcome.answer.forms.firstOrNull()?.nodes ?: emptyList()
            }
            is Outcome.SolutionsValue -> outcome.solutions.summary(outcomeWords)
            else -> emptyList()
        }
        val decimal = (outcome as? Outcome.AnswerValue)?.answer?.decimal
        val waiting = Recording(lines = lines, exact = exact, decimal = decimal)

        synchronized(stateLock) {
            if (evalGeneration != generation) return
            recordingJob?.cancel()
            if (waiting == lastRecording || _editor.text == reopenedText) return
            pendingRecording = waiting
            recordingJob = scope.launch {
                delay(recordDelayMs)
                // Recording parses the line and rewrites the whole file, so it stays off the main thread.
                withContext(NonCancellable + computeDispatcher) { flushRecording() }
            }
        }
    }

    /**
     * Writes what is waiting to go into the history: after a moment's rest, before what is on the screen is
     * replaced, when the history is opened and when the app is left. Without the last three, a problem cleared
     * or left within the moment would never be kept.
     */
    fun flushRecording() {
        synchronized(recordLock) {
            val waiting: Recording
            val replacing: String?
            synchronized(stateLock) {
                waiting = pendingRecording ?: return
                pendingRecording = null
                lastRecording = waiting
                replacing = replaceable
            }
            val added = history.record(
                lines = waiting.lines,
                exact = waiting.exact,
                decimal = waiting.decimal,
                replacing = replacing,
            )
            synchronized(stateLock) { replaceable = added }
        }
        syncHistorySnapshot()
    }

    private data class EditorSnapshot(
        val lines: List<List<MathNode>>,
        val cursor: MathCursor,
        val isEmpty: Boolean,
        val isInMatrix: Boolean,
    )

    private data class RefreshSnapshot(
        val generation: Long,
        val text: String,
        val lines: List<List<MathNode>>,
        val cursor: MathCursor,
        val isEmpty: Boolean,
        val isInMatrix: Boolean,
        val solveFor: String?,
        val angleUnit: AngleUnit,
        val decimalDigits: Int,
        val aspectSize: Pair<Double, Double>?,
        val previousGraph: GraphModel?,
    )

    private data class EvalResult(
        val outcome: Outcome,
        val plotContent: PlotContent,
        val prebuiltGraph: GraphModel?,
    )

    companion object {
        /** After this long without a change, what was on the screen counts as finished and stays in the history. */
        private const val TYPING_PAUSE_MILLIS = 30_000L

        fun computeOutcome(
            text: String,
            calculator: Calculator,
            digits: Int,
            solveFor: String? = null,
        ): Outcome = try {
            Typesetter.writingFor(calculator.settings.angleUnit) {
                outcomeOf(text, calculator, digits.coerceAtLeast(1), solveFor)
            }
        } catch (_: StackOverflowError) {
            // Longer than even the deep-stack threads can walk. The walks change no shared state.
            Outcome.FailureValue(Failure.TooComplex)
        }

        private fun outcomeOf(
            text: String,
            calculator: Calculator,
            precision: Int,
            solveFor: String?,
        ): Outcome {
            return try {
                val evaluation: Evaluation = when (val computed = calculator.compute(text)) {
                    is Computation.MatrixValue -> return answerForMatrix(computed.matrix, text, precision)
                    is Computation.Lines -> return worksheetAnswer(computed.lines, precision)
                    is Computation.ReportValue -> return Outcome.SolutionsValue(
                        SolutionsDisplay.fromReport(computed.report, precision),
                    )
                    is Computation.Number -> computed.evaluation
                }

                // Past this the exact form is left out, and only the decimal is shown.
                val tooLarge = evaluation.exact.isWrittenLargerThan(SHOWN_LIMIT)
                var exact = if (tooLarge) emptyList() else Typesetter.nodes(evaluation.exact)
                // An answer that says what was typed (a lone number, `x²`) adds nothing, unless it has other forms to show.
                // In degrees that includes an argument typed in radians (`sin(πx/2)`), which would otherwise come back as
                // `sin(90x)`.
                val saysWhatWasTyped = !tooLarge && (
                    exact.parserText == text ||
                        Typesetter.writingFor(AngleUnit.Radians) { Typesetter.nodes(evaluation.exact).parserText == text }
                    )
                if (evaluation.isAntiderivative) {
                    exact = exact + listOf(MathNode.Symbol("+"), MathNode.Symbol("C"))
                }

                var decimal: List<MathNode>? = null
                val rational = evaluation.exact.rational
                val isLongInteger = rational != null &&
                    rational.isInteger &&
                    rational.numerator.magnitude.toString().length > precision
                val realApprox = evaluation.approximation
                val complexApprox = evaluation.complexApproximation
                if (realApprox != null && (rational?.isInteger != true || isLongInteger)) {
                    decimal = Typesetter.nodes(realApprox, precision)
                } else if (complexApprox != null && !evaluation.exact.isGaussianInteger) {
                    decimal = Typesetter.nodes(complexApprox, precision)
                }

                val forms = evaluation.otherForms.filter { form ->
                    !tooLarge && !form.isTooLargeToShow()
                }.map { form ->
                    when (form) {
                        is ExpressionForm.Expanded -> Answer.Form(
                            kind = Answer.Form.Kind.Expanded,
                            nodes = Typesetter.nodes(form.expr),
                        )
                        is ExpressionForm.Combined -> Answer.Form(
                            kind = Answer.Form.Kind.Combined,
                            nodes = Typesetter.nodes(form.expr),
                        )
                        is ExpressionForm.Factored -> {
                            val factorization = form.factorization
                            val kind = when {
                                factorization.cancelled -> Answer.Form.Kind.Simplified
                                factorization.combinesFractions -> Answer.Form.Kind.Combined
                                else -> Answer.Form.Kind.Factored
                            }
                            Answer.Form(kind = kind, nodes = Typesetter.nodes(factorization))
                        }
                    }
                }

                if (decimal != null && rational != null && !rational.isInteger) {
                    val fractionLength = rational.numerator.magnitude.toString().length +
                        rational.denominator.toString().length
                    if (fractionLength > 60) {
                        exact = emptyList()
                    }
                }

                if (tooLarge && decimal == null) {
                    return Outcome.FailureValue(Failure.TooLarge)
                }
                if (saysWhatWasTyped && forms.isEmpty() && decimal == null) {
                    return Outcome.Empty
                }
                Outcome.AnswerValue(
                    Answer(
                        exact = if (saysWhatWasTyped) emptyList() else exact,
                        decimal = decimal,
                        hasNoRealValue = evaluation.approximationError != null,
                        forms = forms,
                    ),
                )
            } catch (e: CalculatorException) {
                when (val error = e.error) {
                    is CalculatorError.Parse -> Outcome.Incomplete
                    is CalculatorError.Unsupported -> solution(text, calculator, precision, solveFor)
                    is CalculatorError.Math -> Outcome.FailureValue(failure(error.error))
                }
            }
        }

        private fun ExpressionForm.isTooLargeToShow(): Boolean = when (this) {
            is ExpressionForm.Expanded -> expr.isWrittenLargerThan(SHOWN_LIMIT)
            is ExpressionForm.Combined -> expr.isWrittenLargerThan(SHOWN_LIMIT)
            is ExpressionForm.Factored -> false
        }

        private fun worksheetAnswer(lines: List<WorkedLine>, digits: Int): Outcome {
            if (lines.any { !it.isGiven && SolutionsDisplay.isTooLargeToShow(it.quantity) }) {
                return Outcome.FailureValue(Failure.TooLarge)
            }
            val display = SolutionsDisplay.fromWorksheet(lines, digits)
            return if (display.lines.isEmpty()) Outcome.Empty else Outcome.SolutionsValue(display)
        }

        private fun answerForMatrix(matrix: Matrix, text: String, digits: Int): Outcome {
            val tooLarge = matrix.isWrittenLargerThan(SHOWN_LIMIT)
            val exact = if (tooLarge) emptyList() else Typesetter.nodes(matrix)
            val values = matrix.approximations(digits)
            if (tooLarge && values == null) return Outcome.FailureValue(Failure.TooLarge)
            val decimal = if (values != null && (tooLarge || matrix.entries.any { it.rational?.isInteger != true })) {
                Typesetter.nodes(matrix, values, digits)
            } else {
                null
            }
            val saysWhatWasTyped = !tooLarge && exact.parserText == text
            if (saysWhatWasTyped && decimal == null) return Outcome.Empty
            return Outcome.AnswerValue(
                Answer(
                    exact = if (saysWhatWasTyped) emptyList() else exact,
                    decimal = decimal,
                    hasNoRealValue = false,
                ),
            )
        }

        private fun failure(error: MathError): Failure = when (error) {
            MathError.DivisionByZero -> Failure.DivisionByZero
            MathError.Domain, MathError.NotNumeric -> Failure.NoRealAnswer
            MathError.NoValue -> Failure.UndefinedHere
            MathError.Overflow -> Failure.TooLarge
            MathError.DimensionMismatch -> Failure.SizesDoNotFit
            MathError.Singular -> Failure.NoInverse
            MathError.Unsupported -> Failure.NotSupportedYet
            MathError.Undefined -> Failure.DoesNotExist
            MathError.InsufficientData -> Failure.NeedsMoreData
            MathError.NoMode -> Failure.NoMode
            MathError.DegenerateData -> Failure.NoSpread
        }

        private fun solution(
            text: String,
            calculator: Calculator,
            digits: Int,
            solveFor: String?,
        ): Outcome = try {
            val solved = calculator.solve(text, variable = solveFor)
            if (SolutionsDisplay.isTooLargeToShow(solved)) return Outcome.FailureValue(Failure.TooLarge)
            var display = SolutionsDisplay.fromSolved(solved, digits)
            val letters = calculator.unknowns(text)
            if (letters.size >= 2) {
                val chosen = solveFor?.takeIf { it in letters } ?: letters[0]
                display = display.copy(choices = letters, chosen = chosen)
            }
            Outcome.SolutionsValue(display)
        } catch (e: CalculatorException) {
            when (val error = e.error) {
                is CalculatorError.Parse -> Outcome.Incomplete
                is CalculatorError.Unsupported -> Outcome.FailureValue(Failure.NotSupportedYet)
                is CalculatorError.Math -> Outcome.FailureValue(failure(error.error))
            }
        }
    }
}
