package dev.kosuke.mantissa.ui.screens

import androidx.compose.runtime.mutableFloatStateOf
import kotlin.math.roundToInt
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Shape
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.animation.core.animate
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.kosuke.mantissa.model.SolutionsDisplay
import dev.kosuke.mantissa.R
import dev.kosuke.mantissa.accessibility.SpokenMath
import dev.kosuke.mantissa.core.MathEditor
import dev.kosuke.mantissa.core.plainText
import dev.kosuke.mantissa.core.text
import dev.kosuke.mantissa.model.HistoryEntry
import dev.kosuke.mantissa.model.HistoryFile
import dev.kosuke.mantissa.model.HistoryFilter
import dev.kosuke.mantissa.model.HistoryGrouping
import dev.kosuke.mantissa.model.HistoryImportError
import dev.kosuke.mantissa.model.HistoryImportException
import dev.kosuke.mantissa.model.HistoryImportResult
import dev.kosuke.mantissa.model.HistoryKind
import dev.kosuke.mantissa.model.HistoryList
import dev.kosuke.mantissa.model.HistorySearch
import dev.kosuke.mantissa.model.HistoryStore
import dev.kosuke.mantissa.model.clampCharacters
import dev.kosuke.mantissa.ui.math.MathView
import dev.kosuke.mantissa.ui.theme.LocalMantissaPalette
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.text.DateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * History browser (used both as a modal sheet on phone/tablet and as a persistent column on wide displays):
 * search bar, Saved/Kind/List filters, Day/Kind grouping, notes & lists management, sharing,
 * SAF JSON backup export/import, single-sentence TalkBack row descriptions with Edit custom action,
 * >= 48dp touch targets, and clear confirmation.
 */
