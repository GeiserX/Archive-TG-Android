package io.github.geiserx.tgarchive.media

import java.util.Locale

/**
 * A duration as `m:ss`, or `h:mm:ss` from an hour, rounded to the nearest
 * second. Null for a negative or missing value, like iOS `MediaFrame.duration`.
 */
fun formatPlaybackTime(milliseconds: Long?): String? {
    if (milliseconds == null || milliseconds < 0) return null
    val total = (milliseconds + 500) / 1000
    val hours = total / 3600
    val minutes = total % 3600 / 60
    val seconds = total % 60
    return if (hours > 0) {
        String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.ROOT, "%d:%02d", minutes, seconds)
    }
}

/** The archived duration in seconds, formatted, for a cell before playback starts. */
fun formatPlaybackSeconds(seconds: Double?): String? =
    seconds?.takeIf { it.isFinite() && it >= 0 }?.let { formatPlaybackTime((it * 1000).toLong()) }
