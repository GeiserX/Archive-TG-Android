package io.github.geiserx.tgarchive.ui.navigation

import android.app.Activity
import android.os.Build
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.ImageLoader
import io.github.geiserx.tgarchive.PendingShareLink
import io.github.geiserx.tgarchive.R
import io.github.geiserx.tgarchive.api.ApiError
import io.github.geiserx.tgarchive.api.RETRY_SHOWS_MS
import io.github.geiserx.tgarchive.api.message
import io.github.geiserx.tgarchive.feature.archives.ArchiveQuestion
import io.github.geiserx.tgarchive.feature.archives.ChooseScreen
import io.github.geiserx.tgarchive.feature.archives.OtherArchives
import io.github.geiserx.tgarchive.feature.archives.archiveTexts
import io.github.geiserx.tgarchive.feature.archives.rememberArchiveActions
import io.github.geiserx.tgarchive.feature.connect.ConnectScreen
import io.github.geiserx.tgarchive.feature.signin.SignInScreen
import io.github.geiserx.tgarchive.session.Phase
import io.github.geiserx.tgarchive.session.Session
import io.github.geiserx.tgarchive.session.SessionStore
import io.github.geiserx.tgarchive.ui.shared.ErrorBanner
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Test tags of the root phases. */
object RootTags {
    const val RESTORING = "root.restoring"
    const val CONNECT = "root.connect"
    const val SIGN_IN = "root.signin"
    const val READY = "root.ready"

    /** The session ended but its saved login is still on the device. */
    const val CLEAR_FAILED = "root.clearFailed"
    const val CLEAR_RETRY = "root.clearFailed.retry"

    /** The saved archives, with none open. */
    const val CHOOSE = "root.choose"

    /** Servers that did not confirm a sign-out. */
    const val UNCONFIRMED = "root.unconfirmed"

    /** Why a share from another app opens nothing. */
    const val SHARE_LINK = "root.shareLink"

    /** The storage warning above Connect and Sign In. */
    const val CONNECTION_BANNER = "root.connectionBanner"
}

/**
 * Picks the screen for the session phase: a spinner while the saved session
 * restores, Connect, Sign In, or the signed-in shell. The phases live outside
 * the shell's navigation, so Back inside the archive can never return to a
 * sign-in form, and a new session replaces the whole shell: nothing a screen
 * remembered carries over (iOS RootView).
 *
 * Add Archive puts the same forms over an open archive or over the list of the saved ones. The shell
 * leaves the screen meanwhile and comes back as it was, so nothing under a form can be read or reached.
 *
 * @param pending a share link that arrived from another app. Sign In takes one
 *   for its server, Connect any other. With an archive open it opens the add flow: that archive
 *   stays until the new one works.
 * @param imageLoaderFor builds the image loader of a session (lane D), or null.
 *
 * A warning from restore (the saved login could not be read or deleted) shows
 * above Connect and Sign In too. In the shell, a check of the restored login
 * that failed runs again each time the app comes to the foreground, so it
 * stays retryable after the banner is dismissed.
 */