@Composable
fun HistoryView(
    entries: List<HistoryEntry>,
    onSelect: (HistoryEntry) -> Unit,
    onToggleSaved: (String) -> Unit,
    onDelete: (String) -> Unit,
    onClearUnsaved: () -> Unit,
    onClearAll: () -> Unit,
    modifier: Modifier = Modifier,
    onClose: (() -> Unit)? = null,
    lists: List<HistoryList> = emptyList(),
    grouping: HistoryGrouping = HistoryGrouping.Day,
    onGroupingChange: (HistoryGrouping) -> Unit = {},
    onFilterEntries: ((HistoryFilter) -> List<HistoryEntry>)? = null,
    onSetNote: (String?, String) -> Unit = { _, _ -> },
    onAssignToList: (String, String?) -> Unit = { _, _ -> },
    onCreateList: (String) -> HistoryList? = { null },
    onRenameList: (String, String) -> Boolean = { _, _ -> false },
    onDeleteList: (String) -> Unit = {},
    onExportBackup: (() -> ByteArray)? = null,
    onImportBackup: ((ByteArray) -> HistoryImportResult)? = null,
) {
    val palette = LocalMantissaPalette.current
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales.get(0) ?: Locale.getDefault()
    val graphLabel = stringResource(R.string.graph_label)

    var query by rememberSaveable { mutableStateOf("") }
    var savedOnly by rememberSaveable { mutableStateOf(false) }
    var selectedKindRaw by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedListId by rememberSaveable { mutableStateOf<String?>(null) }

    var moreMenuExpanded by remember { mutableStateOf(false) }
    var kindMenuExpanded by remember { mutableStateOf(false) }
    var listMenuExpanded by remember { mutableStateOf(false) }
    var showsClearConfirm by rememberSaveable { mutableStateOf(false) }
    var showsListsDialog by rememberSaveable { mutableStateOf(false) }
    var editingEntryId by rememberSaveable { mutableStateOf<String?>(null) }
    var backupAlert by remember { mutableStateOf<BackupAlert?>(null) }

    val selectedKind = remember(selectedKindRaw) { HistoryKind.fromRawValue(selectedKindRaw) }
    val activeListId = remember(selectedListId, lists) {
        selectedListId?.takeIf { id -> lists.any { it.id == id } }
    }
    LaunchedEffect(lists, selectedListId) {
        if (selectedListId != null && lists.none { it.id == selectedListId }) {
            selectedListId = null
        }
    }

    val filter = remember(query, selectedKind, savedOnly, activeListId) {
        HistoryFilter(
            text = query,
            kind = selectedKind,
            savedOnly = savedOnly,
            listId = activeListId,
        )
    }

    val filteredEntries = remember(entries, lists, filter, onFilterEntries) {
        if (onFilterEntries != null) {
            onFilterEntries(filter)
        } else {
            fallbackFilterEntries(entries, lists, filter)
        }
    }

    val kindCounts = remember(entries, lists, query, savedOnly, activeListId, onFilterEntries) {
        val base = filter.copy(kind = null)
        val matching = if (onFilterEntries != null) {
            onFilterEntries(base)
        } else {
            fallbackFilterEntries(entries, lists, base)
        }
        val counts = LinkedHashMap<HistoryKind, Int>()
        for (entry in matching) {
            val k = resolvedKind(entry)
            counts[k] = (counts[k] ?: 0) + 1
        }
        counts
    }

    val listCounts = remember(entries, lists, query, selectedKind, savedOnly, onFilterEntries) {
        val base = filter.copy(listId = null)
        val matching = if (onFilterEntries != null) {
            onFilterEntries(base)
        } else {
            fallbackFilterEntries(entries, lists, base)
        }
        val counts = LinkedHashMap<String, Int>()
        for (entry in matching) {
            val listId = entry.listId ?: continue
            counts[listId] = (counts[listId] ?: 0) + 1
        }
        counts
    }

    val groupedDays = remember(filteredEntries, grouping) {
        if (grouping == HistoryGrouping.Day) groupEntriesByDay(filteredEntries) else emptyList()
    }
    val groupedKinds = remember(filteredEntries, grouping) {
        if (grouping == HistoryGrouping.Kind) groupEntriesByKind(filteredEntries) else emptyList()
    }

    val listNameById = remember(lists) { lists.associate { it.id to it.name } }
    val totalListCounts = remember(entries) {
        entries.mapNotNull { it.listId }.groupingBy { it }.eachCount()
    }
    val hasUnsaved = remember(entries) { entries.any { !(it.isSaved || it.listId != null) } }
    val coroutineScope = rememberCoroutineScope()
    var isBackupBusy by remember { mutableStateOf(false) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri == null || onExportBackup == null || isBackupBusy) return@rememberLauncherForActivityResult
        isBackupBusy = true
        val appContext = context.applicationContext
        coroutineScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val bytes = onExportBackup()
                    val stream = (
                        runCatching { appContext.contentResolver.openOutputStream(uri, "wt") }.getOrNull()
                            ?: appContext.contentResolver.openOutputStream(uri)
                        ) ?: throw IOException("Unable to open output stream")
                    stream.use { it.write(bytes) }
                }
                backupAlert = BackupAlert.Plain(
                    titleRes = R.string.history_export_success_title,
                    messageRes = R.string.history_export_success_message,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                backupAlert = BackupAlert.Plain(
                    titleRes = R.string.history_export_failed_title,
                    messageRes = R.string.history_export_failed_message,
                )
            } finally {
                isBackupBusy = false
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null || onImportBackup == null || isBackupBusy) return@rememberLauncherForActivityResult
        isBackupBusy = true
        val appContext = context.applicationContext
        coroutineScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    val stream = appContext.contentResolver.openInputStream(uri)
                        ?: throw IOException("Unable to open input stream")
                    val bytes = stream.use { readBoundedBytes(it, HistoryFile.SIZE_LIMIT + 1) }
                    onImportBackup(bytes)
                }
                backupAlert = BackupAlert.ImportSummary(result)
            } catch (e: CancellationException) {
                throw e
            } catch (e: HistoryImportException) {
                val messageRes = when (e.error) {
                    HistoryImportError.NotAHistory -> R.string.history_import_error_not_a_history
                    HistoryImportError.NewerVersion -> R.string.history_import_error_newer_version
                    HistoryImportError.TooLarge -> R.string.history_import_error_too_large
                }
                backupAlert = BackupAlert.Plain(
                    titleRes = R.string.history_import_failed_title,
                    messageRes = messageRes,
                )
            } catch (_: Exception) {
                backupAlert = BackupAlert.Plain(
                    titleRes = R.string.history_import_failed_title,
                    messageRes = R.string.history_import_error_read,
                )
            } finally {
                isBackupBusy = false
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.groupedBackground),
    ) {
        // Header bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.history_title),
                color = palette.primaryText,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .semantics { heading() },
            )

            Box {
                val moreLabel = stringResource(R.string.history_more_actions)
                IconButton(
                    onClick = { moreMenuExpanded = true },
                    modifier = Modifier
                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                        .semantics { contentDescription = moreLabel },
                ) {
                    Canvas(modifier = Modifier.size(18.dp)) {
                        drawOverflowDots(palette.primaryText)
                    }
                }
                DropdownMenu(
                    expanded = moreMenuExpanded,
                    onDismissRequest = { moreMenuExpanded = false },
                    modifier = Modifier.background(palette.groupedCell),
                ) {
                    Text(
                        text = stringResource(R.string.history_group_by),
                        color = palette.supportingText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    )
                    for (option in HistoryGrouping.entries) {
                        val selected = option == grouping
                        val label = stringResource(
                            if (option == HistoryGrouping.Day) {
                                R.string.history_group_day
                            } else {
                                R.string.history_group_kind
                            },
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = if (selected) "✓ $label" else label,
                                    color = if (selected) palette.accentText else palette.primaryText,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                )
                            },
                            onClick = {
                                onGroupingChange(option)
                                moreMenuExpanded = false
                            },
                        )
                    }
                    HorizontalDivider(color = palette.divider)
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = stringResource(R.string.history_lists_menu),
                                color = palette.primaryText,
                            )
                        },
                        onClick = {
                            moreMenuExpanded = false
                            showsListsDialog = true
                        },
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = stringResource(R.string.history_share_shown),
                                color = if (filteredEntries.isNotEmpty()) {
                                    palette.primaryText
                                } else {
                                    palette.supportingText.copy(alpha = 0.5f)
                                },
                            )
                        },
                        enabled = filteredEntries.isNotEmpty(),
                        onClick = {
                            moreMenuExpanded = false
                            val title = activeListId?.let { listNameById[it] }
                            val text = formatShareEntries(
                                entries = filteredEntries,
                                title = title,
                                graphLabel = graphLabel,
                            )
                            sharePlainText(context, text)
                        },
                    )
                    if (onExportBackup != null || onImportBackup != null) {
                        HorizontalDivider(color = palette.divider)
                    }
                    if (onExportBackup != null) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = stringResource(R.string.history_export),
                                    color = if (!isBackupBusy) {
                                        palette.primaryText
                                    } else {
                                        palette.supportingText.copy(alpha = 0.5f)
                                    },
                                )
                            },
                            enabled = !isBackupBusy,
                            onClick = {
                                moreMenuExpanded = false
                                if (!isBackupBusy) {
                                    try {
                                        exportLauncher.launch("Mantissa history.json")
                                    } catch (_: ActivityNotFoundException) {
                                        backupAlert = BackupAlert.Plain(
                                            titleRes = R.string.history_export_failed_title,
                                            messageRes = R.string.history_export_failed_message,
                                        )
                                    }
                                }
                            },
                        )
                    }
                    if (onImportBackup != null) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = stringResource(R.string.history_import),
                                    color = if (!isBackupBusy) {
                                        palette.primaryText
                                    } else {
                                        palette.supportingText.copy(alpha = 0.5f)
                                    },
                                )
                            },
                            enabled = !isBackupBusy,
                            onClick = {
                                moreMenuExpanded = false
                                if (!isBackupBusy) {
                                    try {
                                        importLauncher.launch(
                                            arrayOf("application/json", "text/plain", "*/*"),
                                        )
                                    } catch (_: ActivityNotFoundException) {
                                        backupAlert = BackupAlert.Plain(
                                            titleRes = R.string.history_import_failed_title,
                                            messageRes = R.string.history_import_error_read,
                                        )
                                    }
                                }
                            },
                        )
                    }
                }
            }

            if (onClose != null) {
                TextButton(
                    onClick = onClose,
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Text(
                        text = stringResource(R.string.action_done),
                        color = palette.accentText,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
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

        // Horizontal filter chip row: Saved + All kinds + All lists
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                label = stringResource(R.string.history_filter_saved),
                selected = savedOnly,
                onClick = { savedOnly = !savedOnly },
            )

            // Kind filter dropdown
            Box {
                val kindChipText = if (selectedKind != null) {
                    "${kindLabel(selectedKind)} ▾"
                } else {
                    "${stringResource(R.string.history_filter_all_kinds)} ▾"
                }
                val kindAccessibility = stringResource(R.string.history_filter_kind_label)
                FilterDropdownChip(
                    label = kindChipText,
                    accessibilityLabel = kindAccessibility,
                    active = selectedKind != null,
                    onClick = { kindMenuExpanded = true },
                )
                DropdownMenu(
                    expanded = kindMenuExpanded,
                    onDismissRequest = { kindMenuExpanded = false },
                    modifier = Modifier.background(palette.groupedCell),
                ) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = stringResource(R.string.history_filter_all_kinds),
                                color = if (selectedKind == null) palette.accentText else palette.primaryText,
                                fontWeight = if (selectedKind == null) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        },
                        onClick = {
                            selectedKindRaw = null
                            kindMenuExpanded = false
                        },
                    )
                    HorizontalDivider(color = palette.divider)
                    for (kind in HistoryKind.entries) {
                        val count = kindCounts[kind] ?: 0
                        val selected = selectedKind == kind
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = kindLabel(kind),
                                    color = if (selected) palette.accentText else palette.primaryText,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                )
                            },
                            trailingIcon = {
                                Text(
                                    text = count.toString(),
                                    color = palette.supportingText,
                                    fontSize = 13.sp,
                                )
                            },
                            onClick = {
                                selectedKindRaw = kind.rawValue
                                kindMenuExpanded = false
                            },
                        )
                    }
                }
            }

            // List filter dropdown
            Box {
                val selectedListName = activeListId?.let { listNameById[it] }
                val listChipText = if (selectedListName != null) {
                    "$selectedListName ▾"
                } else {
                    "${stringResource(R.string.history_filter_all_lists)} ▾"
                }
                val listAccessibility = stringResource(R.string.history_filter_list_label)
                FilterDropdownChip(
                    label = listChipText,
                    accessibilityLabel = listAccessibility,
                    active = activeListId != null,
                    onClick = { listMenuExpanded = true },
                )
                DropdownMenu(
                    expanded = listMenuExpanded,
                    onDismissRequest = { listMenuExpanded = false },
                    modifier = Modifier.background(palette.groupedCell),
                ) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = stringResource(R.string.history_filter_all_lists),
                                color = if (activeListId == null) palette.accentText else palette.primaryText,
                                fontWeight = if (activeListId == null) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        },
                        onClick = {
                            selectedListId = null
                            listMenuExpanded = false
                        },
                    )
                    HorizontalDivider(color = palette.divider)
                    if (lists.isEmpty()) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = stringResource(R.string.history_lists_empty),
                                    color = palette.supportingText,
                                )
                            },
                            enabled = false,
                            onClick = {},
                        )
                    } else {
                        for (list in lists) {
                            val count = listCounts[list.id] ?: 0
                            val selected = activeListId == list.id
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = list.name,
                                        color = if (selected) palette.accentText else palette.primaryText,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                trailingIcon = {
                                    Text(
                                        text = count.toString(),
                                        color = palette.supportingText,
                                        fontSize = 13.sp,
                                    )
                                },
                                onClick = {
                                    selectedListId = list.id
                                    listMenuExpanded = false
                                },
                            )
                        }
                    }
                }
            }
        }

        // Active-filter match count line
        if (filter.isActive) {
            Text(
                text = stringResource(
                    R.string.history_filter_count,
                    filteredEntries.size,
                    entries.size,
                ),
                color = palette.supportingText,
                fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }

        HorizontalDivider(color = palette.divider)

        if (filteredEntries.isEmpty()) {
            val isOnlySavedFilter = filter.savedOnly &&
                filter.kind == null &&
                filter.listId == null &&
                HistorySearch.terms(filter.text).isEmpty()
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val (title, description) = when {
                        entries.isEmpty() -> R.string.history_empty to R.string.history_empty_description
                        isOnlySavedFilter -> R.string.history_empty_saved to R.string.history_empty_saved_description
                        else -> R.string.history_empty_matches to R.string.history_empty_matches_description
                    }
                    Text(
                        text = stringResource(title),
                        color = palette.primaryText,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = stringResource(description),
                        color = palette.supportingText,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center,
                    )
                    if (entries.isNotEmpty() && !isOnlySavedFilter) {
                        TextButton(
                            onClick = {
                                query = ""
                                savedOnly = false
                                selectedKindRaw = null
                                selectedListId = null
                            },
                            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.history_clear_filters),
                                color = palette.accentText,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (grouping == HistoryGrouping.Day) {
                    for (dayGroup in groupedDays) {
                        item(key = "day_${dayGroup.dayStartMillis}") {
                            DaySectionHeader(
                                dayStartMillis = dayGroup.dayStartMillis,
                                locale = locale,
                            )
                        }
                        items(
                            items = dayGroup.entries,
                            key = { it.id },
                        ) { entry ->
                            val rowListName = entry.listId?.let { listNameById[it] }
                            HistoryRow(
                                entry = entry,
                                listName = rowListName,
                                locale = locale,
                                onSelect = { onSelect(entry) },
                                onToggleSaved = { onToggleSaved(entry.id) },
                                onEdit = { editingEntryId = entry.id },
                                onShare = { sharePlainText(context, entry.shareLine(graphLabel)) },
                                onDelete = { onDelete(entry.id) },
                            )
                        }
                    }
                } else {
                    for (kindGroup in groupedKinds) {
                        item(key = "kind_${kindGroup.kind.rawValue}") {
                            SectionHeader(title = kindLabel(kindGroup.kind))
                        }
                        items(
                            items = kindGroup.entries,
                            key = { it.id },
                        ) { entry ->
                            val rowListName = entry.listId?.let { listNameById[it] }
                            HistoryRow(
                                entry = entry,
                                listName = rowListName,
                                locale = locale,
                                onSelect = { onSelect(entry) },
                                onToggleSaved = { onToggleSaved(entry.id) },
                                onEdit = { editingEntryId = entry.id },
                                onShare = { sharePlainText(context, entry.shareLine(graphLabel)) },
                                onDelete = { onDelete(entry.id) },
                            )
                        }
                    }
                }
            }
        }

        // Clear history sits under the list, as on iOS.
        HorizontalDivider(color = palette.divider)
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            TextButton(
                onClick = { showsClearConfirm = true },
                enabled = hasUnsaved,
                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
            ) {
                Text(
                    text = stringResource(R.string.history_clear),
                    color = if (hasUnsaved) palette.errorText else palette.errorText.copy(alpha = 0.4f),
                    fontSize = 13.sp,
                    maxLines = 1,
                )
            }
        }
    }

    if (showsClearConfirm) {
        AlertDialog(
            onDismissRequest = { showsClearConfirm = false },
            containerColor = palette.groupedCell,
            title = {
                Text(
                    text = stringResource(R.string.history_clear_title),
                    color = palette.primaryText,
                    fontWeight = FontWeight.SemiBold,
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.history_clear_message),
                    color = palette.supportingText,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showsClearConfirm = false
                        onClearUnsaved()
                    },
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Text(
                        text = stringResource(R.string.action_clear),
                        color = palette.errorText,
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showsClearConfirm = false },
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Text(
                        text = stringResource(R.string.action_cancel),
                        color = palette.accentText,
                    )
                }
            },
        )
    }

    val editingEntry = editingEntryId?.let { targetId -> entries.firstOrNull { it.id == targetId } }
    LaunchedEffect(editingEntryId, editingEntry) {
        if (editingEntryId != null && editingEntry == null) {
            editingEntryId = null
        }
    }
    if (editingEntry != null) {
        HistoryEntryEditorDialog(
            entry = editingEntry,
            lists = lists,
            graphLabel = graphLabel,
            onDismiss = { editingEntryId = null },
            onSaveNote = { note -> onSetNote(note, editingEntry.id) },
            onAssignToList = { listId -> onAssignToList(editingEntry.id, listId) },
            onCreateList = onCreateList,
            onToggleSaved = { onToggleSaved(editingEntry.id) },
            onShare = { sharedLine -> sharePlainText(context, sharedLine) },
            onDelete = {
                onDelete(editingEntry.id)
                editingEntryId = null
            },
        )
    }

    if (showsListsDialog) {
        HistoryListsDialog(
            lists = lists,
            countInList = { listId -> totalListCounts[listId] ?: 0 },
            onCreateList = onCreateList,
            onRenameList = onRenameList,
            onDeleteList = onDeleteList,
            onDismiss = { showsListsDialog = false },
        )
    }

    backupAlert?.let { alert ->
        val alertTitle = when (alert) {
            is BackupAlert.Plain -> stringResource(alert.titleRes)
            is BackupAlert.ImportSummary -> stringResource(R.string.history_import_title)
        }
        val alertMessage = when (alert) {
            is BackupAlert.Plain -> stringResource(alert.messageRes)
            is BackupAlert.ImportSummary -> stringResource(
                R.string.history_import_summary,
                alert.result.added,
                alert.result.alreadyThere,
                alert.result.listsAdded,
            )
        }
        AlertDialog(
            onDismissRequest = { backupAlert = null },
            containerColor = palette.groupedCell,
            title = {
                Text(
                    text = alertTitle,
                    color = palette.primaryText,
                    fontWeight = FontWeight.SemiBold,
                )
            },
            text = {
                Text(
                    text = alertMessage,
                    color = palette.supportingText,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = { backupAlert = null },
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Text(
                        text = stringResource(R.string.action_ok),
                        color = palette.accentText,
                    )
                }
            },
        )
    }
}

