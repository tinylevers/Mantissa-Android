package dev.kosuke.mantissa.ui.keyboard

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import dev.kosuke.mantissa.R
import dev.kosuke.mantissa.accessibility.SpokenMath
import dev.kosuke.mantissa.core.MathNode
import dev.kosuke.mantissa.model.KeyAction
import dev.kosuke.mantissa.model.KeyboardMode
import dev.kosuke.mantissa.ui.math.isMathVariable
import dev.kosuke.mantissa.ui.theme.LocalMantissaPalette
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Flat rounded scientific keyboard with control strip (`abc`, arrows, newline, AC, backspace),
 * mode-filtered page tabs, 6x4 key grid, dotted-key long-press slide alternates with haptic tick,
 * and wide two-block layout (`>= 640dp`).
 */
@Composable
fun KeyboardView(
    mode: KeyboardMode,
    isWide: Boolean,
    onAction: (KeyAction) -> Unit,
    onActions: (List<KeyAction>) -> Unit,
    onClearAll: () -> Unit,
    modifier: Modifier = Modifier,
    keyRowHeight: Dp = 54.dp,
    navigationInsetsSides: WindowInsetsSides = WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom,
) {
    val palette = LocalMantissaPalette.current
    val pages = remember(mode) { KeyboardLayout.pagesFor(mode) }
    var page by remember { mutableStateOf(KeyboardPage.Basic) }
    var textPage by remember { mutableStateOf(TextPage.Latin) }
    var showsLetters by remember { mutableStateOf(false) }
    var isShifted by remember { mutableStateOf(false) }

    LaunchedEffect(mode) {
        if (page !in pages) {
            page = KeyboardPage.Basic
        }
    }

    LaunchedEffect(textPage) {
        isShifted = false
    }

    val hasTwoBlocks = isWide && !showsLetters
    val secondaryPages = remember(pages) { pages.filter { it != KeyboardPage.Basic } }
    val leftPage = if (page == KeyboardPage.Basic) {
        secondaryPages.firstOrNull() ?: KeyboardPage.Functions
    } else {
        page
    }

    val panelShape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(panelShape)
            .background(palette.keyboardPanel)
            .windowInsetsPadding(WindowInsets.navigationBars.only(navigationInsetsSides)),
        contentAlignment = Alignment.Center,
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .then(if (isWide) Modifier.widthIn(max = 900.dp) else Modifier)
                .fillMaxWidth(),
        ) {
            val density = LocalDensity.current
            val containerWidthPx = with(density) { maxWidth.toPx() }
            var containerLeftInWindow by remember { mutableFloatStateOf(0f) }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .onGloballyPositioned { coords ->
                        containerLeftInWindow = coords.positionInWindow().x
                    },
            ) {
                ControlStrip(
                    showsLetters = showsLetters,
                    onToggleLetters = { showsLetters = !showsLetters },
                    onAction = onAction,
                    onClearAll = onClearAll,
                )

                if (hasTwoBlocks) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 6.dp, end = 6.dp, bottom = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            MathPageTabs(
                                pages = secondaryPages,
                                selectedPage = leftPage,
                                onSelectPage = { page = it },
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                            )
                            MathKeyGrid(
                                rows = KeyboardLayout.rows(leftPage, withNumberPad = false),
                                rowHeight = keyRowHeight,
                                containerLeftInWindow = containerLeftInWindow,
                                containerWidthPx = containerWidthPx,
                                onActions = onActions,
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            // Keep row alignment identical to the left block's 48dp tabs + 8dp vertical padding.
                            Spacer(modifier = Modifier.height(56.dp))
                            MathKeyGrid(
                                rows = KeyboardLayout.rows(KeyboardPage.Basic),
                                rowHeight = keyRowHeight,
                                containerLeftInWindow = containerLeftInWindow,
                                containerWidthPx = containerWidthPx,
                                onActions = onActions,
                            )
                        }
                    }
                } else {
                    if (showsLetters) {
                        TextPageTabs(
                            selectedPage = textPage,
                            onSelectPage = { textPage = it },
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                        TextKeyGrid(
                            page = textPage,
                            shifted = isShifted,
                            rowHeight = keyRowHeight,
                            containerLeftInWindow = containerLeftInWindow,
                            containerWidthPx = containerWidthPx,
                            onToggleShift = { isShifted = !isShifted },
                            onActions = { actions ->
                                onActions(actions)
                                isShifted = false
                            },
                            modifier = Modifier.padding(start = 6.dp, end = 6.dp, bottom = 6.dp),
                        )
                    } else {
                        MathPageTabs(
                            pages = pages,
                            selectedPage = page,
                            onSelectPage = { page = it },
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                        MathKeyGrid(
                            rows = KeyboardLayout.rows(page),
                            rowHeight = keyRowHeight,
                            containerLeftInWindow = containerLeftInWindow,
                            containerWidthPx = containerWidthPx,
                            onActions = onActions,
                            modifier = Modifier.padding(start = 6.dp, end = 6.dp, bottom = 6.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ControlStrip(
    showsLetters: Boolean,
    onToggleLetters: () -> Unit,
    onAction: (KeyAction) -> Unit,
    onClearAll: () -> Unit,
) {
    val palette = LocalMantissaPalette.current
    val toggleLabel = if (showsLetters) {
        stringResource(R.string.key_numbers_toggle)
    } else {
        stringResource(R.string.key_letters_toggle)
    }
    val toggleDescription = if (showsLetters) {
        stringResource(R.string.spoken_page_basic)
    } else {
        stringResource(R.string.spoken_page_latin)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 6.dp, end = 6.dp, top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ControlButton(
            label = toggleLabel,
            spokenDescription = toggleDescription,
            tint = palette.primaryText,
            bold = false,
            repeats = false,
            onClick = onToggleLetters,
            modifier = Modifier.weight(1f),
        )
        ControlButton(
            label = "←",
            spokenDescription = stringResource(R.string.key_move_left),
            tint = palette.primaryText,
            bold = false,
            repeats = true,
            onClick = { onAction(KeyAction.Left) },
            modifier = Modifier.weight(1f),
        )
        ControlButton(
            label = "→",
            spokenDescription = stringResource(R.string.key_move_right),
            tint = palette.primaryText,
            bold = false,
            repeats = true,
            onClick = { onAction(KeyAction.Right) },
            modifier = Modifier.weight(1f),
        )
        ControlButton(
            label = "↵",
            spokenDescription = stringResource(R.string.key_new_line),
            tint = palette.primaryText,
            bold = false,
            repeats = false,
            onClick = { onAction(KeyAction.NewLine) },
            modifier = Modifier.weight(1f),
        )
        ControlButton(
            label = "AC",
            spokenDescription = stringResource(R.string.key_clear_all),
            tint = palette.accentText,
            bold = true,
            repeats = false,
            onClick = onClearAll,
            modifier = Modifier.weight(1f),
        )
        ControlButton(
            label = "⌫",
            spokenDescription = stringResource(R.string.key_backspace),
            tint = palette.primaryText,
            bold = false,
            repeats = true,
            onClick = { onAction(KeyAction.Backspace) },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ControlButton(
    label: String,
    spokenDescription: String,
    tint: Color,
    bold: Boolean,
    repeats: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalMantissaPalette.current
    val currentOnClick by rememberUpdatedState(onClick)
    val scope = rememberCoroutineScope()
    var repeatPressed by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val clickPressed by interactionSource.collectIsPressedAsState()
    val effectivePressed = if (repeats) repeatPressed else clickPressed

    val baseModifier = modifier
        .heightIn(min = 48.dp)
        .clip(RoundedCornerShape(8.dp))
        .background(if (effectivePressed) palette.keyPressed else Color.Transparent)

    val interactionModifier = if (repeats) {
        baseModifier
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    repeatPressed = true
                    currentOnClick()
                    val repeatJob = scope.launch {
                        delay(400L)
                        while (true) {
                            currentOnClick()
                            delay(75L)
                        }
                    }
                    try {
                        do {
                            val event = awaitPointerEvent()
                        } while (event.changes.any { it.pressed })
                    } finally {
                        repeatJob.cancel()
                        repeatPressed = false
                    }
                }
            }
            .semantics {
                role = Role.Button
                contentDescription = spokenDescription
                onClick(label = spokenDescription) {
                    currentOnClick()
                    true
                }
            }
    } else {
        baseModifier
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClickLabel = spokenDescription,
                onClick = currentOnClick,
            )
            .semantics {
                contentDescription = spokenDescription
            }
    }

    Box(
        modifier = interactionModifier,
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = tint,
            // Arrows and the delete sign are drawn larger than the words, as iOS draws its symbols.
            fontSize = when {
                label == "↵" -> 28.sp // the font draws this one small
                label.length == 1 -> 22.sp
                else -> 17.sp
            },
            fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            modifier = Modifier.clearAndSetSemantics {},
        )
    }
}

@Composable
private fun MathPageTabs(
    pages: List<KeyboardPage>,
    selectedPage: KeyboardPage,
    onSelectPage: (KeyboardPage) -> Unit,
    modifier: Modifier = Modifier,
) {
    PageTabStrip(
        items = pages,
        selectedItem = selectedPage,
        titleOf = { pageTitle(it) },
        spokenOf = { pageSpokenTitle(it) },
        onSelect = onSelectPage,
        modifier = modifier,
    )
}

@Composable
private fun TextPageTabs(
    selectedPage: TextPage,
    onSelectPage: (TextPage) -> Unit,
    modifier: Modifier = Modifier,
) {
    PageTabStrip(
        items = TextPage.entries,
        selectedItem = selectedPage,
        titleOf = { textPageTitle(it) },
        spokenOf = { textPageSpokenTitle(it) },
        onSelect = onSelectPage,
        modifier = modifier,
    )
}

@Composable
private fun <T> PageTabStrip(
    items: List<T>,
    selectedItem: T,
    titleOf: @Composable (T) -> String,
    spokenOf: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalMantissaPalette.current
    val tabFontSize = if (LocalDensity.current.fontScale >= 1.35f) 12.sp else 13.sp
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .height(48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(palette.segmentTrack),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        for (item in items) {
            val isSelected = item == selectedItem
            val title = titleOf(item)
            val spoken = spokenOf(item)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clickable(
                        role = Role.Tab,
                        onClickLabel = spoken,
                        onClick = { onSelect(item) },
                    )
                    .semantics {
                        selected = isSelected
                        contentDescription = spoken
                    }
                    .padding(2.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (isSelected) palette.segmentSelected else Color.Transparent),
                contentAlignment = Alignment.Center,
            ) {
                // A long name at a large text size is set smaller rather than cut off.
                BasicText(
                    text = title,
                    style = LocalTextStyle.current.merge(
                        color = if (isSelected) palette.primaryText else palette.supportingText,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        textAlign = TextAlign.Center,
                    ),
                    autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = tabFontSize, stepSize = 0.5.sp),
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 2.dp)
                        .clearAndSetSemantics {},
                )
            }
        }
    }
}

@Composable
private fun MathKeyGrid(
    rows: List<List<KeySpec>>,
    rowHeight: Dp,
    containerLeftInWindow: Float,
    containerWidthPx: Float,
    onActions: (List<KeyAction>) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        for (rowIndex in 0 until 4) {
            val row = rows.getOrElse(rowIndex) { emptyList() }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                for (spec in row) {
                    KeyCell(
                        spec = spec,
                        containerLeftInWindow = containerLeftInWindow,
                        containerWidthPx = containerWidthPx,
                        onActions = onActions,
                        modifier = Modifier
                            .weight(1f)
                            .height(rowHeight),
                    )
                }
                val missing = (6 - row.size).coerceAtLeast(0)
                repeat(missing) {
                    Spacer(
                        modifier = Modifier
                            .weight(1f)
                            .height(rowHeight),
                    )
                }
            }
        }
    }
}

