package io.github.geiserx.tgarchive.feature.settings

import android.content.ActivityNotFoundException
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.res.stringResource
import io.github.geiserx.tgarchive.R
import kotlinx.coroutines.launch

/**
 * Opens [url] with [handler]. False when nothing on the device can open it:
 * with no browser, Compose's handler throws instead of doing nothing.
 */
fun openLink(handler: UriHandler, url: String): Boolean = try {
    handler.openUri(url)
    true
} catch (_: IllegalArgumentException) {
    false
} catch (_: ActivityNotFoundException) {
    false
} catch (_: SecurityException) {
    false
}

/** The link action of Connect, Settings and About: opens the page, or says in [snackbar] that no app can. */
@Composable
fun rememberLinkOpener(snackbar: SnackbarHostState): (String) -> Unit {
    val handler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val message = stringResource(R.string.settings_link_no_app)
    return remember(handler, snackbar, scope, message) {
        { url ->
            if (!openLink(handler, url)) {
                scope.launch {
                    snackbar.currentSnackbarData?.dismiss()
                    snackbar.showSnackbar(message)
                }
            }
        }
    }
}
