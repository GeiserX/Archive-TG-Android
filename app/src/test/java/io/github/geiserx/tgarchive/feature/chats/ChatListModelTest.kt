package io.github.geiserx.tgarchive.feature.chats

import io.github.geiserx.tgarchive.api.ApiError
import io.github.geiserx.tgarchive.api.ArchiveException
import io.github.geiserx.tgarchive.api.model.ChatsPage
import io.github.geiserx.tgarchive.api.model.Folder
import kotlinx.coroutines.CompletableDeferred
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
class ChatListModelTest {
    /**
     * The model's scope on the test clock. Not `backgroundScope`: advanceUntilIdle
     * does not wait for background work, so loads would never finish.
     */
    private fun TestScope.modelScope() = CoroutineScope(StandardTestDispatcher(testScheduler))

    private fun TestScope.model(repo: FakeListRepository, archived: Boolean = false) =
        ChatListModel(repo, archived, modelScope())

    private fun refs(model: ChatListModel) = model.state.value.chats.map { it.ref }

    @Test fun theFirstPageLoadsFiftyWithTheArchivedCountAndFolders() = runTest {
        val repo = FakeListRepository(
            chats = { page("a", "b", hasMore = true) },
            archivedCount = { 3 },
            folders = { listOf(Folder(1, "Work", "💼")) },
        )
        val model = model(repo)
        model.open(ChatQuery())
        advanceUntilIdle()
        val state = model.state.value
        assertEquals(listOf(ChatsCall(50, 0, null, false, null)), repo.calls)
        assertEquals(listOf("a", "b"), refs(model))
        assertTrue(state.hasMore)
        assertEquals(3L, state.archivedCount)
        assertEquals(listOf(Folder(1, "Work", "💼")), state.folders)
        assertEquals(ChatQuery(), state.appliedQuery)
        assertFalse(state.loading)
    }

    @Test fun aFailedSideRequestNeverHidesTheChats() = runTest {
        val repo = FakeListRepository(
            chats = { page("a") },
            archivedCount = { throw ArchiveException(ApiError.Offline) },
            folders = { throw ArchiveException(ApiError.Http(500)) },
        )
        val model = model(repo)
        model.open(ChatQuery())
        advanceUntilIdle()
        assertEquals(listOf("a"), refs(model))
        assertNull(model.state.value.error)
        assertEquals(0L, model.state.value.archivedCount)
    }

    @Test fun theArchivedListAndFilteredListsAskForNoSideData() = runTest {
        val repo = FakeListRepository(chats = { page("a") }, archivedCount = { 9 })
        val archived = model(repo, archived = true)
        archived.open(ChatQuery(folderId = 4))
        advanceUntilIdle()
        // The archived list drops the folder and never asks for folders or the count.
        assertEquals(ChatsCall(50, 0, null, true, null), repo.calls.single())
        assertEquals(0, repo.sideCalls)

        val main = model(repo)
        main.open(ChatQuery(folderId = 4))
        advanceUntilIdle()
        assertEquals(ChatsCall(50, 0, null, false, 4), repo.calls.last())
        assertEquals(0, repo.sideCalls)
    }

    @Test fun typingWaitsForAPauseAndOnlyTheLastQueryLoads() = runTest {
        val repo = FakeListRepository(chats = { page("x") })
        val model = model(repo)
        model.open(ChatQuery())
        advanceUntilIdle()
        model.open(ChatQuery("bo"))
        advanceTimeBy(200)
        model.open(ChatQuery("book "))
        advanceTimeBy(ChatListModel.DEBOUNCE_MS - 1)
        runCurrent()
        assertEquals(1, repo.calls.size)
        advanceTimeBy(2)
        runCurrent()
        advanceUntilIdle()
        // Trimmed, and "bo" never went out.
        assertEquals(listOf(null, "book"), repo.calls.map { it.search })
        assertEquals(ChatQuery("book"), model.state.value.appliedQuery)
    }

    @Test fun aFolderChangeLoadsAtOnce() = runTest {
        val repo = FakeListRepository(chats = { page("x") })
        val model = model(repo)
        model.open(ChatQuery())
        advanceUntilIdle()
        model.open(ChatQuery(folderId = 2))
        runCurrent()
        assertEquals(2L, repo.calls.last().folderId)
    }

    @Test fun reopeningTheShownQueryKeepsThePagesAndSendsNothing() = runTest {
        val repo = FakeListRepository(chats = { page("a") })
        val model = model(repo)
        model.open(ChatQuery())
        advanceUntilIdle()
        model.open(ChatQuery("  "))
        advanceUntilIdle()
        assertEquals(1, repo.calls.size)
    }

