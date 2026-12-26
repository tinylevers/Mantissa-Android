package dev.kosuke.mantissa.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.kosuke.mantissa.R
import dev.kosuke.mantissa.accessibility.GraphAccessibility
import dev.kosuke.mantissa.accessibility.SpokenMath
import dev.kosuke.mantissa.core.AngleUnit
import dev.kosuke.mantissa.core.MathCursor
import dev.kosuke.mantissa.core.MathNode
import dev.kosuke.mantissa.core.plainText
import dev.kosuke.mantissa.model.AppLanguage
import dev.kosuke.mantissa.model.AppModel
import dev.kosuke.mantissa.model.CalculatorUiState
import dev.kosuke.mantissa.model.KeyAction
import dev.kosuke.mantissa.model.KeyboardMode
import dev.kosuke.mantissa.model.OutcomeWords
import dev.kosuke.mantissa.model.ReportCaption
import dev.kosuke.mantissa.model.SolutionsDisplay
import dev.kosuke.mantissa.ui.WindowClass
import dev.kosuke.mantissa.ui.WindowMetrics
import dev.kosuke.mantissa.ui.graph.GraphModel
import dev.kosuke.mantissa.ui.graph.GraphView
import dev.kosuke.mantissa.ui.keyboard.KeyboardView
import dev.kosuke.mantissa.ui.math.MathView
import dev.kosuke.mantissa.ui.theme.LocalMantissaPalette
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The solution words in the language on screen. */
@Composable
private fun outcomeWords(): OutcomeWords = OutcomeWords(
    noSolution = stringResource(R.string.outcome_no_solution),
    everyNumber = stringResource(R.string.outcome_every_number),
    trueText = stringResource(R.string.outcome_true),
    falseText = stringResource(R.string.outcome_false),
    captions = mapOf(
        ReportCaption.Count to stringResource(R.string.report_count),
        ReportCaption.Mean to stringResource(R.string.report_mean),
        ReportCaption.Total to stringResource(R.string.report_total),
        ReportCaption.SumOfSquares to stringResource(R.string.report_sum_of_squares),
        ReportCaption.SampleDeviation to stringResource(R.string.report_sample_deviation),
        ReportCaption.PopulationDeviation to stringResource(R.string.report_population_deviation),
        ReportCaption.Minimum to stringResource(R.string.report_minimum),
        ReportCaption.FirstQuartile to stringResource(R.string.report_first_quartile),
        ReportCaption.Median to stringResource(R.string.report_median),
        ReportCaption.ThirdQuartile to stringResource(R.string.report_third_quartile),
        ReportCaption.Maximum to stringResource(R.string.report_maximum),
        ReportCaption.Mode to stringResource(R.string.report_mode),
        ReportCaption.Line to stringResource(R.string.report_line),
        ReportCaption.Curve to stringResource(R.string.report_curve),
        ReportCaption.Slope to stringResource(R.string.report_slope),
        ReportCaption.Intercept to stringResource(R.string.report_intercept),
        ReportCaption.Correlation to stringResource(R.string.report_correlation),
        ReportCaption.Determination to stringResource(R.string.report_determination),
    ),
)

/**
 * Primary calculator screen with top bar (`RAD`/`DEG`, always-visible keyboard mode chip menu,
 * History & Settings icons >= 48dp), live typeset input `MathView`, soft Answer/Solutions/Report card,
 * inline & fullscreen `GraphView`, responsive tablet/wide layouts, and hardware keyboard handling.
 */