private sealed class BackupAlert {
    data class Plain(val titleRes: Int, val messageRes: Int) : BackupAlert()
    data class ImportSummary(val result: HistoryImportResult) : BackupAlert()
}

@Composable
private fun SearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalMantissaPalette.current
    val placeholder = stringResource(R.string.history_search_placeholder)
    val searchDescription = stringResource(R.string.history_search_description)
    val clearLabel = stringResource(R.string.action_clear)
    val shape = RoundedCornerShape(12.dp)

    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(palette.groupedCell)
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
                .weight(1f)
                .heightIn(min = 48.dp)
                .semantics { contentDescription = searchDescription },
            decorationBox = { innerTextField ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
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
                    innerTextField()
                }
            },
        )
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
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clip(shape)
            .background(if (selected) palette.accentTint else palette.groupedCell)
            .border(
                width = 1.dp,
                color = if (selected) palette.accent else palette.divider,
                shape = shape,
            )
            .clickable(
                role = Role.Checkbox,
                onClickLabel = label,
                onClick = onClick,
            )
            .semantics {
                this.selected = selected
                contentDescription = label
            }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (selected) palette.accentText else palette.primaryText,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
        )
    }
}

@Composable
private fun FilterDropdownChip(
    label: String,
    accessibilityLabel: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalMantissaPalette.current
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier = Modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clip(shape)
            .background(if (active) palette.accentTint else palette.groupedCell)
            .border(
                width = 1.dp,
                color = if (active) palette.accent else palette.divider,
                shape = shape,
            )
            .clickable(
                role = Role.DropdownList,
                onClickLabel = accessibilityLabel,
                onClick = onClick,
            )
            .semantics {
                this.selected = active
                contentDescription = "$accessibilityLabel: $label"
            }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (active) palette.accentText else palette.primaryText,
            fontSize = 13.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun DaySectionHeader(
    dayStartMillis: Long,
    locale: Locale,
) {
    val todayStart = startOfDayOffset(0)
    val yesterdayStart = startOfDayOffset(-1)
    val title = when (dayStartMillis) {
        todayStart -> stringResource(R.string.history_today)
        yesterdayStart -> stringResource(R.string.history_yesterday)
        else -> DateFormat.getDateInstance(DateFormat.MEDIUM, locale).format(Date(dayStartMillis))
    }
    SectionHeader(title = title)
}

@Composable
private fun SectionHeader(title: String) {
    val palette = LocalMantissaPalette.current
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

private val SwipeEditColor = Color(0xFF5856D6)
private val SwipeDeleteColor = Color(0xFFD70015)
private val SwipeButtonWidth = 76.dp

private class SwipeAction(val label: String, val color: Color, val onClick: () -> Unit)

/**
 * The swipe actions of a row, as in a list on iOS: swiping reveals buttons behind the row, and swiping most of the way
 * across performs the outermost one at once. [end] is listed from the inside out.
 */
@Composable
private fun SwipeActionsRow(
    shape: Shape,
    start: SwipeAction,
    end: List<SwipeAction>,
    content: @Composable () -> Unit,
) {
    val buttonPx = with(LocalDensity.current) { SwipeButtonWidth.toPx() }
    var offset by remember { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()
    var width by remember { mutableIntStateOf(0) }
    val endPx = buttonPx * end.size

    suspend fun slideTo(target: Float) {
        animate(offset, target) { value, _ -> offset = value }
    }

    fun close() {
        scope.launch { slideTo(0f) }
    }

    suspend fun settle(velocity: Float) {
        val x = offset
        val full = width * 0.6f
        // Where a flick would carry the row, so that a short quick swipe opens it too.
        val flung = x + velocity * 0.1f
        when {
            x > full -> {
                slideTo(0f)
                start.onClick()
            }
            x > 0f && flung > buttonPx / 2 -> slideTo(buttonPx)
            -x > maxOf(full, endPx) -> {
                end.last().onClick()
                slideTo(0f)
            }
            x < 0f && -flung > endPx / 2 -> slideTo(-endPx)
            else -> slideTo(0f)
        }
    }

    Box(modifier = Modifier.fillMaxWidth().onSizeChanged { width = it.width }.clip(shape)) {
        val x = offset
        if (x != 0f) {
            Row(
                modifier = Modifier.matchParentSize(),
                horizontalArrangement = if (x > 0f) Arrangement.Start else Arrangement.End,
            ) {
                for (action in if (x > 0f) listOf(start) else end) {
                    Box(
                        modifier = Modifier
                            .width(SwipeButtonWidth)
                            .fillMaxHeight()
                            .background(action.color)
                            .clickable(role = Role.Button) {
                                close()
                                action.onClick()
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(text = action.label, color = Color.White, fontSize = 13.sp, textAlign = TextAlign.Center)
                    }
                }
            }
        }
        Box(
            modifier = Modifier
                .offset { IntOffset(offset.roundToInt(), 0) }
                .draggable(
                    orientation = Orientation.Horizontal,
                    state = rememberDraggableState { delta ->
                        offset = (offset + delta).coerceIn(-width.toFloat(), width.toFloat())
                    },
                    onDragStopped = { velocity -> settle(velocity) },
                ),
        ) {
            content()
            // While the buttons are showing, a tap on the row puts them away.
            if (x != 0f) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .pointerInput(Unit) { detectTapGestures { close() } },
                )
            }
        }
    }
}

/** Sideways scrolling for a formula that does not fit; one that fits leaves the drag to the row. */
@Composable
private fun Modifier.scrollsIfLong(): Modifier {
    val state = rememberScrollState()
    return horizontalScroll(state, enabled = state.maxValue > 0)
}

@Composable
private fun HistoryRow(
    entry: HistoryEntry,
    listName: String?,
    locale: Locale,
    onSelect: () -> Unit,
    onToggleSaved: () -> Unit,
    onEdit: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
    val palette = LocalMantissaPalette.current
    val resources = LocalResources.current
    val spoken = remember(entry, locale, listName, resources) { SpokenMath.text(entry, resources, listName) }
    val starLabel = stringResource(if (entry.isSaved) R.string.history_unsave else R.string.history_save)
    val editLabel = stringResource(R.string.history_edit)
    val shareLabel = stringResource(R.string.history_share)
    val deleteLabel = stringResource(R.string.history_delete_button)
    val shape = RoundedCornerShape(14.dp)
    val haptics = LocalHapticFeedback.current
    var showsMenu by remember { mutableStateOf(false) }

    SwipeActionsRow(
        shape = shape,
        start = SwipeAction(starLabel, palette.accent, onToggleSaved),
        end = listOf(SwipeAction(editLabel, SwipeEditColor, onEdit), SwipeAction(deleteLabel, SwipeDeleteColor, onDelete)),
    ) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.groupedCell)
            .border(1.dp, palette.divider, shape)
            .padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Problem + outcome + note + list read as one sentence for TalkBack, with Edit custom action.
        Column(
            modifier = Modifier
                .weight(1f)
                .combinedClickable(
                    role = Role.Button,
                    onClickLabel = spoken,
                    onClick = onSelect,
                    onLongClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        showsMenu = true
                    },
                )
                .semantics(mergeDescendants = true) {
                    contentDescription = spoken
                    customActions = listOf(editLabel to onEdit, shareLabel to onShare, deleteLabel to onDelete)
                        .map { (label, action) ->
                            CustomAccessibilityAction(label) {
                                action()
                                true
                            }
                        }
                },
        ) {
            Column(
                modifier = Modifier.clearAndSetSemantics {},
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                for (line in entry.lines) {
                    Box(modifier = Modifier.scrollsIfLong()) {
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
                            Box(modifier = Modifier.scrollsIfLong()) {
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
                            Box(modifier = Modifier.scrollsIfLong()) {
                                MathView(
                                    nodes = remember(entry.exact) { SolutionsDisplay.joiningWords(entry.exact) },
                                    fontSize = 20.sp,
                                    color = palette.accentText,
                                    spokenDescription = null,
                                )
                            }
                        }
                    }
                }
                entry.note?.takeIf { it.isNotBlank() }?.let { note ->
                    Text(
                        text = note,
                        color = palette.supportingText,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                listName?.takeIf { it.isNotBlank() }?.let { name ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(palette.accentTint)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = name,
                            color = palette.accentText,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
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

    }
        DropdownMenu(
            expanded = showsMenu,
            onDismissRequest = { showsMenu = false },
            modifier = Modifier.background(palette.groupedCell),
        ) {
            val items = listOf(
                editLabel to onEdit,
                starLabel to onToggleSaved,
                shareLabel to onShare,
                deleteLabel to onDelete,
            )
            for ((label, action) in items) {
                DropdownMenuItem(
                    text = {
                        Text(
                            text = label,
                            color = if (label == deleteLabel) palette.errorText else palette.primaryText,
                        )
                    },
                    onClick = {
                        showsMenu = false
                        action()
                    },
                )
            }
        }
    }
}

@Composable
private fun HistoryEntryEditorDialog(
    entry: HistoryEntry,
    lists: List<HistoryList>,
    graphLabel: String,
    onDismiss: () -> Unit,
    onSaveNote: (String?) -> Unit,
    onAssignToList: (String?) -> Unit,
    onCreateList: (String) -> HistoryList?,
    onToggleSaved: () -> Unit,
    onShare: (String) -> Unit,
    onDelete: () -> Unit,
) {
    val palette = LocalMantissaPalette.current
    var noteDraft by rememberSaveable(entry.id) { mutableStateOf(entry.note ?: "") }
    var showsNewListDialog by rememberSaveable { mutableStateOf(false) }
    var showsDeleteConfirm by rememberSaveable { mutableStateOf(false) }

    val closeAndCommit = {
        onSaveNote(noteDraft)
        onDismiss()
    }

    Dialog(
        onDismissRequest = closeAndCommit,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                modifier = Modifier
                    .widthIn(max = 480.dp)
                    .fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = palette.groupedBackground,
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.history_editor_title),
                            color = palette.primaryText,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .weight(1f)
                                .semantics { heading() },
                        )
                        TextButton(
                            onClick = closeAndCommit,
                            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.action_done),
                                color = palette.accentText,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }

                    HorizontalDivider(color = palette.divider)

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState())
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        // Problem summary
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(palette.groupedCell)
                                .border(1.dp, palette.divider, RoundedCornerShape(12.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            for (line in entry.lines) {
                                Box(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                                    MathView(
                                        nodes = line,
                                        fontSize = 18.sp,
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
                                        Text(text = "≈", color = palette.supportingText, fontSize = 16.sp)
                                        Box(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                                            MathView(
                                                nodes = entry.decimal,
                                                fontSize = 19.sp,
                                                color = palette.accentText,
                                                spokenDescription = null,
                                            )
                                        }
                                    }
                                }
                                entry.exact.isEmpty() -> {
                                    Text(
                                        text = graphLabel,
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
                                        Text(text = "=", color = palette.supportingText, fontSize = 16.sp)
                                        Box(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                                            MathView(
                                                nodes = remember(entry.exact) { SolutionsDisplay.joiningWords(entry.exact) },
                                                fontSize = 19.sp,
                                                color = palette.accentText,
                                                spokenDescription = null,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Note editor clamped to HistoryStore.NOTE_LIMIT (200 chars)
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.history_note_label),
                                    color = palette.supportingText,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = "${noteDraft.length}/${HistoryStore.NOTE_LIMIT}",
                                    color = palette.supportingText,
                                    fontSize = 12.sp,
                                )
                            }
                            val notePlaceholder = stringResource(R.string.history_note_placeholder)
                            BasicTextField(
                                value = noteDraft,
                                onValueChange = { incoming ->
                                    val sanitized = incoming
                                        .replace("\r\n", " ")
                                        .replace('\r', ' ')
                                        .replace('\n', ' ')
                                    noteDraft = clampCharacters(sanitized, HistoryStore.NOTE_LIMIT)
                                },
                                textStyle = TextStyle(
                                    color = palette.primaryText,
                                    fontSize = 15.sp,
                                ),
                                cursorBrush = SolidColor(palette.accent),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 76.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(palette.groupedCell)
                                    .border(1.dp, palette.divider, RoundedCornerShape(12.dp))
                                    .semantics { contentDescription = notePlaceholder },
                                decorationBox = { innerTextField ->
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        contentAlignment = Alignment.TopStart,
                                    ) {
                                        if (noteDraft.isEmpty()) {
                                            Text(
                                                text = notePlaceholder,
                                                color = palette.supportingText,
                                                fontSize = 15.sp,
                                            )
                                        }
                                        innerTextField()
                                    }
                                },
                            )
                        }

                        // Saved switch
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(palette.groupedCell)
                                    .border(1.dp, palette.divider, RoundedCornerShape(12.dp))
                                    .toggleable(
                                        value = entry.isSaved,
                                        enabled = entry.listId == null,
                                        role = Role.Switch,
                                        onValueChange = { onToggleSaved() },
                                    )
                                    .padding(horizontal = 14.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.history_saved_switch),
                                    color = palette.primaryText,
                                    fontSize = 15.sp,
                                    modifier = Modifier.weight(1f),
                                )
                                Switch(
                                    checked = entry.isSaved,
                                    onCheckedChange = null,
                                    enabled = entry.listId == null,
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = Color.White,
                                        checkedTrackColor = palette.accent,
                                    ),
                                )
                            }
                            if (entry.listId != null) {
                                Text(
                                    text = stringResource(R.string.history_saved_in_list_footer),
                                    color = palette.supportingText,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(horizontal = 4.dp),
                                )
                            }
                        }

                        // List selector
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = stringResource(R.string.history_list_label),
                                color = palette.supportingText,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(palette.groupedCell)
                                    .border(1.dp, palette.divider, RoundedCornerShape(12.dp)),
                            ) {
                                ListChoiceRow(
                                    label = stringResource(R.string.history_list_none),
                                    selected = entry.listId == null,
                                    onClick = { onAssignToList(null) },
                                )
                                for (list in lists) {
                                    HorizontalDivider(color = palette.divider)
                                    ListChoiceRow(
                                        label = list.name,
                                        selected = entry.listId == list.id,
                                        onClick = { onAssignToList(list.id) },
                                    )
                                }
                                HorizontalDivider(color = palette.divider)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .clickable(
                                            role = Role.Button,
                                            onClick = { showsNewListDialog = true },
                                        )
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = stringResource(R.string.history_new_list),
                                        color = palette.accentText,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Medium,
                                    )
                                }
                            }
                        }

                        // Share & Delete actions
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            TextButton(
                                onClick = {
                                    onSaveNote(noteDraft)
                                    val cleanedNote = HistoryStore.cleaned(noteDraft, HistoryStore.NOTE_LIMIT)
                                    onShare(entry.copy(note = cleanedNote).shareLine(graphLabel))
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.history_share),
                                    color = palette.accentText,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                            TextButton(
                                onClick = { showsDeleteConfirm = true },
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.history_delete_button),
                                    color = palette.errorText,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showsNewListDialog) {
        ListNameDialog(
            title = stringResource(R.string.history_list_new_title),
            confirmLabel = stringResource(R.string.action_create),
            initialName = "",
            existingNames = lists.map { it.name },
            onDismiss = { showsNewListDialog = false },
            onConfirm = { name ->
                val created = onCreateList(name)
                if (created != null) {
                    onAssignToList(created.id)
                }
                showsNewListDialog = false
            },
        )
    }

    if (showsDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showsDeleteConfirm = false },
            containerColor = palette.groupedCell,
            title = {
                Text(
                    text = stringResource(R.string.history_delete_confirm_title),
                    color = palette.primaryText,
                    fontWeight = FontWeight.SemiBold,
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.history_delete_confirm_message),
                    color = palette.supportingText,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showsDeleteConfirm = false
                        onDelete()
                    },
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Text(
                        text = stringResource(R.string.history_delete_button),
                        color = palette.errorText,
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showsDeleteConfirm = false },
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Text(
                        text = stringResource(R.string.action_cancel),
                        color = palette.accentText,
                    )
                }
            },
        )
    }
}

