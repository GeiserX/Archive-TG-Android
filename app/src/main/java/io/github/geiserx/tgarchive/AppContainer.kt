package io.github.geiserx.tgarchive

import android.content.Context
import io.github.geiserx.tgarchive.api.ApiError
import io.github.geiserx.tgarchive.api.ArchiveException
import io.github.geiserx.tgarchive.session.SessionStore
import io.github.geiserx.tgarchive.ui.PlaceholderScreens
import io.github.geiserx.tgarchive.ui.navigation.ShellScreens
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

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

    /** The one session store. It owns the root phase and every session's client. */
    val sessionStore: SessionStore by lazy {
        storeOverride ?: SessionStore(
            context = context,
            scope = appScope,
            // Lane F supplies the bundled demo repository; until it lands the
            // demo reports that its files cannot be read.
            demoFactory = { throw ArchiveException(ApiError.Storage) },
            // Lane D supplies media cleanup (players, staged files, decoded
            // images) for an ending generation; nothing is cached before it lands.
            cleanup = { _, _ -> },
        )
    }

    /** The signed-in screens. Lane G swaps each placeholder for its lane's screen. */
    val screens: ShellScreens = PlaceholderScreens
}
