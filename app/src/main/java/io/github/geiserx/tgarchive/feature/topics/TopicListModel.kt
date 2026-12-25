package io.github.geiserx.tgarchive.feature.topics

import android.os.SystemClock
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.geiserx.tgarchive.api.ApiError
import io.github.geiserx.tgarchive.api.ArchiveException
import io.github.geiserx.tgarchive.api.ArchiveRepository
import io.github.geiserx.tgarchive.api.pauses
import io.github.geiserx.tgarchive.api.model.Chat
import io.github.geiserx.tgarchive.api.model.Topic
import io.github.geiserx.tgarchive.api.showingRetry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * What a forum's topic list shows.
 *
 * @property chat the forum itself, for the title; null until it loads or when it fails.
 * @property loaded the topics answered at least once.
 * @property refreshing the running load is a pull to refresh.
 * @property unavailable the server answered 404: the forum is gone for this
 *   login, so nothing it showed stays on screen.
 */
@Immutable
data class TopicListState(
    val chat: Chat? = null,
    val topics: List<Topic> = emptyList(),
    val loading: Boolean = false,
    val refreshing: Boolean = false,
    val loaded: Boolean = false,
    val error: ApiError? = null,
    val unavailable: Boolean = false,
)

/**
 * The topics of one forum chat, as on iOS: pinned first, hidden ones left
 * out, the server's order otherwise. Closed topics stay listed and open, so
 * archived discussions stay readable. Loads once; coming back keeps what it
 * shows. The forum's own row (for the title) loads beside the topics, and its
 * failure never hides them. A failed load keeps the rows it shows, except a
 * 404: then the forum is gone, its title and topics are cleared and the model
 * stops loading.
 */
class TopicListModel(
    private val repository: ArchiveRepository,
    val ref: String,
    private val scope: CoroutineScope,
    private val elapsed: () -> Long = SystemClock::elapsedRealtime,
) {
    private val _state = MutableStateFlow(TopicListState())
    val state: StateFlow<TopicListState> = _state.asStateFlow()
    private var job: Job? = null

    /** Loads once, or again after a failure, but not during a pause the server asked for. */
    fun open() {
        val current = _state.value
        if ((current.loaded && current.error == null) || current.unavailable || job?.isActive == true) return
        if (current.error.pauses(elapsed)) return
        load(refreshing = false)
    }

    /** Pull to refresh. */
    fun refresh() = load(refreshing = true)

    /** After an error. The banner goes while it tries. */
    fun retry() {
        if (job?.isActive == true) return
        _state.update { it.copy(error = null) }
        load(refreshing = _state.value.topics.isNotEmpty(), retry = true)
    }

    private fun load(refreshing: Boolean, retry: Boolean = false) {
        if (job?.isActive == true || _state.value.unavailable) return
        _state.update { it.copy(loading = true, refreshing = refreshing) }
        job = scope.launch {
            try {
                coroutineScope {
                    if (_state.value.chat == null) launch {
                        val chat = try {
                            repository.chat(ref)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: ArchiveException) {
                            // The chat row only supplies the title. Topics that
                            // load prove the forum is readable, so a failed or
                            // missing row (404 included) costs the title only;
                            // a topics 404 is what marks the forum unavailable.
                            null
                        }
                        if (chat != null) _state.update { it.copy(chat = chat) }
                    }
                    val topics = showingRetry(retry) { repository.topics(ref) }
                    _state.update { it.copy(topics = visible(topics), loaded = true, error = null) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: ArchiveException) {
                _state.update {
                    when (e.error) {
                        ApiError.NotFound -> TopicListState(unavailable = true)
                        ApiError.SessionEnded -> it.copy(error = null)
                        else -> it.copy(error = e.error)
                    }
                }
            } finally {
                _state.update { it.copy(loading = false, refreshing = false) }
            }
        }
    }

    companion object {
        /** Hidden topics are skipped; pinned ones come first; the rest keep the server's order. */
        fun visible(topics: List<Topic>): List<Topic> {
            val shown = topics.filterNot { it.isHidden }
            return shown.filter { it.isPinned } + shown.filterNot { it.isPinned }
        }
    }
}

/** Keeps a [TopicListModel] through rotation, scoped to its route by the shell. */
class TopicListViewModel(repository: ArchiveRepository, ref: String) : ViewModel() {
    val model = TopicListModel(repository, ref, viewModelScope)
}
