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
}