@Composable
private fun ListChoiceRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalMantissaPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(
                role = Role.RadioButton,
                onClickLabel = label,
                onClick = onClick,
            )
            .semantics { this.selected = selected }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = if (selected) palette.accentText else palette.primaryText,
            fontSize = 15.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            Text(
                text = "✓",
                color = palette.accentText,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun HistoryListsDialog(
    lists: List<HistoryList>,
    countInList: (String) -> Int,
    onCreateList: (String) -> HistoryList?,
    onRenameList: (String, String) -> Boolean,
    onDeleteList: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalMantissaPalette.current
    var showsNewDialog by rememberSaveable { mutableStateOf(false) }
    var renamingListId by rememberSaveable { mutableStateOf<String?>(null) }
    var deletingListId by rememberSaveable { mutableStateOf<String?>(null) }
    val renamingList = renamingListId?.let { id -> lists.firstOrNull { it.id == id } }
    val deletingList = deletingListId?.let { id -> lists.firstOrNull { it.id == id } }
    LaunchedEffect(lists, renamingListId) {
        if (renamingListId != null && lists.none { it.id == renamingListId }) {
            renamingListId = null
        }
    }
    LaunchedEffect(lists, deletingListId) {
        if (deletingListId != null && lists.none { it.id == deletingListId }) {
            deletingListId = null
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                modifier = Modifier
                    .widthIn(max = 480.dp)
                    .fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = palette.groupedBackground,
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.history_lists_title),
                            color = palette.primaryText,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .weight(1f)
                                .semantics { heading() },
                        )
                        TextButton(
                            onClick = onDismiss,
                            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.action_done),
                                color = palette.accentText,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }

                    HorizontalDivider(color = palette.divider)

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState())
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (lists.isEmpty()) {
                            Text(
                                text = stringResource(R.string.history_lists_empty),
                                color = palette.supportingText,
                                fontSize = 15.sp,
                            )
                        } else {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(palette.groupedCell)
                                    .border(1.dp, palette.divider, RoundedCornerShape(12.dp)),
                            ) {
                                val deleteListDesc = stringResource(R.string.history_delete_list)
                                lists.forEachIndexed { index, list ->
                                    if (index > 0) HorizontalDivider(color = palette.divider)
                                    val count = countInList(list.id)
                                    val countText = if (count == 1) {
                                        stringResource(R.string.history_list_row_count_one)
                                    } else {
                                        stringResource(R.string.history_list_row_count, count)
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 52.dp)
                                            .clickable(
                                                role = Role.Button,
                                                onClickLabel = list.name,
                                                onClick = { renamingListId = list.id },
                                            )
                                            .padding(start = 14.dp, top = 6.dp, end = 4.dp, bottom = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = list.name,
                                                color = palette.primaryText,
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = countText,
                                                color = palette.supportingText,
                                                fontSize = 12.sp,
                                            )
                                        }
                                        IconButton(
                                            onClick = { deletingListId = list.id },
                                            modifier = Modifier
                                                .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                                .semantics { contentDescription = "$deleteListDesc: ${list.name}" },
                                        ) {
                                            Canvas(modifier = Modifier.size(18.dp)) {
                                                drawTrashIcon(color = palette.supportingText)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        TextButton(
                            onClick = { showsNewDialog = true },
                            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.history_new_list),
                                color = palette.accentText,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }

                        Text(
                            text = stringResource(R.string.history_lists_footer),
                            color = palette.supportingText,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                        )
                    }
                }
            }
        }
    }

    if (showsNewDialog) {
        ListNameDialog(
            title = stringResource(R.string.history_list_new_title),
            confirmLabel = stringResource(R.string.action_create),
            initialName = "",
            existingNames = lists.map { it.name },
            onDismiss = { showsNewDialog = false },
            onConfirm = { name ->
                onCreateList(name)
                showsNewDialog = false
            },
        )
    }

    renamingList?.let { target ->
        ListNameDialog(
            title = stringResource(R.string.history_list_rename_title),
            confirmLabel = stringResource(R.string.action_save),
            initialName = target.name,
            existingNames = lists.filter { it.id != target.id }.map { it.name },
            onDismiss = { renamingListId = null },
            onConfirm = { newName ->
                onRenameList(target.id, newName)
                renamingListId = null
            },
        )
    }

    deletingList?.let { target ->
        AlertDialog(
            onDismissRequest = { deletingListId = null },
            containerColor = palette.groupedCell,
            title = {
                Text(
                    text = stringResource(R.string.history_list_delete_title, target.name),
                    color = palette.primaryText,
                    fontWeight = FontWeight.SemiBold,
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.history_list_delete_message),
                    color = palette.supportingText,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteList(target.id)
                        deletingListId = null
                    },
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Text(
                        text = stringResource(R.string.history_delete_button),
                        color = palette.errorText,
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { deletingListId = null },
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Text(
                        text = stringResource(R.string.action_cancel),
                        color = palette.accentText,
                    )
                }
            },
        )
    }
}

