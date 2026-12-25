package io.github.geiserx.tgarchive.feature.thread

import io.github.geiserx.tgarchive.api.ApiError
import io.github.geiserx.tgarchive.api.ArchiveException
import io.github.geiserx.tgarchive.api.Cursor
import io.github.geiserx.tgarchive.api.MessagePage
import io.github.geiserx.tgarchive.api.model.Message

internal const val PageSize = 50

/**
 * Rows a thread keeps at most. A page past it drops rows at the far end, and
 * that end's cursor fetches them again when the reader scrolls back.
 */
internal const val RetainedRows = 20 * PageSize
private val order = compareBy(Message::date, Message::id)
private val cursors = compareBy(Cursor.Before::date, Cursor.Before::id)
private val Message.before get() = Cursor.Before(date, id)
private val MessagePage.full get() = messages.size.toLong() + dropped >= PageSize

/** Oldest first. Imported rows can have high IDs and old dates. */
internal class MessageWindow private constructor(
    val messages: List<Message>,
    val hasOlder: Boolean,
    val hasNewer: Boolean,
    // Where the newer cursor starts when that is not the highest kept id: below every dropped id
    // after a trim, the last id fetched when an imported high id is kept, or the cursor an older
    // page found.
    private val newerFrom: Long? = null,
    // Where the last page by date ended. A page by id can bring an imported row with a far older
    // date: an older page that starts before that row would skip the rows between.
    olderFrom: Cursor.Before? = null,
) {
    val older = olderFrom ?: messages.firstOrNull()?.before
    val newer = (newerFrom ?: messages.maxOfOrNull(Message::id))?.let(Cursor::After)

    fun indexOf(id: Long) = messages.indexOfFirst { it.id == id }

    fun prepend(page: MessagePage, limit: Int = RetainedRows): MessageWindow {
        val merged = merge(page)
        if (page.full && (older == null || page.messages.none { cursors.compare(it.before, older) < 0 })) {
            throw ArchiveException(ApiError.Decoding)
        }
        val reached = (page.messages.map { it.before } + listOfNotNull(older)).minWithOrNull(cursors)
        // Reading back in time: the newest rows go, and the newer cursor brings them back. The
        // cursor starts below the lowest dropped id: in imported history a kept row can have a
        // higher id than a dropped one. Rows fetched again that are still here merge by id.
        if (merged.size > limit) {
            val dropped = merged.subList(limit, merged.size)
            val below = dropped.minOf(Message::id) - 1
            return MessageWindow(merged.subList(0, limit).toList(), page.full, hasNewer = true,
                newerFrom = minOf(newer?.id ?: below, below), olderFrom = reached)
        }
        // An older page never moves the newer cursor, even when it brings an imported row with a
        // higher id than every kept one.
        return MessageWindow(merged, page.full, hasNewer, newer?.id.unlessMaxOf(merged), reached)
    }

    fun append(page: MessagePage, limit: Int = RetainedRows): MessageWindow {
        if (page.full && page.messages.none { newer == null || it.id > newer.id }) {
            throw ArchiveException(ApiError.Decoding)
        }
        val merged = merge(page)
        // The next newer page starts after the highest id fetched so far, never after a kept
        // imported id above it: that would skip the rows between. Rows of this page that drop at
        // once (imported, old dates) still move the cursor, and the check above makes a full page
        // move it forward.
        val frontier = listOfNotNull(newer?.id, page.messages.maxOfOrNull(Message::id)).maxOrNull()
        if (merged.size <= limit) return MessageWindow(merged, hasOlder, page.full, frontier.unlessMaxOf(merged), older)
        // Reading forward: the oldest rows go, and the older cursor brings them back.
        val kept = merged.subList(merged.size - limit, merged.size).toList()
        val above = listOfNotNull(older, kept.first().before).maxWithOrNull(cursors)
        return MessageWindow(kept, true, page.full, frontier.unlessMaxOf(kept), above)
    }

    private fun Long?.unlessMaxOf(rows: List<Message>) = takeIf { it != rows.maxOfOrNull(Message::id) }

    // Sort at most one page. Keep unchanged rows by reference and let the last copy win.
    private fun merge(page: MessagePage): List<Message> {
        if (page.messages.isEmpty()) return messages
        val incoming = page.messages.associateBy(Message::id)
        val sorted = incoming.values.sortedWith(order)
        return buildList(messages.size + sorted.size) {
            var index = 0
            for (row in messages) {
                if (row.id in incoming) continue
                while (index < sorted.size && order.compare(sorted[index], row) < 0) add(sorted[index++])
                add(row)
            }
            while (index < sorted.size) add(sorted[index++])
        }
    }

    companion object {
        val Empty = MessageWindow(emptyList(), false, false)

        fun first(page: MessagePage, anchored: Boolean): MessageWindow {
            if (page.full && page.messages.isEmpty()) throw ArchiveException(ApiError.Decoding)
            // An anchored page is by id. Imported history can have older dates on higher ids, so only
            // a page by date can tell that nothing older is left.
            val around = anchored && page.messages.isNotEmpty()
            return MessageWindow(Empty.merge(page), page.full || around, around)
        }
    }
}
