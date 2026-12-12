package io.github.geiserx.tgarchive.feature.thread

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.geiserx.tgarchive.R
import io.github.geiserx.tgarchive.api.ApiError
import io.github.geiserx.tgarchive.api.model.Chat
import io.github.geiserx.tgarchive.api.model.Message
import io.github.geiserx.tgarchive.feature.thread.cells.CellContext
import io.github.geiserx.tgarchive.media.MediaTarget
import io.github.geiserx.tgarchive.media.Playback
import io.github.geiserx.tgarchive.session.Session
import io.github.geiserx.tgarchive.ui.navigation.Route
import io.github.geiserx.tgarchive.ui.navigation.RouteCodec
import io.github.geiserx.tgarchive.ui.shared.ErrorBanner
import io.github.geiserx.tgarchive.ui.theme.ArchiveDimens

/**
 * The shell owns the player, file handoff and viewer above this route's lazy rows.
 *
 * [onMedia] gets the tapped item and the media of every message the thread
 * has loaded, in thread order, so the viewer can swipe to its neighbours.
 * [onSaveAs] adds Save As to document cells; null leaves it out.
 */
@Composable
fun ThreadScreen(
    session: Session,
    route: Route.Thread,
    onOpen: (Route) -> Unit,
    onBack: (() -> Unit)?,
    onClose: () -> Unit,
    playback: Playback,
    title: String? = null,
    onMedia: (target: MediaTarget, loaded: List<MediaTarget>) -> Unit = { target, _ ->
        target.media.id?.let { onOpen(Route.Viewer(target.ref, target.messageId, it)) }
    },
    onSaveAs: ((MediaTarget) -> Unit)? = null,
    onUnavailable: () -> Unit = {},
    onSessionEnded: suspend (Long) -> Unit = {},
    openingDocument: MediaTarget? = null,
    onDocumentDismiss: (MediaTarget) -> Unit = {},
    videoSurface: (@Composable (MediaTarget) -> Unit)? = null,
) {
    val model = viewModel<ThreadViewModel>(key = "${session.generation}:${RouteCodec.encode(route)}") {
        ThreadViewModel(session.repository, route)
    }
    val state by key(model) { model.state.collectAsStateWithLifecycle() }
    // Restore before the first fetch. The first placement uses serial 1, and only a
    // subsequent jump resets the viewport. Generation can restart after process death.
    val viewport = rememberSaveable(session.generation, route, state.placement?.serial ?: 1L,
        saver = ThreadViewport.Saver) { ThreadViewport() }
    key(session.generation, route) {
        val cells = remember(session, route, playback, onMedia, onSaveAs, openingDocument, onDocumentDismiss, videoSurface) {
            CellContext(
                route.ref, session.noDownload, session.repository::source, playback,
                onMedia = { target -> onMedia(target, model.state.value.window.messages.mediaTargets(route.ref)) },
                openingDocument = openingDocument,
                onDocumentDismiss = onDocumentDismiss,
                videoSurface = videoSurface,
                onSaveAs = onSaveAs,
            )
        }
        LaunchedEffect(model) { model.open(viewport.manualTop) }
        LaunchedEffect(model, state.unavailable, state.error) {
            if (state.unavailable) onUnavailable()
            if (state.error == ApiError.SessionEnded) onSessionEnded(session.generation)
        }
        Column(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top))
                .imePadding(),
        ) {
            ThreadHeader(title, state.chat, onBack)
            state.error?.let { ErrorBanner(threadError(it), onRetry = model::retry) }
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                when {
                    state.unavailable -> Unavailable(onClose)
                    state.window.messages.isNotEmpty() -> ThreadList(state, model, route.topicId, cells, viewport)
                    state.loading != null || state.placement == null && state.error == null ->
                        CircularProgressIndicator(Modifier.testTag("thread.loading"))
                    state.error == null -> Text(stringResource(R.string.chat_empty))
                }
            }
        }
    }
}

