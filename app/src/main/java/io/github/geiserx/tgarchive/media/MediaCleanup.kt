package io.github.geiserx.tgarchive.media

import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The media part of the session wipe, for `SessionStore`'s `cleanup` hook
 * (docs/DESIGN.md "Entry and exit", step 8). It stops inline playback, cancels
 * every transfer (staging and Save As copies), forgets every pending Save As,
 * deletes every staged file and drops decoded images.
 * Sign-out ([ending]) and Clear Cache run the same steps; the login survives
 * Clear Cache because the session store keeps it.
 *
 * @param clearImages drops the session image loader's decoded images (lane G owns the loader).
 */
class MediaCleanup(
    private val playback: SharedPlayback?,
    private val files: MediaFiles,
    private val clearImages: () -> Unit = {},
    private val main: CoroutineContext = Dispatchers.Main.immediate,
) {
    @Suppress("UNUSED_PARAMETER")
    suspend operator fun invoke(generation: Long, ending: Boolean) {
        withContext(main) {
            playback?.end(generation)
            clearImages()
        }
        files.cancelAll()
        files.wipe()
    }
}
