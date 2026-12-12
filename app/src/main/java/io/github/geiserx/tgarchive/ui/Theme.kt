package io.github.geiserx.tgarchive.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Our own teal accent, the colour of the Telegram-Archive mark; never Telegram's blue. */
object ArchiveColors {
    val Teal = Color(0xFF0F9F8F)
    val TealLight = Color(0xFF2DD4BF)
    val Plate = Color(0xFF0E1621)
    val PlateRaised = Color(0xFF17212B)
}

private val LightScheme = lightColorScheme(
    primary = ArchiveColors.Teal,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCCFBF1),
    onPrimaryContainer = Color(0xFF00382F),
    secondary = Color(0xFF4A635E),
    background = Color.White,
    surface = Color.White,
)

private val DarkScheme = darkColorScheme(
    primary = ArchiveColors.TealLight,
    onPrimary = Color(0xFF00382F),
    primaryContainer = Color(0xFF0B5F55),
    onPrimaryContainer = Color(0xFFCCFBF1),
    secondary = Color(0xFFB1CCC5),
    background = ArchiveColors.Plate,
    surface = ArchiveColors.Plate,
    surfaceContainer = ArchiveColors.PlateRaised,
    surfaceContainerHigh = Color(0xFF1E2A36),
    surfaceContainerHighest = Color(0xFF253241),
)

/** Follows the system's light or dark setting, like the iOS app. */
@Composable
fun TGArchiveTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) DarkScheme else LightScheme, content = content)
}
