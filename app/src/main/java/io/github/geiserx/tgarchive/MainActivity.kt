package io.github.geiserx.tgarchive

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import io.github.geiserx.tgarchive.ui.PlaceholderScreen
import io.github.geiserx.tgarchive.ui.theme.TGArchiveTheme

/**
 * The one activity. AppCompatActivity, so AppCompatDelegate can switch the app
 * language on Android 12 and earlier. Edge to edge: every screen applies the
 * system bar, cutout and IME insets itself.
 */
class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            TGArchiveTheme {
                PlaceholderScreen()
            }
        }
    }
}
