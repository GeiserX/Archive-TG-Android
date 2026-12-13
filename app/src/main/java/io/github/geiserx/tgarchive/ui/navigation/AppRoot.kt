package io.github.geiserx.tgarchive.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.ImageLoader
import io.github.geiserx.tgarchive.api.message
import io.github.geiserx.tgarchive.feature.connect.ConnectScreen
import io.github.geiserx.tgarchive.feature.signin.SignInScreen
import io.github.geiserx.tgarchive.session.Phase
import io.github.geiserx.tgarchive.session.Session
import io.github.geiserx.tgarchive.session.SessionStore
import io.github.geiserx.tgarchive.ui.shared.ErrorBanner
import kotlinx.coroutines.launch

/** Test tags of the root phases. */
object RootTags {
    const val RESTORING = "root.restoring"
    const val CONNECT = "root.connect"
    const val SIGN_IN = "root.signin"
    const val READY = "root.ready"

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
 * @param pendingLink a share link that arrived from another app. It waits in
 *   memory until Connect shows it for the user to confirm; it never replaces a
 *   signed-in session.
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
    pendingLink: String? = null,
    onLinkConsumed: () -> Unit = {},
    imageLoaderFor: (Session) -> ImageLoader? = { null },
) {
    val phase by store.phase.collectAsStateWithLifecycle()
    val problem by store.connectionProblem.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    LaunchedEffect(store) { store.restore() }

    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        when (val current = phase) {
            Phase.Restoring -> Box(Modifier.fillMaxSize().testTag(RootTags.RESTORING)) {
                CircularProgressIndicator(Modifier.align(Alignment.Center))
            }
            Phase.Connect -> WithWarning(problem?.message(), store::dismissConnectionProblem) {
                Box(Modifier.fillMaxSize().testTag(RootTags.CONNECT)) {
                    ConnectScreen(store, incomingLink = pendingLink, onLinkConsumed = onLinkConsumed)
                }
            }
            is Phase.SignIn -> WithWarning(problem?.message(), store::dismissConnectionProblem) {
                Box(Modifier.fillMaxSize().testTag(RootTags.SIGN_IN)) {
                    SignInScreen(store, current)
                }
            }
            is Phase.ClearFailed -> Unit
            is Phase.Ready -> {
                // Keyed by login, not generation: a login restored after process
                // death finds its saved place again (rememberLoginKey).
                val loginKey = rememberLoginKey(current.session)
                LifecycleEventEffect(Lifecycle.Event.ON_START) {
                    scope.launch { store.retryPendingVerification() }
                }
                key(loginKey) {
                    val session = current.session
                    Box(Modifier.fillMaxSize().testTag(RootTags.READY)) {
                        ArchiveShell(
                            session = session,
                            loginKey = loginKey,
                            screens = screens,
                            imageLoader = imageLoaderFor(session),
                            connectionProblem = problem?.message(),
                            onDismissConnectionProblem = store::dismissConnectionProblem,
                            onRetryConnectionProblem = {
                                store.dismissConnectionProblem()
                                scope.launch { store.retryVerification() }
                            },
                            onExitDemo = { scope.launch { store.signOut() } },
                        )
                    }
                }
            }
        }
    }
}

/** [content] below a dismissible [warning], when there is one. */
@Composable
private fun WithWarning(warning: String?, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val top = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
    // One layout with or without the banner, so dismissing it keeps the form's state.
    Column(Modifier.fillMaxSize()) {
        if (warning != null) {
            ErrorBanner(
                message = warning,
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