@Composable
private fun TextKeyGrid(
    page: TextPage,
    shifted: Boolean,
    rowHeight: Dp,
    containerLeftInWindow: Float,
    containerWidthPx: Float,
    onToggleShift: () -> Unit,
    onActions: (List<KeyAction>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalMantissaPalette.current
    val rows = remember(page, shifted) { KeyboardLayout.textRows(page, shifted) }
    val columns = page.columns

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        for (row in rows) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                for (item in row) {
                    when (item) {
                        is TextKey.Key -> {
                            KeyCell(
                                spec = item.spec,
                                containerLeftInWindow = containerLeftInWindow,
                                containerWidthPx = containerWidthPx,
                                onActions = onActions,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(rowHeight),
                            )
                        }
                        TextKey.Shift -> {
                            val shiftLabel = stringResource(R.string.key_shift)
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(rowHeight)
                                    .background(if (shifted) palette.accentTint else palette.keyPlain)
                                    .clickable(
                                        role = Role.Button,
                                        onClickLabel = shiftLabel,
                                        onClick = onToggleShift,
                                    )
                                    .semantics {
                                        selected = shifted
                                        contentDescription = shiftLabel
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "⇧",
                                    color = if (shifted) palette.accentText else palette.primaryText,
                                    fontSize = 18.sp,
                                    fontWeight = if (shifted) FontWeight.Bold else FontWeight.Normal,
                                )
                            }
                        }
                    }
                }
                val missing = (columns - row.size).coerceAtLeast(0)
                repeat(missing) {
                    Spacer(
                        modifier = Modifier
                            .weight(1f)
                            .height(rowHeight),
                    )
                }
            }
        }
    }
}

