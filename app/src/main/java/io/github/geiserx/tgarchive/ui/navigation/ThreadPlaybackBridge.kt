package io.github.geiserx.tgarchive.ui.navigation

import io.github.geiserx.tgarchive.feature.thread.Playback as ThreadPlayback
import io.github.geiserx.tgarchive.feature.thread.PlaybackState as ThreadPlaybackState
import io.github.geiserx.tgarchive.feature.thread.PlaybackStatus as ThreadPlaybackStatus
import io.github.geiserx.tgarchive.feature.thread.MediaTarget as ThreadMediaTarget
import io.github.geiserx.tgarchive.media.MediaTarget
import io.github.geiserx.tgarchive.media.PlaybackState
import io.github.geiserx.tgarchive.media.SharedPlayback
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/*
 * The thread cells still use their own copies of the media contracts
 * (feature/thread/MediaContracts.kt), written before lane D's media package
 * existed. These converters let the app's one SharedPlayback drive them. They
 * go away when the thread switches to `io.github.geiserx.tgarchive.media`
 * (listed under "Needs from lane C" in the wiring PR).
 */

internal fun ThreadMediaTarget.toMedia() = MediaTarget(ref, messageId, media)

internal fun MediaTarget.toThread() = ThreadMediaTarget(ref, messageId, media)

private fun PlaybackState.toThread() = ThreadPlaybackState(
    target = target?.toThread(),
    status = ThreadPlaybackStatus.valueOf(status.name),
    elapsedMs = elapsedMs,
    durationMs = durationMs,
)

/** [shared] seen through the thread's playback contract, for as long as [scope] lives. */
internal class ThreadPlaybackBridge(
    private val shared: SharedPlayback,
    scope: CoroutineScope,
) : ThreadPlayback {
    override val state: StateFlow<ThreadPlaybackState> = shared.state
        .map { it.toThread() }
        .stateIn(scope, SharingStarted.Eagerly, shared.state.value.toThread())

    override fun toggle(target: ThreadMediaTarget) = shared.toggle(target.toMedia())

    override fun stop() = shared.stop()
}
