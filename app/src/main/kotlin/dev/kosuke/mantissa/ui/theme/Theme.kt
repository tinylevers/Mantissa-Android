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
    val graphGrid: Color,
    val graphAxis: Color,
    val curveColors: List<Color>,
    val starColor: Color,
    val errorText: Color,
)

private val LightPalette = MantissaPalette(
    background = Color(0xFFF7F7F8),
    answerCard = Color(0xFFFFFFFF),
    keyboardPanel = Color(0xFFECEEF0),
    keyPlain = Color(0xFFE0E3E7),
    keyNumber = Color(0xFFFFFFFF),
    keyPressed = Color(0xFFCFD6DC),
    accent = Color(0xFF007A78),
    accentText = Color(0xFF006361),
    accentTint = Color(0x1F007A78),
    primaryText = Color(0xFF141619),
    supportingText = Color(0x9E141619),
    divider = Color(0x24141619),
    emptySlotStroke = Color(0x66141619),
    graphGrid = Color(0x1A141619),
    graphAxis = Color(0x8A141619),
    curveColors = listOf(
        Color(0xFF007A78), // Teal
        Color(0xFFC85A17), // Vermilion
        Color(0xFF3E5CB8), // Cobalt
        Color(0xFF8C3B8B), // Plum
    ),
    starColor = Color(0xFFB87600),
    errorText = Color(0xFFB3261E),
)

private val DarkPalette = MantissaPalette(
    background = Color(0xFF111315),
    answerCard = Color(0xFF1C1F22),
    keyboardPanel = Color(0xFF181B1E),
    keyPlain = Color(0xFF262A2F),
    keyNumber = Color(0xFF31363D),
    keyPressed = Color(0xFF3F464F),
    accent = Color(0xFF32B8B4),
    accentText = Color(0xFF5CD6D2),
    accentTint = Color(0x2E32B8B4),
    primaryText = Color(0xFFF2F4F7),
    supportingText = Color(0xA6F2F4F7),
    divider = Color(0x2EF2F4F7),
    emptySlotStroke = Color(0x73F2F4F7),
    graphGrid = Color(0x1FF2F4F7),
    graphAxis = Color(0x8CF2F4F7),
    curveColors = listOf(
        Color(0xFF45CEC9), // Bright teal
        Color(0xFFFF9454), // Warm orange
        Color(0xFF7CA4FF), // Light cobalt
        Color(0xFFD98CE0), // Soft plum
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
