package io.github.geiserx.tgarchive.media

import android.content.Context
import android.content.ContextWrapper
import android.content.res.AssetManager
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.geiserx.tgarchive.api.ArchiveRepository
import io.github.geiserx.tgarchive.api.Cursor
import io.github.geiserx.tgarchive.api.MediaRequest
import io.github.geiserx.tgarchive.api.MediaSource
import io.github.geiserx.tgarchive.api.MessagePage
import io.github.geiserx.tgarchive.api.model.ArchiveStats
import io.github.geiserx.tgarchive.api.model.Chat
import io.github.geiserx.tgarchive.api.model.ChatsPage
import io.github.geiserx.tgarchive.api.model.Folder
import io.github.geiserx.tgarchive.api.model.MessageMedia
import io.github.geiserx.tgarchive.api.model.SearchPage
import io.github.geiserx.tgarchive.api.model.Topic
import io.github.geiserx.tgarchive.session.Role
import io.github.geiserx.tgarchive.session.Session
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.Headers.Companion.headersOf
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Real Media3 playback of tiny bundled files, through the same asset path the
 * demo uses: an Ogg/Opus voice note and an MP4 with H.264 and AAC.
 */
@RunWith(AndroidJUnit4::class)
class Media3PlaybackTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    // The app's context (audio focus and codecs need its package) reading the
    // test APK's assets (app/src/androidTest/assets/media). Media3 reaches both
    // through getApplicationContext(), so the wrapper answers as its own.
    private val assetsContext: Context = object : ContextWrapper(instrumentation.targetContext) {
        override fun getAssets(): AssetManager = instrumentation.context.assets
        override fun getApplicationContext(): Context = this
    }
    private val playback = SharedPlayback(scope, { ExoPlayerEngine(assetsContext, null) }, tickMs = 50)

    private fun target(file: String, type: String) =
        MediaTarget("demo-chat", 1, MessageMedia(id = file, type = type, downloaded = true))

    @After fun tearDown() {
        main { playback.stop() }
        scope.cancel()
    }

    private fun main(block: () -> Unit) = instrumentation.runOnMainSync(block)

    private fun state(): PlaybackState {
        var state = PlaybackState.Idle
        main { state = playback.state.value }
        return state
    }

    /** The first state that satisfies [done]; a timeout fails the test, never returns a near miss. */
    private fun awaitState(timeoutMs: Long = 10_000, done: (PlaybackState) -> Boolean): PlaybackState {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < deadline) {
            val now = state()
            if (done(now)) return now
            SystemClock.sleep(25)
        }
        throw AssertionError("timed out after $timeoutMs ms; last state ${state()}")
    }

    private fun bindAssets() = main { playback.bind(assetSession()) }

    @Test fun playsAnOggOpusVoiceNoteAndTheTimeAdvances() {
        bindAssets()
        val voice = target("voice.ogg", "voice")
        main { playback.toggle(voice) }
        val playing = awaitState { it.status == PlaybackStatus.PLAYING && it.elapsedMs >= 300 }
        assertEquals(PlaybackStatus.PLAYING, playing.status)
        assertTrue("elapsed ${playing.elapsedMs}", playing.elapsedMs >= 300)
        val duration = playing.durationMs ?: 0
        assertTrue("duration $duration", duration in 1_500..2_500)
        // Pause and resume keep the place.
        main { playback.toggle(voice) }
        val paused = awaitState { it.status == PlaybackStatus.PAUSED }
        assertEquals(PlaybackStatus.PAUSED, paused.status)
        assertTrue(paused.elapsedMs > 0)
        main { playback.toggle(voice) }
        assertEquals(PlaybackStatus.PLAYING, awaitState { it.status == PlaybackStatus.PLAYING }.status)
        // At the end it goes back to the start, paused.
        val ended = awaitState { it.status == PlaybackStatus.PAUSED && it.elapsedMs == 0L }
        assertEquals(PlaybackStatus.PAUSED, ended.status)
        assertEquals(0L, ended.elapsedMs)
    }

    // No surface is attached here, so this proves decoding and the shared player, not drawn frames.
    @Test fun playsAnMp4VideoThroughTheSharedPlayer() {
        bindAssets()
        main { playback.toggle(target("clip.mp4", "video_note")) }
        val playing = awaitState { it.status == PlaybackStatus.PLAYING && it.elapsedMs >= 300 }
        assertEquals(PlaybackStatus.PLAYING, playing.status)
        var hasPlayer = false
        main { hasPlayer = playback.player.value != null }
        assertTrue(hasPlayer)
    }

    @Test fun aFileThatIsNotAudioIsUnsupported() {
        bindAssets()
        main { playback.toggle(target("not-audio.ogg", "voice")) }
        assertEquals(PlaybackStatus.UNSUPPORTED, awaitState { it.status == PlaybackStatus.UNSUPPORTED }.status)
    }

    @Test fun aMissingFileFails() {
        bindAssets()
        main { playback.toggle(target("absent.ogg", "voice")) }
        assertEquals(PlaybackStatus.FAILED, awaitState { it.status == PlaybackStatus.FAILED }.status)
    }

    /** Media3 alone would ask three more times within seconds. */
    @Test fun aServerThatAsksForAPauseIsNotAskedAgain() {
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = MockResponse(429, headersOf("Retry-After", "60"), "")
        }
        server.start()
        val failure = AtomicReference<PlaybackStatus>()
        val events = object : PlayerEngine.Events {
            override fun ready(durationMs: Long?) = Unit
            override fun pausedBySystem() = Unit
            override fun ended() = Unit
            override fun failed(status: PlaybackStatus) = failure.set(status)
        }
        lateinit var engine: PlayerEngine
        main {
            engine = ExoPlayerEngine(instrumentation.targetContext, OkHttpClient())
            engine.load(MediaSource.Remote(server.url("/voice.ogg")), events)
        }
        try {
            val deadline = SystemClock.uptimeMillis() + 15_000
            while (failure.get() == null && SystemClock.uptimeMillis() < deadline) SystemClock.sleep(25)
            assertEquals(PlaybackStatus.FAILED, failure.get())
            assertEquals(1, server.requestCount)
        } finally {
            main { engine.release() }
            server.close()
        }
    }

    @Test fun startingASecondItemStopsTheFirst() {
        bindAssets()
        val voice = target("voice.ogg", "voice")
        val clip = target("clip.mp4", "video")
        main { playback.toggle(voice) }
        val first = awaitState { it.isFor(voice) && it.status == PlaybackStatus.PLAYING }
        assertTrue(first.isFor(voice))
        main { playback.toggle(clip) }
        val now = awaitState { it.isFor(clip) && it.status == PlaybackStatus.PLAYING }
        assertTrue(now.isFor(clip))
        assertFalse(now.isFor(voice))
        assertEquals(PlaybackStatus.PLAYING, now.status)
    }

    private fun assetSession() = Session(1, AssetRepository, null, null, Role.ANONYMOUS,
        noDownload = false, isDemo = true)

    /** Every original file is a test asset named by its key. */
    private object AssetRepository : ArchiveRepository {
        override fun source(request: MediaRequest): MediaSource = when (request) {
            is MediaRequest.Original -> MediaSource.Asset("media/${request.key}")
            else -> MediaSource.Missing
        }

        override suspend fun chats(limit: Int, offset: Int, search: String?, archived: Boolean?, folderId: Long?): ChatsPage = unused()
        override suspend fun chat(ref: String): Chat = unused()
        override suspend fun folders(): List<Folder> = unused()
        override suspend fun archivedCount(): Long = unused()
        override suspend fun topics(ref: String): List<Topic> = unused()
        override suspend fun messages(ref: String, limit: Int, cursor: Cursor, topicId: Long?): MessagePage = unused()
        override suspend fun search(query: String, limit: Int, offset: Int): SearchPage = unused()
        override suspend fun stats(): ArchiveStats = unused()
        private fun unused(): Nothing = error("Not used by media code")
    }
}
