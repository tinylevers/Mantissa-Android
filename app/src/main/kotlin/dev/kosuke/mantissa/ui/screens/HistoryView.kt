package dev.kosuke.mantissa.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.kosuke.mantissa.R
import dev.kosuke.mantissa.accessibility.SpokenMath
import dev.kosuke.mantissa.core.plainText
import dev.kosuke.mantissa.model.HistoryEntry
import dev.kosuke.mantissa.ui.math.MathView
import dev.kosuke.mantissa.ui.theme.LocalMantissaPalette
import java.text.DateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * History browser (used both as a modal sheet on phone/tablet and as a persistent column on wide displays):
 * search bar, All/Saved filter, day grouping, single-sentence TalkBack row descriptions, star button >= 48dp,
 * tap to reopen, and clear unsaved / clear all.
 */
@Composable
fun HistoryView(
    entries: List<HistoryEntry>,
    onSelect: (HistoryEntry) -> Unit,
    onToggleSaved: (String) -> Unit,
    onDelete: (String) -> Unit,
    onClearUnsaved: () -> Unit,
    onClearAll: () -> Unit,
    onClose: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalMantissaPalette.current
    val locale = LocalConfiguration.current.locales.get(0) ?: Locale.getDefault()
    var query by rememberSaveable { mutableStateOf("") }
    var savedOnly by rememberSaveable { mutableStateOf(false) }

    val filteredEntries = remember(entries, query, savedOnly) {
        val trimmed = query.trim()
        entries.filter { entry ->
            if (savedOnly && !entry.isSaved) return@filter false
            if (trimmed.isEmpty()) return@filter true
            entry.text.contains(trimmed, ignoreCase = true) ||
                entry.lines.joinToString("\n") { it.plainText }.contains(trimmed, ignoreCase = true) ||
                entry.exact.plainText.contains(trimmed, ignoreCase = true) ||
                (entry.decimal?.plainText?.contains(trimmed, ignoreCase = true) == true)
        }
    }

    val groupedDays = remember(filteredEntries) {
        groupEntriesByDay(filteredEntries)
    }

    val hasUnsaved = remember(entries) { entries.any { !it.isSaved } }
    val hasAny = entries.isNotEmpty()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.background),
    ) {
        // Header bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.history_title),
                color = palette.primaryText,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .weight(1f)
                    .semantics { heading() },
            )
            if (onClose != null) {
                TextButton(
                    onClick = onClose,
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Text(
                        text = stringResource(R.string.action_done),
                        color = palette.accentText,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }

        // Search input
        SearchBar(
            query = query,
            onQueryChange = { query = it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
        )

        // All / Saved filter chips + Clear actions
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                label = stringResource(R.string.history_filter_all),
                selected = !savedOnly,
                onClick = { savedOnly = false },
            )
            FilterChip(
                label = stringResource(R.string.history_filter_saved),
                selected = savedOnly,
                onClick = { savedOnly = true },
            )
            Spacer(modifier = Modifier.weight(1f))
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                onClick = onClearUnsaved,
                enabled = hasUnsaved,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            ) {
                Text(
                    text = stringResource(R.string.history_clear_unsaved),
                    color = if (hasUnsaved) palette.supportingText else palette.supportingText.copy(alpha = 0.4f),
                    fontSize = 13.sp,
                )
            }
            TextButton(
                onClick = onClearAll,
                enabled = hasAny,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            ) {
                Text(
                    text = stringResource(R.string.history_clear_all),
                    color = if (hasAny) palette.errorText else palette.errorText.copy(alpha = 0.4f),
                    fontSize = 13.sp,
                )
            }
        }

        HorizontalDivider(color = palette.divider)

        if (filteredEntries.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(
                        if (savedOnly) R.string.history_empty_saved else R.string.history_empty,
                    ),
                    color = palette.supportingText,
                    fontSize = 15.sp,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                for (dayGroup in groupedDays) {
                    item(key = "header_${dayGroup.dayStartMillis}") {
                        DaySectionHeader(
                            dayStartMillis = dayGroup.dayStartMillis,
                            locale = locale,
                        )
                    }
                    items(
                        items = dayGroup.entries,
                        key = { it.id },
                    ) { entry ->
                        HistoryRow(
                            entry = entry,
                            locale = locale,
                            onSelect = { onSelect(entry) },
                            onToggleSaved = { onToggleSaved(entry.id) },
                            onDelete = { onDelete(entry.id) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalMantissaPalette.current
    val placeholder = stringResource(R.string.history_search_placeholder)
    val clearLabel = stringResource(R.string.action_clear)
    val shape = RoundedCornerShape(12.dp)

    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(palette.answerCard)
            .border(1.dp, palette.divider, shape)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(modifier = Modifier.size(16.dp)) {
            val stroke = 1.6.dp.toPx()
            val radius = size.minDimension * 0.34f
            val center = Offset(size.width * 0.40f, size.height * 0.40f)
            drawCircle(
                color = palette.supportingText,
                radius = radius,
                center = center,
                style = Stroke(width = stroke),
            )
            drawLine(
                color = palette.supportingText,
                start = Offset(center.x + radius * 0.7f, center.y + radius * 0.7f),
                end = Offset(size.width * 0.90f, size.height * 0.90f),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 10.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (query.isEmpty()) {
                Text(
                    text = placeholder,
                    color = palette.supportingText,
                    fontSize = 15.sp,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = TextStyle(
                    color = palette.primaryText,
                    fontSize = 15.sp,
                ),
                cursorBrush = SolidColor(palette.accent),
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = placeholder },
            )
        }
        if (query.isNotEmpty()) {
            IconButton(
                onClick = { onQueryChange("") },
                modifier = Modifier
                    .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                    .semantics { contentDescription = clearLabel },
            ) {
                Canvas(modifier = Modifier.size(14.dp)) {
                    val stroke = 1.8.dp.toPx()
                    val pad = size.minDimension * 0.15f
                    drawLine(
                        color = palette.supportingText,
                        start = Offset(pad, pad),
                        end = Offset(size.width - pad, size.height - pad),
                        strokeWidth = stroke,
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        color = palette.supportingText,
                        start = Offset(size.width - pad, pad),
                        end = Offset(pad, size.height - pad),
                        strokeWidth = stroke,
                        cap = StrokeCap.Round,
                    )
                }
            }
        }
    }
}

@Composable
private fun FilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalMantissaPalette.current
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier = Modifier
            .defaultMinSize(minWidth = 64.dp, minHeight = 48.dp)
            .clip(shape)
            .background(if (selected) palette.accentTint else palette.answerCard)
            .border(
                width = 1.dp,
                color = if (selected) palette.accent else palette.divider,
                shape = shape,
            )
            .clickable(
                role = Role.Tab,
                onClickLabel = label,
                onClick = onClick,
            )
            .semantics {
                this.selected = selected
                contentDescription = label
            }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (selected) palette.accentText else palette.primaryText,
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

@Composable
private fun DaySectionHeader(
    dayStartMillis: Long,
    locale: Locale,
) {
    val palette = LocalMantissaPalette.current
    val todayStart = startOfDayOffset(0)
    val yesterdayStart = startOfDayOffset(-1)
    val title = when (dayStartMillis) {
        todayStart -> stringResource(R.string.history_today)
        yesterdayStart -> stringResource(R.string.history_yesterday)
        else -> DateFormat.getDateInstance(DateFormat.MEDIUM, locale).format(Date(dayStartMillis))
    }
    Text(
        text = title,
        color = palette.supportingText,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .padding(top = 6.dp, bottom = 2.dp)
            .semantics { heading() },
    )
}

@Composable
private fun HistoryRow(
    entry: HistoryEntry,
    locale: Locale,
    onSelect: () -> Unit,
    onToggleSaved: () -> Unit,
    onDelete: () -> Unit,
) {
    val palette = LocalMantissaPalette.current
    val spoken = remember(entry, locale) { SpokenMath.text(entry, locale) }
    val starLabel = stringResource(if (entry.isSaved) R.string.history_unsave else R.string.history_save)
    val deleteLabel = stringResource(R.string.history_delete)
    val shape = RoundedCornerShape(14.dp)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.answerCard)
            .border(1.dp, palette.divider, shape)
            .padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Problem + outcome read as one sentence for TalkBack; star & delete are separate controls.
        Column(
            modifier = Modifier
                .weight(1f)
                .clickable(
                    role = Role.Button,
                    onClickLabel = spoken,
                    onClick = onSelect,
                )
                .semantics(mergeDescendants = true) {
                    contentDescription = spoken
                },
        ) {
            Column(
                modifier = Modifier.clearAndSetSemantics {},
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                for (line in entry.lines) {
                    Box(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        MathView(
                            nodes = line,
                            fontSize = 19.sp,
                            color = palette.primaryText,
                            spokenDescription = null,
                        )
                    }
                }
                when {
                    entry.exact.isEmpty() && entry.decimal != null -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(text = "≈", color = palette.supportingText, fontSize = 17.sp)
                            Box(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                                MathView(
                                    nodes = entry.decimal,
                                    fontSize = 20.sp,
                                    color = palette.accentText,
                                    spokenDescription = null,
                                )
                            }
                        }
                    }
                    entry.exact.isEmpty() -> {
                        Text(
                            text = stringResource(R.string.graph_label),
                            color = palette.accentText,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    else -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(text = "=", color = palette.supportingText, fontSize = 17.sp)
                            Box(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                                MathView(
                                    nodes = entry.exact,
                                    fontSize = 20.sp,
                                    color = palette.accentText,
                                    spokenDescription = null,
                                )
                            }
                        }
                    }
                }
            }
        }

        IconButton(
            onClick = onToggleSaved,
            modifier = Modifier
                .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                .semantics { contentDescription = starLabel },
        ) {
            Canvas(modifier = Modifier.size(20.dp)) {
                drawStarIcon(
                    filled = entry.isSaved,
                    color = if (entry.isSaved) palette.starColor else palette.supportingText,
                )
            }
        }

        IconButton(
            onClick = onDelete,
            modifier = Modifier
                .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                .semantics { contentDescription = deleteLabel },
        ) {
            Canvas(modifier = Modifier.size(18.dp)) {
                drawTrashIcon(color = palette.supportingText)
            }
        }
    }
}