    @Test fun theNextPageAppendsAndARepeatedRefShowsOnce() = runTest {
        val repo = FakeListRepository(chats = { call ->
            if (call.offset == 0) page("a", "b", hasMore = true) else page("b", "c", "c", hasMore = false)
        })
        val model = model(repo)
        model.open(ChatQuery())
        advanceUntilIdle()
        model.loadMore()
        advanceUntilIdle()
        assertEquals(2, repo.calls.last().offset)
        assertEquals(listOf("a", "b", "c"), refs(model))
        assertFalse(model.state.value.hasMore)
        // No more pages: nothing else goes out.
        model.loadMore()
        advanceUntilIdle()
        assertEquals(2, repo.calls.size)
    }

    @Test fun aFailedRefreshKeepsTheRowsAndAFailedNewQueryShowsNone() = runTest {
        var fail = false
        val repo = FakeListRepository(chats = { if (fail) throw ArchiveException(ApiError.Offline) else page("a") })
        val model = model(repo)
        model.open(ChatQuery())
        advanceUntilIdle()
        fail = true
        model.refresh()
        advanceUntilIdle()
        assertEquals(listOf("a"), refs(model))
        assertEquals(ApiError.Offline, model.state.value.error)

        model.open(ChatQuery(folderId = 1))
        advanceUntilIdle()
        assertEquals(emptyList<String>(), refs(model))
        assertEquals(ApiError.Offline, model.state.value.error)
    }

    @Test fun retryLoadsTheFailedPage() = runTest {
        var fail = false
        val repo = FakeListRepository(chats = { call ->
            if (fail) throw ArchiveException(ApiError.Timeout)
            if (call.offset == 0) page("a", hasMore = true) else page("b")
        })
        val model = model(repo)
        model.open(ChatQuery())
        advanceUntilIdle()
        fail = true
        model.loadMore()
        advanceUntilIdle()
        assertEquals(ApiError.Timeout, model.state.value.error)
        // An error stops automatic paging until Retry.
        model.loadMore()
        advanceUntilIdle()
        assertEquals(2, repo.calls.size)
        fail = false
        model.retry()
        advanceUntilIdle()
        assertEquals(1, repo.calls.last().offset)
        assertEquals(listOf("a", "b"), refs(model))
        assertNull(model.state.value.error)
    }

    @Test fun retryAfterAFirstPageFailureLoadsTheFirstPage() = runTest {
        var fail = true
        val repo = FakeListRepository(chats = { if (fail) throw ArchiveException(ApiError.Offline) else page("a") })
        val model = model(repo)
        model.open(ChatQuery())
        advanceUntilIdle()
        assertEquals(ApiError.Offline, model.state.value.error)
        fail = false
        model.retry()
        advanceUntilIdle()
        assertEquals(0, repo.calls.last().offset)
        assertEquals(listOf("a"), refs(model))
    }

    @Test fun anEndedSessionShowsNoError() = runTest {
        val repo = FakeListRepository(chats = { throw ArchiveException(ApiError.SessionEnded) })
        val model = model(repo)
        model.open(ChatQuery())
        advanceUntilIdle()
        assertNull(model.state.value.error)
    }

    @Test fun anAnswerForAReplacedQueryIsDropped() = runTest {
        val gate = CompletableDeferred<Unit>()
        val repo = FakeListRepository(chats = { call -> page(if (call.folderId == 1L) "old" else "new") })
        val model = model(repo)
        model.open(ChatQuery())
        advanceUntilIdle()
        repo.gate = gate
        model.open(ChatQuery(folderId = 1))
        runCurrent()
        model.open(ChatQuery(folderId = 2))
        runCurrent()
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("new"), refs(model))
        assertEquals(ChatQuery(folderId = 2), model.state.value.appliedQuery)
        assertFalse(model.state.value.loading)
    }

    @Test fun refreshShowsThePullIndicatorOnlyWhileItRuns() = runTest {
        val gate = CompletableDeferred<Unit>()
        val repo = FakeListRepository(chats = { page("a") })
        val model = model(repo)
        model.open(ChatQuery())
        advanceUntilIdle()
        assertFalse(model.state.value.refreshing)
        repo.gate = gate
        model.refresh()
        runCurrent()
        assertTrue(model.state.value.refreshing)
        gate.complete(Unit)
        advanceUntilIdle()
        assertFalse(model.state.value.refreshing)
    }

    @Test fun uniqueKeepsTheFirstOfEachRef() {
        assertEquals(listOf("a", "b"), ChatListModel.unique(page("a", "b", "a").chats).map { it.ref })
        assertEquals(emptyList<String>(), ChatListModel.unique(ChatsPage(emptyList()).chats).map { it.ref })
    }
}
