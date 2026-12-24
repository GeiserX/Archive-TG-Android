package io.github.geiserx.tgarchive.feature.thread

import io.github.geiserx.tgarchive.api.model.Message
import io.github.geiserx.tgarchive.feature.thread.cells.unavailable
import java.time.ZoneId

/** How one loaded message shows in the list. */
internal data class ThreadRow(
    val message: Message,
    /** A date header stands above it. */
    val startsDay: Boolean,
    /** First and last of consecutive messages from one sender. */
    val startsRun: Boolean,
    val endsRun: Boolean,
    /** The photos and videos this row draws as one grid, oldest first. Empty for any other message. */
    val album: List<Message> = emptyList(),
    /** Another row draws this message, so this one takes no space. */
    val hidden: Boolean = false,
) {
    /** The message whose caption, reactions and marks stand under an album. */
    val lead: Message get() = album.lead() ?: message
}

/**
 * One row per loaded message, in the same order, so a list index is always an
 * index into the window. An album's messages stay separate rows; its newest
 * one draws them all and the others are [ThreadRow.hidden].
 */
internal class ThreadRows(val rows: List<ThreadRow>, private val hosts: IntArray) {
    /** The row that draws the message at [index]. */
    fun host(index: Int): Int = hosts.getOrElse(index) { index }
}

/** The most pictures the messenger sends as one album. */
private const val ALBUM_MAX = 10

private val Message.hasCaption: Boolean
    get() = !text.isNullOrBlank() || reactions.orEmpty().any { it.count > 0 } || takenBack > 0

/** What a bubble shows around the picture, apart from the caption and the reactions. */
private data class Marks(val reply: Quote?, val forwarded: String?, val pinned: Boolean, val edited: Boolean)

private val NoMarks = Marks(null, null, pinned = false, edited = false)

private val Message.marks: Marks
    get() = Marks(quote(null), rawData?.forwardFromName.nonBlank(), isPinned, edited)

private fun List<Message>.lead(): Message? =
    firstOrNull { it.hasCaption } ?: firstOrNull { it.marks != NoMarks } ?: lastOrNull()

internal fun List<Message>.threadRows(zone: ZoneId, noDownload: Boolean): ThreadRows {
    val hosts = IntArray(size) { it }
    val blocks = mutableListOf<IntRange>()
    var start = 0
    while (start < size) {
        val group = this[start].rawData?.groupedId.nonBlank()
        var end = start
        if (group != null) {
            while (end < lastIndex && this[end + 1].rawData?.groupedId.nonBlank() == group) end++
        }
        if (subList(start, end + 1).isAlbum(zone, noDownload)) {
            blocks += start..end
            for (i in start..end) hosts[i] = end
        } else {
            for (i in start..end) blocks += i..i
        }
        start = end + 1
    }
    val days = blocks.map { this[it.first].startsDay(getOrNull(it.first - 1), zone) }
    val runs = blocks.mapIndexed { i, block -> this[block.first].startsRun(getOrNull(block.first - 1), days[i]) }
    val rows = blocks.flatMapIndexed { i, block ->
        block.map { index ->
            ThreadRow(
                message = this[index], startsDay = days[i], startsRun = runs[i],
                endsRun = runs.getOrElse(i + 1) { true },
                album = if (index == block.last && block.first != block.last) subList(block.first, block.last + 1) else emptyList(),
                hidden = index != block.last,
            )
        }
    }
    return ThreadRows(rows, hosts)
}

/**
 * One grid only when nothing would be lost in it: every member is a picture
 * that may load, from one sender on one local day, none deleted, at most one
 * has a caption, and the lead shows every reply, forward, pin and edit mark.
 */
private fun List<Message>.isAlbum(zone: ZoneId, noDownload: Boolean): Boolean {
    if (size !in 2..ALBUM_MAX || count { it.hasCaption } > 1) return false
    val first = first()
    val day = first.date.atZone(zone).toLocalDate()
    val shown = lead()?.marks
    return all { message ->
        val content = message.content()
        (content is MessageContent.Photo || content is MessageContent.Video) &&
            message.date.atZone(zone).toLocalDate() == day && message.marks.let { it == NoMarks || it == shown } &&
            message.media?.unavailable(noDownload) == null && !message.service && !message.isDeleted &&
            message.isOutgoing == first.isOutgoing && message.senderId == first.senderId && message.sender == first.sender
    }
}