@Composable
private fun ListNameDialog(
    title: String,
    confirmLabel: String,
    initialName: String,
    existingNames: List<String>,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val palette = LocalMantissaPalette.current
    var name by rememberSaveable(initialName) { mutableStateOf(initialName) }
    val cleaned = HistoryStore.cleaned(name, HistoryStore.LIST_NAME_LIMIT)
    val isDuplicate = cleaned != null && existingNames.any { it.equals(cleaned, ignoreCase = true) }
    val canSubmit = cleaned != null && !isDuplicate
    val placeholder = stringResource(R.string.history_list_name_placeholder)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.groupedCell,
        title = {
            Text(
                text = title,
                color = palette.primaryText,
                fontWeight = FontWeight.SemiBold,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BasicTextField(
                    value = name,
                    onValueChange = { incoming ->
                        val sanitized = incoming
                            .replace("\r\n", " ")
                            .replace('\r', ' ')
                            .replace('\n', ' ')
                        name = clampCharacters(sanitized, HistoryStore.LIST_NAME_LIMIT)
                    },
                    singleLine = true,
                    textStyle = TextStyle(
                        color = palette.primaryText,
                        fontSize = 15.sp,
                    ),
                    cursorBrush = SolidColor(palette.accent),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.groupedBackground)
                        .border(1.dp, palette.divider, RoundedCornerShape(10.dp))
                        .semantics { contentDescription = placeholder },
                    decorationBox = { innerTextField ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            if (name.isEmpty()) {
                                Text(
                                    text = placeholder,
                                    color = palette.supportingText,
                                    fontSize = 15.sp,
                                )
                            }
                            innerTextField()
                        }
                    },
                )
                if (isDuplicate) {
                    Text(
                        text = stringResource(R.string.history_list_name_exists),
                        color = palette.errorText,
                        fontSize = 12.sp,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { if (cleaned != null && !isDuplicate) onConfirm(cleaned) },
                enabled = canSubmit,
                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
            ) {
                Text(
                    text = confirmLabel,
                    color = if (canSubmit) palette.accentText else palette.supportingText.copy(alpha = 0.4f),
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
            ) {
                Text(
                    text = stringResource(R.string.action_cancel),
                    color = palette.supportingText,
                )
            }
        },
    )
}

