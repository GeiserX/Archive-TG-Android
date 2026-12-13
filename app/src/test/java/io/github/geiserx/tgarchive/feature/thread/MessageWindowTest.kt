package io.github.geiserx.tgarchive.feature.thread

import io.github.geiserx.tgarchive.api.ArchiveException
import io.github.geiserx.tgarchive.api.Cursor
import io.github.geiserx.tgarchive.api.MessagePage
import io.github.geiserx.tgarchive.api.model.Message
import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class MessageWindowTest {
    private val date = Instant.ofEpochSecond(10, 5)
    private val a = Message(9, date.minusSeconds(2))
    private val b = Message(2, date)
    private val c = Message(3, date)
    private val window = MessageWindow.first(MessagePage(listOf(c, b, a), 47), anchored = true)

    @Test fun independentCursorsAndDroppedRows() {
        assertEquals(listOf(a, b, c), window.messages)
        assertEquals(Cursor.Before(a.date, 9), window.older)
        assertEquals(Cursor.After(9), window.newer)
        assertTrue(window.hasOlder)
        assertTrue(window.hasNewer)
        val older = window.prepend(MessagePage(emptyList(), 0))
        assertFalse(older.hasOlder)
        assertTrue(older.hasNewer)
        val newer = window.append(MessagePage(emptyList(), 0))
        assertTrue(newer.hasOlder)
        assertFalse(newer.hasNewer)
    }

    @Test fun latestCopyWinsEvenWhenItMoves() {
        val revised = a.copy(date = date.plusSeconds(1), text = "new")
        val merged = window.prepend(MessagePage(listOf(b, a, revised), 0))
        assertEquals(listOf(b, c, revised), merged.messages)
        assertEquals(listOf(a, b, c), window.messages)
    }

    @Test fun fullPageMustAdvanceTheRequestedBoundary() {
        val repeated = MessagePage(listOf(a, b, c), 47)
        assertThrows(ArchiveException::class.java) { window.prepend(repeated) }
        assertThrows(ArchiveException::class.java) { window.append(repeated) }
        assertThrows(ArchiveException::class.java) { MessageWindow.first(MessagePage(emptyList(), 50), false) }
    }

    @Test fun aLongReadKeepsABoundedWindowAndCanFetchTheDroppedRowsAgain() {
        fun rows(ids: LongRange) = ids.map { Message(it, Instant.ofEpochSecond(it)) }
        val start = MessageWindow.first(MessagePage(rows(101L..110L), 0), anchored = false)
        assertFalse(start.hasNewer)
        // Back in time past the limit: the newest rows go, the newer cursor starts after the kept ones.
        val back = start.prepend(MessagePage(rows(91L..100L), 0), limit = 15)
        assertEquals(rows(91L..105L), back.messages)
        assertTrue(back.hasNewer)
        // Just below the lowest dropped id, 106.
        assertEquals(Cursor.After(105), back.newer)
        // Forward again past the limit: the oldest go, and the older cursor reaches them.
        val forward = back.append(MessagePage(rows(106L..115L), 0), limit = 15)
        assertEquals(rows(101L..115L), forward.messages)
        assertTrue(forward.hasOlder)
        assertEquals(Cursor.Before(Instant.ofEpochSecond(101), 101), forward.older)
        // The default limit holds many pages.
        assertEquals(1000, RetainedRows)
    }

    @Test fun aTrimmedNewerCursorStillReachesRowsBelowAnImportedHighId() {
        // An imported row: a high id with an old date, so it stays when the newest rows drop.
        val imported = Message(500, Instant.ofEpochSecond(95))
        val start = MessageWindow.first(MessagePage((101L..110L).map { Message(it, Instant.ofEpochSecond(it)) }, 0), false)
        val back = start.prepend(MessagePage((91L..99L).map { Message(it, Instant.ofEpochSecond(it)) } + imported, 0), limit = 15)
        assertTrue(500L in back.messages.map(Message::id))
        // Not After(500): that would never fetch 106..110 again.
        assertEquals(Cursor.After(105), back.newer)
    }

    @Test fun aFullForwardPageWhoseRowsAllDropIsAnError() {
        val start = MessageWindow.first(MessagePage((101L..150L).map { Message(it, Instant.ofEpochSecond(it)) }, 0), false)
        // A full page of imported rows: new ids, but dates older than everything kept.
        val old = MessagePage((1_000L until 1_000L + PageSize).map { Message(it, Instant.ofEpochSecond(1)) }, 0)
        assertThrows(ArchiveException::class.java) { start.append(old, limit = 50) }
    }
}