@Composable
fun CalculatorScreen(
    model: AppModel,
    onCopyText: (String) -> Unit,
    onReadClipboard: () -> String?,
    onLanguageSelected: (AppLanguage) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalMantissaPalette.current
    val density = LocalDensity.current
    val resources = LocalResources.current
    val locale = LocalConfiguration.current.locales.get(0) ?: Locale.getDefault()
    val uiState by model.uiState.collectAsState()

    val words = outcomeWords()
    SideEffect { model.outcomeWords = words }

    var showsHistory by rememberSaveable { mutableStateOf(false) }
    var showsSettings by rememberSaveable { mutableStateOf(false) }
    var showsFullGraph by rememberSaveable { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    LaunchedEffect(showsHistory, showsSettings, showsFullGraph) {
        if (!showsHistory && !showsSettings && !showsFullGraph) {
            focusRequester.requestFocus()
        }
    }

    LaunchedEffect(uiState.graph == null) {
        if (uiState.graph == null) {
            showsFullGraph = false
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(palette.background)
            .statusBarsPadding()
            .displayCutoutPadding(),
    ) {
        val fullWindow = WindowMetrics(
            widthDp = maxWidth.value,
            heightDp = maxHeight.value,
            fontScale = density.fontScale,
        )
        val showsHistoryColumn = fullWindow.showsHistoryColumn
        val historyColumnWidth = 300.dp
        val window = if (showsHistoryColumn) {
            WindowMetrics(
                widthDp = (fullWindow.widthDp - 301f).coerceAtLeast(0f),
                heightDp = fullWindow.heightDp,
                fontScale = fullWindow.fontScale,
            )
        } else {
            fullWindow
        }

        LaunchedEffect(showsHistoryColumn) {
            if (showsHistoryColumn) {
                showsHistory = false
            }
        }

        Row(modifier = Modifier.fillMaxSize()) {
            if (showsHistoryColumn) {
                Box(
                    modifier = Modifier
                        .width(historyColumnWidth)
                        .fillMaxHeight()
                        .windowInsetsPadding(
                            WindowInsets.navigationBars.only(
                                WindowInsetsSides.Bottom + WindowInsetsSides.Start,
                            ),
                        ),
                ) {
                    HistoryView(
                        entries = uiState.historyEntries,
                        onSelect = { entry ->
                            model.open(entry)
                            focusRequester.requestFocus()
                        },
                        onToggleSaved = model::toggleHistorySaved,
                        onDelete = { id -> model.deleteHistory(listOf(id)) },
                        onClearUnsaved = { model.clearHistory(keepingSaved = true) },
                        onClearAll = { model.clearHistory(keepingSaved = false) },
                        onClose = null,
                        lists = uiState.historyLists,
                        grouping = uiState.historyGrouping,
                        onGroupingChange = model::setHistoryGrouping,
                        onFilterEntries = model.history::entries,
                        onSetNote = model::setHistoryNote,
                        onAssignToList = model::assignHistoryToList,
                        onCreateList = model::createHistoryList,
                        onRenameList = model::renameHistoryList,
                        onDeleteList = model::deleteHistoryList,
                        onExportBackup = model::exportHistoryBackup,
                        onImportBackup = model::importHistoryBackup,
                    )
                }
                VerticalDivider(color = palette.divider)
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .focusRequester(focusRequester)
                    .focusable()
                    .onPreviewKeyEvent { event ->
                        if (showsHistory || showsSettings) {
                            return@onPreviewKeyEvent false
                        }
                        handleHardwareKeyEvent(
                            event = event,
                            isInMatrix = uiState.isInMatrix,
                            showsFullGraph = showsFullGraph,
                            onCloseFullGraph = { showsFullGraph = false },
                            onCopy = {
                                val copyText = model.copyable?.exact ?: model.inputText.takeIf { it.isNotEmpty() }
                                if (!copyText.isNullOrEmpty()) {
                                    onCopyText(copyText)
                                    true
                                } else {
                                    false
                                }
                            },
                            onPaste = {
                                val pastedText = onReadClipboard()
                                if (!pastedText.isNullOrEmpty()) {
                                    model.paste(pastedText)
                                    true
                                } else {
                                    false
                                }
                            },
                            onAction = model::press,
                        )
                    },
            ) {
                val renderTopBar: @Composable () -> Unit = {
                    TopBar(
                        angleUnit = uiState.angleUnit,
                        keyboardMode = uiState.keyboardMode,
                        showsHistoryButton = !showsHistoryColumn,
                        onToggleAngleUnit = model::toggleAngleUnit,
                        onSelectKeyboardMode = model::setKeyboardMode,
                        onOpenHistory = { showsHistory = true },
                        onOpenSettings = { showsSettings = true },
                    )
                }

                val renderWorkspace: @Composable (Modifier) -> Unit = { workspaceModifier ->
                    WorkspaceArea(
                        uiState = uiState,
                        window = window,
                        locale = locale,
                        copyable = model.copyable,
                        inputText = model.inputText,
                        onMoveCursor = { target ->
                            focusRequester.requestFocus()
                            model.moveCursor(target)
                        },
                        onClearAll = {
                            focusRequester.requestFocus()
                            model.clearAll()
                        },
                        onPaste = {
                            focusRequester.requestFocus()
                            onReadClipboard()?.let { text ->
                                if (text.isNotEmpty()) {
                                    model.paste(text)
                                }
                            }
                        },
                        onCopyText = onCopyText,
                        onUseAnswerAsInput = model::useAnswerAsInput,
                        onTogglePreferDecimal = model::togglePreferDecimal,
                        onSolveFor = model::solveFor,
                        onUpdateGraph = { updated -> model.updateGraph { updated } },
                        onExpandGraph = { showsFullGraph = true },
                        modifier = workspaceModifier,
                    )
                }

                val renderKeyboard: @Composable (Boolean, Dp, WindowInsetsSides) -> Unit =
                    { isWide, rowHeight, navSides ->
                        KeyboardView(
                            mode = uiState.keyboardMode,
                            isWide = isWide,
                            keyRowHeight = rowHeight,
                            navigationInsetsSides = navSides,
                            onAction = { action ->
                                focusRequester.requestFocus()
                                model.press(action)
                            },
                            onActions = { actions ->
                                focusRequester.requestFocus()
                                model.press(actions)
                            },
                            onClearAll = {
                                focusRequester.requestFocus()
                                model.clearAll()
                            },
                        )
                    }

                if (window.isShortLandscape && !showsHistoryColumn) {
                    val navBottomDp = with(density) {
                        WindowInsets.navigationBars.getBottom(density).toDp().value
                    }
                    val landscapeRowHeight = WindowMetrics(
                        widthDp = window.widthDp,
                        heightDp = (window.heightDp - navBottomDp).coerceAtLeast(0f),
                        fontScale = window.fontScale,
                    ).landscapeKeyRowHeight

                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxSize(),
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(0.46f)
                                .fillMaxHeight()
                                .windowInsetsPadding(
                                    WindowInsets.navigationBars.only(
                                        WindowInsetsSides.Bottom + WindowInsetsSides.Start,
                                    ),
                                ),
                        ) {
                            renderTopBar()
                            renderWorkspace(
                                Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                            )
                        }
                        VerticalDivider(color = palette.divider)
                        Box(
                            modifier = Modifier
                                .weight(0.54f)
                                .fillMaxHeight(),
                            contentAlignment = Alignment.BottomCenter,
                        ) {
                            renderKeyboard(
                                false,
                                landscapeRowHeight,
                                WindowInsetsSides.Bottom + WindowInsetsSides.End,
                            )
                        }
                    }
                } else {
                    val stackedNavSides = if (showsHistoryColumn) {
                        WindowInsetsSides.Bottom + WindowInsetsSides.End
                    } else {
                        WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom
                    }
                    renderTopBar()
                    renderWorkspace(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    )
                    renderKeyboard(
                        window.kind != WindowClass.Compact,
                        window.keyRowHeight,
                        stackedNavSides,
                    )
                }
            }
        }

        if (showsFullGraph && uiState.graph != null) {
            val graph = uiState.graph!!
            Dialog(
                onDismissRequest = { showsFullGraph = false },
                properties = DialogProperties(usePlatformDefaultWidth = false),
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(palette.background)
                        .safeDrawingPadding(),
                    color = palette.background,
                ) {
                    GraphView(
                        model = graph,
                        onModelChange = { updated -> model.updateGraph { updated } },
                        isFullscreen = true,
                        spokenSummary = GraphAccessibility.spokenSummary(graph, resources),
                        onCloseFullscreen = { showsFullGraph = false },
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(12.dp),
                    )
                }
            }
        }

        if (showsHistory && !showsHistoryColumn) {
            ModalOverlayDialog(
                isCompact = fullWindow.kind == WindowClass.Compact,
                isLargeText = fullWindow.isLargeText,
                onDismiss = { showsHistory = false },
            ) {
                HistoryView(
                    entries = uiState.historyEntries,
                    onSelect = { entry ->
                        model.open(entry)
                        showsHistory = false
                    },
                    onToggleSaved = model::toggleHistorySaved,
                    onDelete = { id -> model.deleteHistory(listOf(id)) },
                    onClearUnsaved = { model.clearHistory(keepingSaved = true) },
                    onClearAll = { model.clearHistory(keepingSaved = false) },
                    onClose = { showsHistory = false },
                    lists = uiState.historyLists,
                    grouping = uiState.historyGrouping,
                    onGroupingChange = model::setHistoryGrouping,
                    onFilterEntries = model.history::entries,
                    onSetNote = model::setHistoryNote,
                    onAssignToList = model::assignHistoryToList,
                    onCreateList = model::createHistoryList,
                    onRenameList = model::renameHistoryList,
                    onDeleteList = model::deleteHistoryList,
                    onExportBackup = model::exportHistoryBackup,
                    onImportBackup = model::importHistoryBackup,
                )
            }
        }

        if (showsSettings) {
            ModalOverlayDialog(
                isCompact = fullWindow.kind == WindowClass.Compact,
                isLargeText = fullWindow.isLargeText,
                onDismiss = { showsSettings = false },
            ) {
                SettingsView(
                    angleUnit = uiState.angleUnit,
                    decimalDigits = uiState.decimalDigits,
                    keyboardMode = uiState.keyboardMode,
                    language = uiState.language,
                    onAngleUnitChange = model::setAngleUnit,
                    onDecimalDigitsChange = model::setDecimalDigits,
                    onKeyboardModeChange = model::setKeyboardMode,
                    onLanguageChange = onLanguageSelected,
                    onClose = { showsSettings = false },
                )
            }
        }
    }
}

