package io.github.geiserx.tgarchive

import android.content.Context
import io.github.geiserx.tgarchive.demo.DemoArchiveRepository
import io.github.geiserx.tgarchive.media.ExoPlayerEngine
import io.github.geiserx.tgarchive.media.MediaCleanup
import io.github.geiserx.tgarchive.media.MediaFiles
import io.github.geiserx.tgarchive.media.MediaIntents
import io.github.geiserx.tgarchive.media.SharedPlayback
import io.github.geiserx.tgarchive.session.Phase
import io.github.geiserx.tgarchive.session.SessionStore
import io.github.geiserx.tgarchive.ui.navigation.AppScreens
import io.github.geiserx.tgarchive.ui.navigation.SessionImages
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Manual dependency injection: the one place that builds the app's shared
 * objects. Each object is a `val` (or `by lazy`) here, created once per
 * process and passed to whatever needs it. No DI framework.
 */
class AppContainer(
    val context: Context,
    /** A store to use instead of the real one (tests only). */
    private val storeOverride: SessionStore? = null,
) {
    /** Work that outlives a screen: session restore, sign-out, cleanup. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** The one inline player (voice notes, audio, round videos), bound to the active session. */
    val playback: SharedPlayback by lazy { ExoPlayerEngine.playback(context) }

    /** A share link from another app, until a form takes it. */
    val pendingLink = PendingShareLink()

    /** Archive files staged for Open, Share and Save As. */
    // Save As copies check the session the app has now, not the one a closed screen last saw.
    val mediaFiles: MediaFiles by lazy {
        MediaIntents.files(context) { (sessionStore.phase.value as? Phase.Ready)?.session }
    }

    /** The image loader of the active session. */
    val images: SessionImages by lazy { SessionImages(context) }

    /** The one session store. It owns the root phase and every session's client. */
    val sessionStore: SessionStore by lazy {
        storeOverride ?: SessionStore(
            context = context,
            scope = appScope,
            demoFactory = DemoArchiveRepository.factory(context),
            // Sign-out and Clear Cache: stop playback, delete staged files, drop decoded images.
            cleanup = MediaCleanup(playback, mediaFiles, clearImages = images::clear)::invoke,
        )
    }

    /** The signed-in screens. */
    val screens: AppScreens by lazy { AppScreens(sessionStore, playback, mediaFiles, sessionStore) }

    /**
     * Purges files staged by an earlier process, then keeps the player on the active session: a new session or a sign-out
     * stops whatever the last one played. Runs on the main thread, where the
     * player lives, for the life of the process.
     */
    fun start() {
        // Staged copies are derived data and no session from an earlier process
        // owns them any more: a crash or a kill skipped the sign-out wipe.
        appScope.launch(Dispatchers.IO) { mediaFiles.wipe() }
        appScope.launch(Dispatchers.Main.immediate) {
            sessionStore.phase.collect { phase ->
                val session = (phase as? Phase.Ready)?.session
                playback.bind(session)
                screens.keepViewerTargetsOf(session?.generation)
            }
        }
    }
}
