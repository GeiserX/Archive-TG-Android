package io.github.geiserx.tgarchive.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.geiserx.tgarchive.feature.about.AboutScreen
import io.github.geiserx.tgarchive.feature.chats.ChatList as ChatListScreen
import io.github.geiserx.tgarchive.feature.chats.ChatListViewModel
import io.github.geiserx.tgarchive.feature.media.MediaViewerScreen
import io.github.geiserx.tgarchive.feature.media.ViewerTargets
import io.github.geiserx.tgarchive.feature.media.ViewerTargets.Companion.isViewable
import io.github.geiserx.tgarchive.feature.search.SearchScreen
import io.github.geiserx.tgarchive.feature.settings.SettingsScreen
import io.github.geiserx.tgarchive.feature.thread.ThreadScreen
import io.github.geiserx.tgarchive.feature.thread.ThreadViewModel
import io.github.geiserx.tgarchive.feature.topics.Topics as TopicsScreen
import io.github.geiserx.tgarchive.media.MediaFileActions
import io.github.geiserx.tgarchive.media.MediaFiles
import io.github.geiserx.tgarchive.media.MediaTarget
import io.github.geiserx.tgarchive.media.PlaybackVideoSurface
import io.github.geiserx.tgarchive.media.SharedPlayback
import io.github.geiserx.tgarchive.media.StopPlaybackOnLeave
import io.github.geiserx.tgarchive.media.key
import io.github.geiserx.tgarchive.media.rememberMediaFileActions
import io.github.geiserx.tgarchive.media.text
import io.github.geiserx.tgarchive.session.Session
import io.github.geiserx.tgarchive.session.SessionActions
import io.github.geiserx.tgarchive.ui.shared.ErrorBanner
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Test tags of the wiring around the screens. */
object AppScreensTags {
    /** The banner that reports a failed Open, Share or Save As. */
    const val FILE_FAILURE = "app.fileFailure"
}

/**
 * The real screens of every lane, wired to the app's shared objects: the
 * session actions, the one inline [playback] and the staged [files].
 *
 * Things that live above one screen live here:
 * - one [ViewerTargets] per session, which the thread fills before it opens
 *   the viewer and the viewer reads back;
 * - [chatsChanged], bumped when a thread or a forum finds its chat gone (404), so the
 *   chat lists load again instead of showing a chat that no longer exists.
 */
