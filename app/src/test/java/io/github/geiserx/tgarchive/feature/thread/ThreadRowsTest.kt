package io.github.geiserx.tgarchive.feature.thread

import io.github.geiserx.tgarchive.api.model.*
import io.github.geiserx.tgarchive.feature.thread.cells.albumRows
import java.time.Instant
import java.time.ZoneOffset
import org.junit.Assert.*
import org.junit.Test

class ThreadRowsTest {
    private fun text(id: Long, sender: String = "A") =
        Message(id, Instant.ofEpochSecond(id), text = "t$id", senderName = sender)

    private fun photo(id: Long, group: String? = "g") = Message(
        id, Instant.ofEpochSecond(id), senderName = "A", rawData = RawData(groupedId = group),
        media = MessageMedia(id = "m$id", type = "photo", downloaded = true),
    )

    private fun rows(vararg messages: Message, noDownload: Boolean = false) =
        messages.toList().threadRows(ZoneOffset.UTC, noDownload)

    @Test fun anAlbumIsDrawnOnceByItsLastMessageAndKeepsEveryIndex() {
        val rows = rows(text(1), photo(2), photo(3).copy(text = "caption"), photo(4), text(5))
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L), rows.rows.map { it.message.id })
        assertEquals(listOf(false, true, true, false, false), rows.rows.map { it.hidden })
        assertEquals(listOf(2L, 3L, 4L), rows.rows[3].album.map { it.id })
        assertEquals("caption", rows.rows[3].lead.text)
        assertEquals(listOf(0, 3, 3, 3, 4), (0..4).map(rows::host))
    }

    @Test fun picturesWithoutOneGroupStaySeparate() {
        assertTrue(rows(photo(1, null), photo(2, null)).rows.none { it.hidden || it.album.isNotEmpty() })
        assertTrue(rows(photo(1, "a"), photo(2, "b")).rows.none { it.hidden })
        assertTrue(rows(photo(1), text(2), photo(3)).rows.none { it.hidden })
        assertTrue("a lone member is an ordinary photo", rows(photo(1)).rows.single().album.isEmpty())
    }

    @Test fun nothingAMessageSaysIsLostInAGrid() {
        val broken = mapOf(
            "two captions" to photo(2).copy(text = "second"),
            "deleted" to photo(2).copy(isDeleted = true),
            "another sender" to photo(2).copy(senderName = "B"),
            "not downloaded" to photo(2).let { it.copy(media = it.media?.copy(downloaded = false)) },
            "a file" to photo(2).let { it.copy(media = it.media?.copy(type = "document")) },
        )
        for ((why, message) in broken) {
            assertTrue(why, rows(photo(1).copy(text = "first"), message).rows.none { it.hidden })
        }
        assertTrue("restricted", rows(photo(1), photo(2), noDownload = true).rows.none { it.hidden })
        assertTrue("more than an album holds", rows(*Array(11) { photo(it + 1L) }).rows.none { it.hidden })
    }

    @Test fun anAlbumKeepsEveryReplyForwardPinAndEditOrStaysApart() {
        val marked = mapOf<String, (Message) -> Message>(
            "reply" to { it.copy(replyToMsgId = 90, replyToText = "Where?") },
            "forward" to { it.copy(rawData = it.rawData?.copy(forwardFromName = "Wren")) },
            "pin" to { it.copy(isPinned = true) },
            "edit" to { it.copy(versionCount = 1) },
        )
        for ((why, mark) in marked) {
            val one = rows(mark(photo(1)), photo(2)).rows
            assertTrue("$why: a grid", one[0].hidden)
            assertEquals("$why: the marked member leads", 1L, one[1].lead.id)
            assertTrue("$why on all", rows(mark(photo(1)), mark(photo(2))).rows[0].hidden)
            assertTrue(
                "$why: a caption on another member would hide it",
                rows(mark(photo(1)), photo(2).copy(text = "caption")).rows.none { it.hidden },
            )
        }
        val differ = rows(photo(1).copy(replyToMsgId = 90, replyToText = "a"), photo(2).copy(replyToMsgId = 91, replyToText = "b")).rows
        assertTrue(differ.none { it.hidden })
    }

    @Test fun anAlbumOverMidnightKeepsBothDayHeaders() {
        val midnight = Instant.parse("2026-12-24T00:00:00Z")
        val rows = rows(photo(1).copy(date = midnight.minusSeconds(1)), photo(2).copy(date = midnight)).rows
        assertEquals(listOf(true, true), rows.map { it.startsDay })
        assertTrue(rows.none { it.hidden })
    }

    @Test fun runsStartAndEndWithTheSender() {
        val rows = rows(text(1), text(2), text(3, "B"), text(4)).rows
        assertEquals(listOf(true, false, true, true), rows.map { it.startsRun })
        assertEquals(listOf(false, true, true, true), rows.map { it.endsRun })
        assertEquals(listOf(true, false, false, false), rows.map { it.startsDay })
    }

    @Test fun everyAlbumSizeFillsItsRows() {
        for (count in 1..10) {
            val rows = albumRows(count)
            assertEquals(count, rows.sum())
            assertTrue("$count: $rows", rows.all { it in 1..3 })
        }
        assertEquals(listOf(2, 2), albumRows(4))
    }

    @Test fun theSubtitleSaysOnlyWhatTheArchiveHas() {
        val group = Chat("r", "supergroup", title = "G")
        assertNull(group.subtitle)
        assertNull(group.copy(participantsCount = 0).subtitle)
        assertEquals(ChatSubtitle.Members(24), group.copy(participantsCount = 24, username = "g").subtitle)
        assertEquals(ChatSubtitle.Subscribers(9), group.copy(type = "channel", participantsCount = 9).subtitle)
        val person = Chat("r", "private", firstName = "P", username = "p")
        assertEquals(ChatSubtitle.Username("p"), person.subtitle)
        assertNull("the title already says it", person.copy(firstName = null).subtitle)
        assertEquals(ChatSubtitle.DeletedAccount, person.copy(accountDeletedAt = Instant.EPOCH).subtitle)
    }
}