private data class DayGroup(
    val dayStartMillis: Long,
    val entries: List<HistoryEntry>,
)

private fun groupEntriesByDay(entries: List<HistoryEntry>): List<DayGroup> {
    val grouped = LinkedHashMap<Long, MutableList<HistoryEntry>>()
    val calendar = Calendar.getInstance()
    for (entry in entries) {
        calendar.timeInMillis = entry.timestampMillis
        calendar.set(Calendar.HOUR_OF_DAY, 0)
        calendar.set(Calendar.MINUTE, 0)
        calendar.set(Calendar.SECOND, 0)
        calendar.set(Calendar.MILLISECOND, 0)
        val dayKey = calendar.timeInMillis
        grouped.getOrPut(dayKey) { ArrayList() }.add(entry)
    }
    return grouped.entries
        .sortedByDescending { it.key }
        .map { DayGroup(dayStartMillis = it.key, entries = it.value) }
}

private fun startOfDayOffset(dayOffset: Int): Long {
    val calendar = Calendar.getInstance()
    calendar.add(Calendar.DAY_OF_YEAR, dayOffset)
    calendar.set(Calendar.HOUR_OF_DAY, 0)
    calendar.set(Calendar.MINUTE, 0)
    calendar.set(Calendar.SECOND, 0)
    calendar.set(Calendar.MILLISECOND, 0)
    return calendar.timeInMillis
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawStarIcon(
    filled: Boolean,
    color: Color,
) {
    val cx = size.width * 0.5f
    val cy = size.height * 0.5f
    val outer = size.minDimension * 0.46f
    val inner = outer * 0.42f
    val path = Path()
    for (i in 0 until 10) {
        val radius = if (i % 2 == 0) outer else inner
        val angle = (-90.0 + i * 36.0) * PI / 180.0
        val x = cx + (radius * cos(angle)).toFloat()
        val y = cy + (radius * sin(angle)).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    if (filled) {
        drawPath(path = path, color = color, style = Fill)
    } else {
        drawPath(
            path = path,
            color = color,
            style = Stroke(width = 1.6.dp.toPx(), join = StrokeJoin.Round),
        )
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawTrashIcon(color: Color) {
    val stroke = 1.5.dp.toPx()
    val w = size.width
    val h = size.height
    // Lid
    drawLine(
        color = color,
        start = Offset(w * 0.16f, h * 0.24f),
        end = Offset(w * 0.84f, h * 0.24f),
        strokeWidth = stroke,
        cap = StrokeCap.Round,
    )
    drawLine(
        color = color,
        start = Offset(w * 0.36f, h * 0.14f),
        end = Offset(w * 0.64f, h * 0.14f),
        strokeWidth = stroke,
        cap = StrokeCap.Round,
    )
    // Bin body
    drawRect(
        color = color,
        topLeft = Offset(w * 0.24f, h * 0.28f),
        size = Size(w * 0.52f, h * 0.58f),
        style = Stroke(width = stroke, join = StrokeJoin.Round),
    )
    // Inner bars
    drawLine(
        color = color,
        start = Offset(w * 0.42f, h * 0.40f),
        end = Offset(w * 0.42f, h * 0.74f),
        strokeWidth = stroke,
        cap = StrokeCap.Round,
    )
    drawLine(
        color = color,
        start = Offset(w * 0.58f, h * 0.40f),
        end = Offset(w * 0.58f, h * 0.74f),
        strokeWidth = stroke,
        cap = StrokeCap.Round,
    )
}
