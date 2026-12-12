package io.github.geiserx.tgarchive.feature.chats

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.geiserx.tgarchive.api.ApiError
import io.github.geiserx.tgarchive.api.ArchiveException
import io.github.geiserx.tgarchive.api.ArchiveRepository
import io.github.geiserx.tgarchive.api.model.Chat
import io.github.geiserx.tgarchive.api.model.Folder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the list shows: the server-side title search and the folder filter. */
data class ChatQuery(val search: String = "", val folderId: Long? = null) {
    /** The query as the server gets it: a trimmed search, and no folder on the archived list. */
    fun normalized(archived: Boolean) = ChatQuery(search.trim(), if (archived) null else folderId)
}

/**
 * What the chat list shows.
 *
 * @property appliedQuery the query the shown rows answer, null before the first answer.
 * @property loading a load is running (first page, refresh, next page or retry).
 * @property refreshing the running load is a pull to refresh, for the pull indicator.
 * @property archivedCount the "Archived (n)" row; zero hides it. Only the main list asks.
 * @property folders the folder menu; empty hides it. Only the main list asks.
 */
@Immutable
data class ChatListState(
    val chats: List<Chat> = emptyList(),
    val hasMore: Boolean = false,
    val loading: Boolean = false,
    val refreshing: Boolean = false,
    val error: ApiError? = null,
    val archivedCount: Long = 0,
    val folders: List<Folder> = emptyList(),
    val appliedQuery: ChatQuery? = null,
)

/**
 * The chat list's pages, as on iOS: the first page on open, the next one when
 * the end of the list shows, and the first again on pull to refresh, a new
 * search or a folder change. One load runs at a time; a newer load replaces
 * an older one, and an answer for an older one is dropped.
 *
 * Typing waits [DEBOUNCE_MS] for a pause; the first load and a folder change
 * do not wait. The archived count and the folders ride along with the
 * unfiltered first page of the main list, and their failure never hides the
 * chats. A failed refresh keeps the rows it would have replaced; a failed new
 * query shows none. A 401 is not shown: the transport already ended the
 * session, and the shell is replaced.
 */
class ChatListModel(
    private val repository: ArchiveRepository,
    val archived: Boolean,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(ChatListState())
    val state: StateFlow<ChatListState> = _state.asStateFlow()

    /**
     * The search field's text. It lives here, in memory, so it survives
     * rotation without entering a saved bundle (docs/DESIGN.md).
     */
    var searchText: String by mutableStateOf("")

    private var job: Job? = null
    /** Bumped by every load; an answer for an older one is dropped. */
    private var generation = 0L
    /** The query the screen asked for last, applied or still waiting. */
    private var requested: ChatQuery? = null

    /**
     * Shows [query]. Does nothing when it already shows (coming back to the
     * list keeps its pages), unless the last attempt at it failed with no rows.
     */
    fun open(query: ChatQuery) {
        val wanted = query.normalized(archived)
        val current = _state.value
        if (wanted == requested) {
            val failedWithNoRows = current.appliedQuery == wanted && current.chats.isEmpty() && current.error != null
            if (!failedWithNoRows) return
        }
        val typing = current.appliedQuery != null && wanted.folderId == current.appliedQuery.folderId &&
            wanted.search != current.appliedQuery.search
        requested = wanted
        run(refreshing = false) { generation ->
            if (typing) delay(DEBOUNCE_MS)
            loadFirstPage(wanted, generation)
        }
    }

    /** Pull to refresh: the first page again, with the archived count and the folders. */
    fun refresh() {
        val query = requested ?: ChatQuery()
        requested = query
        run(refreshing = true) { generation -> loadFirstPage(query, generation) }
    }

    /** The next page, when the server has one and nothing else is loading. */
    fun loadMore() {
        val current = _state.value
        val query = current.appliedQuery ?: return
        if (!current.hasMore || job?.isActive == true || current.error != null || query != requested) return
        run(refreshing = false) { generation -> loadPage(query, current.chats.size, generation) }
    }

    /** After an error: the next page when rows show, else the first. */
    fun retry() {
        val query = requested ?: ChatQuery()
        val rows = _state.value.chats
        _state.update { it.copy(error = null) }
        run(refreshing = false) { generation ->
            if (rows.isEmpty() || _state.value.appliedQuery != query) loadFirstPage(query, generation)
            else loadPage(query, rows.size, generation)
        }
    }

    private fun run(refreshing: Boolean, work: suspend (Long) -> Unit) {
        job?.cancel()
        val current = ++generation
        _state.update { it.copy(loading = true, refreshing = refreshing) }
        job = scope.launch {
            try {
                work(current)
            } finally {
                if (current == generation) _state.update { it.copy(loading = false, refreshing = false) }
            }
        }
    }

    private suspend fun loadFirstPage(query: ChatQuery, generation: Long) {
        val sideLoads = !archived && query == ChatQuery()
        try {
            coroutineScope {
                val count = if (sideLoads) async { optional { repository.archivedCount() } } else null
                val folders = if (sideLoads) async { optional { repository.folders() } } else null
                val page = repository.chats(
                    limit = PAGE_SIZE, offset = 0, search = query.search.ifEmpty { null },
                    archived = archived, folderId = query.folderId,
                )
                val counted = count?.await()
                val listed = folders?.await()
                if (generation != this@ChatListModel.generation) return@coroutineScope
                _state.update {
                    it.copy(
                        chats = unique(page.chats),
                        hasMore = page.hasMore,
                        appliedQuery = query,
                        error = null,
                        archivedCount = counted ?: it.archivedCount,
                        folders = listed ?: it.folders,
                    )
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ArchiveException) {
            if (generation != this.generation) return
            _state.update {
                val sameQuery = it.appliedQuery == query
                it.copy(
                    chats = if (sameQuery) it.chats else emptyList(),
                    hasMore = if (sameQuery) it.hasMore else false,
                    appliedQuery = query,
                    error = e.error.shown(),
                )
            }
        }
    }

    private suspend fun loadPage(query: ChatQuery, offset: Int, generation: Long) {
        try {
            val page = repository.chats(
                limit = PAGE_SIZE, offset = offset, search = query.search.ifEmpty { null },
                archived = archived, folderId = query.folderId,
            )
            if (generation != this.generation) return
            _state.update { state ->
                if (state.appliedQuery != query) return@update state
                val known = state.chats.mapTo(HashSet()) { it.ref }
                state.copy(
                    chats = state.chats + unique(page.chats).filter { it.ref !in known },
                    hasMore = page.hasMore,
                    error = null,
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ArchiveException) {
            if (generation != this.generation) return
            _state.update { it.copy(error = e.error.shown()) }
        }
    }

    /** A side request whose failure leaves the list alone. */
    private suspend fun <T> optional(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: ArchiveException) {
        null
    }

    companion object {
        const val PAGE_SIZE = 50
        const val DEBOUNCE_MS = 300L

        /**
         * Offset paging can repeat a row when the list moves between pages, so
         * a ref shows once. Rows with different refs are never merged.
         */
        fun unique(chats: List<Chat>): List<Chat> {
            val seen = HashSet<String>()
            return chats.filter { seen.add(it.ref) }
        }
    }
}

/** The error a list shows for [this], or null for the ones it never shows (the session already ended). */
internal fun ApiError.shown(): ApiError? = if (this == ApiError.SessionEnded) null else this

/** Keeps a [ChatListModel] through rotation, scoped to its route by the shell. */
class ChatListViewModel(repository: ArchiveRepository, archived: Boolean) : ViewModel() {
    val model = ChatListModel(repository, archived, viewModelScope)
}
