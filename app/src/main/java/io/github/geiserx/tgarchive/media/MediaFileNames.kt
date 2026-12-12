package io.github.geiserx.tgarchive.media

import io.github.geiserx.tgarchive.api.model.MessageMedia
import java.security.MessageDigest
import java.util.Locale

/**
 * File names for staged copies, and the name and type a file shows with.
 * Nothing a server sends can name a path outside the staging directory.
 */
object MediaFileNames {
    private const val MAX_LENGTH = 200
    const val GENERIC_MIME = "application/octet-stream"

    /**
     * The last path segment of [text] with separators, control characters and
     * leading dots removed, capped at 200 characters; null when nothing is left.
     */
    fun safeName(text: String?): String? {
        if (text == null) return null
        val last = text.split('/', '\\').lastOrNull { it.isNotBlank() } ?: return null
        val cleaned = buildString {
            for (char in last) {
                when {
                    char == ':' -> append('_')
                    char.isISOControl() -> Unit
                    // Bidi overrides can disguise an extension; a zero-width joiner keeps emoji whole.
                    Character.getType(char) == Character.FORMAT.toInt() && char != '\u200D' -> Unit
                    else -> append(char)
                }
            }
        }.trim().trimStart('.').trim()
        if (cleaned.isEmpty()) return null
        return cleaned.take(MAX_LENGTH).let { capped ->
            // Never cut a surrogate pair in half.
            if (capped.isNotEmpty() && Character.isHighSurrogate(capped.last())) capped.dropLast(1) else capped
        }.ifEmpty { null }
    }

    /** The staged file's name: the archived name, else the key, else a generic name. */
    fun stagedName(media: MessageMedia): String =
        safeName(displayName(media.fileName)) ?: safeName(media.id) ?: "file"

    /**
     * A generated directory name for an opaque value (a chat ref or a media
     * key): the server's text never becomes a path.
     */
    fun directory(value: String): String =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).take(12)
            .joinToString("") { "%02x".format(it) }

    /**
     * The name without the numeric prefix the archive adds to keep names
     * unique (`1543569123_plan.png` shows as `plan.png`), as iOS `DocumentName.display`.
     */
    fun displayName(fileName: String?): String? {
        val name = fileName?.takeIf { it.isNotBlank() } ?: return null
        val underscore = name.indexOf('_')
        if (underscore > 0 && underscore < name.length - 1 && name.substring(0, underscore).all { it in '0'..'9' }) {
            return name.substring(underscore + 1)
        }
        return name
    }

    /**
     * The file's MIME type: the archived one, else one from the extension
     * ([byExtension] is the platform's table), else generic bytes.
     */
    fun mimeType(media: MessageMedia, byExtension: (String) -> String?): String {
        media.mimeType?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isValidMime() }?.let { return it }
        val name = displayName(media.fileName) ?: return GENERIC_MIME
        val dot = name.lastIndexOf('.')
        if (dot < 0 || dot == name.length - 1) return GENERIC_MIME
        val extension = name.substring(dot + 1).lowercase(Locale.ROOT)
        return byExtension(extension)?.takeIf { it.isValidMime() } ?: GENERIC_MIME
    }

    private fun String.isValidMime(): Boolean {
        val slash = indexOf('/')
        return slash in 1 until length - 1 && indexOf('/', slash + 1) < 0 && none { it.isWhitespace() }
    }
}