private data class AlternateOption(
    val glyph: KeyGlyph?,
    val title: String?,
    val actions: List<KeyAction>,
)

private data class PopupState(
    val direction: Int,
    val highlightedIndex: Int?,
    val isColumn: Boolean,
    val optionWidthsPx: List<Float>,
    val columnWidthPx: Float,
    val totalHeightPx: Float,
)

@Composable
private fun KeyCell(
    spec: KeySpec,
    containerLeftInWindow: Float,
    containerWidthPx: Float,
    onActions: (List<KeyAction>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spokenName = spokenKeyDescription(spec)
    if (spec.alternates.isEmpty()) {
        val interactionSource = remember { MutableInteractionSource() }
        val isPressed by interactionSource.collectIsPressedAsState()
        KeyFace(
            spec = spec,
            isPressed = isPressed,
            modifier = modifier
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Button,
                    onClickLabel = spokenName,
                    onClick = { onActions(spec.actions) },
                )
                .semantics {
                    contentDescription = spokenName
                },
        )
    } else {
        HeldKeyCell(
            spec = spec,
            spokenName = spokenName,
            containerLeftInWindow = containerLeftInWindow,
            containerWidthPx = containerWidthPx,
            onActions = onActions,
            modifier = modifier,
        )
    }
}

@Composable
private fun HeldKeyCell(
    spec: KeySpec,
    spokenName: String,
    containerLeftInWindow: Float,
    containerWidthPx: Float,
    onActions: (List<KeyAction>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val currentOnActions by rememberUpdatedState(onActions)
    val currentContainerLeft by rememberUpdatedState(containerLeftInWindow)
    val currentContainerWidth by rememberUpdatedState(containerWidthPx)

    var keyLeftInWindow by remember { mutableFloatStateOf(0f) }
    var keySize by remember { mutableStateOf(IntSize.Zero) }
    var isDown by remember { mutableStateOf(false) }
    var popup by remember { mutableStateOf<PopupState?>(null) }

    val options = remember(spec) {
        val primaryTitle = (spec.actions.singleOrNull() as? KeyAction.Function)?.name
        val own = AlternateOption(
            glyph = spec.glyph,
            title = primaryTitle,
            actions = spec.actions,
        )
        val filteredAlternates = spec.alternates
            .filter { it.actions != spec.actions }
            .map { AlternateOption(glyph = null, title = it.title, actions = it.actions) }
        listOf(own) + filteredAlternates
    }

    val alternateLabels = spec.alternates.map { alternate ->
        alternateLabel(alternate)
    }

    val cellHeightPx = with(density) { 52.dp.toPx() }
    val columnCellHeightPx = with(density) { 44.dp.toPx() }
    val gapPx = with(density) { 2.dp.toPx() }
    val padPx = with(density) { 4.dp.toPx() }
    val cancelBelowPx = with(density) { 36.dp.toPx() }
    val tapSlopPx = with(density) { 24.dp.toPx() }

    fun buildPopupState(): PopupState {
        val keyWidth = keySize.width.toFloat().coerceAtLeast(with(density) { 44.dp.toPx() })
        val widths = options.mapIndexed { index, option ->
            if (index == 0) {
                keyWidth
            } else {
                val chars = option.title?.length ?: 1
                maxOf(with(density) { 48.dp.toPx() }, with(density) { (chars * 11 + 24).dp.toPx() })
            }
        }
        val edgeMargin = with(density) { 6.dp.toPx() }
        val roomToRight = (currentContainerLeft + currentContainerWidth) - keyLeftInWindow - edgeMargin
        val roomToLeft = (keyLeftInWindow + keySize.width.toFloat()) - currentContainerLeft - edgeMargin
        val rowTotalWidth = widths.sum() + (widths.size - 1).coerceAtLeast(0) * gapPx + padPx * 2
        val rowFits = rowTotalWidth <= maxOf(roomToRight, roomToLeft)

        val longestAltChars = options.drop(1).maxOfOrNull { it.title?.length ?: 1 } ?: 1
        val colWidth = with(density) {
            ((longestAltChars * 11 + 32).dp.toPx())
                .coerceAtLeast(maxOf(keyWidth, 88.dp.toPx()))
                .coerceAtMost((currentContainerWidth - 12.dp.toPx()).coerceAtLeast(88.dp.toPx()))
        }
        val colTotalHeight = options.size * columnCellHeightPx +
            (options.size - 1).coerceAtLeast(0) * gapPx + padPx * 2
        val rowTotalHeight = cellHeightPx + padPx * 2

        val direction = if (rowFits) {
            if (rowTotalWidth <= roomToRight) 1 else -1
        } else {
            if (roomToRight >= colWidth) 1 else -1
        }

        return PopupState(
            direction = direction,
            highlightedIndex = 0,
            isColumn = !rowFits,
            optionWidthsPx = widths,
            columnWidthPx = colWidth,
            totalHeightPx = if (rowFits) rowTotalHeight else colTotalHeight,
        )
    }

    fun resolveSlideIndex(state: PopupState, localPos: Offset): Int? {
        if (localPos.y > keySize.height + cancelBelowPx) return null
        if (state.isColumn) {
            val rise = (-localPos.y).coerceAtLeast(0f)
            return (rise / (columnCellHeightPx + gapPx)).toInt().coerceIn(0, options.lastIndex)
        }
        val distance = if (state.direction >= 0) localPos.x else keySize.width.toFloat() - localPos.x
        var cursor = 0f
        for ((index, width) in state.optionWidthsPx.withIndex()) {
            if (distance < cursor + width) {
                return index
            }
            cursor += width + gapPx
        }
        return options.lastIndex
    }

    Box(
        modifier = modifier
            .onSizeChanged { keySize = it }
            .onGloballyPositioned { keyLeftInWindow = it.positionInWindow().x }
            .pointerInput(spec) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    isDown = true
                    var startPos = down.position
                    var lastPos = down.position
                    val holdJob = scope.launch {
                        delay(250L)
                        if (isDown && popup == null) {
                            popup = buildPopupState()
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                    }
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                                ?: event.changes.firstOrNull()
                                ?: break
                            lastPos = change.position
                            if (!change.pressed) {
                                holdJob.cancel()
                                val currentPopup = popup
                                if (currentPopup != null) {
                                    currentPopup.highlightedIndex?.let { idx ->
                                        currentOnActions(options[idx].actions)
                                    }
                                } else {
                                    val moved = hypot(
                                        (lastPos.x - startPos.x).toDouble(),
                                        (lastPos.y - startPos.y).toDouble(),
                                    )
                                    if (moved < tapSlopPx) {
                                        currentOnActions(spec.actions)
                                    }
                                }
                                break
                            }
                            val currentPopup = popup
                            if (currentPopup != null) {
                                val nextHighlight = resolveSlideIndex(currentPopup, lastPos)
                                if (nextHighlight != currentPopup.highlightedIndex) {
                                    popup = currentPopup.copy(highlightedIndex = nextHighlight)
                                    if (nextHighlight != null) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                }
                            }
                        }
                    } finally {
                        holdJob.cancel()
                        isDown = false
                        popup = null
                    }
                }
            }
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = spokenName
                onClick(label = spokenName) {
                    currentOnActions(spec.actions)
                    true
                }
                customActions = spec.alternates.mapIndexed { index, alternate ->
                    CustomAccessibilityAction(label = alternateLabels[index]) {
                        currentOnActions(alternate.actions)
                        true
                    }
                }
            },
    ) {
        KeyFace(
            spec = spec,
            isPressed = isDown,
            modifier = Modifier.fillMaxSize(),
        )

        popup?.let { active ->
            val offsetX = with(density) { if (active.direction >= 0) (-4).dp.roundToPx() else 4.dp.roundToPx() }
            val offsetY = -(active.totalHeightPx.roundToInt() + with(density) { 14.dp.roundToPx() })
            Popup(
                alignment = if (active.direction >= 0) Alignment.TopStart else Alignment.TopEnd,
                offset = IntOffset(x = offsetX, y = offsetY),
                properties = PopupProperties(focusable = false, clippingEnabled = true),
            ) {
                AlternatesPopupContent(
                    options = options,
                    state = active,
                    density = density,
                )
            }
        }
    }
}

