package io.github.geiserx.tgarchive.ui.theme

import androidx.compose.ui.unit.dp

/**
 * The width rules from docs/DESIGN.md ("Adaptive layout and input"), in one
 * place so every lane clamps to the same numbers. Every maximum is a cap:
 * content never grows past it, and shrinks to the space it has.
 */
object ArchiveDimens {
    /** The list pane beside a thread: aim for 340, never below 300 or above 420. */
    val listPaneWidth = 340.dp
    val listPaneMinWidth = 300.dp
    val listPaneMaxWidth = 420.dp

    /** Connect, sign in, settings and about: centred, at most this wide. */
    val formMaxWidth = 640.dp
    /** A thread's column of bubbles. */
    val threadMaxWidth = 760.dp
    /** One message bubble. */
    val bubbleMaxWidth = 520.dp

    /** The smallest touch target, Material and TalkBack guidance. */
    val minTouchTarget = 48.dp
}
