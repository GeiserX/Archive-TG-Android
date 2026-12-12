package io.github.geiserx.tgarchive

/** The version scheme shared with gradle.properties and the release scripts. */
object AppVersion {
    /**
     * The versionCode for a `major.minor.patch` name: major*10000 + minor*100 + patch.
     * Returns null for a name that is not exactly three numbers, or whose minor
     * or patch would overflow into the next field, or whose code does not fit in an Int.
     */
    fun codeFor(name: String): Int? {
        val parts = name.split('.')
        if (parts.size != 3) return null
        val numbers = parts.map { part ->
            if (part.isEmpty() || !part.all(Char::isDigit) || (part.length > 1 && part[0] == '0')) return null
            part.toIntOrNull() ?: return null
        }
        val (major, minor, patch) = numbers
        if (minor > 99 || patch > 99) return null
        // Long, so a large major cannot wrap around into a small valid code.
        val code = major * 10000L + minor * 100L + patch
        return if (code > Int.MAX_VALUE) null else code.toInt()
    }
}
