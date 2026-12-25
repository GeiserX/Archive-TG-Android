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

    @Test fun aWindowAroundAMessageReachesItsStartOnlyByDate() {
        // Ids 7 and 8 were imported later, with older dates: a short page by id does not have them.
        val anchored = MessageWindow.first(MessagePage(listOf(c, b), 0), anchored = true)
        assertTrue(anchored.hasOlder)
        assertEquals(Cursor.Before(date, 2), anchored.older)
        val imported = listOf(Message(8, date.minusSeconds(3)), Message(7, date.minusSeconds(4)))
        val start = anchored.prepend(MessagePage(imported, 0))
        assertEquals(listOf(7L, 8L, 2L, 3L), start.messages.map { it.id })
        assertFalse(start.hasOlder)
        // The newest page is by date already, and an empty one has nothing before it.
        assertFalse(MessageWindow.first(MessagePage(listOf(c, b), 0), anchored = false).hasOlder)
        assertFalse(MessageWindow.first(MessagePage(emptyList(), 0), anchored = true).hasOlder)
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

    @Test fun aFullForwardPageWhoseRowsAllDropStillMovesTheNewerCursor() {
        val start = MessageWindow.first(MessagePage((101L..150L).map { Message(it, Instant.ofEpochSecond(it)) }, 0), false)
        // A full page of imported rows: new ids, but dates older than everything kept.
        val ids = 1_000L until 1_000L + PageSize
        val forward = start.append(MessagePage(ids.map { Message(it, Instant.ofEpochSecond(1)) }, 0), limit = 50)
        assertEquals((101L..150L).toList(), forward.messages.map(Message::id))
        // Not After(150): that would ask for the same page forever.
        assertEquals(Cursor.After(ids.last), forward.newer)
    }

    // Ids 1..999 plus an imported row 5000 (old date), after the newest rows were trimmed.
    private fun importedWindow(): MessageWindow {
        val imported = Message(5_000, Instant.ofEpochSecond(0))
        val start = MessageWindow.first(MessagePage((500L..1_100L).map { Message(it, Instant.ofEpochSecond(it)) }, 0), false)
        val back = start.prepend(MessagePage((1L..499L).map { Message(it, Instant.ofEpochSecond(it)) } + imported, 0), limit = 1_000)
        assertTrue(5_000L in back.messages.map(Message::id))
        assertEquals(Cursor.After(999), back.newer)
        return back
    }

    @Test fun anOlderPageWithNoRowsKeepsTheNewerCursor() {
        assertEquals(Cursor.After(999), importedWindow().prepend(MessagePage(emptyList(), 0)).newer)
    }

    @Test fun theNewerCursorAdvancesFromTheFetchedPageNotAKeptImportedId() {
        val page = MessagePage((1_000L..1_049L).map { Message(it, Instant.ofEpochSecond(it)) }, 0)
        val forward = importedWindow().append(page, limit = 2_000)
        // Not After(5000): that would skip 1050..1100.
        assertEquals(Cursor.After(1_049), forward.newer)
        val trimmed = importedWindow().append(page, limit = 1_000)
        assertEquals(Cursor.After(1_049), trimmed.newer)
    }

    @Test fun anOlderPageWithAnImportedHighIdKeepsTheNewerCursorOfAnAnchoredWindow() {
        // Opened at a search hit: 101..110, with newer rows still to fetch.
        val start = MessageWindow.first(MessagePage((101L..110L).map { Message(it, Instant.ofEpochSecond(it)) }, 0), true)
        assertEquals(Cursor.After(110), start.newer)
        // Back in time, with no trim: 51..100 and an imported row, a high id with an old date.
        val older = (51L..100L).map { Message(it, Instant.ofEpochSecond(it)) } + Message(5_000, Instant.ofEpochSecond(50))
        val back = start.prepend(MessagePage(older, 0))
        assertTrue(5_000L in back.messages.map(Message::id))
        assertTrue(back.hasNewer)
        // Not After(5000): scrolling down would then skip 111..4999.
        assertEquals(Cursor.After(110), back.newer)
    }

    @Test fun aNewerPageWithAnImportedOldDateKeepsTheOlderCursor() {
        fun rows(ids: LongRange) = ids.map { Message(it, Instant.ofEpochSecond(it)) }
        val start = MessageWindow.first(MessagePage(rows(101L..110L), 0), anchored = true)
        val forward = start.append(MessagePage(rows(111L..114L) + Message(500, Instant.ofEpochSecond(5)), 0), limit = 15)
        assertEquals(500L, forward.messages.first().id)
        // Not before the imported row: that would skip 6..100.
        assertEquals(Cursor.Before(Instant.ofEpochSecond(101), 101), forward.older)
        // A full older page fits between that row and the rest, and the next one goes on from its end.
        val back = forward.prepend(MessagePage(rows(51L..100L), 0))
        assertEquals(listOf(500L) + (51L..114L), back.messages.map(Message::id))
        assertEquals(Cursor.Before(Instant.ofEpochSecond(51), 51), back.older)
        // A trim drops rows above the cursor too, so it moves up to reach them again.
        val trimmed = forward.append(MessagePage(rows(115L..120L), 0), limit = 15)
        assertEquals((106L..120L).toList(), trimmed.messages.map(Message::id))
        assertEquals(Cursor.Before(Instant.ofEpochSecond(106), 106), trimmed.older)
    }
}
