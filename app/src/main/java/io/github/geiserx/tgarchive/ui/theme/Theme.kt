package io.github.geiserx.tgarchive.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

internal val LightColors: ColorScheme = lightColorScheme(
    primary = Teal700,
    onPrimary = Color.White,
    primaryContainer = Teal100,
    onPrimaryContainer = Teal900,
    inversePrimary = Teal300,
    secondary = Color(0xFF4A635F),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFCCE8E2),
    onSecondaryContainer = Color(0xFF05201C),
    tertiary = Color(0xFF3F6374),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFC2E8FC),
    onTertiaryContainer = Color(0xFF001F2A),
    background = Color(0xFFF7FAF9),
    onBackground = Color(0xFF171D1C),
    surface = Color(0xFFF7FAF9),
    onSurface = Color(0xFF171D1C),
    surfaceVariant = Color(0xFFDAE5E2),
    onSurfaceVariant = Color(0xFF3F4947),
    surfaceTint = Teal700,
    inverseSurface = Color(0xFF2B3230),
    inverseOnSurface = Color(0xFFECF2F0),
    outline = Color(0xFF6F7977),
    outlineVariant = Color(0xFFBEC9C6),
    surfaceDim = Color(0xFFD6DBDA),
    surfaceBright = Color(0xFFF7FAF9),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF1F5F3),
    surfaceContainer = Color(0xFFEBEFEE),
    surfaceContainerHigh = Color(0xFFE5E9E8),
    surfaceContainerHighest = Color(0xFFE0E3E2),
)

internal val DarkColors: ColorScheme = darkColorScheme(
    primary = Teal400,
    onPrimary = Teal950,
    primaryContainer = Teal800,
    onPrimaryContainer = Teal100,
    inversePrimary = Teal700,
    secondary = Teal200,
    onSecondary = Teal950,
    secondaryContainer = Color(0xFF1C3A3A),
    onSecondaryContainer = Teal50,
    tertiary = Color(0xFF8ECFF0),
    onTertiary = Color(0xFF003547),
    tertiaryContainer = Color(0xFF1C4A5E),
    onTertiaryContainer = Color(0xFFC2E8FC),
    background = Plate,
    onBackground = Color(0xFFE3E8EE),
    surface = Plate,
    onSurface = Color(0xFFE3E8EE),
    surfaceVariant = Color(0xFF26323F),
    onSurfaceVariant = Color(0xFFAEBAC6),
    surfaceTint = Teal400,
    inverseSurface = Color(0xFFE3E8EE),
    inverseOnSurface = Color(0xFF1B2430),
    outline = Color(0xFF788593),
    outlineVariant = Color(0xFF3A4654),
    surfaceDim = Plate,
    surfaceBright = Color(0xFF333E4B),
    surfaceContainerLowest = Color(0xFF09101A),
    surfaceContainerLow = Color(0xFF141D28),
    surfaceContainer = Color(0xFF18222D),
    surfaceContainerHigh = Color(0xFF222C38),
    surfaceContainerHighest = Color(0xFF2D3743),
)

/**
 * The app theme. On Android 12 and later it follows the wallpaper (dynamic
 * colour) unless [dynamicColor] is false; earlier versions, and previews, use
 * the hand-made teal schemes above. Light and dark both follow the system.
 * [ArchiveTheme.colors] adds the bubble, selection and banner colours, derived
 * from whichever scheme is active.
 */
@Composable
fun TGArchiveTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColors
        else -> LightColors
    }
    val archiveColors = remember(colorScheme, darkTheme) { archiveColorsFor(colorScheme, darkTheme) }
    CompositionLocalProvider(LocalArchiveColors provides archiveColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = ArchiveShapes,
            content = content,
        )
    }
}
