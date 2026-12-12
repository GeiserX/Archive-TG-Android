package io.github.geiserx.tgarchive.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

// The iOS app's corner radii: 6 for a reply quote, 12 for banners and cards,
// 18 for message bubbles. Material components pick them up through these slots.
internal val ArchiveShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/** Shapes that have no Material slot of their own. */
object ArchiveShape {
    /** A message bubble: MaterialTheme.shapes.large. */
    val bubble = RoundedCornerShape(18.dp)
    /** A reply quote inside a bubble. */
    val quote = RoundedCornerShape(6.dp)
    /** A service capsule or a date header. */
    val capsule = RoundedCornerShape(percent = 50)
}
