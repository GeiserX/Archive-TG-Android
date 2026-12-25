package io.github.geiserx.tgarchive.feature.search

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.geiserx.tgarchive.api.ApiError
import io.github.geiserx.tgarchive.api.ArchiveException
import io.github.geiserx.tgarchive.api.ArchiveRepository
import io.github.geiserx.tgarchive.api.model.SearchResult
import io.github.geiserx.tgarchive.api.showingRetry
import io.github.geiserx.tgarchive.ui.navigation.Route
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** What the Search screen shows. Immutable: every change is a new value. */
data class SearchState(
    val results: List<SearchResult> = emptyList(),
    val hasMore: Boolean = false,
    /** False when the server has no full-text index, so every search answers empty. */
    val indexed: Boolean = true,
    val isLoading: Boolean = false,
    /** The last failure; null when the rows on screen are current. Never [ApiError.SessionEnded]. */
    val error: ApiError? = null,
    /** The query the rows answer; null before the first search and after the field is cleared. */
    val appliedQuery: String? = null,
    /** The offset of the next page: every row the server sent, repeats included. */
    val nextOffset: Int = 0,
    /**
     * Changes each time a new query's rows replace the list, so the screen can
     * scroll to the top without saving the query text itself.
     */
    val listRevision: Long = 0,
) {
    /** More rows exist and the server still takes the offset they start at. */
    val canLoadMore: Boolean get() = hasMore && error == null && nextOffset <= SearchViewModel.MAX_OFFSET

    /** More rows exist past the deepest offset the server accepts. */
    val reachedOffsetLimit: Boolean get() = hasMore && nextOffset > SearchViewModel.MAX_OFFSET
}

/** A message ID is unique within its chat only, so a hit is the chat and the ID together. */
data class SearchKey(val ref: String, val id: Long)

val SearchResult.key: SearchKey get() = SearchKey(chat.ref, id)

/**
 * Where tapping the hit goes: its chat, opened at the message. A forum hit has
 * a topic title but no topic ID, so the thread opens without a topic filter
 * rather than with an invented one (docs/API.md, "Search and totals").
 */
val SearchResult.route: Route.Thread get() = Route.Thread(ref = chat.ref, topicId = null, anchor = id)

/**
 * Global search: a word-prefix search across every chat the login sees.
 *
 * Typing waits for a [DEBOUNCE_MS] pause. The query is trimmed and capped at
 * the server's 500 code points on a character boundary. A blank field clears
 * at once. The next page loads when the end of the list shows, until the
 * server's offset limit. One load runs at a time: a new query or a cleared
 * field cancels the load in flight, and a generation counter drops any answer
 * that still arrives for an older one, because cancellation can race a
 * response.
 *
 * The query and the rows live only here, in memory: they survive rotation and
 * tab switches with the ViewModel, and are never written to saved state.
 */