@Stable
class AppScreens(
    private val actions: SessionActions,
    private val playback: SharedPlayback,
    private val files: MediaFiles,
) : ShellScreens {
    private val changed = MutableStateFlow(0L)

    /** Grows by one each time a chat turned out to be gone. */
    val chatsChanged: StateFlow<Long> = changed.asStateFlow()

    private var targets: Pair<Long, ViewerTargets>? = null

    /** The viewer items of [session]. A new session starts with none. */
    fun viewerTargets(session: Session): ViewerTargets {
        targets?.let { (generation, kept) -> if (generation == session.generation) return kept }
        return ViewerTargets().also { targets = session.generation to it }
    }

    /**
     * Drops the viewer items of any session but [generation] (null: none is
     * active), so an ended session's media rows do not stay in memory. A
     * rotation keeps the same session, so it keeps them.
     */
    fun keepViewerTargetsOf(generation: Long?) {
        if (targets?.first != generation) targets = null
    }

    @Composable
    override fun ChatList(
        session: Session,
        archived: Boolean,
        selected: Route.Thread?,
        onOpen: (Route) -> Unit,
        onBack: (() -> Unit)?,
    ) {
        RefreshOnChatsChanged(session, archived)
        ChatListScreen(session, archived, selected, onOpen, onBack)
    }

    /**
     * Loads the list again after a chat went away. The list's ViewModel lives
     * in this route's store under the key ChatList uses, so this reaches the
     * same instance (until lane B takes a change signal itself).
     */
    @Composable
    private fun RefreshOnChatsChanged(session: Session, archived: Boolean) {
        val model = viewModel(key = "chats-${session.generation}-$archived") {
            ChatListViewModel(session.repository, archived)
        }
        val now by chatsChanged.collectAsStateWithLifecycle()
        var seen by rememberSaveable { mutableLongStateOf(now) }
        LaunchedEffect(now) {
            if (now != seen) {
                seen = now
                model.model.refresh()
            }
        }
    }

    @Composable
    override fun Topics(
        session: Session,
        ref: String,
        selected: Route.Thread?,
        onOpen: (Route) -> Unit,
        onBack: () -> Unit,
    ) = TopicsScreen(
        session, ref, selected, onOpen, onBack,
        // A forum that went away (404) is gone from the chat list too.
        onUnavailable = { changed.value += 1 },
    )

    @Composable
    override fun Thread(
        session: Session,
        route: Route.Thread,
        onOpen: (Route) -> Unit,
        onBack: (() -> Unit)?,
        onClose: () -> Unit,
    ) {
        val scope = rememberCoroutineScope()
        val bridge = remember(scope) { ThreadPlaybackBridge(playback, scope) }
        val fileActions = rememberMediaFileActions(session, files)
        val targets = viewerTargets(session)
        val neighbours = threadMedia(session, route)
        StopPlaybackOnLeave(playback)
        WithFileFailure(fileActions) {
            ThreadScreen(
                session = session,
                route = route,
                onOpen = onOpen,
                onBack = onBack,
                onClose = onClose,
                playback = bridge,
                onMedia = { tapped ->
                    val target = tapped.toMedia()
                    val key = target.key
                    if (target.isViewable() && key != null) {
                        playback.pause()
                        targets.open(target, neighbours())
                        onOpen(Route.Viewer(target.ref, target.messageId, key))
                    } else {
                        fileActions.open(target)
                    }
                },
                onUnavailable = { changed.value += 1 },
                onSessionEnded = actions::sessionEnded,
                openingDocument = fileActions.busy?.toThread(),
                videoSurface = { target ->
                    PlaybackVideoSurface(playback, target.toMedia(), Modifier.fillMaxSize())
                },
            )
        }
    }

    /**
     * The media of the messages the thread has loaded, in thread order, so the
     * viewer can swipe to the neighbours of the tapped item. The thread's
     * ViewModel lives in this route's store under the key ThreadScreen uses.
     */
    @Composable
    private fun threadMedia(session: Session, route: Route.Thread): () -> List<MediaTarget> {
        val model = viewModel(key = "${session.generation}:${RouteCodec.encode(route)}") {
            ThreadViewModel(session.repository, route)
        }
        return remember(model, route) {
            {
                model.state.value.window.messages.mapNotNull { message ->
                    message.media?.let { MediaTarget(route.ref, message.id, it) }
                }
            }
        }
    }

    @Composable
    override fun Viewer(session: Session, route: Route.Viewer, onBack: () -> Unit) {
        val fileActions = rememberMediaFileActions(session, files)
        WithFileFailure(fileActions) {
            MediaViewerScreen(
                session = session,
                route = route,
                targets = viewerTargets(session),
                playback = playback,
                onShare = fileActions::share,
                onBack = onBack,
            )
        }
    }

    @Composable
    override fun Search(session: Session, selected: Route.Thread?, onOpen: (Route) -> Unit) =
        SearchScreen(session, selected, onOpen)

    @Composable
    override fun Settings(session: Session, onOpen: (Route) -> Unit) =
        SettingsScreen(session, actions, onOpen)

    @Composable
    override fun About(session: Session, onBack: () -> Unit) = AboutScreen(onBack)
}

/** [content], with a failed Open, Share or Save As reported in a banner at the bottom. */
@Composable
private fun WithFileFailure(actions: MediaFileActions, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        content()
        actions.message?.let { failure ->
            ErrorBanner(
                message = failure.text(),
                onDismiss = actions::dismissMessage,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .testTag(AppScreensTags.FILE_FAILURE),
            )
        }
    }
}
