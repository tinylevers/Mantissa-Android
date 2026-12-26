package dev.kosuke.mantissa.ui.screens

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.annotation.RawRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.net.toUri
import dev.kosuke.mantissa.BuildConfig
import dev.kosuke.mantissa.R
import dev.kosuke.mantissa.core.AngleUnit
import dev.kosuke.mantissa.model.AppLanguage
import dev.kosuke.mantissa.model.AppLinks
import dev.kosuke.mantissa.model.KeyboardMode
import dev.kosuke.mantissa.model.SettingsStorage
import dev.kosuke.mantissa.ui.theme.LocalMantissaPalette
import kotlin.math.roundToInt

/**
 * Settings and About screen: angle unit, significant digits (4..50), keyboard mode,
 * in-app language (System / English / Japanese), offline privacy note, GPL-3.0 full licence viewer,
 * and Third-party licences sheet.
 */
@Composable
fun SettingsView(
    angleUnit: AngleUnit,
    decimalDigits: Int,
    keyboardMode: KeyboardMode,
    language: AppLanguage,
    onAngleUnitChange: (AngleUnit) -> Unit,
    onDecimalDigitsChange: (Int) -> Unit,
    onKeyboardModeChange: (KeyboardMode) -> Unit,
    onLanguageChange: (AppLanguage) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalMantissaPalette.current
    val context = LocalContext.current
    var showsGplLicence by remember { mutableStateOf(false) }
    var showsThirdParty by remember { mutableStateOf(false) }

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
                text = stringResource(R.string.settings_title),
                color = palette.primaryText,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .weight(1f)
                    .semantics { heading() },
            )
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

        HorizontalDivider(color = palette.divider)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            // Calculation section: Angle unit + Significant digits
            SettingsSection(title = stringResource(R.string.settings_calculation_section)) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.angle_unit_label),
                        color = palette.primaryText,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.keyboardPanel)
                            .padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        AngleOptionChip(
                            label = stringResource(R.string.angle_radians),
                            selected = angleUnit == AngleUnit.Radians,
                            onClick = { onAngleUnitChange(AngleUnit.Radians) },
                            modifier = Modifier.weight(1f),
                        )
                        AngleOptionChip(
                            label = stringResource(R.string.angle_degrees),
                            selected = angleUnit == AngleUnit.Degrees,
                            onClick = { onAngleUnitChange(AngleUnit.Degrees) },
                            modifier = Modifier.weight(1f),
                        )
                    }

                    HorizontalDivider(color = palette.divider)

                    val clampedDigits = decimalDigits.coerceIn(
                        SettingsStorage.MIN_DIGITS,
                        SettingsStorage.MAX_DIGITS,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.settings_digits_label),
                            color = palette.primaryText,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = stringResource(R.string.settings_digits_value, clampedDigits),
                            color = palette.accentText,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        StepperButton(
                            symbol = "−",
                            enabled = clampedDigits > SettingsStorage.MIN_DIGITS,
                            contentDescription = "${stringResource(R.string.settings_digits_label)} -1",
                            onClick = { onDecimalDigitsChange(clampedDigits - 1) },
                        )
                        Slider(
                            value = clampedDigits.toFloat(),
                            onValueChange = { onDecimalDigitsChange(it.roundToInt()) },
                            valueRange = SettingsStorage.MIN_DIGITS.toFloat()..SettingsStorage.MAX_DIGITS.toFloat(),
                            colors = SliderDefaults.colors(
                                thumbColor = palette.accent,
                                activeTrackColor = palette.accent,
                                inactiveTrackColor = palette.keyboardPanel,
                            ),
                            modifier = Modifier.weight(1f),
                        )
                        StepperButton(
                            symbol = "+",
                            enabled = clampedDigits < SettingsStorage.MAX_DIGITS,
                            contentDescription = "${stringResource(R.string.settings_digits_label)} +1",
                            onClick = { onDecimalDigitsChange(clampedDigits + 1) },
                        )
                    }
                }
            }

            // Keyboard mode section
            SettingsSection(title = stringResource(R.string.settings_keyboard_section)) {
                Column {
                    KeyboardMode.entries.forEachIndexed { index, mode ->
                        if (index > 0) HorizontalDivider(color = palette.divider)
                        val title = when (mode) {
                            KeyboardMode.Standard -> stringResource(R.string.mode_standard_title)
                            KeyboardMode.Matrix -> stringResource(R.string.mode_matrix_title)
                            KeyboardMode.Statistics -> stringResource(R.string.mode_statistics_title)
                        }
                        RadioOptionRow(
                            title = title,
                            selected = keyboardMode == mode,
                            onClick = { onKeyboardModeChange(mode) },
                        )
                    }
                }
            }

            // Language section
            SettingsSection(title = stringResource(R.string.settings_language_section)) {
                Column {
                    AppLanguage.entries.forEachIndexed { index, lang ->
                        if (index > 0) HorizontalDivider(color = palette.divider)
                        val title = when (lang) {
                            AppLanguage.System -> stringResource(R.string.settings_language_system)
                            AppLanguage.English -> stringResource(R.string.settings_language_english)
                            AppLanguage.Japanese -> stringResource(R.string.settings_language_japanese)
                        }
                        RadioOptionRow(
                            title = title,
                            selected = language == lang,
                            onClick = { onLanguageChange(lang) },
                        )
                    }
                }
            }

            // About section
            SettingsSection(title = stringResource(R.string.settings_about_section)) {
                Column {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.app_name),
                            color = palette.primaryText,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = stringResource(R.string.settings_version, BuildConfig.VERSION_NAME),
                            color = palette.supportingText,
                            fontSize = 14.sp,
                        )
                        Text(
                            text = stringResource(R.string.settings_copyright),
                            color = palette.supportingText,
                            fontSize = 13.sp,
                        )
                        Text(
                            text = stringResource(R.string.settings_offline_note),
                            color = palette.supportingText,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                        )
                    }
                    HorizontalDivider(color = palette.divider)
                    NavigationActionRow(
                        title = stringResource(R.string.settings_licence),
                        onClick = { showsGplLicence = true },
                    )
                    HorizontalDivider(color = palette.divider)
                    NavigationActionRow(
                        title = stringResource(R.string.settings_third_party),
                        onClick = { showsThirdParty = true },
                    )
                    HorizontalDivider(color = palette.divider)
                    ExternalLinkRow(
                        title = stringResource(R.string.settings_source_code),
                        onClick = { openExternalUrl(context, AppLinks.SOURCE) },
                    )
                    HorizontalDivider(color = palette.divider)
                    ExternalLinkRow(
                        title = stringResource(R.string.settings_privacy_policy),
                        onClick = { openExternalUrl(context, AppLinks.PRIVACY_POLICY) },
                    )
                    HorizontalDivider(color = palette.divider)
                    ExternalLinkRow(
                        title = stringResource(R.string.settings_support),
                        onClick = { openExternalUrl(context, AppLinks.SUPPORT) },
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    if (showsGplLicence) {
        LicenceTextDialog(
            title = R.string.licence_title,
            text = R.raw.license_gpl3,
            onDismiss = { showsGplLicence = false },
        )
    }
    if (showsThirdParty) {
        ThirdPartyLicencesDialog(onDismiss = { showsThirdParty = false })
    }
}

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable () -> Unit,
) {
    val palette = LocalMantissaPalette.current
    val shape = RoundedCornerShape(14.dp)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            color = palette.supportingText,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .padding(horizontal = 4.dp)
                .semantics { heading() },
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(palette.answerCard)
                .border(1.dp, palette.divider, shape),
        ) {
            content()
        }
    }
}