@Composable
private fun kindLabel(kind: HistoryKind): String = when (kind) {
    HistoryKind.Arithmetic -> stringResource(R.string.history_kind_arithmetic)
    HistoryKind.Algebra -> stringResource(R.string.history_kind_algebra)
    HistoryKind.Functions -> stringResource(R.string.history_kind_functions)
    HistoryKind.Calculus -> stringResource(R.string.history_kind_calculus)
    HistoryKind.Matrices -> stringResource(R.string.history_kind_matrices)
    HistoryKind.Statistics -> stringResource(R.string.history_kind_statistics)
    HistoryKind.NumberTheory -> stringResource(R.string.history_kind_number_theory)
    HistoryKind.Graph -> stringResource(R.string.history_kind_graph)
}

private fun resolvedKind(entry: HistoryEntry): HistoryKind =
    entry.kind ?: HistoryKind.of(entry.text, entry.isGraphOnly)

private fun fallbackFilterEntries(
    entries: List<HistoryEntry>,
    lists: List<HistoryList>,
    filter: HistoryFilter,
): List<HistoryEntry> {
    val terms = HistorySearch.terms(filter.text)
    val listNames = lists.associate { it.id to it.name }
    return entries.filter { entry ->
        if (filter.savedOnly && !entry.isSaved) return@filter false
        if (filter.kind != null && resolvedKind(entry) != filter.kind) return@filter false
        if (filter.listId != null && entry.listId != filter.listId) return@filter false
        if (terms.isEmpty()) return@filter true
        val fields = buildList {
            for (line in entry.lines) {
                add(line.plainText)
                add(MathEditor(listOf(line)).text)
            }
            add(entry.exact.plainText)
            entry.decimal?.let { add(it.plainText) }
            entry.note?.let { add(it) }
            entry.listId?.let { listNames[it] }?.let { add(it) }
        }.map(HistorySearch::normalized).filter { it.isNotEmpty() }
        terms.all { term -> fields.any { it.contains(term) } }
    }
}

