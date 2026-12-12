package io.github.geiserx.tgarchive.media

import androidx.media3.common.Player
import io.github.geiserx.tgarchive.api.MediaSource
import io.github.geiserx.tgarchive.session.Session
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * The player behind [SharedPlayback]. The app uses one ExoPlayer
 * ([ExoPlayerEngine]); tests use a fake. Every call arrives on the main thread.
 */
interface PlayerEngine {
    /** The Media3 player a round video note draws into, or null for a fake. */
    val player: Player?

    /** Where playback is now. */
    val positionMs: Long

    /** Replace the current item with [source] and start loading it; [events] report what happens. */
    fun load(source: MediaSource, events: Events, loop: Boolean = false, muted: Boolean = false)
    fun play()
    fun pause()
    fun rewind()

    /** Let go of the decoder and the connection. The engine is not used again. */
    fun release()

    interface Events {
        /** The file is ready; [durationMs] is null while unknown. */
        fun ready(durationMs: Long?)

        /** The system paused it: audio focus went to another app, or headphones came out. */
        fun pausedBySystem()
        fun ended()
        fun failed(status: PlaybackStatus)
    }
}

/**
 * Inline playback shared by every cell of every thread: one engine, one item at
 * a time (docs/DESIGN.md "Cells and playback", iOS `AudioPlayback`).
 *
 * The shell binds the active session with [bind]. A new generation stops and
 * releases the engine, so audio cannot outlive its session. Requests go through
 * the session's own client ([MediaPolicy.client]), so a 401 ends the session
 * like any other route and a 403 stops here as [PlaybackStatus.FAILED].
 *
 * Call it on the main thread only.
 */
class SharedPlayback(
    private val scope: CoroutineScope,
    private val engines: (Session) -> PlayerEngine,
    private val tickMs: Long = 200,
) : Playback {
    private val current = MutableStateFlow(PlaybackState.Idle)
    override val state: StateFlow<PlaybackState> = current.asStateFlow()

    private val surface = MutableStateFlow<Player?>(null)

    /** The player while a target is loaded, for [PlaybackVideoSurface]. */
    val player: StateFlow<Player?> = surface.asStateFlow()

    private var session: Session? = null
    private var engine: PlayerEngine? = null
    private var ticker: Job? = null
    private var load = 0L
    private var ready = false
    private var wantPlay = false

    /**
     * The active session, or null after sign-out. The same generation with new
     * permissions keeps playing unless the current item is no longer allowed.
     */
    fun bind(session: Session?) {
        val old = this.session
        if (session != null && old != null && session.generation == old.generation) {
            this.session = session
            val target = current.value.target
            if (target != null && !MediaPolicy.canLoad(session, target)) stop()
            return
        }
        stop()
        this.session = session
    }

    /** Stops playback of [generation] when its session ends or its cache is cleared. */
    fun end(generation: Long) {
        if (session?.generation == generation) stop()
    }

    override fun toggle(target: MediaTarget) {
        val now = current.value
        if (now.isFor(target)) {
            // [target] is the row the cell has now. A page refresh can keep the
            // same ref, message and key but turn downloads off for it, so the
            // loaded player may not go on: let go of it and show the item failed.
            val session = session
            if (session == null || !MediaPolicy.canLoad(session, target)) return refuse(target)
            when (now.status) {
                PlaybackStatus.PLAYING, PlaybackStatus.LOADING -> return pause()
                PlaybackStatus.PAUSED -> return resume(target)
                PlaybackStatus.IDLE, PlaybackStatus.UNSUPPORTED, PlaybackStatus.FAILED -> Unit
            }
        }
        start(target)
    }

    /** Pause whatever plays: the viewer opened, or the app went to the background. */
    fun pause() {
        val now = current.value
        if (now.status != PlaybackStatus.PLAYING && now.status != PlaybackStatus.LOADING) return
        wantPlay = false
        engine?.pause()
        stopTicking()
        current.value = now.copy(status = PlaybackStatus.PAUSED, elapsedMs = position(now))
    }

    override fun stop() {
        load++
        stopTicking()
        engine?.release()
        engine = null
        ready = false
        wantPlay = false
        surface.value = null
        current.value = PlaybackState.Idle
    }

    /** Release the player and show [target] as failed: it may not load any more. */
    private fun refuse(target: MediaTarget) {
        stop()
        current.value = PlaybackState(target, PlaybackStatus.FAILED, 0, target.knownDurationMs)
    }

    private fun resume(target: MediaTarget) {
        val engine = engine ?: return
        wantPlay = true
        engine.play()
        current.value = current.value.copy(
            target = target,
            status = if (ready) PlaybackStatus.PLAYING else PlaybackStatus.LOADING,
        )
        if (ready) startTicking()
    }

    private fun start(target: MediaTarget) {
        load++
        stopTicking()
        ready = false
        wantPlay = false
        val session = session
        val source = if (session == null) MediaSource.Missing else MediaPolicy.original(session, target)
        if (session == null || source == MediaSource.Missing) {
            engine?.pause()
            surface.value = null
            current.value = PlaybackState(target, PlaybackStatus.FAILED, 0, target.knownDurationMs)
            return
        }
        val engine = engine ?: engines(session).also { engine = it }
        wantPlay = true
        current.value = PlaybackState(target, PlaybackStatus.LOADING, 0, target.knownDurationMs)
        surface.value = engine.player
        val id = load
        engine.load(source, Events(id))
        // A load can fail at once (no decoder for the URI); then there is nothing to play.
        if (id == load) engine.play()
    }

    private fun position(state: PlaybackState): Long {
        val at = engine?.positionMs ?: state.elapsedMs
        return state.durationMs?.let { at.coerceIn(0, it) } ?: at.coerceAtLeast(0)
    }

    private fun startTicking() {
        if (ticker?.isActive == true) return
        ticker = scope.launch {
            while (isActive) {
                val now = current.value
                if (now.status == PlaybackStatus.PLAYING) current.value = now.copy(elapsedMs = position(now))
                delay(tickMs)
            }
        }
    }

    private fun stopTicking() {
        ticker?.cancel()
        ticker = null
    }

    private inner class Events(private val id: Long) : PlayerEngine.Events {
        private val live get() = id == load

        override fun ready(durationMs: Long?) {
            if (!live) return
            ready = true
            val now = current.value
            val duration = durationMs?.takeIf { it > 0 } ?: now.durationMs
            current.value = now.copy(
                status = if (wantPlay) PlaybackStatus.PLAYING else PlaybackStatus.PAUSED,
                durationMs = duration,
            )
            if (wantPlay) startTicking()
        }

        override fun pausedBySystem() {
            if (live) pause()
        }

        // Back to the start, ready to play again (iOS resets at the end).
        override fun ended() {
            if (!live) return
            wantPlay = false
            stopTicking()
            engine?.pause()
            engine?.rewind()
            current.value = current.value.copy(status = PlaybackStatus.PAUSED, elapsedMs = 0)
        }

        override fun failed(status: PlaybackStatus) {
            if (!live) return
            load++
            stopTicking()
            ready = false
            wantPlay = false
            engine?.pause()
            surface.value = null
            current.value = current.value.copy(status = status, elapsedMs = 0)
        }
    }
}
