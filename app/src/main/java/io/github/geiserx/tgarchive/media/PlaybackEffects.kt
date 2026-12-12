package io.github.geiserx.tgarchive.media

import androidx.activity.compose.LocalActivity
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.PlayerSurface
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW

/**
 * Stops inline playback when the thread that hosts it leaves composition, as
 * iOS does when its cell scrolls away. A rotation or a resize recreates the
 * screen without leaving it, so playback goes on through it.
 */
@Composable
fun StopPlaybackOnLeave(playback: Playback) {
    val activity = LocalActivity.current
    val current by rememberUpdatedState(playback)
    DisposableEffect(Unit) {
        onDispose { if (activity?.isChangingConfigurations != true) current.stop() }
    }
}

/** Pauses inline playback when the app goes to the background, as iOS does without a background audio mode. */
@Composable
fun PausePlaybackInBackground(playback: SharedPlayback) {
    val activity = LocalActivity.current
    // A rotation stops the activity too, but the app stays in front: play on.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        if (activity?.isChangingConfigurations != true) playback.pause()
    }
}

/**
 * The picture of a round video note while it is the item playing inline. Draws
 * nothing otherwise, so the cell's thumbnail shows through. A texture view, so
 * the cell can clip it to a circle.
 */
@OptIn(UnstableApi::class)
@Composable
fun PlaybackVideoSurface(playback: SharedPlayback, target: MediaTarget, modifier: Modifier = Modifier) {
    val state by playback.state.collectAsStateWithLifecycle()
    val player by playback.player.collectAsStateWithLifecycle()
    val shown = player
    if (shown != null && state.isFor(target) &&
        (state.status == PlaybackStatus.PLAYING || state.status == PlaybackStatus.PAUSED)
    ) {
        PlayerSurface(player = shown, modifier = modifier, surfaceType = SURFACE_TYPE_TEXTURE_VIEW)
    }
}