@Composable
private fun ThreadHeader(title: String?, chat: Chat?, onBack: (() -> Unit)?) {
    val name = title.nonBlank() ?: chat?.keptTitle
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            val up = stringResource(R.string.common_back)
            IconButton(onClick = onBack, modifier = Modifier.semantics { contentDescription = up }) {
                Text("‹", Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.headlineLarge)
            }
        }
        Column(Modifier.weight(1f).padding(horizontal = 8.dp).semantics(mergeDescendants = true) { heading() }) {
            if (name != null) Text(
                name, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium,
            )
            if (chat != null && (name == null || chat.accountDeletedAt != null)) {
                Text(stringResource(R.string.chat_deleted_account), style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun Unavailable(onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        text = { Text(stringResource(R.string.chat_unavailable)) },
        confirmButton = {
            TextButton(onClick = onClose) { Text(stringResource(R.string.chat_unavailable_ok)) }
        },
    )
}

@Composable
private fun ThreadList(
    state: ThreadState,
    model: ThreadViewModel,
    topic: Long?,
    cells: CellContext,
    viewport: ThreadViewport,
) {
    val placement = state.placement ?: return
    val window = state.window
    val list = rememberLazyListState()
    PlaceMessages(viewport, list, placement, window)
    // Keep both boundaries observable. A blocked side gets another chance as soon as the other load ends.
    LaunchedEffect(list, viewport, window, state.loading, state.failed) {
        if (state.loading != null || state.failed != null) return@LaunchedEffect
        snapshotFlow {
            val info = list.layoutInfo
            val visible = info.visibleItemsInfo
            when {
                !viewport.ready || info.totalItemsCount != window.messages.size -> null
                window.hasOlder && visible.firstOrNull()?.key == window.messages.first().id -> Load.Older
                window.hasNewer && visible.lastOrNull()?.key == window.messages.last().id -> Load.Newer
                else -> null
            }
        }.collect { edge ->
            when (edge) {
                Load.Older -> model.older()
                Load.Newer -> model.newer()
                else -> Unit
            }
        }
    }
    Box(Modifier.widthIn(max = ArchiveDimens.threadMaxWidth).fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(8.dp).nestedScroll(viewport).testTag("thread.list")
                .alpha(if (viewport.ready || viewport.measured != androidx.compose.ui.unit.IntSize.Zero) 1f else 0f),
            state = list,
            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.Bottom),
        ) {
            itemsIndexed(
                items = window.messages,
                key = { _, message -> message.id },
                contentType = { _, message -> if (message.service) "service" else message.media?.type },
            ) { index, message ->
                MessageRow(
                    message, window.messages.getOrNull(index - 1), cells, topic, state.showsSenders,
                    placement.anchor == message.id, model::jumpTo,
                )
            }
        }
        if (state.loading != null) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().align(
                    if (state.loading == Load.Newer) Alignment.BottomCenter else Alignment.TopCenter,
                ),
            )
        }
        if (window.hasNewer || placement.anchor != null) {
            SmallFloatingActionButton(
                onClick = model::latest,
                modifier = Modifier.align(Alignment.BottomEnd).padding(12.dp).size(48.dp),
            ) {
                val label = stringResource(R.string.chat_jump_to_latest)
                Text("↓", Modifier.clearAndSetSemantics { contentDescription = label },
                    style = MaterialTheme.typography.headlineSmall)
            }
        }
    }
}

@Composable
private fun threadError(error: ApiError): String {
    if (error is ApiError.Http) return stringResource(R.string.api_error_server, error.status)
    return stringResource(when (error) {
        ApiError.SessionEnded -> R.string.api_error_unauthorized
        ApiError.NotFound -> R.string.api_error_not_found
        ApiError.Offline -> R.string.api_error_offline
        ApiError.Tls -> R.string.api_error_certificate
        ApiError.Timeout -> R.string.api_error_timed_out
        ApiError.RateLimited -> R.string.api_error_rate_limited
        ApiError.DatabaseUnavailable -> R.string.api_error_server_unavailable
        ApiError.SetupRequired -> R.string.api_error_setup_required
        ApiError.DownloadsDisabled -> R.string.api_error_forbidden
        ApiError.Decoding -> R.string.api_error_decoding
        ApiError.AccessDenied -> R.string.chat_unavailable
        else -> R.string.api_error_bad_request
    })
}

/** The media of [this] messages in their order, as the viewer pages through them. */
internal fun List<Message>.mediaTargets(ref: String): List<MediaTarget> =
    mapNotNull { message -> message.media?.let { MediaTarget(ref, message.id, it) } }
