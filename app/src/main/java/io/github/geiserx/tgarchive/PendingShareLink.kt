package io.github.geiserx.tgarchive

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.geiserx.tgarchive.api.ApiError
import io.github.geiserx.tgarchive.feature.connect.SharedLink

/**
 * A share link from another app, waiting for Connect or Sign In to take it. It
 * lives in memory only: a link carries a token, so it never goes into saved
 * state. There is one per process, so it survives a recreated activity.
 */
@Stable
class PendingShareLink {
    var link by mutableStateOf<String?>(null)
        private set

    /** Why the last share brought no link, until the reader closes that message. */
    var problem by mutableStateOf<ApiError?>(null)
        private set

    /** The reader knows that the link waits for a sign-out. */
    var announced by mutableStateOf(false)
        private set

    fun offer(shared: SharedLink) {
        when (shared) {
            is SharedLink.Link -> { link = shared.url; problem = null; announced = false }
            // An earlier link that waits is still good, and the reader may know about it already.
            is SharedLink.Unusable -> problem = shared.error
        }
    }

    fun consume() { link = null }
    fun announce() { announced = true }
    fun dismissProblem() { problem = null }
}