@Composable
private fun AlternatesPopupContent(
    options: List<AlternateOption>,
    state: PopupState,
    density: androidx.compose.ui.unit.Density,
) {
    val palette = LocalMantissaPalette.current
    val shape = RoundedCornerShape(13.dp)
    Box(
        modifier = Modifier
            .shadow(elevation = 8.dp, shape = shape)
            .clip(shape)
            .background(palette.groupedCell)
            .border(1.dp, palette.divider, shape)
            .padding(4.dp),
    ) {
        if (state.isColumn) {
            val colWidthDp = with(density) { state.columnWidthPx.toDp() }
            Column(
                verticalArrangement = Arrangement.spacedBy(2.dp),
                horizontalAlignment = if (state.direction >= 0) Alignment.Start else Alignment.End,
            ) {
                for (index in options.indices.reversed()) {
                    PopupOptionCell(
                        option = options[index],
                        selected = state.highlightedIndex == index,
                        width = colWidthDp,
                        height = 44.dp,
                        textSize = 17.sp,
                    )
                }
            }
        } else {
            Row(
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val order = if (state.direction >= 0) options.indices.toList() else options.indices.reversed()
                for (index in order) {
                    PopupOptionCell(
                        option = options[index],
                        selected = state.highlightedIndex == index,
                        width = with(density) { state.optionWidthsPx[index].toDp() },
                        height = 52.dp,
                        textSize = 19.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun PopupOptionCell(
    option: AlternateOption,
    selected: Boolean,
    width: Dp,
    height: Dp,
    textSize: androidx.compose.ui.unit.TextUnit,
) {
    val palette = LocalMantissaPalette.current
    val textColor = if (selected) Color.White else palette.primaryText
    Box(
        modifier = Modifier
            .width(width)
            .height(height)
            .clip(RoundedCornerShape(9.dp))
            .background(if (selected) palette.accent else Color.Transparent)
            .padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (option.title != null) {
            Text(
                text = localizedAlternateTitle(option.title),
                color = textColor,
                fontSize = textSize,
                fontFamily = if (option.title.isMathVariable()) FontFamily.Serif else null,
                fontStyle = if (option.title.isMathVariable()) FontStyle.Italic else null,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        } else if (option.glyph != null) {
            GlyphView(glyph = option.glyph, color = textColor)
        }
    }
}

@Composable
private fun KeyFace(
    spec: KeySpec,
    isPressed: Boolean,
    modifier: Modifier = Modifier,
) {
    val palette = LocalMantissaPalette.current
    val fill = if (spec.tone == KeySpec.Tone.Number) palette.keyNumber else palette.keyPlain

    Box(
        modifier = modifier
            .clearAndSetSemantics {}
            .background(fill)
            .then(
                if (isPressed) Modifier.background(palette.keyPressed.copy(alpha = 0.7f)) else Modifier,
            ),
        contentAlignment = Alignment.Center,
    ) {
        GlyphView(glyph = spec.glyph, color = palette.primaryText)

        if (spec.alternates.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(5.dp)
                    .size(4.dp)
                    .clip(CircleShape)
                    .background(palette.accent),
            )
        }
    }
}

@Composable
private fun GlyphView(
    glyph: KeyGlyph,
    color: Color,
) {
    when (glyph) {
        is KeyGlyph.Variable -> {
            Text(
                text = glyph.text,
                color = color,
                fontSize = 23.sp,
                fontFamily = FontFamily.Serif,
                fontStyle = FontStyle.Italic,
                maxLines = 1,
            )
        }

        is KeyGlyph.Text -> {
            val size = when {
                glyph.text.length >= 7 -> 12.sp
                glyph.text.length >= 5 -> 14.sp
                glyph.text.length >= 3 -> 16.sp
                else -> 20.sp
            }
            Text(
                text = glyph.text,
                color = color,
                fontSize = size,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip,
                modifier = Modifier.padding(horizontal = 2.dp),
            )
        }
        KeyGlyph.Fraction -> {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                PlaceholderGlyphBox(color = color, width = 9.dp, height = 11.dp)
                Box(
                    modifier = Modifier
                        .width(16.dp)
                        .height(1.2.dp)
                        .background(color),
                )
                PlaceholderGlyphBox(color = color, width = 9.dp, height = 11.dp)
            }
        }
        KeyGlyph.Root -> {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Text(text = "√", color = color, fontSize = 22.sp)
                PlaceholderGlyphBox(color = color, width = 9.dp, height = 11.dp)
            }
        }
        KeyGlyph.Power -> {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(0.dp),
            ) {
                PlaceholderGlyphBox(
                    color = color,
                    width = 9.dp,
                    height = 11.dp,
                    modifier = Modifier.padding(top = 6.dp),
                )
                PlaceholderGlyphBox(
                    color = color,
                    width = 6.dp,
                    height = 7.dp,
                    cornerRadius = 1.dp,
                    modifier = Modifier.padding(top = 1.dp),
                )
            }
        }
        KeyGlyph.Group -> {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Text(text = "(", color = color, fontSize = 21.sp)
                PlaceholderGlyphBox(color = color, width = 9.dp, height = 11.dp)
                Text(text = ")", color = color, fontSize = 21.sp)
            }
        }
        KeyGlyph.Absolute -> {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(text = "|", color = color, fontSize = 21.sp)
                PlaceholderGlyphBox(color = color, width = 9.dp, height = 11.dp)
                Text(text = "|", color = color, fontSize = 21.sp)
            }
        }
        KeyGlyph.Logarithm -> {
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(0.dp),
            ) {
                Text(text = "log", color = color, fontSize = 18.sp)
                PlaceholderGlyphBox(
                    color = color,
                    width = 6.dp,
                    height = 7.dp,
                    cornerRadius = 1.dp,
                    modifier = Modifier.padding(bottom = 1.dp),
                )
            }
        }
        is KeyGlyph.MatrixIcon -> {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(text = "[", color = color, fontSize = 26.sp, fontWeight = FontWeight.Light)
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    repeat(glyph.rows.coerceIn(1, 3)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            repeat(glyph.columns.coerceIn(1, 3)) {
                                PlaceholderGlyphBox(
                                    color = color,
                                    width = 6.dp,
                                    height = 7.dp,
                                    cornerRadius = 1.dp,
                                )
                            }
                        }
                    }
                }
                Text(text = "]", color = color, fontSize = 26.sp, fontWeight = FontWeight.Light)
            }
        }
        is KeyGlyph.Word -> {
            val label = when (glyph.key) {
                KeyGlyph.WordKey.AddRow -> stringResource(R.string.key_add_row)
                KeyGlyph.WordKey.RemoveRow -> stringResource(R.string.key_remove_row)
                KeyGlyph.WordKey.AddColumn -> stringResource(R.string.key_add_column)
                KeyGlyph.WordKey.RemoveColumn -> stringResource(R.string.key_remove_column)
            }
            Text(
                text = label,
                color = color,
                fontSize = 14.sp,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 2.dp),
            )
        }
    }
}

