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
 * same way the Material roles do. Dark is the reference look: incoming bubbles
 * sit one step above the plate and outgoing ones are a deep tint of the
 * accent. In light mode the page is softly tinted and what lies on it is white.
 */
@Immutable
data class ArchiveColors(
    /** Behind a thread's bubbles. */
    val threadBackground: Color,
    /** A thread's title bar, a step off [threadBackground] so the two separate without a line. */
    val threadHeader: Color,
    /** Background of a message the archive owner sent. */
    val bubbleOutgoing: Color,
    /** Background of a message someone else sent. */
    val bubbleIncoming: Color,
    /** Background of a service capsule ("X joined the group") and of a date header. */
    val serviceCapsule: Color,
    /** Outline of the message a search hit opened the thread at. */
    val anchorStroke: Color,
    /** Laid over a bubble behind a reply quote, a reaction or a transcript. */
    val bubbleInset: Color,
    /** The bar at the start of a reply quote. */
    val quoteBar: Color,
    /** Accented words on [bubbleInset], where the accent itself is too weak to read. */
    val insetAccent: Color,
    /** Behind the grouped cards of Settings, About, Connect and Sign in. */
    val page: Color,
    /** A card on [page]. */
    val card: Color,
    /** A search field. */
    val field: Color,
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

/** Builds the extra colours for [scheme]. [darkTheme] picks the tones. */
fun archiveColorsFor(scheme: ColorScheme, darkTheme: Boolean): ArchiveColors {
    val accent = scheme.primary
    val base = scheme.surface
    val thread = if (darkTheme) base else accent.copy(alpha = 0.09f).compositeOver(base)
    return ArchiveColors(
        threadBackground = thread,
        threadHeader = if (darkTheme) scheme.surfaceContainer else scheme.surfaceContainerLowest,
        bubbleOutgoing = if (darkTheme) accent.copy(alpha = 0.22f).compositeOver(base)
        else accent.copy(alpha = 0.07f).compositeOver(scheme.primaryContainer.copy(alpha = 0.7f).compositeOver(Color.White)),
        bubbleIncoming = if (darkTheme) scheme.surfaceContainer else scheme.surfaceContainerLowest,
        serviceCapsule = if (darkTheme) scheme.surfaceContainer else accent.copy(alpha = 0.10f).compositeOver(thread),
        anchorStroke = accent,
        bubbleInset = accent.copy(alpha = if (darkTheme) 0.10f else 0.12f),
        quoteBar = accent,
        insetAccent = scheme.onPrimaryContainer,
        page = if (darkTheme) base else scheme.surfaceContainer,
        card = if (darkTheme) scheme.surfaceContainer else scheme.surfaceContainerLowest,
        field = scheme.surfaceContainerHigh,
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
