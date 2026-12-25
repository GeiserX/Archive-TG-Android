package io.github.geiserx.tgarchive.feature.connect

import android.content.Intent
import io.github.geiserx.tgarchive.api.ApiError
import io.github.geiserx.tgarchive.api.ArchiveException
import io.github.geiserx.tgarchive.session.ServerAddress
import io.github.geiserx.tgarchive.session.ShareLink

/** What another app handed over. No data classes: a link carries a token, and must not print itself. */
sealed interface SharedLink {
    class Link(val url: String) : SharedLink

    /** No link this app can use, and why. [ApiError.InvalidLink]: the text has none. */
    class Unusable(val error: ApiError) : SharedLink
}

/** The share link in this intent, also in the middle of a message, or null when the intent brings none. */
fun Intent.sharedLink(): SharedLink? {
    val text = when (action) {
        Intent.ACTION_VIEW -> dataString
        Intent.ACTION_SEND -> getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString().orEmpty()
        else -> null
    } ?: return null
    return text.sharedLink()
}

/** Any app can send a text of any length, and it is read on the main thread. */
internal const val SHARED_TEXT_MAX = 16_384

/** The start of a long text, without a word the cut goes through: half a link has half a token. */
private fun String.start(): String = when {
    length <= SHARED_TEXT_MAX -> this
    this[SHARED_TEXT_MAX].isWhitespace() -> take(SHARED_TEXT_MAX)
    else -> take(SHARED_TEXT_MAX).dropLastWhile { !it.isWhitespace() }
}

internal fun String.sharedLink(): SharedLink {
    val words = start().split(Regex("\\s+")).filter(String::isNotEmpty)
    var error: ApiError = ApiError.InvalidLink
    for (word in words) {
        // Beside other words, a sentence's own marks can touch the link. A token has none at its end.
        val raw = if (words.size == 1 && length <= SHARED_TEXT_MAX) word else word.trimStart('(', '[', '<', '"', '\'', '«', '“').trimEnd(*ClosingMarks)
        if (ShareLink.fragment(raw) == null) continue
        val link = if (raw.startsWith("tgarchive://", true)) "https://" + raw.substringAfter("://") else raw
        try {
            ServerAddress.parse(link)
            return SharedLink.Link(link)
        } catch (failure: ArchiveException) {
            // The address does not parse at all: that is no link either.
            if (failure.error != ApiError.InvalidServer) error = failure.error
        }
    }
    return SharedLink.Unusable(error)
}

private val ClosingMarks = charArrayOf('.', ',', ';', ':', '!', '?', ')', ']', '>', '"', '\'', '»', '”')
