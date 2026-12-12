package io.github.geiserx.tgarchive.feature.thread

import io.github.geiserx.tgarchive.api.model.MessageMedia
import kotlinx.coroutines.flow.StateFlow

// Temporary local counterparts of the media contracts until lane D lands.
data class MediaTarget(val ref: String, val messageId: Long, val media: MessageMedia)
interface Playback {
    val state: StateFlow<PlaybackState>
    fun toggle(target: MediaTarget)
    fun stop()
}
data class PlaybackState(val target: MediaTarget?, val status: PlaybackStatus, val elapsedMs: Long, val durationMs: Long?)
enum class PlaybackStatus { IDLE, LOADING, PLAYING, PAUSED, UNSUPPORTED, FAILED }
