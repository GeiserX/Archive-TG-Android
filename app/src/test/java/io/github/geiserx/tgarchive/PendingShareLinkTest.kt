package io.github.geiserx.tgarchive

import io.github.geiserx.tgarchive.api.ApiError
import io.github.geiserx.tgarchive.feature.connect.SharedLink
import org.junit.Assert.*
import org.junit.Test

class PendingShareLinkTest {
    private val pending = PendingShareLink()

    @Test fun aTextWithoutALinkKeepsTheOneThatWaits() {
        pending.offer(SharedLink.Link("https://archive.example/#token=x"))
        pending.announce()
        pending.offer(SharedLink.Unusable(ApiError.InvalidLink))
        assertEquals("https://archive.example/#token=x", pending.link)
        assertEquals(ApiError.InvalidLink, pending.problem)
        pending.dismissProblem()
        assertNull(pending.problem)
        assertTrue("the reader heard about that link already", pending.announced)
    }

    @Test fun aNewLinkReplacesTheOldOneAndIsAnnouncedAgain() {
        pending.offer(SharedLink.Link("https://archive.example/#token=x"))
        pending.announce()
        pending.offer(SharedLink.Link("https://archive.example/#token=y"))
        assertEquals("https://archive.example/#token=y", pending.link)
        assertFalse(pending.announced)
        pending.consume()
        assertNull(pending.link)
    }

    @Test fun aLinkNeverPrintsItsToken() {
        val link = SharedLink.Link("https://archive.example/#token=secret")
        pending.offer(link)
        assertFalse("secret" in "$link $pending")
    }
}
