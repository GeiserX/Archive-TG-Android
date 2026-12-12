package io.github.geiserx.tgarchive.media

import io.github.geiserx.tgarchive.api.MediaRequest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SharedPlaybackTest {
    private val engines = mutableListOf<FakeEngine>()

    private fun TestScope.playback(bound: io.github.geiserx.tgarchive.session.Session? = session()) =
        SharedPlayback(backgroundScope, { FakeEngine().also { engines += it } }).also { it.bind(bound) }

    private val engine get() = engines.last()
    private fun SharedPlayback.status() = state.value.status

    @Test fun loadsThenPlaysAndTicksTheElapsedTime() = runTest {
        val playback = playback()
        val voice = target()
        playback.toggle(voice)
        assertEquals(PlaybackStatus.LOADING, playback.status())
        assertEquals(12_000L, playback.state.value.durationMs)
        assertEquals(listOf("load /media/chat-1/7_voice", "play"), engine.calls)

        engine.events!!.ready(11_500)
        assertEquals(PlaybackStatus.PLAYING, playback.status())
        assertEquals(11_500L, playback.state.value.durationMs)

        engine.positionMs = 1_000
        advanceTimeBy(250)
        runCurrent()
        assertEquals(1_000L, playback.state.value.elapsedMs)
        assertTrue(playback.state.value.isFor(voice))
    }

    @Test fun togglePausesAndResumesWhereItStopped() = runTest {
        val playback = playback()
        val voice = target()
        playback.toggle(voice)
        engine.events!!.ready(null)
        engine.positionMs = 4_000
        playback.toggle(voice)
        assertEquals(PlaybackStatus.PAUSED, playback.status())
        assertEquals(4_000L, playback.state.value.elapsedMs)
        playback.toggle(voice)
        assertEquals(PlaybackStatus.PLAYING, playback.status())
        assertEquals(listOf("load /media/chat-1/7_voice", "play", "pause", "play"), engine.calls)
        assertEquals(1, engines.size)
    }

    @Test fun pausingWhileLoadingStaysPausedWhenTheFileIsReady() = runTest {
        val playback = playback()
        val voice = target()
        playback.toggle(voice)
        playback.toggle(voice)
        assertEquals(PlaybackStatus.PAUSED, playback.status())
        engine.events!!.ready(3_000)
        assertEquals(PlaybackStatus.PAUSED, playback.status())
        assertEquals(3_000L, playback.state.value.durationMs)
    }

    @Test fun startingAnotherItemReplacesTheFirstOnTheSameEngine() = runTest {
        val playback = playback()
        val first = target()
        val second = target(id = "8_audio", messageId = 8, type = "audio")
        playback.toggle(first)
        val stale = engine.events!!
        engine.events!!.ready(1_000)
        playback.toggle(second)
        assertTrue(playback.state.value.isFor(second))
        assertEquals(PlaybackStatus.LOADING, playback.status())
        // A late answer for the first file must not touch the second.
        stale.ended()
        stale.failed(PlaybackStatus.FAILED)
        assertEquals(PlaybackStatus.LOADING, playback.status())
        assertEquals(1, engines.size)
        assertEquals("load /media/chat-1/8_audio", engine.calls[engine.calls.size - 2])
    }

    @Test fun theEndRewindsToTheStartPaused() = runTest {
        val playback = playback()
        playback.toggle(target())
        engine.events!!.ready(2_000)
        engine.positionMs = 2_000
        engine.events!!.ended()
        assertEquals(PlaybackStatus.PAUSED, playback.status())
        assertEquals(0L, playback.state.value.elapsedMs)
        assertTrue(engine.calls.containsAll(listOf("pause", "rewind")))
        // Play again from the start.
        playback.toggle(target())
        assertEquals(PlaybackStatus.PLAYING, playback.status())
    }

    @Test fun aSystemPauseShowsAsPaused() = runTest {
        val playback = playback()
        playback.toggle(target())
        engine.events!!.ready(5_000)
        engine.events!!.pausedBySystem()
        assertEquals(PlaybackStatus.PAUSED, playback.status())
    }

    @Test fun failuresKeepTheirKindAndTheNextTapRetries() = runTest {
        val playback = playback()
        val voice = target()
        playback.toggle(voice)
        engine.events!!.failed(PlaybackStatus.UNSUPPORTED)
        assertEquals(PlaybackStatus.UNSUPPORTED, playback.status())
        assertTrue(playback.state.value.isFor(voice))
        playback.toggle(voice)
        assertEquals(PlaybackStatus.LOADING, playback.status())
        engine.events!!.failed(PlaybackStatus.FAILED)
        assertEquals(PlaybackStatus.FAILED, playback.status())
    }

    @Test fun restrictedOrKeylessItemsFailWithoutARequest() = runTest {
        val repository = MediaRepository()
        val playback = playback(session(noDownload = true, repository = repository))
        playback.toggle(target())
        assertEquals(PlaybackStatus.FAILED, playback.status())
        assertTrue(engines.isEmpty())

        playback.bind(session(generation = 2, repository = repository))
        playback.toggle(target(id = null))
        assertEquals(PlaybackStatus.FAILED, playback.status())
        val forbidden = MediaTarget("chat-1", 9, media(id = "9_voice", noDownload = true))
        playback.toggle(forbidden)
        assertEquals(PlaybackStatus.FAILED, playback.status())
        val notArchived = MediaTarget("chat-1", 10, media(id = "10_voice", downloaded = false))
        playback.toggle(notArchived)
        assertEquals(PlaybackStatus.FAILED, playback.status())
        assertTrue(engines.isEmpty())
        assertTrue(repository.requests.isEmpty())
    }

    @Test fun noSessionMeansNoPlayback() = runTest {
        val playback = playback(bound = null)
        playback.toggle(target())
        assertEquals(PlaybackStatus.FAILED, playback.status())
        assertTrue(engines.isEmpty())
    }

    @Test fun stopReleasesTheEngine() = runTest {
        val playback = playback()
        playback.toggle(target())
        engine.events!!.ready(1_000)
        playback.stop()
        assertEquals(PlaybackState.Idle, playback.state.value)
        assertTrue(engine.released)
        assertNull(playback.player.value)
    }

    @Test fun aNewGenerationStopsAndUsesANewEngine() = runTest {
        val playback = playback()
        playback.toggle(target())
        val old = engine
        val oldEvents = old.events!!
        playback.bind(session(generation = 2))
        assertTrue(old.released)
        assertEquals(PlaybackState.Idle, playback.state.value)
        // The old player's late callbacks are ignored.
        oldEvents.ready(1_000)
        assertEquals(PlaybackState.Idle, playback.state.value)
        playback.toggle(target())
        assertEquals(2, engines.size)
    }

    @Test fun signOutStopsPlayback() = runTest {
        val playback = playback()
        playback.toggle(target())
        playback.bind(null)
        assertTrue(engine.released)
        assertEquals(PlaybackState.Idle, playback.state.value)
    }

    @Test fun endStopsOnlyItsOwnGeneration() = runTest {
        val playback = playback(session(generation = 3))
        playback.toggle(target())
        playback.end(2)
        assertEquals(PlaybackStatus.LOADING, playback.status())
        playback.end(3)
        assertEquals(PlaybackState.Idle, playback.state.value)
    }

    @Test fun downloadsTurnedOffInTheSameSessionStopTheItem() = runTest {
        val playback = playback(session(generation = 4))
        playback.toggle(target())
        engine.events!!.ready(1_000)
        playback.bind(session(generation = 4, noDownload = false))
        assertEquals(PlaybackStatus.PLAYING, playback.status())
        playback.bind(session(generation = 4, noDownload = true))
        assertEquals(PlaybackState.Idle, playback.state.value)
        assertTrue(engine.released)
    }

    @Test fun aRefreshedRowThatForbidsDownloadsCannotResumeThePausedItem() = runTest {
        val repository = MediaRepository()
        val playback = playback(session(repository = repository))
        val voice = target()
        playback.toggle(voice)
        engine.events!!.ready(5_000)
        playback.toggle(voice)
        assertEquals(PlaybackStatus.PAUSED, playback.status())

        // Same ref, message and key; the refreshed row now says no_download.
        val refreshed = voice.copy(media = voice.media.copy(noDownload = true))
        assertTrue(refreshed.sameItem(voice))
        playback.toggle(refreshed)
        assertEquals(PlaybackStatus.FAILED, playback.status())
        assertTrue(playback.state.value.isFor(voice))
        assertTrue("the paused player is let go", engine.released)
        assertFalse(engine.calls.takeLast(2).contains("play"))
        assertNull(playback.player.value)
        assertEquals(1, repository.requests.size)
    }

    @Test fun aRefreshedRowThatForbidsDownloadsStopsThePlayingItem() = runTest {
        val playback = playback()
        val voice = target()
        playback.toggle(voice)
        engine.events!!.ready(5_000)
        playback.toggle(voice.copy(media = voice.media.copy(downloaded = false)))
        assertEquals(PlaybackStatus.FAILED, playback.status())
        assertTrue(engine.released)
    }

    @Test fun pauseIsANoOpWhenNothingPlays() = runTest {
        val playback = playback()
        playback.pause()
        assertEquals(PlaybackState.Idle, playback.state.value)
        playback.toggle(target())
        engine.events!!.ready(1_000)
        playback.pause()
        playback.pause()
        assertEquals(1, engine.calls.count { it == "pause" })
        assertFalse(engine.released)
    }

    @Test fun onlyTheOriginalFileIsRequested() = runTest {
        val repository = MediaRepository()
        val playback = playback(session(repository = repository))
        playback.toggle(target())
        assertEquals(listOf(MediaRequest.Original("chat-1", "7_voice")), repository.requests)
    }

    @Test fun progressIsAFractionOfTheDuration() {
        assertEquals(0.25f, PlaybackState(target(), PlaybackStatus.PLAYING, 1_000, 4_000).progress)
        assertEquals(0f, PlaybackState(target(), PlaybackStatus.PLAYING, 1_000, null).progress)
        assertEquals(1f, PlaybackState(target(), PlaybackStatus.PLAYING, 9_000, 4_000).progress)
    }
}