@Composable
private fun AngleOptionChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalMantissaPalette.current
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) palette.answerCard else Color.Transparent)
            .clickable(
                role = Role.RadioButton,
                onClickLabel = label,
                onClick = onClick,
            )
            .semantics {
                this.selected = selected
                contentDescription = label
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (selected) palette.accentText else palette.supportingText,
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        )
    }
}

@Composable
private fun StepperButton(
    symbol: String,
    enabled: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
) {
    val palette = LocalMantissaPalette.current
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(palette.keyboardPanel)
            .clickable(
                enabled = enabled,
                role = Role.Button,
                onClickLabel = contentDescription,
                onClick = onClick,
            )
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = symbol,
            color = if (enabled) palette.primaryText else palette.supportingText.copy(alpha = 0.4f),
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun RadioOptionRow(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalMantissaPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(
                role = Role.RadioButton,
                onClickLabel = title,
                onClick = onClick,
            )
            .semantics {
                this.selected = selected
                contentDescription = title
            }
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            color = palette.primaryText,
            fontSize = 15.sp,
            modifier = Modifier.weight(1f),
        )
        RadioButton(
            selected = selected,
            onClick = null,
            colors = RadioButtonDefaults.colors(
                selectedColor = palette.accent,
                unselectedColor = palette.supportingText,
            ),
        )
    }
}

@Composable
private fun NavigationActionRow(
    title: String,
    onClick: () -> Unit,
) {
    ActionDisclosureRow(
        title = title,
        indicator = "›",
        onClick = onClick,
    )
}

@Composable
private fun ExternalLinkRow(
    title: String,
    onClick: () -> Unit,
) {
    ActionDisclosureRow(
        title = title,
        indicator = "↗",
        onClick = onClick,
    )
}

@Composable
private fun ActionDisclosureRow(
    title: String,
    indicator: String,
    onClick: () -> Unit,
) {
    val palette = LocalMantissaPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(
                role = Role.Button,
                onClickLabel = title,
                onClick = onClick,
            )
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            color = palette.primaryText,
            fontSize = 15.sp,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = indicator,
            color = palette.supportingText,
            fontSize = 18.sp,
        )
    }
}

private fun openExternalUrl(context: Context, url: String) {
    val intent = Intent(Intent.ACTION_VIEW, url.toUri())
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        // Ignore if no browser activity is installed.
    }
}