@Composable
fun AppRoot(
    store: SessionStore,
    screens: ShellScreens,
    modifier: Modifier = Modifier,
    pending: PendingShareLink = remember { PendingShareLink() },
    imageLoaderFor: (Session) -> ImageLoader? = { null },
) {
    val phase by store.phase.collectAsStateWithLifecycle()
    val problem by store.connectionProblem.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    LaunchedEffect(store) { store.restore() }
    var retrying by remember { mutableStateOf(false) }
    fun retry(action: suspend () -> Unit) {
        if (retrying) return
        retrying = true
        scope.launch {
            try {
                // Long enough to be seen, also when it fails at once.
                coroutineScope {
                    launch { delay(RETRY_SHOWS_MS) }
                    action()
                }
            } finally {
                retrying = false
            }
        }
    }
    val retryProblem = { retry { store.retryConnectionProblem() } }
    // No login is open on a form, so only the deletion of pictures that stayed can run again there.
    val retryOnForm = retryProblem.takeIf { problem == ApiError.CacheKept || problem == ApiError.LoginKept }
    val adding by store.adding.collectAsStateWithLifecycle()
    val rootVisit by store.visit.collectAsStateWithLifecycle()
    val forms = viewModel { FormStores() }
    val rootForms = viewModel(key = "root") { FormStores() }
    val atForm = phase is Phase.Connect || phase is Phase.SignIn
    SideEffect {
        // What was typed or pasted while adding an archive goes with that visit.
        forms.keep(adding?.visit)
        // The same for the forms that show while nothing is open. The store numbers their visits, so one that ended
        // while the screen was stopped is over too.
        rootForms.keep(rootVisit.takeIf { atForm })
    }
    val opens = phase is Phase.Ready || phase == Phase.Choose
    LaunchedEffect(pending.link != null && opens, adding == null) {
        if (pending.link != null && opens && adding == null) store.add()
    }
    ShareLinkNotice(pending)
    UnconfirmedNotice(store)
    HideFromRecents(adding != null || atForm)

    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        val visit = adding
        when (val current = phase) {
            Phase.Restoring, Phase.Leaving -> if (visit == null) Box(Modifier.fillMaxSize().testTag(RootTags.RESTORING)) {
                CircularProgressIndicator(Modifier.align(Alignment.Center))
            }
            Phase.Connect, is Phase.SignIn -> if (visit == null) {
                WithWarning(problem, store::dismissConnectionProblem, retryOnForm, retrying) {
                    key(rootVisit) { OwnModels(rootForms, rootVisit) { Forms(store, current, pending) } }
                }
            }
            Phase.Choose -> if (visit == null) WithWarning(problem, store::dismissConnectionProblem, retryOnForm, retrying) {
                Box(Modifier.fillMaxSize().testTag(RootTags.CHOOSE)) {
                    ChooseScreen(store, onDemo = { scope.launch { store.startDemo() } })
                }
            }
            is Phase.ClearFailed -> if (visit == null) ClearFailed(retrying) { retry { store.signOut() } }
            is Phase.Ready -> {
                LifecycleEventEffect(Lifecycle.Event.ON_START) {
                    scope.launch { store.retryPendingVerification() }
                }
                // Keyed by the opening, not the generation: an archive restored after process
                // death finds its saved place again, and one that is opened again starts at the top.
                val loginKey = current.session.opening
                key(loginKey) {
                    val session = current.session
                    val stores = rememberShellStores(loginKey)
                    val holder = rememberSaveableStateHolder()
                    if (visit == null) holder.SaveableStateProvider("shell") {
                        Box(Modifier.fillMaxSize().testTag(RootTags.READY)) {
                            ArchiveShell(
                                session = session,
                                loginKey = loginKey,
                                screens = screens,
                                imageLoader = imageLoaderFor(session),
                                connectionProblem = problem,
                                onDismissConnectionProblem = store::dismissConnectionProblem,
                                onRetryConnectionProblem = retryProblem,
                                retryingConnectionProblem = retrying,
                                onExitDemo = { scope.launch { store.signOut(session.generation) } },
                                stores = stores,
                            )
                        }
                    }
                }
            }
        }
        if (visit != null) key(visit.visit) {
            OwnModels(forms, visit.visit) { Forms(store, visit.form, pending, adds = true) }
        }
    }
}

/** Gives [content] the ViewModels of [visit]. */
@Composable
private fun OwnModels(forms: FormStores, visit: Any, content: @Composable () -> Unit) {
    val owner = remember {
        object : ViewModelStoreOwner {
            override val viewModelStore = forms.storeFor(visit)
        }
    }
    CompositionLocalProvider(LocalViewModelStoreOwner provides owner, content = content)
}

/** The ViewModels of the forms. They last for one visit, also through a rotation. */
internal class FormStores : ViewModel() {
    private var visit: Any? = null
    private var store = ViewModelStore()

    fun storeFor(visit: Any): ViewModelStore {
        keep(visit)
        return store
    }

    fun keep(visit: Any?) {
        if (this.visit == visit) return
        this.visit = visit
        store.clear()
        store = ViewModelStore()
    }

    override fun onCleared() = store.clear()
}

