package io.github.geiserx.tgarchive.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver

/**
 * The colours the app needs beyond the Material 3 roles. Each is derived from
 * the active [ColorScheme], so it follows dynamic colour, light and dark the
 * same way the Material roles do. The values copy the iOS app's choices:
 * outgoing bubbles are the accent at 20%, incoming ones a neutral fill, the
 * selected row the accent at 18%, a reply quote the accent at 8%.
 */
@Immutable
data class ArchiveColors(
    /** Background of a message the archive owner sent. */
    val bubbleOutgoing: Color,
    /** Background of a message someone else sent. */
    val bubbleIncoming: Color,
    /** Background of a service capsule ("X joined the group") and of a date header. */
    val serviceCapsule: Color,
    /** Outline of the message a search hit opened the thread at. */
    val anchorStroke: Color,
    /** Background of a reply quote inside a bubble. */
    val quoteBackground: Color,
    /** The bar at the start of a reply quote. */
    val quoteBar: Color,
    /** Background of the list row whose chat is open beside the list. */
    val selectedRow: Color,
    /** The warning icon in an error banner. */
    val warning: Color,
    /** Background of the demo banner. */
    val demoBanner: Color,
)

/** iOS's system orange, slightly darker in light mode so it keeps contrast on white. */
private val WarningLight = Color(0xFFC2410C)
private val WarningDark = Color(0xFFFF9F0A)

/** Builds the extra colours for [scheme]. [darkTheme] picks the warning tone. */
fun archiveColorsFor(scheme: ColorScheme, darkTheme: Boolean): ArchiveColors {
    val accent = scheme.primary
    val base = scheme.surface
    return ArchiveColors(
        bubbleOutgoing = accent.copy(alpha = 0.20f).compositeOver(base),
        bubbleIncoming = scheme.surfaceContainerHighest,
        serviceCapsule = scheme.surfaceContainerHigh,
        anchorStroke = accent,
        quoteBackground = accent.copy(alpha = 0.08f).compositeOver(base),
        quoteBar = accent,
        selectedRow = accent.copy(alpha = 0.18f).compositeOver(base),
        warning = if (darkTheme) WarningDark else WarningLight,
        demoBanner = accent.copy(alpha = 0.15f).compositeOver(base),
    )
}

internal val LocalArchiveColors = staticCompositionLocalOf {
    archiveColorsFor(LightColors, darkTheme = false)
}

/** Reads the app's extra theme values, the way `MaterialTheme` reads its own. */
object ArchiveTheme {
    val colors: ArchiveColors
        @Composable @ReadOnlyComposable get() = LocalArchiveColors.current
}