@Composable
private fun ModalOverlayDialog(
    isCompact: Boolean,
    isLargeText: Boolean,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    val palette = LocalMantissaPalette.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        if (isCompact) {
            Surface(
                modifier = Modifier
                    .fillMaxSize()
                    .background(palette.background)
                    .safeDrawingPadding(),
                color = palette.background,
            ) {
                content()
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .safeDrawingPadding()
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    modifier = Modifier
                        .widthIn(max = if (isLargeText) 620.dp else 520.dp)
                        .then(
                            if (isLargeText) {
                                Modifier.fillMaxHeight(0.92f)
                            } else {
                                Modifier.heightIn(max = 680.dp)
                            },
                        )
                        .fillMaxSize(),
                    shape = RoundedCornerShape(20.dp),
                    color = palette.background,
                ) {
                    content()
                }
            }
        }
    }
}

@Composable
private fun TopBar(
    angleUnit: AngleUnit,
    keyboardMode: KeyboardMode,
    showsHistoryButton: Boolean,
    onToggleAngleUnit: () -> Unit,
    onSelectKeyboardMode: (KeyboardMode) -> Unit,
    onOpenHistory: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val palette = LocalMantissaPalette.current
    var modeMenuExpanded by remember { mutableStateOf(false) }

    val angleChipText = stringResource(
        if (angleUnit == AngleUnit.Radians) R.string.angle_radians_short else R.string.angle_degrees_short,
    )
    val angleFullText = stringResource(
        if (angleUnit == AngleUnit.Radians) R.string.angle_radians else R.string.angle_degrees,
    )
    val angleLabel = "${stringResource(R.string.angle_unit_label)}: $angleFullText"

    val modeChipText = when (keyboardMode) {
        KeyboardMode.Standard -> stringResource(R.string.mode_standard_chip)
        KeyboardMode.Matrix -> stringResource(R.string.mode_matrix_chip)
        KeyboardMode.Statistics -> stringResource(R.string.mode_statistics_chip)
    }
    val modeTitleText = keyboardModeTitle(keyboardMode)
    val modeLabel = "${stringResource(R.string.keyboard_mode_label)}: $modeTitleText"

    val historyLabel = stringResource(R.string.action_history)
    val settingsLabel = stringResource(R.string.action_settings)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(horizontal = 14.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // RAD / DEG toggle chip (>= 48dp touch target)
        Box(
            modifier = Modifier
                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                .clickable(
                    role = Role.Button,
                    onClickLabel = angleLabel,
                    onClick = onToggleAngleUnit,
                )
                .semantics { contentDescription = angleLabel },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(palette.accentTint)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text(
                    text = angleChipText,
                    color = palette.accentText,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
        }

        // Always-visible keyboard mode chip menu (>= 48dp touch target)
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .clickable(
                        role = Role.DropdownList,
                        onClickLabel = modeLabel,
                        onClick = { modeMenuExpanded = true },
                    )
                    .semantics { contentDescription = modeLabel },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(palette.primaryText.copy(alpha = 0.08f))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = "$modeChipText ▾",
                        color = palette.primaryText.copy(alpha = 0.80f),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            DropdownMenu(
                expanded = modeMenuExpanded,
                onDismissRequest = { modeMenuExpanded = false },
                modifier = Modifier.background(palette.answerCard),
            ) {
                for (candidate in KeyboardMode.entries) {
                    val title = keyboardModeTitle(candidate)
                    val selected = candidate == keyboardMode
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = title,
                                color = if (selected) palette.accentText else palette.primaryText,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        },
                        onClick = {
                            onSelectKeyboardMode(candidate)
                            modeMenuExpanded = false
                        },
                    )
                }
            }
        }

        if (showsHistoryButton) {
            IconButton(
                onClick = onOpenHistory,
                modifier = Modifier
                    .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                    .semantics { contentDescription = historyLabel },
            ) {
                Canvas(modifier = Modifier.size(20.dp)) {
                    drawClockIcon(palette.primaryText)
                }
            }
        }

        IconButton(
            onClick = onOpenSettings,
            modifier = Modifier
                .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                .semantics { contentDescription = settingsLabel },
        ) {
            Canvas(modifier = Modifier.size(20.dp)) {
                drawGearIcon(palette.primaryText)
            }
        }
    }
}