private fun formatShareEntries(
    entries: List<HistoryEntry>,
    title: String?,
    graphLabel: String,
): String {
    val body = entries.joinToString("\n") { it.shareLine(graphLabel) }
    val heading = title?.takeIf { it.isNotBlank() }
    return when {
        heading != null && body.isNotEmpty() -> "$heading\n\n$body"
        heading != null -> heading
        else -> body
    }
}

/** Text is handed over in one Binder transaction, which fails well before a megabyte. */
private const val MAX_SHARED_LENGTH = 100_000

private fun sharePlainText(context: Context, text: String) {
    if (text.isEmpty()) return
    val shared = if (text.length <= MAX_SHARED_LENGTH) text else text.take(MAX_SHARED_LENGTH) + "…"
    val sendIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, shared)
    }
    val chooser = Intent.createChooser(sendIntent, null)
    try {
        context.startActivity(chooser)
    } catch (_: ActivityNotFoundException) {
        // Ignore if no share target is available.
    }
}

private fun readBoundedBytes(input: InputStream, maxBytes: Int): ByteArray {
    val buffer = ByteArray(8192)
    val out = ByteArrayOutputStream()
    var total = 0
    while (total < maxBytes) {
        val toRead = minOf(buffer.size, maxBytes - total)
        val count = input.read(buffer, 0, toRead)
        if (count <= 0) break
        out.write(buffer, 0, count)
        total += count
    }
    return out.toByteArray()
}

