package io.github.geiserx.tgarchive.feature.topics

import io.github.geiserx.tgarchive.api.ApiError
import io.github.geiserx.tgarchive.api.ArchiveException
import androidx.compose.ui.graphics.Color
import io.github.geiserx.tgarchive.api.RETRY_SHOWS_MS
import io.github.geiserx.tgarchive.api.model.Topic
import io.github.geiserx.tgarchive.feature.chats.FakeListRepository
import io.github.geiserx.tgarchive.feature.chats.chat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TopicListModelTest {
    /**
     * The model's scope on the test clock. Not `backgroundScope`: advanceUntilIdle
     * does not wait for background work, so loads would never finish.
     */
    private fun TestScope.modelScope() = CoroutineScope(StandardTestDispatcher(testScheduler))

    private fun TestScope.model(repo: FakeListRepository) = TopicListModel(repo, "forum", modelScope()) { elapsed }

    private var elapsed = 0L

    @Test fun comingBackDoesNotAskAgainDuringAPauseTheServerAskedFor() = runTest {
        val busy = ApiError.TooManyRequests(until = 90_000)
        val repo = FakeListRepository(topics = { throw ArchiveException(busy) })
        val model = model(repo)
        model.open()
        advanceUntilIdle()
        elapsed = 89_999
        model.open()
        advanceUntilIdle()
        assertEquals(1, repo.topicCalls)
        assertEquals("the banner stays", busy, model.state.value.error)
        elapsed = 90_000
        model.open()
        advanceUntilIdle()
        assertEquals(2, repo.topicCalls)
    }

    private fun topic(id: Long, pinned: Boolean = false, hidden: Boolean = false, closed: Boolean = false) =
        Topic(id = id, title = "T$id", isPinned = pinned, isHidden = hidden, isClosed = closed)

    @Test fun hiddenTopicsDropAndPinnedOnesComeFirstInServerOrder() {
        val topics = listOf(topic(1), topic(2, pinned = true), topic(3, hidden = true), topic(4), topic(5, pinned = true),
            topic(6, pinned = true, hidden = true), topic(7, closed = true))
        assertEquals(listOf(2L, 5L, 1L, 4L, 7L), TopicListModel.visible(topics).map { it.id })
    }

    @Test fun loadsOnceWithTheForumsTitleAndKeepsItOnReopen() = runTest {
        val repo = FakeListRepository(topics = { listOf(topic(1)) }, chat = { chat(it, "Book Club", forum = true) })
        val model = model(repo)
        model.open()
        advanceUntilIdle()
        assertEquals(listOf(1L), model.state.value.topics.map { it.id })
        assertEquals("Book Club", model.state.value.chat?.title)
        assertTrue(model.state.value.loaded)
        model.open()
        advanceUntilIdle()
        assertEquals(1, repo.topicCalls)
    }

    @Test fun aMissingForumRowStillShowsTheTopics() = runTest {
        val repo = FakeListRepository(topics = { listOf(topic(1)) })
        val model = model(repo)
        model.open()
        advanceUntilIdle()
        assertNull(model.state.value.chat)
        assertEquals(1, model.state.value.topics.size)
        assertNull(model.state.value.error)
    }

    @Test fun aFailureShowsTheErrorAndOpenOrRetryLoadsAgain() = runTest {
        var fail = true
        val repo = FakeListRepository(topics = { if (fail) throw ArchiveException(ApiError.Offline) else listOf(topic(1)) })
        val model = model(repo)
        model.open()
        advanceUntilIdle()
        assertEquals(ApiError.Offline, model.state.value.error)
        fail = false
        model.refresh()
        advanceUntilIdle()
        assertNull(model.state.value.error)
        assertEquals(1, model.state.value.topics.size)
    }

    @Test fun aRefreshFailureKeepsTheTopics() = runTest {
        var fail = false
        val repo = FakeListRepository(topics = { if (fail) throw ArchiveException(ApiError.Timeout) else listOf(topic(1)) })
        val model = model(repo)
        model.open()
        advanceUntilIdle()
        fail = true
        model.refresh()
        advanceUntilIdle()
        assertEquals(1, model.state.value.topics.size)
        assertEquals(ApiError.Timeout, model.state.value.error)
    }

    @Test fun aRefreshThatFindsTheForumGoneClearsEverything() = runTest {
        var gone = false
        val repo = FakeListRepository(
            topics = { if (gone) throw ArchiveException(ApiError.NotFound) else listOf(topic(1)) },
            chat = { chat(it, "Book Club", forum = true) },
        )
        val model = model(repo)
        model.open()
        advanceUntilIdle()
        gone = true
        model.refresh()
        advanceUntilIdle()
        val state = model.state.value
        assertTrue(state.unavailable)
        assertEquals(emptyList<Topic>(), state.topics)
        assertNull(state.chat)
        assertNull(state.error)
        // Gone stays gone: neither open nor refresh asks again.
        model.open()
        model.refresh()
        advanceUntilIdle()
        assertEquals(2, repo.topicCalls)
    }

    @Test fun anOfflineRefreshKeepsTheForumAndItsTopics() = runTest {
        var offline = false
        val repo = FakeListRepository(
            topics = { if (offline) throw ArchiveException(ApiError.Offline) else listOf(topic(1)) },
            chat = { chat(it, "Book Club", forum = true) },
        )
        val model = model(repo)
        model.open()
        advanceUntilIdle()
        offline = true
        model.refresh()
        advanceUntilIdle()
        val state = model.state.value
        assertFalse(state.unavailable)
        assertEquals(listOf(1L), state.topics.map { it.id })
        assertEquals("Book Club", state.chat?.title)
        assertEquals(ApiError.Offline, state.error)
    }

    @Test fun topicColoursOutOfRangeFallBackToTheAccent() {
        assertEquals(null, topicColor(null))
        assertEquals(null, topicColor(-1))
        assertEquals(null, topicColor(0x1000000))
        assertEquals(Color(0xFF6FB9F0), topicColor(0x6FB9F0))
    }

    @Test fun aRetryThatFailsAtOnceStillShowsThatItTries() = runTest {
        val model = model(FakeListRepository(topics = { throw ArchiveException(ApiError.Offline) }))
        model.open()
        advanceUntilIdle()
        model.retry()
        advanceTimeBy(RETRY_SHOWS_MS - 100)
        runCurrent()
        assertNull(model.state.value.error)
        assertTrue(model.state.value.loading)
        advanceUntilIdle()
        assertEquals(ApiError.Offline, model.state.value.error)
    }
}
