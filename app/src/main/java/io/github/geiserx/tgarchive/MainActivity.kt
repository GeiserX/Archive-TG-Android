package io.github.geiserx.tgarchive

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.geiserx.tgarchive.feature.connect.archiveShareLink
import io.github.geiserx.tgarchive.media.PausePlaybackInBackground
import io.github.geiserx.tgarchive.ui.navigation.AppRoot
import io.github.geiserx.tgarchive.ui.theme.TGArchiveTheme

/**
 * The one activity. AppCompatActivity, so AppCompatDelegate can switch the app
 * language on Android 12 and earlier. Edge to edge: every screen applies the
 * system bar, cutout and IME insets itself.
 */
class MainActivity : AppCompatActivity() {
    /**
     * A share link from another app, kept in memory only: a link carries a
     * token, so it never goes into saved state. Connect shows it for the user
     * to confirm.
     */
    private var pendingLink by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // A recreated activity still holds the launch intent; its link was read already.
        if (savedInstanceState == null) takeShareLink(intent)
        val container = (application as TGArchiveApp).container
        setContent {
            TGArchiveTheme {
                // Inline audio stops with the app in the background, as on iOS.
                PausePlaybackInBackground(container.playback)
                AppRoot(
                    store = container.sessionStore,
                    screens = container.screens,
                    pendingLink = pendingLink,
                    onLinkConsumed = { pendingLink = null },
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
        val link = intent.archiveShareLink() ?: return
        intent.data = null
        intent.removeExtra(Intent.EXTRA_TEXT)
        pendingLink = link
    }
}
