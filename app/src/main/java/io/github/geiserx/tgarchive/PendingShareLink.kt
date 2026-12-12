package io.github.geiserx.tgarchive

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel

/**
 * A share link from another app, waiting for Connect to show it. It lives in
 * memory only: a link carries a token, so it never goes into saved state. As a
 * ViewModel of the activity it survives a rotation while the session still
 * restores, and it is gone once Connect took it or the process ends.
 */
class PendingShareLink : ViewModel() {
    var link by mutableStateOf<String?>(null)
        private set

    fun offer(link: String) {
        this.link = link
    }

    fun consume() {
        link = null
    }
}