@Composable
private fun PlaceholderGlyphBox(
    color: Color,
    width: Dp,
    height: Dp,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 1.5.dp,
) {
    Canvas(modifier = modifier.size(width = width, height = height)) {
        val dash = floatArrayOf(2.dp.toPx(), 1.5.dp.toPx())
        drawRoundRect(
            color = color.copy(alpha = 0.78f),
            cornerRadius = CornerRadius(cornerRadius.toPx(), cornerRadius.toPx()),
            style = Stroke(
                width = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(dash, 0f),
            ),
        )
    }
}

@Composable
private fun pageTitle(page: KeyboardPage): String = when (page) {
    KeyboardPage.Basic -> stringResource(R.string.page_basic)
    KeyboardPage.Functions -> stringResource(R.string.page_functions)
    KeyboardPage.Trigonometry -> stringResource(R.string.page_trigonometry)
    KeyboardPage.Calculus -> stringResource(R.string.page_calculus)
    KeyboardPage.Matrix -> stringResource(R.string.page_matrix)
    KeyboardPage.Statistics -> stringResource(R.string.page_statistics)
    KeyboardPage.Probability -> stringResource(R.string.page_probability)
}

@Composable
private fun pageSpokenTitle(page: KeyboardPage): String = when (page) {
    KeyboardPage.Basic -> stringResource(R.string.spoken_page_basic)
    KeyboardPage.Functions -> stringResource(R.string.spoken_page_functions)
    KeyboardPage.Trigonometry -> stringResource(R.string.spoken_page_trigonometry)
    KeyboardPage.Calculus -> stringResource(R.string.spoken_page_calculus)
    KeyboardPage.Matrix -> stringResource(R.string.spoken_page_matrix)
    KeyboardPage.Statistics -> stringResource(R.string.spoken_page_statistics)
    KeyboardPage.Probability -> stringResource(R.string.spoken_page_probability)
}

