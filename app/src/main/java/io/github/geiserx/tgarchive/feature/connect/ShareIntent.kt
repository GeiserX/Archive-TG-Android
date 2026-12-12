package io.github.geiserx.tgarchive.feature.connect

import android.content.Intent
import io.github.geiserx.tgarchive.api.ArchiveException
import io.github.geiserx.tgarchive.session.ServerAddress
import io.github.geiserx.tgarchive.session.ShareLink

/** Read the raw string once in the activity. Never automatically replace a signed-in session. */
fun Intent.archiveShareLink(): String? {
    val raw = when (action) {
        Intent.ACTION_VIEW -> dataString
        Intent.ACTION_SEND -> if (type == "text/plain") getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString() else null
        else -> null
    }?.trim() ?: return null
    val link = when {
        raw.startsWith("tgarchive://", true) -> "https://" + raw.substringAfter("://")
        raw.startsWith("https://", true) || raw.startsWith("http://", true) -> raw
        else -> return null
    }
    if (ShareLink.fragment(link) == null) return null
    return try {
        ServerAddress.parse(link)
        link
    } catch (_: ArchiveException) {
        null
    }
}