@Composable
private fun WorkspaceArea(
    uiState: CalculatorUiState,
    window: WindowMetrics,
    locale: Locale,
    copyable: AppModel.Copyable?,
    inputText: String,
    onMoveCursor: (MathCursor) -> Unit,
    onClearAll: () -> Unit,
    onPaste: () -> Unit,
    onCopyText: (String) -> Unit,
    onUseAnswerAsInput: () -> Unit,
    onTogglePreferDecimal: () -> Unit,
    onSolveFor: (String) -> Unit,
    onUpdateGraph: (GraphModel) -> Unit,
    onExpandGraph: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalMantissaPalette.current

    if (window.kind == WindowClass.Compact || window.isLargeText || window.isShortLandscape) {
        Column(
            modifier = modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
        ) {
            InputArea(
                lines = uiState.lines,
                cursor = uiState.cursor,
                isEmpty = uiState.isEmpty,
                inputText = inputText,
                contentScale = window.contentScale,
                locale = locale,
                onMoveCursor = onMoveCursor,
                onClearAll = onClearAll,
                onPaste = onPaste,
                onCopyInput = { if (inputText.isNotEmpty()) onCopyText(inputText) },
            )
            HorizontalDivider(
                color = palette.divider,
                modifier = Modifier.padding(vertical = 10.dp),
            )
            OutcomeCard(
                outcome = uiState.outcome,
                preferDecimal = uiState.preferDecimal,
                contentScale = window.contentScale,
                copyable = copyable,
                locale = locale,
                onCopyText = onCopyText,
                onUseAnswerAsInput = onUseAnswerAsInput,
                onTogglePreferDecimal = onTogglePreferDecimal,
                onSolveFor = onSolveFor,
            )
            uiState.graph?.let { graph ->
                Spacer(modifier = Modifier.height(16.dp))
                GraphView(
                    model = graph,
                    onModelChange = onUpdateGraph,
                    spokenSummary = GraphAccessibility.spokenSummary(graph, LocalResources.current),
                    onExpand = onExpandGraph,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(240.dp),
                )
            }
        }
    } else {
        val margin = 28.dp
        val gap = 20.dp
        BoxWithConstraints(
            modifier = modifier.padding(horizontal = margin, vertical = 14.dp),
        ) {
            val availableHeight = maxHeight
            val availableWidth = maxWidth
            Column(modifier = Modifier.fillMaxSize()) {
                InputArea(
                    lines = uiState.lines,
                    cursor = uiState.cursor,
                    isEmpty = uiState.isEmpty,
                    inputText = inputText,
                    contentScale = window.contentScale,
                    locale = locale,
                    onMoveCursor = onMoveCursor,
                    onClearAll = onClearAll,
                    onPaste = onPaste,
                    onCopyInput = { if (inputText.isNotEmpty()) onCopyText(inputText) },
                )
                HorizontalDivider(
                    color = palette.divider,
                    modifier = Modifier.padding(vertical = 10.dp),
                )

                val graph = uiState.graph
                if (graph != null) {
                    if (window.kind == WindowClass.Wide) {
                        val answerWidth = (availableWidth * 0.42f).coerceIn(360.dp, 540.dp)
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(gap),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(answerWidth)
                                    .fillMaxHeight()
                                    .verticalScroll(rememberScrollState()),
                            ) {
                                OutcomeCard(
                                    outcome = uiState.outcome,
                                    preferDecimal = uiState.preferDecimal,
                                    contentScale = window.contentScale,
                                    copyable = copyable,
                                    locale = locale,
                                    onCopyText = onCopyText,
                                    onUseAnswerAsInput = onUseAnswerAsInput,
                                    onTogglePreferDecimal = onTogglePreferDecimal,
                                    onSolveFor = onSolveFor,
                                )
                            }
                            GraphView(
                                model = graph,
                                onModelChange = onUpdateGraph,
                                spokenSummary = GraphAccessibility.spokenSummary(graph, LocalResources.current),
                                onExpand = onExpandGraph,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                            )
                        }
                    } else {
                        val maxAnswerHeight = (availableHeight * 0.42f).coerceAtLeast(120.dp)
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = maxAnswerHeight)
                                    .verticalScroll(rememberScrollState()),
                            ) {
                                OutcomeCard(
                                    outcome = uiState.outcome,
                                    preferDecimal = uiState.preferDecimal,
                                    contentScale = window.contentScale,
                                    copyable = copyable,
                                    locale = locale,
                                    onCopyText = onCopyText,
                                    onUseAnswerAsInput = onUseAnswerAsInput,
                                    onTogglePreferDecimal = onTogglePreferDecimal,
                                    onSolveFor = onSolveFor,
                                )
                            }
                            GraphView(
                                model = graph,
                                onModelChange = onUpdateGraph,
                                spokenSummary = GraphAccessibility.spokenSummary(graph, LocalResources.current),
                                onExpand = onExpandGraph,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .heightIn(min = 180.dp),
                            )
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                    ) {
                        OutcomeCard(
                            outcome = uiState.outcome,
                            preferDecimal = uiState.preferDecimal,
                            contentScale = window.contentScale,
                            copyable = copyable,
                            locale = locale,
                            onCopyText = onCopyText,
                            onUseAnswerAsInput = onUseAnswerAsInput,
                            onTogglePreferDecimal = onTogglePreferDecimal,
                            onSolveFor = onSolveFor,
                            modifier = Modifier.widthIn(max = 720.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InputArea(
    lines: List<List<MathNode>>,
    cursor: MathCursor,
    isEmpty: Boolean,
    inputText: String,
    contentScale: Float,
    locale: Locale,
    onMoveCursor: (MathCursor) -> Unit,
    onClearAll: () -> Unit,
    onPaste: () -> Unit,
    onCopyInput: () -> Unit,
) {
    val palette = LocalMantissaPalette.current
    val resources = LocalResources.current
    val pasteLabel = stringResource(R.string.action_paste)
    val copyLabel = stringResource(R.string.action_copy)
    val clearLabel = stringResource(R.string.action_clear)
    val placeholder = stringResource(R.string.input_placeholder)
    val mathFontSize = (28f * contentScale).sp

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .semantics {
                customActions = buildList {
                    add(CustomAccessibilityAction(pasteLabel) { onPaste(); true })
                    if (!isEmpty && inputText.isNotEmpty()) {
                        add(CustomAccessibilityAction(copyLabel) { onCopyInput(); true })
                        add(CustomAccessibilityAction(clearLabel) { onClearAll(); true })
                    }
                }
            },
        verticalAlignment = Alignment.Top,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            lines.forEachIndexed { index, lineNodes ->
                val lineScroll = rememberScrollState()
                LaunchedEffect(lineNodes, cursor) {
                    if (cursor.line == index && cursor.path.isEmpty() && cursor.offset == lineNodes.size) {
                        lineScroll.scrollTo(lineScroll.maxValue)
                    }
                }
                val spokenLine = remember(lineNodes, locale, isEmpty, resources) {
                    if (isEmpty && index == 0) placeholder else SpokenMath.text(lineNodes, resources)
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = (42f * contentScale).dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(lineScroll),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        MathView(
                            nodes = lineNodes,
                            fontSize = mathFontSize,
                            color = palette.primaryText,
                            cursor = cursor,
                            lineIndex = index,
                            spokenDescription = spokenLine,
                            onCursorTap = onMoveCursor,
                        )
                    }
                    if (isEmpty && index == 0) {
                        Text(
                            text = placeholder,
                            color = palette.supportingText,
                            fontSize = (22f * contentScale).sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clearAndSetSemantics {},
                        )
                    }
                }
            }
        }

        // Paste button (>= 48dp)
        IconButton(
            onClick = onPaste,
            modifier = Modifier
                .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                .semantics { contentDescription = pasteLabel },
        ) {
            Canvas(modifier = Modifier.size(18.dp)) {
                drawClipboardIcon(palette.supportingText)
            }
        }

        if (!isEmpty) {
            IconButton(
                onClick = onClearAll,
                modifier = Modifier
                    .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                    .semantics { contentDescription = clearLabel },
            ) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(palette.accentText),
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(modifier = Modifier.size(10.dp)) {
                        val stroke = 2.dp.toPx()
                        drawLine(
                            color = palette.background,
                            start = Offset(0f, 0f),
                            end = Offset(size.width, size.height),
                            strokeWidth = stroke,
                            cap = StrokeCap.Round,
                        )
                        drawLine(
                            color = palette.background,
                            start = Offset(size.width, 0f),
                            end = Offset(0f, size.height),
                            strokeWidth = stroke,
                            cap = StrokeCap.Round,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OutcomeCard(
    outcome: AppModel.Outcome,
    preferDecimal: Boolean,
    contentScale: Float,
    copyable: AppModel.Copyable?,
    locale: Locale,
    onCopyText: (String) -> Unit,
    onUseAnswerAsInput: () -> Unit,
    onTogglePreferDecimal: () -> Unit,
    onSolveFor: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    when (outcome) {
        AppModel.Outcome.Empty -> Unit
        AppModel.Outcome.Incomplete -> {
            WarningBanner(
                message = stringResource(R.string.outcome_incomplete),
                contentScale = contentScale,
                modifier = modifier,
            )
        }
        is AppModel.Outcome.FailureValue -> {
            WarningBanner(
                message = failureMessage(outcome.failure),
                contentScale = contentScale,
                modifier = modifier,
            )
        }
        is AppModel.Outcome.AnswerValue -> {
            AnswerCard(
                answer = outcome.answer,
                preferDecimal = preferDecimal,
                contentScale = contentScale,
                copyable = copyable,
                locale = locale,
                onCopyText = onCopyText,
                onUseAnswerAsInput = onUseAnswerAsInput,
                onTogglePreferDecimal = onTogglePreferDecimal,
                modifier = modifier,
            )
        }
        is AppModel.Outcome.SolutionsValue -> {
            SolutionsCard(
                solutions = outcome.solutions,
                contentScale = contentScale,
                locale = locale,
                onCopyText = onCopyText,
                onSolveFor = onSolveFor,
                modifier = modifier,
            )
        }
    }
}

@Composable
private fun WarningBanner(
    message: String,
    contentScale: Float,
    modifier: Modifier = Modifier,
) {
    val palette = LocalMantissaPalette.current
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Canvas(modifier = Modifier.size(18.dp)) {
            val stroke = 1.8.dp.toPx()
            val path = Path().apply {
                moveTo(size.width * 0.5f, size.height * 0.1f)
                lineTo(size.width * 0.92f, size.height * 0.88f)
                lineTo(size.width * 0.08f, size.height * 0.88f)
                close()
            }
            drawPath(
                path = path,
                color = palette.accent,
                style = Stroke(width = stroke, join = StrokeJoin.Round),
            )
            drawLine(
                color = palette.accent,
                start = Offset(size.width * 0.5f, size.height * 0.36f),
                end = Offset(size.width * 0.5f, size.height * 0.62f),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
            drawCircle(
                color = palette.accent,
                radius = stroke * 0.6f,
                center = Offset(size.width * 0.5f, size.height * 0.75f),
            )
        }
        Text(
            text = message,
            color = palette.supportingText,
            fontSize = (14f * contentScale).sp,
        )
    }
}

@Composable
private fun AnswerCard(
    answer: AppModel.Answer,
    preferDecimal: Boolean,
    contentScale: Float,
    copyable: AppModel.Copyable?,
    locale: Locale,
    onCopyText: (String) -> Unit,
    onUseAnswerAsInput: () -> Unit,
    onTogglePreferDecimal: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalMantissaPalette.current
    val resources = LocalResources.current
    val shape = RoundedCornerShape(18.dp)
    val decimalNodes = answer.decimal

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.answerCard)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (answer.exact.isNotEmpty() && decimalNodes != null) {
            val primaryNodes = if (preferDecimal) decimalNodes else answer.exact
            val secondaryNodes = if (preferDecimal) answer.exact else decimalNodes
            val primaryPrefix = if (preferDecimal) "≈" else null
            val secondaryPrefix = if (preferDecimal) "=" else "≈"

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (primaryPrefix != null) {
                    Text(
                        text = primaryPrefix,
                        color = palette.supportingText,
                        fontSize = (22f * contentScale).sp,
                    )
                }
                Box(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    MathView(
                        nodes = primaryNodes,
                        fontSize = (32f * contentScale).sp,
                        color = palette.primaryText,
                        spokenDescription = SpokenMath.text(primaryNodes, resources),
                    )
                }
            }

            // Secondary exact/decimal row acts as exact <-> decimal toggle
            val toggleDescription = SpokenMath.text(secondaryNodes, resources)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(
                        role = Role.Button,
                        onClickLabel = toggleDescription,
                        onClick = onTogglePreferDecimal,
                    )
                    .semantics(mergeDescendants = true) {
                        contentDescription = toggleDescription
                    }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.clearAndSetSemantics {},
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = secondaryPrefix,
                        color = palette.supportingText,
                        fontSize = (20f * contentScale).sp,
                    )
                    Box(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        MathView(
                            nodes = secondaryNodes,
                            fontSize = (23f * contentScale).sp,
                            color = palette.primaryText,
                            spokenDescription = null,
                        )
                    }
                }
            }
        } else {
            if (answer.exact.isNotEmpty()) {
                Box(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    MathView(
                        nodes = answer.exact,
                        fontSize = (32f * contentScale).sp,
                        color = palette.primaryText,
                        spokenDescription = SpokenMath.text(answer.exact, resources),
                    )
                }
            }
            if (answer.decimal != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "≈",
                        color = palette.supportingText,
                        fontSize = (22f * contentScale).sp,
                    )
                    Box(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        MathView(
                            nodes = answer.decimal,
                            fontSize = (24f * contentScale).sp,
                            color = palette.primaryText,
                            spokenDescription = SpokenMath.text(answer.decimal, resources),
                        )
                    }
                }
            }
        }

        if (answer.hasNoRealValue) {
            Text(
                text = stringResource(R.string.outcome_no_real_value),
                color = palette.supportingText,
                fontSize = 13.sp,
            )
        }

        for (form in answer.forms) {
            Column(
                modifier = Modifier.padding(top = 4.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                val formTitle = when (form.kind) {
                    AppModel.Answer.Form.Kind.Expanded -> stringResource(R.string.form_expanded)
                    AppModel.Answer.Form.Kind.Factored -> stringResource(R.string.form_factored)
                    AppModel.Answer.Form.Kind.Simplified -> stringResource(R.string.form_simplified)
                    AppModel.Answer.Form.Kind.Combined -> stringResource(R.string.form_combined)
                }
                Text(
                    text = formTitle,
                    color = palette.supportingText,
                    fontSize = 13.sp,
                )
                Box(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    MathView(
                        nodes = form.nodes,
                        fontSize = (24f * contentScale).sp,
                        color = palette.primaryText,
                        spokenDescription = SpokenMath.text(form.nodes, resources),
                    )
                }
            }
        }

        if (copyable != null) {
            CardActionRow(
                copyable = copyable,
                onCopyText = onCopyText,
                onUseAnswerAsInput = onUseAnswerAsInput,
            )
        }
    }
}

