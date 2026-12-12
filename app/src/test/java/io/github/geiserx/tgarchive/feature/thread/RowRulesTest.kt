package io.github.geiserx.tgarchive.feature.thread

import androidx.compose.ui.unit.IntSize
import io.github.geiserx.tgarchive.R
import io.github.geiserx.tgarchive.api.model.*
import java.time.Instant
import java.time.ZoneOffset
import org.junit.Assert.*
import org.junit.Test

class RowRulesTest {
    private val message = Message(1, Instant.parse("2025-09-23T22:30:00Z"), senderName = "A")

    @Test fun editVisibility() {
        val edited = message.copy(editDate = message.date)
        assertTrue(edited.edited)
        assertFalse(edited.copy(editHide = true).edited)
        assertTrue(edited.copy(editHide = true, versionCount = 1).edited)
        assertFalse(message.copy(versionCount = -1).edited)
    }

    @Test fun runsRespectLocalDayAndSenderIdentity() {
        val next = message.copy(id = 2, date = message.date.plusSeconds(3600))
        assertTrue(next.startsDay(message, ZoneOffset.ofHours(1)))
        assertFalse(next.startsDay(message, ZoneOffset.UTC))
        assertFalse(next.startsRun(message, false))
        assertTrue(next.startsRun(message, true))
        assertTrue(next.startsRun(message.copy(senderName = "B"), false))
        assertTrue(next.startsRun(message.copy(isOutgoing = true), false))
        assertTrue(next.startsRun(message.copy(rawData = RawData(actionType = "chat_create")), false))
        assertFalse(next.copy(senderId = 5).startsRun(message.copy(senderId = 5, senderName = "B"), false))
        assertEquals("A B", next.copy(senderName = " ", firstName = "A", lastName = "B").sender)
    }

    @Test fun topicRootsAndEmptyRepliesStayHidden() {
        val reply = message.copy(replyToMsgId = 3)
        assertNull(reply.quote(null))
        val quote = reply.copy(replyToSenderName = "A", replyToMediaType = "voice")
        assertEquals(Quote(3, "A", null, R.string.preview_kind_voice), quote.quote(null))
        assertNull(quote.quote(3))
        assertNull(quote.copy(replyToTopId = 3).quote(null))
    }

    @Test fun reactionsIncludeReturnsAndIgnoreNegativeCounts() {
        assertEquals(5L, message.copy(removedReactions = listOf(
            RemovedReaction("A", 2, backAt = message.date), RemovedReaction("B", -1), RemovedReaction("C", 3),
        )).takenBack)
    }

    @Test fun resizeUsesOneDpAndIgnoresUnmeasuredBounds() {
        val size = IntSize(600, 400)
        assertFalse(IntSize.Zero.changedFrom(size, 2f))
        assertFalse(IntSize(601, 400).changedFrom(size, 2f))
        assertFalse(IntSize(600, 402).changedFrom(size, 2f))
        assertTrue(IntSize(597, 400).changedFrom(size, 2f))
    }
}