@Composable
private fun LicenceTextDialog(
    @StringRes title: Int,
    @RawRes text: Int,
    onDismiss: () -> Unit,
) {
    val palette = LocalMantissaPalette.current
    val resources = LocalResources.current
    val paragraphs = remember(resources, text) {
        val raw = runCatching {
            resources.openRawResource(text).bufferedReader().use { it.readText() }
        }.getOrNull()
        if (raw.isNullOrBlank()) emptyList() else parseLicenseParagraphs(raw)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = palette.background,
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.action_back),
                            color = palette.accentText,
                            fontSize = 15.sp,
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(title),
                        color = palette.primaryText,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .weight(1f)
                            .semantics { heading() },
                    )
                }
                HorizontalDivider(color = palette.divider)
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(paragraphs) { paragraph ->
                        Text(
                            text = paragraph,
                            color = palette.primaryText,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ThirdPartyLicencesDialog(onDismiss: () -> Unit) {
    val palette = LocalMantissaPalette.current
    val entries = remember { THIRD_PARTY_COMPONENTS }
    var showsApacheText by rememberSaveable { mutableStateOf(false) }
    if (showsApacheText) {
        LicenceTextDialog(
            title = R.string.apache_licence_title,
            text = R.raw.license_apache2,
            onDismiss = { showsApacheText = false },
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = palette.background,
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.action_back),
                            color = palette.accentText,
                            fontSize = 15.sp,
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.third_party_title),
                        color = palette.primaryText,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .weight(1f)
                            .semantics { heading() },
                    )
                }
                HorizontalDivider(color = palette.divider)
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        TextButton(
                            onClick = { showsApacheText = true },
                            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.third_party_read_apache),
                                color = palette.accentText,
                                fontSize = 15.sp,
                            )
                        }
                    }
                    items(entries) { component ->
                        val shape = RoundedCornerShape(12.dp)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(shape)
                                .background(palette.answerCard)
                                .border(1.dp, palette.divider, shape)
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = component.name,
                                color = palette.primaryText,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = component.artifact,
                                color = palette.supportingText,
                                fontSize = 13.sp,
                            )
                            Text(
                                text = component.licence,
                                color = palette.accentText,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
            }
        }
    }
}

private data class ThirdPartyComponent(
    val name: String,
    val artifact: String,
    val licence: String,
)

/** Everything on the release runtime classpath; `THIRD_PARTY.md` lists the artifacts one by one. */
private val THIRD_PARTY_COMPONENTS = listOf(
    ThirdPartyComponent(
        name = "Kotlin Standard Library",
        artifact = "org.jetbrains.kotlin:kotlin-stdlib (2.3.20)",
        licence = "Apache License 2.0",
    ),
    ThirdPartyComponent(
        name = "Kotlin extension libraries",
        artifact = "org.jetbrains.kotlinx:kotlinx-coroutines (1.10.2), kotlinx-serialization-core (1.7.3)",
        licence = "Apache License 2.0",
    ),
    ThirdPartyComponent(
        name = "JetBrains Java Annotations",
        artifact = "org.jetbrains:annotations (23.0.0)",
        licence = "Apache License 2.0",
    ),
    ThirdPartyComponent(
        name = "AndroidX (Jetpack Compose, Material 3 and the libraries they use)",
        artifact = "androidx: activity, annotation, appcompat, arch.core, autofill, collection, compose, " +
            "concurrent, core, cursoradapter, customview, documentfile, drawerlayout, dynamicanimation, " +
            "emoji2, fragment, graphics, interpolator, legacy, lifecycle, loader, localbroadcastmanager, " +
            "navigationevent, print, profileinstaller, resourceinspection, savedstate, startup, tracing, " +
            "transition, vectordrawable, versionedparcelable, viewpager, window",
        licence = "Apache License 2.0",
    ),
    ThirdPartyComponent(
        name = "JSpecify",
        artifact = "org.jspecify:jspecify (1.0.0)",
        licence = "Apache License 2.0",
    ),
    ThirdPartyComponent(
        name = "Guava ListenableFuture",
        artifact = "com.google.guava:listenablefuture (1.0)",
        licence = "Apache License 2.0",
    ),
)

private fun parseLicenseParagraphs(text: String): List<String> {
    val paragraphs = ArrayList<String>()
    val lines = ArrayList<String>()
    fun flush() {
        if (lines.isNotEmpty()) {
            paragraphs.add(lines.joinToString(" "))
            lines.clear()
        }
    }
    for (raw in text.lineSequence()) {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            flush()
        } else {
            if (isListItem(raw)) {
                flush()
            }
            lines.add(trimmed)
        }
    }
    flush()
    return paragraphs
}

private fun isListItem(raw: String): Boolean {
    var indent = 0
    while (indent < raw.length && raw[indent] == ' ') indent++
    if (indent < 2 || raw.length - indent < 3) return false
    return raw[indent] in 'a'..'z' && raw[indent + 1] == ')' && raw[indent + 2] == ' '
}
