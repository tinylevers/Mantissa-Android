package dev.kosuke.mantissa.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Mantissa palette: flat neutral greys paired with a high-contrast teal accent (>= 4.5:1 for small text/glyphs).
 */
@Immutable
data class MantissaPalette(
    val background: Color,
    val answerCard: Color,
    val keyboardPanel: Color,
    val keyPlain: Color,
    val keyNumber: Color,
    val keyPressed: Color,
    val accent: Color,
    val accentText: Color,
    val accentTint: Color,
    val primaryText: Color,
    val supportingText: Color,
    val divider: Color,
    val emptySlotStroke: Color,
    val groupedBackground: Color,
    val groupedCell: Color,
    val segmentTrack: Color,
    val segmentSelected: Color,
    val graphGrid: Color,
    val graphAxis: Color,
    val curveColors: List<Color>,
    val starColor: Color,
    val errorText: Color,
)

private val LightPalette = MantissaPalette(
    background = Color(0xFFFFFFFF),
    answerCard = Color(0xFFF2F2F7),
    keyboardPanel = Color(0xFFF2F2F7),
    keyPlain = Color(0xFFFFFFFF),
    keyNumber = Color(0xFFE5E5EA),
    keyPressed = Color(0xFFC7C7CC),
    accent = Color(0xFF0B7F78),
    accentText = Color(0xFF066C66),
    accentTint = Color(0x240B7F78),
    primaryText = Color(0xFF000000),
    supportingText = Color(0x9E000000),
    divider = Color(0x4A3C3C43),
    emptySlotStroke = Color(0x66141619),
    groupedBackground = Color(0xFFF2F2F7),
    groupedCell = Color(0xFFFFFFFF),
    segmentTrack = Color(0x1F767680),
    segmentSelected = Color(0xFFFFFFFF),
    graphGrid = Color(0x2E3C3C43),
    graphAxis = Color(0xB3000000),
    curveColors = listOf(
        Color(0xFF0B7F78), // Accent
        Color(0xFF007AFF), // Blue
        Color(0xFF34C759), // Green
        Color(0xFFFF9500), // Orange
    ),
    starColor = Color(0xFFB87600),
    errorText = Color(0xFFB3261E),
)

private val DarkPalette = MantissaPalette(
    background = Color(0xFF000000),
    answerCard = Color(0xFF1C1C1E),
    keyboardPanel = Color(0xFF1C1C1E),
    keyPlain = Color(0xFF000000),
    keyNumber = Color(0xFF2C2C2E),
    keyPressed = Color(0xFF48484A),
    accent = Color(0xFF4FD1C5),
    accentText = Color(0xFF4FD1C5),
    accentTint = Color(0x2E4FD1C5),
    primaryText = Color(0xFFFFFFFF),
    supportingText = Color(0x9EFFFFFF),
    divider = Color(0x99545458),
    emptySlotStroke = Color(0x73F2F4F7),
    groupedBackground = Color(0xFF1C1C1E),
    groupedCell = Color(0xFF2C2C2E),
    segmentTrack = Color(0x3D767680),
    segmentSelected = Color(0xFF636366),
    graphGrid = Color(0x38EBEBF5),
    graphAxis = Color(0xB3FFFFFF),
    curveColors = listOf(
        Color(0xFF4FD1C5), // Accent
        Color(0xFF0A84FF), // Blue
        Color(0xFF30D158), // Green
        Color(0xFFFF9F0A), // Orange
    ),
    starColor = Color(0xFFFFC145),
    errorText = Color(0xFFFF897D),
)

val LocalMantissaPalette = staticCompositionLocalOf { LightPalette }

private val LightColorScheme = lightColorScheme(
    primary = LightPalette.accent,
    onPrimary = Color.White,
    secondary = LightPalette.accentText,
    background = LightPalette.background,
    onBackground = LightPalette.primaryText,
    surface = LightPalette.answerCard,
    onSurface = LightPalette.primaryText,
    surfaceVariant = LightPalette.keyboardPanel,
    onSurfaceVariant = LightPalette.supportingText,
    error = LightPalette.errorText,
)

private val DarkColorScheme = darkColorScheme(
    primary = DarkPalette.accent,
    onPrimary = Color(0xFF00201F),
    secondary = DarkPalette.accentText,
    background = DarkPalette.background,
    onBackground = DarkPalette.primaryText,
    surface = DarkPalette.answerCard,
    onSurface = DarkPalette.primaryText,
    surfaceVariant = DarkPalette.keyboardPanel,
    onSurfaceVariant = DarkPalette.supportingText,
    error = DarkPalette.errorText,
)

@Composable
fun MantissaTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val palette = if (darkTheme) DarkPalette else LightPalette
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    CompositionLocalProvider(LocalMantissaPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            content = content,
        )
    }
}
