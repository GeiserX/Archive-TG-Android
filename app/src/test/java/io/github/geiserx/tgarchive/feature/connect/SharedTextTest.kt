package io.github.geiserx.tgarchive.feature.connect

import io.github.geiserx.tgarchive.api.ApiError
import org.junit.Assert.assertEquals
import org.junit.Test

class SharedTextTest {
    private val link = "https://archive.example/#token=secret"

    /** [link] in a message, with its last character at [end]. */
    private fun message(end: Int) = "a ".repeat(end).take(end - link.length - 1) + " " + link

    private fun found(text: String) = (text.sharedLink() as? SharedLink.Link)?.url

    @Test fun aLinkInsideALongMessageIsFoundUpToTheLimit() {
        assertEquals(link, found("Our archive: $link, see you there. " + "more ".repeat(100_000)))
        // Only the link is left after the cut, but it stood in a sentence.
        assertEquals(link, found("$link. " + "x".repeat(SHARED_TEXT_MAX)))
        assertEquals(link, found(message(SHARED_TEXT_MAX)))
        assertEquals(link, found(message(SHARED_TEXT_MAX) + " and more"))
    }

    @Test fun aLinkTheLimitCutsOrLeavesOutIsNotUsed() {
        for (text in listOf(message(SHARED_TEXT_MAX + 1), message(SHARED_TEXT_MAX * 2), link + "x".repeat(SHARED_TEXT_MAX))) {
            assertEquals(null, found(text))
            assertEquals(ApiError.InvalidLink, (text.sharedLink() as SharedLink.Unusable).error)
        }
    }
}
