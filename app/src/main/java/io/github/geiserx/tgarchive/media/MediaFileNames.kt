package io.github.geiserx.tgarchive.media

import io.github.geiserx.tgarchive.api.model.MessageMedia
import java.security.MessageDigest
import java.util.Locale

/**
 * File names for staged copies, and the name and type a file shows with.
 * Nothing a server sends can name a path outside the staging directory.
 */
object MediaFileNames {
    /**
     * The longest name in UTF-8 bytes. File systems count bytes (255 on
     * ext4 and f2fs), so 200 leaves room; the temporary file of a transfer
     * has a generated name of its own, so no suffix is added to this one.
     */
    const val MAX_BYTES = 200
    private const val MAX_EXTENSION_BYTES = 16
    const val GENERIC_MIME = "application/octet-stream"

    /**
     * The last path segment of [text] with separators, control characters and
     * leading dots removed, capped at [MAX_BYTES] UTF-8 bytes with its
     * extension kept; null when nothing is left.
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
        return capBytes(cleaned).ifEmpty { null }
    }

    /** [name] within [MAX_BYTES], cut between code points, keeping a short extension. */
    private fun capBytes(name: String): String {
        if (utf8Length(name) <= MAX_BYTES) return name
        val dot = name.lastIndexOf('.')
        val extension = if (dot > 0) name.substring(dot) else ""
        val keep = extension.isNotEmpty() && utf8Length(extension) <= MAX_EXTENSION_BYTES
        val base = if (keep) name.substring(0, dot) else name
        val budget = MAX_BYTES - if (keep) utf8Length(extension) else 0
        return prefixWithin(base, budget).trimEnd() + if (keep) extension else ""
    }

    private fun prefixWithin(text: String, budget: Int): String {
        var bytes = 0
        var index = 0
        while (index < text.length) {
            val point = text.codePointAt(index)
            val size = utf8Length(point)
            if (bytes + size > budget) break
            bytes += size
            index += Character.charCount(point)
        }
        return text.substring(0, index)
    }

    private fun utf8Length(text: String): Int {
        var bytes = 0
        var index = 0
        while (index < text.length) {
            val point = text.codePointAt(index)
            bytes += utf8Length(point)
            index += Character.charCount(point)
        }
        return bytes
    }

    // A lone surrogate counts as 3, as its replacement would.
    private fun utf8Length(point: Int): Int = when {
        point < 0x80 -> 1
        point < 0x800 -> 2
        point < 0x10000 -> 3
        else -> 4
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
        // The same cleaned name the staged file gets, so a stray space cannot hide the extension.
        val name = displayName(media.fileName)?.let(::safeName) ?: return GENERIC_MIME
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