class SearchViewModel(
    private val repository: ArchiveRepository,
    private val debounceMs: Long = DEBOUNCE_MS,
) : ViewModel() {
    private val mutableState = MutableStateFlow(SearchState())
    val state: StateFlow<SearchState> = mutableState.asStateFlow()

    /** The text in the search field, exactly as typed. */
    var query: String by mutableStateOf("")
        private set

    /** Never reset, so a cleared field and a new search still change [SearchState.listRevision]. */
    private var nextRevision = System.nanoTime()
    private var typing: Job? = null
    private var load: Job? = null
    /** Bumped by every load and by clearing; an answer for an older one is dropped. */
    private var generation = 0L

    /** The field changed: replaces any search still waiting or loading. */
    fun onQueryChange(text: String) {
        query = text
        typing?.cancel()
        // A banner belongs to the query that failed. Once the field asks for
        // something else, its Retry would load the old query under the new text.
        val pending = normalized(text)
        mutableState.update {
            when {
                it.error == null || pending == it.appliedQuery -> it
                // A failed first page left no rows: nothing answers any query now.
                it.results.isEmpty() -> it.copy(error = null, appliedQuery = null)
                else -> it.copy(error = null)
            }
        }
        typing = viewModelScope.launch { search(text) }
    }

    /** The next page, when the server has one and nothing else is loading. */
    fun loadMore() = loadMore(retry = false)

    private fun loadMore(retry: Boolean) {
        val current = mutableState.value
        val query = current.appliedQuery ?: return
        if (!current.canLoadMore || load != null) return
        // The field asks for another query: its own search replaces these rows.
        if (normalized(this.query) != query) return
        val offset = current.nextOffset
        // Undispatched, so the load is registered before this returns and a
        // second call in the same frame cannot start the same page again.
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) { runLoad { loadPage(query, offset, it, retry) } }
    }

    /** After an error: the next page when rows show, else the first page again. */
    fun retry() {
        val current = mutableState.value
        val query = current.appliedQuery ?: return
        // Only the query still in the field is retried; another one has its own search.
        if (normalized(this.query) != query) return
        if (current.results.isEmpty()) {
            // Nothing answers this query until the load does, so the field can leave it and come back.
            mutableState.update { it.copy(error = null, appliedQuery = null) }
            viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) { runLoad { loadFirstPage(query, it, retry = true) } }
        } else {
            mutableState.update { it.copy(error = null) }
            loadMore(retry = true)
        }
    }

    internal suspend fun search(text: String) {
        val query = normalized(text)
        if (query == null) {
            clear()
            return
        }
        val current = mutableState.value
        if (query == current.appliedQuery && !(current.results.isEmpty() && current.error != null)) return
        if (debounceMs > 0) delay(debounceMs)
        runLoad { loadFirstPage(query, it) }
    }

    private fun clear() {
        load?.cancel()
        load = null
        generation++
        mutableState.value = SearchState(listRevision = mutableState.value.listRevision)
    }

    /**
     * Runs [work] as the only load: it replaces any load in flight, and is
     * cancelled with the calling coroutine (a keystroke cancels the typing job,
     * which cancels its load).
     */
    private suspend fun runLoad(work: suspend (Long) -> Unit) {
        load?.cancel()
        val current = ++generation
        mutableState.update { it.copy(isLoading = true) }
        val job = viewModelScope.launch { work(current) }
        load = job
        try {
            job.join()
        } finally {
            job.cancel()
            if (current == generation) {
                load = null
                mutableState.update { it.copy(isLoading = false) }
            }
        }
    }

    private suspend fun isCurrent(generation: Long) =
        generation == this.generation && currentCoroutineContext().isActive

    private suspend fun loadFirstPage(query: String, generation: Long, retry: Boolean = false) {
        try {
            val page = showingRetry(retry) { repository.search(query, limit = PAGE_SIZE, offset = 0) }
            if (!isCurrent(generation)) return
            mutableState.update {
                it.copy(
                    results = unique(page.results),
                    // An empty page cannot move the offset, so it ends paging even when it claims more.
                    hasMore = page.hasMore && page.results.isNotEmpty(),
                    indexed = page.indexed,
                    nextOffset = page.results.size,
                    appliedQuery = query,
                    error = null,
                    listRevision = if (it.appliedQuery != query) ++nextRevision else it.listRevision,
                )
            }
        } catch (failure: ArchiveException) {
            // A retry fails late: the field can already ask for another query.
            if (!isCurrent(generation) || normalized(this.query) != query) return
            mutableState.update {
                // A failed new query shows no rows from the one before.
                val base = if (it.appliedQuery != query) {
                    it.copy(results = emptyList(), hasMore = false, indexed = true, nextOffset = 0, listRevision = ++nextRevision)
                } else {
                    it
                }
                base.copy(appliedQuery = query, error = shown(failure.error))
            }
        }
    }

    private suspend fun loadPage(query: String, offset: Int, generation: Long, retry: Boolean) {
        try {
            val page = showingRetry(retry) { repository.search(query, limit = PAGE_SIZE, offset = offset) }
            if (!isCurrent(generation) || mutableState.value.appliedQuery != query) return
            mutableState.update { current ->
                val known = current.results.mapTo(HashSet()) { it.key }
                current.copy(
                    results = current.results + unique(page.results).filter { it.key !in known },
                    hasMore = page.hasMore && page.results.isNotEmpty(),
                    indexed = page.indexed,
                    nextOffset = offset + page.results.size,
                    error = null,
                )
            }
        } catch (failure: ArchiveException) {
            // The field already asks for another query: no banner for this one.
            if (!isCurrent(generation) || normalized(this.query) != query) return
            mutableState.update { it.copy(error = shown(failure.error)) }
        }
    }

    override fun onCleared() {
        typing?.cancel()
        load?.cancel()
    }

    companion object {
        const val PAGE_SIZE = 20
        /** The server takes 1 to 500 characters, counted as Unicode code points. */
        const val MAX_QUERY_LENGTH = 500
        /** The highest `offset` the server accepts. */
        const val MAX_OFFSET = 5000
        const val DEBOUNCE_MS = 300L

        /**
         * The query as sent: trimmed, and cut to the longest run of whole
         * characters within the server's limit. Null when nothing is left.
         */
        fun normalized(text: String): String? {
            val trimmed = text.trim()
            if (trimmed.isEmpty()) return null
            val bounds = Graphemes.boundaries(trimmed)
            var length = 0
            var end = 0
            for (i in 0 until bounds.size - 1) {
                length += trimmed.codePointCount(bounds[i], bounds[i + 1])
                if (length > MAX_QUERY_LENGTH) break
                end = bounds[i + 1]
            }
            return trimmed.substring(0, end).trim().ifEmpty { null }
        }

        /**
         * A 401 already ended the session in the HTTP layer (lane A), which
         * closes this screen; showing it here too would flash a banner.
         */
        private fun shown(error: ApiError): ApiError? = error.takeUnless { it == ApiError.SessionEnded }

        /** Offset paging can repeat a hit when new messages arrive between pages, so each message shows once. */
        private fun unique(results: List<SearchResult>): List<SearchResult> {
            val seen = HashSet<SearchKey>()
            return results.filter { seen.add(it.key) }
        }
    }
}