@Composable
private fun textPageTitle(page: TextPage): String = when (page) {
    TextPage.Latin -> stringResource(R.string.page_latin)
    TextPage.Greek -> stringResource(R.string.page_greek)
    TextPage.Symbols -> stringResource(R.string.page_symbols)
}

@Composable
private fun textPageSpokenTitle(page: TextPage): String = when (page) {
    TextPage.Latin -> stringResource(R.string.spoken_page_latin)
    TextPage.Greek -> stringResource(R.string.spoken_page_greek)
    TextPage.Symbols -> stringResource(R.string.spoken_page_symbols)
}

@Composable
private fun localizedAlternateTitle(raw: String): String = when (raw) {
    "− row" -> stringResource(R.string.key_remove_row)
    "− col" -> stringResource(R.string.key_remove_column)
    else -> raw
}

@Composable
private fun alternateLabel(alternate: KeySpec.Alternate): String = when (alternate.title) {
    "− row" -> stringResource(R.string.key_remove_row)
    "− col" -> stringResource(R.string.key_remove_column)
    "ⁿ√□" -> stringResource(R.string.key_nth_root)
    "|□|" -> stringResource(R.string.key_absolute)
    else -> alternate.title
}

@Composable
private fun spokenKeyDescription(spec: KeySpec): String {
    val resources = LocalResources.current
    return when (spec.id) {
        "fraction" -> stringResource(R.string.key_fraction)
        "root" -> stringResource(R.string.key_square_root)
        "power" -> stringResource(R.string.key_power)
        "group" -> stringResource(R.string.key_group)
        "abs" -> stringResource(R.string.key_absolute)
        "log□" -> stringResource(R.string.key_logarithm)
        "addRow" -> stringResource(R.string.key_add_row)
        "removeRow" -> stringResource(R.string.key_remove_row)
        "addColumn" -> stringResource(R.string.key_add_column)
        "removeColumn" -> stringResource(R.string.key_remove_column)
        "column" -> stringResource(R.string.key_column_data)
        "table" -> stringResource(R.string.key_table_data)
        "matrix" -> stringResource(R.string.key_matrix_2x2)
        "matrix3" -> stringResource(R.string.key_matrix_3x3)
        "vector" -> stringResource(R.string.key_vector_3)
        "lim" -> stringResource(R.string.key_limit)
        "d/dx" -> stringResource(R.string.key_derivative)
        "∫" -> stringResource(R.string.key_integral)
        "Σ" -> stringResource(R.string.key_sum)
        "eˣ" -> stringResource(R.string.key_exp_x)
        "identity" -> stringResource(R.string.key_identity_matrix)
        "A⁻¹" -> stringResource(R.string.key_matrix_inverse)
        "Aᵀ" -> stringResource(R.string.key_matrix_transpose)
        "eigvals" -> stringResource(R.string.key_eigenvalues)
        "above" -> stringResource(R.string.key_limit_above)
        "below" -> stringResource(R.string.key_limit_below)
        "⁻¹" -> stringResource(R.string.key_reciprocal_power)
        else -> {
            val action = spec.actions.singleOrNull()
            when (action) {
                is KeyAction.Symbol -> SpokenMath.text(listOf(MathNode.Symbol(action.text)), resources)
                is KeyAction.Literal -> SpokenMath.text(listOf(MathNode.Symbol(action.text)), resources)
                is KeyAction.Function -> SpokenMath.functionWord(action.name, resources)
                else -> spec.id
            }
        }
    }
}
