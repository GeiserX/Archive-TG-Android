package io.github.geiserx.tgarchive.session

import io.github.geiserx.tgarchive.api.ApiError
import io.github.geiserx.tgarchive.api.ArchiveException
import java.security.MessageDigest

object ShareLink {
    // Split before URL parsing. Percent escapes and plus signs belong to the opaque value.
    fun fragment(input: String): String? = input.trim().substringAfter('#', "")
        .split('&').lastOrNull { it.startsWith("token=") && it.length > 6 }?.substring(6)

    fun token(input: String, server: ServerAddress): String {
        val text = input.trim()
        if (text.isEmpty()) throw ArchiveException(ApiError.InvalidLink)
        if ("://" !in text && '#' !in text && '?' !in text) return text
        val value = fragment(text) ?: throw ArchiveException(ApiError.InvalidLink)
        if (ServerAddress.parse(text).url != server.url) throw ArchiveException(ApiError.DifferentServer)
        return value
    }

    /** Which link a token belongs to, without the token itself. */
    fun fingerprint(token: String): String =
        MessageDigest.getInstance("SHA-256").digest(token.encodeToByteArray()).joinToString("") { "%02x".format(it) }
}
