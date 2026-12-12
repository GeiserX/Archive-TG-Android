package io.github.geiserx.tgarchive.feature.thread

import io.github.geiserx.tgarchive.api.model.Chat
import io.github.geiserx.tgarchive.api.model.Message
import io.github.geiserx.tgarchive.feature.thread.cells.kindLabel
import java.time.ZoneId

internal val Chat.keptTitle: String?
    get() = title.nonBlank() ?: listOfNotNull(firstName.nonBlank(), lastName.nonBlank())
        .joinToString(" ").nonBlank() ?: username.nonBlank()?.let { "@$it" }

internal val Message.sender: String?
    get() = senderName.nonBlank() ?: listOfNotNull(firstName.nonBlank(), lastName.nonBlank())
        .joinToString(" ").nonBlank()

internal val Message.service: Boolean get() = rawData?.serviceType != null || rawData?.actionType != null
internal val Message.edited: Boolean get() = editDate != null && editHide != true || (versionCount ?: 0) > 0

internal fun Message.startsDay(previous: Message?, zone: ZoneId): Boolean =
    previous == null || date.atZone(zone).toLocalDate() != previous.date.atZone(zone).toLocalDate()

internal fun Message.startsRun(previous: Message?, newDay: Boolean): Boolean =
    previous == null || newDay || service || previous.service || isOutgoing != previous.isOutgoing ||
        senderId != previous.senderId || (senderId == null && sender != previous.sender)

internal data class Quote(val id: Long, val author: String?, val text: String?, val label: Int?)

internal fun Message.quote(topic: Long?): Quote? {
    val id = replyToMsgId ?: return null
    if (id == topic || id == replyToTopId) return null
    val author = replyToSenderName.nonBlank()
    val text = replyToText.nonBlank()
    val label = kindLabel(replyToMediaType)
    if (author == null && text == null && label == null) return null
    return Quote(id, author, text, label)
}

internal val Message.takenBack: Long
    get() = removedReactions.orEmpty().fold(0L) { sum, reaction ->
        sum + reaction.count.coerceIn(0L, Long.MAX_VALUE - sum)
    }
