package io.github.geiserx.tgarchive.media

import io.github.geiserx.tgarchive.api.model.MessageMedia
import kotlinx.coroutines.flow.StateFlow

/**
 * One media item of one message: what a cell hands to the viewer and to inline
 * playback. Only [ref], [messageId] and [key] travel in navigation; the shell
 * keeps the whole target above the thread while the viewer is open.
 */
data class MediaTarget(val ref: String, val messageId: Long, val media: MessageMedia)

/** The media route key: the whole `media.id` (docs/API.md), or null when the row has none. */
val MediaTarget.key: String? get() = media.id?.takeIf { it.isNotBlank() }

/** Two targets name the same file even when a page refresh replaced the media row. */
fun MediaTarget.sameItem(other: MediaTarget?): Boolean =
    other != null && ref == other.ref && messageId == other.messageId && key == other.key

/** The archived duration in milliseconds, used until the player knows better. */
val MediaTarget.knownDurationMs: Long?
    get() = media.duration?.takeIf { it.isFinite() && it > 0 }?.let { (it * 1000).toLong() }

/**
 * Inline playback for voice notes, audio files and round video notes. One item
 * plays at a time: starting another stops the first.
 */
interface Playback {
    val state: StateFlow<PlaybackState>

    /** Play [target] from the start, pause it, or resume it where it paused. */
    fun toggle(target: MediaTarget)

    /** Stop and let go of the player, for a thread the user left or a session that ended. */
    fun stop()
}

data class PlaybackState(
    val target: MediaTarget?,
    val status: PlaybackStatus,
    val elapsedMs: Long,
    val durationMs: Long?,
) {
    /** 0 to 1, or 0 while the duration is unknown. */
    val progress: Float
        get() = durationMs?.takeIf { it > 0 }?.let { (elapsedMs.toFloat() / it).coerceIn(0f, 1f) } ?: 0f

    /** This state belongs to [item]: a cell shows it only then. */
    fun isFor(item: MediaTarget): Boolean = target?.sameItem(item) == true

    companion object {
        val Idle = PlaybackState(target = null, status = PlaybackStatus.IDLE, elapsedMs = 0, durationMs = null)
    }
}

enum class PlaybackStatus { IDLE, LOADING, PLAYING, PAUSED, UNSUPPORTED, FAILED }