private data class DayGroup(
    val dayStartMillis: Long,
    val entries: List<HistoryEntry>,
)

private data class KindGroup(
    val kind: HistoryKind,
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

private fun groupEntriesByKind(entries: List<HistoryEntry>): List<KindGroup> {
    val grouped = LinkedHashMap<HistoryKind, MutableList<HistoryEntry>>()
    for (entry in entries) {
        grouped.getOrPut(resolvedKind(entry)) { ArrayList() }.add(entry)
    }
    return HistoryKind.entries.mapNotNull { kind ->
        grouped[kind]?.let { KindGroup(kind = kind, entries = it) }
    }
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

private fun DrawScope.drawStarIcon(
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

private fun DrawScope.drawOverflowDots(color: Color) {
    val r = size.minDimension * 0.09f
    val cx = size.width * 0.5f
    drawCircle(color = color, radius = r, center = Offset(cx, size.height * 0.22f))
    drawCircle(color = color, radius = r, center = Offset(cx, size.height * 0.50f))
    drawCircle(color = color, radius = r, center = Offset(cx, size.height * 0.78f))
}

private fun DrawScope.drawTrashIcon(color: Color) {
    val stroke = 1.5.dp.toPx()
    val w = size.width
    val h = size.height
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
    drawRect(
        color = color,
        topLeft = Offset(w * 0.24f, h * 0.28f),
        size = Size(w * 0.52f, h * 0.58f),
        style = Stroke(width = stroke, join = StrokeJoin.Round),
    )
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
