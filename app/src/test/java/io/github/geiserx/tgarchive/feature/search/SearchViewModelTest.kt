package io.github.geiserx.tgarchive.feature.search

import io.github.geiserx.tgarchive.api.ApiError
import io.github.geiserx.tgarchive.api.ArchiveDecoder
import io.github.geiserx.tgarchive.api.ArchiveException
import io.github.geiserx.tgarchive.api.model.SearchPage
import io.github.geiserx.tgarchive.feature.search.FakeSearchRepository.Companion.page
import io.github.geiserx.tgarchive.ui.navigation.Route
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The search model on virtual time: a debounce or a slow answer is a point on
 * the test clock, never a real sleep, so a slow runner cannot reorder events
 * (iOS PR #35 lost such a race to a fixed 100 ms pause).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModelTest {
    private val repository = FakeSearchRepository()

    @Before fun setUp() = Dispatchers.setMain(StandardTestDispatcher())
    @After fun tearDown() = Dispatchers.resetMain()

    private fun model() = SearchViewModel(repository)

    /** Types [text] and lets the debounce and the answer run. */
    private fun TestScope.type(model: SearchViewModel, text: String) {
        model.onQueryChange(text)
        advanceUntilIdle()
    }

    private fun fixture(name: String) =
        checkNotNull(javaClass.getResource("/fixtures/v10/$name.json")).readText()

    private val queries get() = repository.requests.map { it.query }
    private val offsets get() = repository.requests.map { it.offset }

    @Test fun aSearchSendsTheTrimmedQueryWith20PerPage() = runTest {
        val fixture = ArchiveDecoder.decode<SearchPage>(fixture("search"))
        repository.respond = { fixture }
        val model = model()
        type(model, "  the ")

        assertEquals(listOf(SearchRequest("the", 20, 0)), repository.requests)
        val state = model.state.value
        assertEquals(fixture.results.size, state.results.size)
        assertEquals("Weekend Hikers", state.results.first().chat.title)
        assertTrue(state.results.first().isDeleted)
        assertTrue(state.hasMore)
        assertTrue(state.indexed)
        assertEquals("the", state.appliedQuery)
        assertEquals(fixture.results.size, state.nextOffset)
        assertNull(state.error)
        assertFalse(state.isLoading)
        assertEquals("  the ", model.query)
    }

    @Test fun aHitOpensItsChatAtTheMessageWithoutATopic() {
        val hit = FakeSearchRepository.hit("UtB4DrfIxOJyfIL1mRcO0w", 36).copy(topicTitle = "Woodworking")
        assertEquals(Route.Thread(ref = "UtB4DrfIxOJyfIL1mRcO0w", topicId = null, anchor = 36), hit.route)
    }

    @Test fun typingWaits300MsAndAKeystrokeWithinThePauseReplacesTheSearch() = runTest {
        repository.respond = { page(listOf("a" to 1L), hasMore = false) }
        val model = model()
        model.onQueryChange("so")
        advanceTimeBy(150)
        runCurrent()
        assertTrue(repository.requests.isEmpty())

        model.onQueryChange("sol")
        advanceTimeBy(299)
        runCurrent()
        assertTrue("the pause restarts with each keystroke", repository.requests.isEmpty())
        advanceTimeBy(1)
        runCurrent()
        assertEquals(listOf("sol"), queries)
        advanceUntilIdle()
        assertEquals("sol", model.state.value.appliedQuery)
    }

    @Test fun aNewQueryCancelsTheRequestInFlightAndItsLateAnswerIsDropped() = runTest {
        val slowAnswer = CompletableDeferred<SearchPage>()
        var slowCancelled = false
        repository.respond = { request ->
            if (request.query == "slow") {
                try {
                    slowAnswer.await()
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    slowCancelled = true
                    throw cancelled
                }
            } else {
                page(listOf("fast" to 2L), hasMore = false)
            }
        }
        val model = model()
        model.onQueryChange("slow")
        advanceTimeBy(301)
        runCurrent()
        assertEquals("the slow search reached the repository", listOf("slow"), queries)
        assertTrue(model.state.value.isLoading)

        model.onQueryChange("fast")
        runCurrent()
        assertTrue("typing again cancels the request in flight", slowCancelled)
        slowAnswer.complete(page(listOf("slow" to 1L), hasMore = false))
        advanceUntilIdle()

        assertEquals(listOf("slow", "fast"), queries)
        assertEquals(listOf(SearchKey("fast", 2)), model.state.value.results.map { it.key })
        assertEquals("fast", model.state.value.appliedQuery)
        assertFalse(model.state.value.isLoading)
    }

    @Test fun anAnswerThatIgnoresCancellationStillCannotOverwriteANewerQuery() = runTest {
        // A repository that finishes its work even after cancellation (as a
        // response racing the cancel would) must not leak stale rows.
        val gate = CompletableDeferred<Unit>()
        repository.respond = { request ->
            if (request.query == "old") {
                kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { gate.await() }
                page(listOf("old" to 1L), hasMore = false)
            } else {
                page(listOf("new" to 2L), hasMore = false)
            }
        }
        val model = model()
        model.onQueryChange("old")
        advanceTimeBy(301)
        runCurrent()
        model.onQueryChange("new")
        advanceUntilIdle()
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf(SearchKey("new", 2)), model.state.value.results.map { it.key })
        assertEquals("new", model.state.value.appliedQuery)
    }

    @Test fun clearingEmptiesTheListAtOnceWithoutARequestAndDropsASearchInFlight() = runTest {
        val gate = CompletableDeferred<Unit>()
        repository.respond = { request ->
            if (request.query == "slow") gate.await()
            page(listOf("a" to 1L), hasMore = true)
        }
        val model = model()
        type(model, "fast")
        assertEquals(1, model.state.value.results.size)

        model.onQueryChange("slow")
        advanceTimeBy(301)
        runCurrent()
        // Clear only once the slow request has reached the repository.
        assertEquals("the slow search never reached the repository", 2, repository.requests.size)

        model.onQueryChange("   ")
        runCurrent()
        gate.complete(Unit)
        model.state.value.let {
            assertTrue(it.results.isEmpty())
            assertNull(it.appliedQuery)
            assertFalse(it.hasMore)
            assertFalse(it.isLoading)
        }
        advanceUntilIdle()
        model.state.value.let {
            assertTrue(it.results.isEmpty())
            assertNull(it.appliedQuery)
            assertNull(it.error)
        }
        assertEquals(2, repository.requests.size)
    }

    @Test fun clearingWhileTheDebounceWaitsSendsNothing() = runTest {
        val model = model()
        model.onQueryChange("pending")
        advanceTimeBy(100)
        model.onQueryChange("")
        advanceUntilIdle()
        assertTrue(repository.requests.isEmpty())
        assertNull(model.state.value.appliedQuery)
    }

    @Test fun theSameQueryAgainKeepsTheResultsInsteadOfAskingTheServer() = runTest {
        repository.respond = { page(listOf("a" to 1L), hasMore = false) }
        val model = model()
        type(model, "walk")
        type(model, " walk ")
        type(model, "walking")
        type(model, "walk")
        assertEquals(listOf("walk", "walking", "walk"), queries)
    }

    @Test fun goingBackToTheShownQueryBeforeTheDebounceEndsCancelsTheOtherOne() = runTest {
        repository.respond = { page(listOf("a" to 1L), hasMore = false) }
        val model = model()
        type(model, "walk")
        model.onQueryChange("walks")
        advanceTimeBy(200)
        model.onQueryChange("walk")
        advanceUntilIdle()
        assertEquals(listOf("walk"), queries)
        assertEquals("walk", model.state.value.appliedQuery)
    }

    @Test fun aQueryIsCutTo500CodePointsWithoutSplittingACharacter() = runTest {
        val family = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67" // one character, five code points
        val cases = listOf(
            "a".repeat(600) to "a".repeat(500),
            "x".repeat(5) + family.repeat(120) to "x".repeat(5) + family.repeat(99),
            // e + combining acute is one character of two code points: 250 fit exactly, 251 do not.
            "é".repeat(251) to "é".repeat(250),
            "x" + "é".repeat(250) to "x" + "é".repeat(249),
            "short" to "short",
        )
        for ((input, sent) in cases) {
            assertEquals(sent, SearchViewModel.normalized(input))
            assertTrue(sent.codePointCount(0, sent.length) <= 500)
        }
        val model = model()
        type(model, cases[1].first)
        assertEquals(cases[1].second, queries.single())
    }

    @Test fun blankInputIsNoQuery() {
        assertNull(SearchViewModel.normalized(""))
        assertNull(SearchViewModel.normalized(" \n\t "))
        assertNull(SearchViewModel.normalized("  "))
    }

    @Test fun pagesFollowTheRowsTheServerSentAndARepeatedMessageShowsOnce() = runTest {
        repository.respond = { request ->
            when (request.offset) {
                // The same message ID in two chats is two hits.
                0 -> page(listOf("a" to 1L, "b" to 1L, "a" to 1L), hasMore = true)
                3 -> page(listOf("b" to 1L, "a" to 2L), hasMore = false)
                else -> throw ArchiveException(ApiError.Http(500))
            }
        }
        val model = model()
        type(model, "q")
        model.loadMore()
        advanceUntilIdle()
        assertEquals(listOf(0, 3), offsets)
        assertEquals(
            listOf(SearchKey("a", 1), SearchKey("b", 1), SearchKey("a", 2)),
            model.state.value.results.map { it.key },
        )
        assertEquals(5, model.state.value.nextOffset)
        assertFalse(model.state.value.hasMore)
        model.loadMore()
        advanceUntilIdle()
        assertEquals(2, repository.requests.size)
    }

    @Test fun pagingStopsAtTheServersOffsetLimitAndSaysThereIsMore() = runTest {
        // 100 rows a page reach the limit in 51 requests; the model never asks past offset 5000.
        repository.respond = { request ->
            if (request.offset !in 0..5000) throw ArchiveException(ApiError.InvalidRequest)
            page((request.offset until request.offset + 100).map { "c" to it.toLong() }, hasMore = true)
        }
        val model = model()
        type(model, "q")
        while (model.state.value.canLoadMore) {
            model.loadMore()
            advanceUntilIdle()
        }
        assertEquals(5000, offsets.last())
        assertEquals(51, repository.requests.size)
        assertEquals(5100, model.state.value.results.size)
        assertTrue(model.state.value.reachedOffsetLimit)
        assertNull(model.state.value.error)
        model.loadMore()
        advanceUntilIdle()
        assertEquals(51, repository.requests.size)
    }

    @Test fun anEmptyPageThatClaimsMoreEndsThePaging() = runTest {
        repository.respond = { request ->
            if (request.offset == 0) page(listOf("a" to 1L), hasMore = true) else page(emptyList(), hasMore = true)
        }
        val model = model()
        type(model, "q")
        model.loadMore()
        advanceUntilIdle()
        model.state.value.let {
            assertFalse(it.hasMore)
            assertFalse(it.canLoadMore)
            assertFalse(it.reachedOffsetLimit)
        }
    }

    @Test fun anEmptyFirstPageThatClaimsMoreAsksForNothingElse() = runTest {
        repository.respond = { page(emptyList(), hasMore = true) }
        val model = model()
        type(model, "q")
        model.state.value.let {
            assertFalse(it.hasMore)
            assertFalse(it.canLoadMore)
            assertFalse(it.reachedOffsetLimit)
            assertEquals("q", it.appliedQuery)
        }
        model.loadMore()
        advanceUntilIdle()
        assertEquals("offset 0 is never asked for twice", listOf(0), offsets)
    }

    @Test fun onlyOnePageLoadsAtATime() = runTest {
        val gate = CompletableDeferred<Unit>()
        repository.respond = { request ->
            if (request.offset > 0) gate.await()
            page(listOf("a" to (request.offset + 1).toLong()), hasMore = true)
        }
        val model = model()
        type(model, "q")
        // Three calls in one frame, before any coroutine gets to run.
        model.loadMore()
        model.loadMore()
        model.loadMore()
        runCurrent()
        assertEquals(listOf(0, 1), offsets)
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(2, model.state.value.results.size)
    }

    @Test fun aNewQueryDropsTheNextPageOfTheOldOne() = runTest {
        val gate = CompletableDeferred<Unit>()
        repository.respond = { request ->
            if (request.query == "old" && request.offset > 0) gate.await()
            page(listOf(request.query to (request.offset + 1).toLong()), hasMore = true)
        }
        val model = model()
        type(model, "old")
        model.loadMore()
        runCurrent()
        type(model, "new")
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf(SearchKey("new", 1)), model.state.value.results.map { it.key })
    }

    @Test fun aServerWithoutTheIndexAnswersIndexedFalseUntilTheFieldIsCleared() = runTest {
        repository.respond = { page(emptyList(), hasMore = false, indexed = false) }
        val model = model()
        type(model, "q")
        assertFalse(model.state.value.indexed)
        assertTrue(model.state.value.results.isEmpty())
        assertEquals("q", model.state.value.appliedQuery)
        type(model, "")
        assertTrue(model.state.value.indexed)
    }

    @Test fun aFailedNewSearchShowsNoStaleRowsAndRetryAsksAgain() = runTest {
        var failing = false
        repository.respond = {
            if (failing) throw ArchiveException(ApiError.Offline) else page(listOf("a" to 1L), hasMore = false)
        }
        val model = model()
        type(model, "one")
        failing = true
        type(model, "two")
        model.state.value.let {
            assertTrue(it.results.isEmpty())
            assertEquals(ApiError.Offline, it.error)
            assertEquals("two", it.appliedQuery)
        }
        // Typing the failed query again retries it.
        type(model, "two ")
        assertEquals(3, repository.requests.size)

        failing = false
        model.retry()
        assertNull("Retry clears the banner at once", model.state.value.error)
        advanceUntilIdle()
        assertEquals(1, model.state.value.results.size)
        assertEquals(SearchRequest("two", 20, 0), repository.requests.last())
    }

    @Test fun anOldFailureCannotRetryOverANewQuery() = runTest {
        val slowAnswer = CompletableDeferred<SearchPage>()
        var slowCancelled = false
        repository.respond = { request ->
            when (request.query) {
                "a" -> throw ArchiveException(ApiError.Offline)
                else -> try {
                    slowAnswer.await()
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    slowCancelled = true
                    throw cancelled
                }
            }
        }
        val model = model()
        type(model, "a")
        assertEquals(ApiError.Offline, model.state.value.error)

        model.onQueryChange("b")
        assertNull("the banner of a goes with the text it answered", model.state.value.error)
        assertNull(model.state.value.appliedQuery)
        advanceTimeBy(301)
        runCurrent()
        assertEquals(listOf("a", "b"), queries)

        // A Retry tap that was already on its way when the text changed.
        model.retry()
        runCurrent()
        assertEquals("retry never asks for a again", listOf("a", "b"), queries)
        assertFalse("retry never cancels b", slowCancelled)

        slowAnswer.complete(page(listOf("b" to 2L), hasMore = false))
        advanceUntilIdle()
        assertEquals("b", model.state.value.appliedQuery)
        assertEquals(listOf(SearchKey("b", 2)), model.state.value.results.map { it.key })
    }

    @Test fun aRetryThatFailsLateShowsNothingUnderANewQuery() = runTest {
        repository.respond = { request ->
            if (request.query == "a") throw ArchiveException(ApiError.Offline)
            page(listOf("b" to 2L), hasMore = false)
        }
        val model = model()
        type(model, "a")
        model.retry()
        // The retry failed at once, but shows that only after a moment. Meanwhile the text changes.
        advanceTimeBy(600)
        model.onQueryChange("b")
        advanceTimeBy(200)
        runCurrent()
        assertFalse("the retry of a has ended", model.state.value.isLoading)
        assertNull("the failure of a does not come back over b", model.state.value.error)

        // Back to a before b was asked for: a has no answer yet, so the server is asked again.
        type(model, "a")
        assertEquals(listOf("a", "a", "a"), queries)
        assertEquals(ApiError.Offline, model.state.value.error)
        type(model, "b")
        assertEquals("b", model.state.value.appliedQuery)
        assertNull(model.state.value.error)
    }

    @Test fun aRowsKeepingNextPageFailureClearsWhenTheFieldChanges() = runTest {
        repository.respond = { request ->
            if (request.offset == 0 && request.query == "q") {
                page(listOf("a" to 1L), hasMore = true)
            } else if (request.query == "q") {
                throw ArchiveException(ApiError.Offline)
            } else {
                CompletableDeferred<SearchPage>().await()
            }
        }
        val model = model()
        type(model, "q")
        model.loadMore()
        advanceUntilIdle()
        assertEquals(ApiError.Offline, model.state.value.error)

        model.onQueryChange("qr")
        assertNull(model.state.value.error)
        assertEquals("the rows of q stay until qr answers", 1, model.state.value.results.size)
        model.retry()
        runCurrent()
        assertEquals("retry of q is refused while the field says qr", listOf(0, 1), offsets)
        model.loadMore()
        runCurrent()
        assertEquals("q's next page does not start while the field says qr", listOf(0, 1), offsets)
    }

    @Test fun aFailedNextPageKeepsTheRowsAndRetryResumesAtTheSameOffset() = runTest {
        repository.respond = { request ->
            if (request.offset == 0) {
                page(listOf("a" to 1L, "a" to 2L), hasMore = true)
            } else {
                throw ArchiveException(ApiError.DatabaseUnavailable)
            }
        }
        val model = model()
        type(model, "q")
        model.loadMore()
        advanceUntilIdle()
        model.state.value.let {
            assertEquals(2, it.results.size)
            assertEquals(ApiError.DatabaseUnavailable, it.error)
            assertFalse(it.canLoadMore)
        }

        repository.respond = { page(listOf("a" to 3L), hasMore = false) }
        model.retry()
        advanceUntilIdle()
        assertEquals(2, offsets.last())
        assertEquals(3, model.state.value.results.size)
        assertNull(model.state.value.error)
    }

    @Test fun anEndedSessionShowsNoErrorBecauseTheShellAlreadyLeaves() = runTest {
        repository.respond = { throw ArchiveException(ApiError.SessionEnded) }
        val model = model()
        type(model, "q")
        assertNull(model.state.value.error)
        assertFalse(model.state.value.isLoading)
    }

    private companion object {
        /** e followed by a combining acute accent: one character, two code points. */
        const val E_ACUTE = "e\u0301"
    }
}