@Composable
private fun SolutionsCard(
    solutions: SolutionsDisplay,
    contentScale: Float,
    locale: Locale,
    onCopyText: (String) -> Unit,
    onSolveFor: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalMantissaPalette.current
    val resources = LocalResources.current
    val shape = RoundedCornerShape(18.dp)

    val words = outcomeWords()
    val resolveCaption: (ReportCaption) -> String = words::caption
    val noSolutionText = words.noSolution
    val trueText = words.trueText
    val falseText = words.falseText
    val copyText = remember(solutions, words) { solutions.copyText(words) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.answerCard)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (solutions.choices.size >= 2) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.outcome_solve_for),
                    color = palette.supportingText,
                    fontSize = 14.sp,
                )
                for (letter in solutions.choices) {
                    val isSelected = letter == solutions.chosen
                    val chipLabel = "${stringResource(R.string.outcome_solve_for)} $letter"
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .clip(RoundedCornerShape(50))
                            .background(if (isSelected) palette.primaryText else palette.keyboardPanel)
                            .clickable(
                                role = Role.RadioButton,
                                onClickLabel = chipLabel,
                                onClick = { onSolveFor(letter) },
                            )
                            .semantics {
                                selected = isSelected
                                contentDescription = chipLabel
                            }
                            .padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = letter,
                            color = if (isSelected) palette.answerCard else palette.primaryText,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
        }

        when (solutions.kind) {
            SolutionsDisplay.Kind.Values -> {
                for (line in solutions.lines) {
                    SolutionLineView(
                        line = line,
                        captionTitle = line.caption?.let(resolveCaption),
                        contentScale = contentScale,
                        locale = locale,
                    )
                }
            }
            SolutionsDisplay.Kind.None -> {
                Text(
                    text = noSolutionText,
                    color = palette.primaryText,
                    fontSize = (26f * contentScale).sp,
                )
            }
            SolutionsDisplay.Kind.Everything -> {
                Text(
                    text = stringResource(
                        if (solutions.lines.isEmpty()) {
                            R.string.outcome_every_number_solution
                        } else {
                            R.string.outcome_every_number_except
                        },
                    ),
                    color = palette.primaryText,
                    fontSize = (20f * contentScale).sp,
                )
                for (line in solutions.lines) {
                    SolutionLineView(
                        line = line,
                        captionTitle = line.caption?.let(resolveCaption),
                        contentScale = contentScale,
                        locale = locale,
                    )
                }
            }
            is SolutionsDisplay.Kind.Truth -> {
                Text(
                    text = if (solutions.kind.value) trueText else falseText,
                    color = palette.primaryText,
                    fontSize = (26f * contentScale).sp,
                )
            }
            is SolutionsDisplay.Kind.Periodic -> {
                for (line in solutions.lines) {
                    SolutionLineView(
                        line = line,
                        captionTitle = line.caption?.let(resolveCaption),
                        contentScale = contentScale,
                        locale = locale,
                    )
                }
                Text(
                    text = stringResource(R.string.outcome_for_any_integer, solutions.kind.integer),
                    color = palette.supportingText,
                    fontSize = (16f * contentScale).sp,
                )
            }
            is SolutionsDisplay.Kind.Dependent -> {
                for (line in solutions.lines) {
                    SolutionLineView(
                        line = line,
                        captionTitle = line.caption?.let(resolveCaption),
                        contentScale = contentScale,
                        locale = locale,
                    )
                }
                Text(
                    text = stringResource(
                        R.string.outcome_for_any_real,
                        solutions.kind.free.joinToString(", "),
                    ),
                    color = palette.supportingText,
                    fontSize = (16f * contentScale).sp,
                )
            }
            SolutionsDisplay.Kind.Intervals -> {
                solutions.lines.forEachIndexed { index, line ->
                    if (index > 0) {
                        Text(
                            text = stringResource(R.string.outcome_or),
                            color = palette.supportingText,
                            fontSize = (16f * contentScale).sp,
                        )
                    }
                    SolutionLineView(
                        line = line,
                        captionTitle = line.caption?.let(resolveCaption),
                        contentScale = contentScale,
                        locale = locale,
                    )
                }
                solutions.notation?.let { notation ->
                    Box(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        MathView(
                            nodes = notation,
                            fontSize = (22f * contentScale).sp,
                            color = palette.supportingText,
                            spokenDescription = SpokenMath.text(notation, resources),
                        )
                    }
                }
            }
            SolutionsDisplay.Kind.Report -> {
                solutions.heading?.let { heading ->
                    Box(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        MathView(
                            nodes = heading,
                            fontSize = (22f * contentScale).sp,
                            color = palette.supportingText,
                            spokenDescription = SpokenMath.text(heading, resources),
                        )
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (line in solutions.lines) {
                        val captionText = line.caption?.let(resolveCaption).orEmpty()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Text(
                                text = captionText,
                                color = palette.supportingText,
                                fontSize = (15f * contentScale).sp,
                                modifier = Modifier
                                    .widthIn(min = 96.dp, max = 160.dp)
                                    .padding(top = 4.dp),
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Box(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                                    MathView(
                                        nodes = line.exact,
                                        fontSize = (24f * contentScale).sp,
                                        color = palette.primaryText,
                                        spokenDescription = SpokenMath.text(line.exact, resources),
                                    )
                                }
                                line.decimal?.let { decimal ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        if (!line.decimalIsLabelled) {
                                            Text(
                                                text = "≈",
                                                color = palette.supportingText,
                                                fontSize = (17f * contentScale).sp,
                                            )
                                        }
                                        Box(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                                            MathView(
                                                nodes = decimal,
                                                fontSize = (17f * contentScale).sp,
                                                color = palette.supportingText,
                                                spokenDescription = SpokenMath.text(decimal, resources),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (copyText.isNotEmpty()) {
            CardActionRow(
                copyable = AppModel.Copyable(exact = copyText),
                onCopyText = onCopyText,
                onUseAnswerAsInput = {},
            )
        }
    }
}

@Composable
private fun SolutionLineView(
    line: SolutionsDisplay.Line,
    captionTitle: String?,
    contentScale: Float,
    locale: Locale,
) {
    val palette = LocalMantissaPalette.current
    val resources = LocalResources.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (captionTitle != null) {
            Text(
                text = captionTitle,
                color = palette.supportingText,
                fontSize = (16f * contentScale).sp,
            )
        }
        Box(modifier = Modifier.horizontalScroll(rememberScrollState())) {
            MathView(
                nodes = line.exact,
                fontSize = (28f * contentScale).sp,
                color = palette.primaryText,
                spokenDescription = SpokenMath.text(line.exact, resources),
            )
        }
        line.decimal?.let { decimal ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (!line.decimalIsLabelled) {
                    Text(
                        text = "≈",
                        color = palette.supportingText,
                        fontSize = (19f * contentScale).sp,
                    )
                }
                Box(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    MathView(
                        nodes = decimal,
                        fontSize = (21f * contentScale).sp,
                        color = palette.supportingText,
                        spokenDescription = SpokenMath.text(decimal, resources),
                    )
                }
            }
        }
    }
}

@Composable
private fun CardActionRow(
    copyable: AppModel.Copyable,
    onCopyText: (String) -> Unit,
    onUseAnswerAsInput: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val exactLabel = if (copyable.decimal != null) {
            stringResource(R.string.action_copy_exact)
        } else {
            stringResource(R.string.action_copy)
        }
        ActionChipButton(
            label = exactLabel,
            onClick = { onCopyText(copyable.exact) },
        )
        copyable.decimal?.let { decimal ->
            ActionChipButton(
                label = stringResource(R.string.action_copy_decimal),
                onClick = { onCopyText(decimal) },
            )
        }
        if (copyable.canBeInput) {
            ActionChipButton(
                label = stringResource(R.string.action_use_answer),
                onClick = onUseAnswerAsInput,
            )
        }
    }
}

@Composable
private fun ActionChipButton(
    label: String,
    onClick: () -> Unit,
) {
    val palette = LocalMantissaPalette.current
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = Modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clip(shape)
            .background(palette.keyboardPanel)
            .clickable(
                role = Role.Button,
                onClickLabel = label,
                onClick = onClick,
            )
            .semantics { contentDescription = label }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = palette.accentText,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
private fun keyboardModeTitle(mode: KeyboardMode): String = when (mode) {
    KeyboardMode.Standard -> stringResource(R.string.mode_standard_title)
    KeyboardMode.Matrix -> stringResource(R.string.mode_matrix_title)
    KeyboardMode.Statistics -> stringResource(R.string.mode_statistics_title)
}

@Composable
private fun failureMessage(failure: AppModel.Failure): String = when (failure) {
    AppModel.Failure.DivisionByZero -> stringResource(R.string.error_division_by_zero)
    AppModel.Failure.NoRealAnswer -> stringResource(R.string.error_no_real_answer)
    AppModel.Failure.SizesDoNotFit -> stringResource(R.string.error_sizes_do_not_fit)
    AppModel.Failure.NoInverse -> stringResource(R.string.error_no_inverse)
    AppModel.Failure.TooLarge -> stringResource(R.string.error_too_large)
    AppModel.Failure.NotSupportedYet -> stringResource(R.string.error_not_supported)
    AppModel.Failure.UndefinedHere -> stringResource(R.string.error_undefined_here)
    AppModel.Failure.DoesNotExist -> stringResource(R.string.error_does_not_exist)
    AppModel.Failure.NeedsMoreData -> stringResource(R.string.error_needs_more_data)
    AppModel.Failure.NoMode -> stringResource(R.string.error_no_mode)
    AppModel.Failure.NoSpread -> stringResource(R.string.error_no_spread)
    AppModel.Failure.TooComplex -> stringResource(R.string.error_too_complex)
}

private fun handleHardwareKeyEvent(
    event: KeyEvent,
    isInMatrix: Boolean,
    showsFullGraph: Boolean,
    onCloseFullGraph: () -> Unit,
    onCopy: () -> Boolean,
    onPaste: () -> Boolean,
    onAction: (KeyAction) -> Unit,
): Boolean {
    if (event.type != KeyEventType.KeyDown) return false

    if (event.isCtrlPressed && event.key == Key.C) {
        return onCopy()
    }
    if (event.isCtrlPressed && event.key == Key.V) {
        return onPaste()
    }
    if (event.isCtrlPressed || event.isMetaPressed) {
        return false
    }

    when (event.key) {
        Key.Escape -> {
            if (showsFullGraph) {
                onCloseFullGraph()
                return true
            }
            return false
        }
        Key.Enter, Key.NumPadEnter -> {
            onAction(KeyAction.NewLine)
            return true
        }
        Key.Backspace -> {
            onAction(KeyAction.Backspace)
            return true
        }
        Key.DirectionLeft -> {
            onAction(KeyAction.Left)
            return true
        }
        Key.DirectionRight -> {
            onAction(KeyAction.Right)
            return true
        }
        Key.Tab -> {
            if (!isInMatrix) return false
            onAction(if (event.isShiftPressed) KeyAction.PreviousCell else KeyAction.NextCell)
            return true
        }
        else -> Unit
    }

    val codePoint = event.utf16CodePoint
    val charAction = if (codePoint > 0 && Character.isBmpCodePoint(codePoint)) {
        hardwareActionForChar(codePoint.toChar())
    } else {
        hardwareActionForKey(event.key)
    }
    if (charAction != null) {
        onAction(charAction)
        return true
    }
    return false
}

private fun hardwareActionForChar(ch: Char): KeyAction? = when (ch) {
    '-' -> KeyAction.Symbol("−")
    '*' -> KeyAction.Symbol("×")
    '[', ']', '{', '}', '|' -> KeyAction.Literal(ch.toString())
    '(', ')', '+', '=', '<', '>', '!', '%', '.', ',', ';', '^', '/',
    '°', '∞', '≠', '≤', '≥', '×', '÷', '−', '²', '³', 'π',
    -> KeyAction.Symbol(ch.toString())
    else -> {
        val code = ch.code
        when {
            code in 0x30..0x39 || code in 0x41..0x5A || code in 0x61..0x7A -> KeyAction.Symbol(ch.toString())
            code in 0x391..0x3C9 && code != 0x3A2 && code != 0x3C2 -> KeyAction.Symbol(ch.toString())
            else -> null
        }
    }
}

private fun hardwareActionForKey(key: Key): KeyAction? = when (key) {
    Key.NumPad0 -> KeyAction.Symbol("0")
    Key.NumPad1 -> KeyAction.Symbol("1")
    Key.NumPad2 -> KeyAction.Symbol("2")
    Key.NumPad3 -> KeyAction.Symbol("3")
    Key.NumPad4 -> KeyAction.Symbol("4")
    Key.NumPad5 -> KeyAction.Symbol("5")
    Key.NumPad6 -> KeyAction.Symbol("6")
    Key.NumPad7 -> KeyAction.Symbol("7")
    Key.NumPad8 -> KeyAction.Symbol("8")
    Key.NumPad9 -> KeyAction.Symbol("9")
    Key.NumPadAdd -> KeyAction.Symbol("+")
    Key.NumPadSubtract -> KeyAction.Symbol("−")
    Key.NumPadMultiply -> KeyAction.Symbol("×")
    Key.NumPadDivide -> KeyAction.Symbol("/")
    Key.NumPadDot -> KeyAction.Symbol(".")
    Key.NumPadEquals -> KeyAction.Symbol("=")
    else -> null
}

private fun DrawScope.drawClockIcon(color: Color) {
    val stroke = 1.8.dp.toPx()
    val radius = size.minDimension * 0.42f
    val center = Offset(size.width * 0.5f, size.height * 0.5f)
    drawCircle(
        color = color,
        radius = radius,
        center = center,
        style = Stroke(width = stroke),
    )
    drawLine(
        color = color,
        start = center,
        end = Offset(center.x, center.y - radius * 0.55f),
        strokeWidth = stroke,
        cap = StrokeCap.Round,
    )
    drawLine(
        color = color,
        start = center,
        end = Offset(center.x + radius * 0.45f, center.y + radius * 0.25f),
        strokeWidth = stroke,
        cap = StrokeCap.Round,
    )
}

private fun DrawScope.drawGearIcon(color: Color) {
    val stroke = 1.7.dp.toPx()
    val center = Offset(size.width * 0.5f, size.height * 0.5f)
    val innerRadius = size.minDimension * 0.16f
    val midRadius = size.minDimension * 0.31f
    val outerRadius = size.minDimension * 0.44f
    drawCircle(
        color = color,
        radius = innerRadius,
        center = center,
        style = Stroke(width = stroke),
    )
    drawCircle(
        color = color,
        radius = midRadius,
        center = center,
        style = Stroke(width = stroke),
    )
    for (i in 0 until 8) {
        val angle = i * (PI / 4.0)
        val sx = center.x + (midRadius * cos(angle)).toFloat()
        val sy = center.y + (midRadius * sin(angle)).toFloat()
        val ex = center.x + (outerRadius * cos(angle)).toFloat()
        val ey = center.y + (outerRadius * sin(angle)).toFloat()
        drawLine(
            color = color,
            start = Offset(sx, sy),
            end = Offset(ex, ey),
            strokeWidth = stroke * 1.15f,
            cap = StrokeCap.Round,
        )
    }
}

private fun DrawScope.drawClipboardIcon(color: Color) {
    val stroke = 1.6.dp.toPx()
    val w = size.width
    val h = size.height
    drawRect(
        color = color,
        topLeft = Offset(w * 0.20f, h * 0.18f),
        size = androidx.compose.ui.geometry.Size(w * 0.60f, h * 0.72f),
        style = Stroke(width = stroke, join = StrokeJoin.Round),
    )
    drawRect(
        color = color,
        topLeft = Offset(w * 0.34f, h * 0.08f),
        size = androidx.compose.ui.geometry.Size(w * 0.32f, h * 0.14f),
        style = Stroke(width = stroke, join = StrokeJoin.Round),
    )
}
