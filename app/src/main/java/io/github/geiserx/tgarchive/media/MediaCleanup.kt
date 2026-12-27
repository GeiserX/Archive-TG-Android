package io.github.geiserx.tgarchive.media

import io.github.geiserx.tgarchive.api.ApiError
import io.github.geiserx.tgarchive.api.ArchiveException
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The media part of the session wipe, for `SessionStore`'s `cleanup` hook
 * (docs/DESIGN.md "Entry and exit", step 8). It stops playback, cancels
 * every transfer (staging and Save As copies), forgets every pending Save As,
 * deletes every staged file and drops decoded images.
 * Sign-out ([ending]) and Clear Cache run the same steps; the login survives
 * Clear Cache because the session store keeps it. Files that stay are reported as [ApiError.CacheKept].
 *
 * @param clearImages drops the session image loader's decoded images (lane G owns the loader).
 */
internal class MediaCleanup(
    private val playback: SharedPlayback?,
    private val files: MediaFiles,
    private val clearImages: () -> Unit = {},
    private val main: CoroutineContext = Dispatchers.Main.immediate,
    private val pages: PagePlayers = PagePlayers.shared,
) {
    suspend operator fun invoke(generation: Long, ending: Boolean) {
        withContext(main) {
            playback?.end(generation)
            // Clear Cache ends nothing that shows.
            if (ending) pages.end(generation)
            clearImages()
        }
        files.cancelAll()
        if (!files.wipe()) throw ArchiveException(ApiError.CacheKept)
    }
}