/** Connect or Sign In. [adds]: over an open archive or the list. Elsewhere they offer the saved archives themselves. */
@Composable
private fun Forms(store: SessionStore, form: Phase, pending: PendingShareLink, adds: Boolean = false) {
    val actions = rememberArchiveActions(store, openId = null)
    val entry = (form as? Phase.SignIn)?.entry
    val saved: (@Composable () -> Unit)? =
        if (adds || actions.archives.none { it.id != entry?.id }) null else ({ OtherArchives(actions, entry) })
    if (form is Phase.SignIn) Box(Modifier.fillMaxSize().testTag(RootTags.SIGN_IN)) {
        SignInScreen(
            store, form, incomingLink = pending.link, onLinkConsumed = pending::consume, adds = adds,
            onRemove = { actions.ask(it.id) }, saved = saved,
        )
    } else Box(Modifier.fillMaxSize().testTag(RootTags.CONNECT)) {
        ConnectScreen(store, incomingLink = pending.link, onLinkConsumed = pending::consume, adds = adds, saved = saved ?: {})
    }
    ArchiveQuestion(actions)
}

/** Keeps the picture of a form out of the list of recent apps: a share link in it opens the archive. */
@Composable
private fun HideFromRecents(hidden: Boolean) {
    val activity = LocalActivity.current ?: return
    // Set both ways: the system remembers it for the task, also after it ended the app behind a form.
    DisposableEffect(activity, hidden) {
        activity.hideFromRecents(hidden)
        onDispose {}
    }
    DisposableEffect(activity) { onDispose { activity.hideFromRecents(false) } }
}

private fun Activity.hideFromRecents(hidden: Boolean) {
    // Older versions can only keep a window out of every picture, a screenshot too.
    if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(!hidden)
    else if (hidden) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
}

/** Says why a share from another app opens nothing: it has no usable link. */
@Composable
private fun ShareLinkNotice(pending: PendingShareLink) {
    val problem = pending.problem ?: return
    Notice(
        if (problem == ApiError.InvalidLink) stringResource(R.string.share_link_none) else problem.message(),
        RootTags.SHARE_LINK, pending::dismissProblem,
    )
}

/** Names the archives whose servers did not confirm a sign-out, as their rows did, when no form is left to say it. */
@Composable
private fun UnconfirmedNotice(store: SessionStore) {
    val silent by store.unconfirmed.collectAsStateWithLifecycle()
    if (silent.isEmpty()) return
    val names = silent.map { archiveTexts(it.among).getValue(it.archive.id).full }
    Notice(
        pluralStringResource(R.plurals.archives_unconfirmed, names.size) + "\n\n" + names.joinToString("\n"),
        RootTags.UNCONFIRMED, store::dismissUnconfirmed,
    )
}

@Composable
private fun Notice(text: String, tag: String, onClose: () -> Unit) = AlertDialog(
    onDismissRequest = onClose,
    text = { Text(text, Modifier.verticalScroll(rememberScrollState())) },
    confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.chat_unavailable_ok)) } },
    modifier = Modifier.testTag(tag),
)

/**
 * Blocks the app while a saved login that should be gone is still on the
 * device. Retry deletes it again; only then does Connect or Sign In show.
 */
@Composable
private fun ClearFailed(retrying: Boolean, onRetry: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(24.dp).testTag(RootTags.CLEAR_FAILED),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.root_clear_failed_title),
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.root_clear_failed_message),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        Button(onClick = onRetry, modifier = Modifier.testTag(RootTags.CLEAR_RETRY), enabled = !retrying) {
            if (retrying) CircularProgressIndicator(Modifier.size(24.dp)) else Text(stringResource(R.string.banner_retry))
        }
    }
}

/** [content] below a dismissible [warning], when there is one. */
@Composable
private fun WithWarning(
    warning: ApiError?, onDismiss: () -> Unit, onRetry: (() -> Unit)?, retrying: Boolean, content: @Composable () -> Unit,
) {
    val top = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
    // One layout with or without the banner, so dismissing it keeps the form's state.
    Column(Modifier.fillMaxSize()) {
        if (warning != null) {
            ErrorBanner(
                error = warning,
                onRetry = onRetry,
                retrying = retrying,
                onDismiss = onDismiss,
                modifier = Modifier.windowInsetsPadding(top).testTag(RootTags.CONNECTION_BANNER),
            )
        }
        // The banner took the status bar's space, so the screen does not add it again.
        // Only the top: the form still pads itself for side cutouts and bars.
        val consumed = WindowInsets.safeDrawing.only(WindowInsetsSides.Top)
        Box(Modifier.weight(1f).then(if (warning != null) Modifier.consumeWindowInsets(consumed) else Modifier)) {
            content()
        }
    }
}
