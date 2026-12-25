package io.github.geiserx.tgarchive

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import io.github.geiserx.tgarchive.feature.connect.sharedLink
import io.github.geiserx.tgarchive.media.PausePlaybackInBackground
import io.github.geiserx.tgarchive.ui.navigation.AppRoot
import io.github.geiserx.tgarchive.ui.theme.TGArchiveTheme

/**
 * The one activity. AppCompatActivity, so AppCompatDelegate can switch the app
 * language on Android 12 and earlier. Edge to edge: every screen applies the
 * system bar, cutout and IME insets itself.
 */
class MainActivity : AppCompatActivity() {
    private val container get() = (application as TGArchiveApp).container

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // A recreated activity still holds the launch intent; its link was read
        // already and waits in the container, which survives the recreation. One
        // opened again from Recents gets its first intent back: that link is old.
        if (savedInstanceState == null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) takeShareLink(intent)
        val container = container
        setContent {
            TGArchiveTheme {
                // Inline audio stops with the app in the background, as on iOS.
                PausePlaybackInBackground(container.playback)
                AppRoot(
                    store = container.sessionStore,
                    screens = container.screens,
                    pending = container.pendingLink,
                    imageLoaderFor = container.images::loaderFor,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        takeShareLink(intent)
    }

    /** Reads a share link once, then removes it from the intent so nothing reads it again. */
    private fun takeShareLink(intent: Intent) {
        val shared = intent.sharedLink() ?: return
        intent.data = null
        intent.removeExtra(Intent.EXTRA_TEXT)
        container.pendingLink.offer(shared)
    }
}
