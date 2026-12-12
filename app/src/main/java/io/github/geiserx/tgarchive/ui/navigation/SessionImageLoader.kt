package io.github.geiserx.tgarchive.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import coil3.ImageLoader

/**
 * The image loader of the active session: built once per session on that
 * session's own OkHttp client (cookie, cache and access rules,
 * docs/DESIGN.md "One transport"), and provided by the shell around every
 * signed-in screen. Cells read it here instead of building a client, and pass
 * it to Coil explicitly: `AsyncImage(model, imageLoader = loader, ...)`.
 * Never fall back to Coil's process-wide singleton loader, which has none of
 * the session's rules.
 *
 * Null outside a session (connect, sign in, previews): show the fallback
 * (initials, an icon) and make no request.
 */
val LocalSessionImageLoader = staticCompositionLocalOf<ImageLoader?> { null }

/**
 * Provides [loader] to [content]. The shell calls this once per session; a
 * new session replaces the whole shell, so no cell keeps an old loader.
 */
@Composable
fun ProvideSessionImageLoader(loader: ImageLoader?, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalSessionImageLoader provides loader, content = content)
}
