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
private val MessagePage.full get() = messages.size.toLong() + dropped >= PageSize

/** Oldest first. Imported rows can have high IDs and old dates. */
internal class MessageWindow private constructor(
    val messages: List<Message>,
    val hasOlder: Boolean,
    val hasNewer: Boolean,
) {
    val older = messages.firstOrNull()?.let { Cursor.Before(it.date, it.id) }
    val newer = messages.maxOfOrNull(Message::id)?.let(Cursor::After)

    fun indexOf(id: Long) = messages.indexOfFirst { it.id == id }

    fun prepend(page: MessagePage, limit: Int = RetainedRows): MessageWindow {
        val merged = merge(page)
        if (page.full && (messages.isEmpty() || order.compare(merged.first(), messages.first()) >= 0)) {
            throw ArchiveException(ApiError.Decoding)
        }
        // Reading back in time: the newest rows go, and the newer cursor brings them back.
        if (merged.size > limit) return MessageWindow(merged.subList(0, limit).toList(), page.full, hasNewer = true)
        return MessageWindow(merged, page.full, hasNewer)
    }

    fun append(page: MessagePage, limit: Int = RetainedRows): MessageWindow {
        if (page.full && page.messages.none { newer == null || it.id > newer.id }) {
            throw ArchiveException(ApiError.Decoding)
        }
        val merged = merge(page)
        // Reading forward: the oldest rows go, and the older cursor brings them back.
        if (merged.size > limit) return MessageWindow(merged.subList(merged.size - limit, merged.size).toList(), true, page.full)
        return MessageWindow(merged, hasOlder, page.full)
    }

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
            return MessageWindow(Empty.merge(page), page.full, anchored && page.messages.isNotEmpty())
        }
    }
}
