package io.github.geiserx.tgarchive

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import io.github.geiserx.tgarchive.ui.PlaceholderScreen
import io.github.geiserx.tgarchive.ui.theme.TGArchiveTheme

class MainActivity : ComponentActivity() {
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
