package io.github.geiserx.tgarchive.feature.search

import java.text.Normalizer
import java.util.Locale

/**
 * A search hit's text as the result row shows it: whitespace folded to single
 * spaces, a window of at most [WINDOW] characters around the first matched
 * word, and every matched word marked.
 *
 * A word matches when it starts with one of the query's words, ignoring case,
 * accents and width. That is the word-prefix rule the server searched with:
 * "solder" marks "soldering", "cafe" marks "Café", "old" marks nothing in
 * "soldering". Lengths count user-perceived characters ([Graphemes]), so an
 * emoji or an accented letter is one character and is never cut in half.
 *
 * [marks] are UTF-16 ranges of [text], in order.
 */
data class SearchSnippet(val text: String, val marks: List<IntRange>) {
    val markedWords: List<String> get() = marks.map { text.substring(it.first, it.last + 1) }

    companion object {
        /** The longest snippet, in characters, before the ellipses. */
        const val WINDOW = 180
        /** A match further in than this moves the window so the match shows. */
        const val LEAD = 60
        /** How many characters the moved window keeps before the match. */
        const val CONTEXT = 40

        private const val ELLIPSIS = "…"

        fun of(source: String, query: String): SearchSnippet {
            val flat = flatten(source)
            val terms = terms(query)
            val bounds = Graphemes.boundaries(flat)
            val clusters = bounds.size - 1
            val first = matches(flat, terms).firstOrNull()
            var startCluster = 0
            if (first != null) {
                val matchCluster = clusterAt(bounds, first.first)
                if (matchCluster > LEAD) startCluster = matchCluster - CONTEXT
            }
            val endCluster = minOf(startCluster + WINDOW, clusters)
            val body = flat.substring(bounds[startCluster], bounds[endCluster])
            val prefix = if (startCluster > 0) ELLIPSIS else ""
            val suffix = if (endCluster < clusters) ELLIPSIS else ""
            val text = prefix + body + suffix
            // Matched again on the snippet itself, so a word cut by the window's
            // edge is marked as it shows.
            return SearchSnippet(text, matches(text, terms))
        }

        /** The query's words, folded. "foo_bar" and "covid-19" are two words each, as the server's index splits them. */
        fun terms(query: String): List<String> =
            words(query).map { fold(query.substring(it.first, it.last + 1)) }.filter { it.isNotEmpty() }

        /** The words of [text] that start with one of [terms]. */
        fun matches(text: String, terms: List<String>): List<IntRange> {
            if (terms.isEmpty()) return emptyList()
            return words(text).filter { range ->
                val word = fold(text.substring(range.first, range.last + 1))
                terms.any { word.startsWith(it) }
            }
        }

        /** Runs of letters and digits; a combining mark stays with the word it follows. */
        internal fun words(text: String): List<IntRange> {
            val ranges = ArrayList<IntRange>()
            var start = -1
            var index = 0
            while (index < text.length) {
                val cp = text.codePointAt(index)
                val next = index + Character.charCount(cp)
                when {
                    isWordChar(cp) -> if (start < 0) start = index
                    start >= 0 && isMark(cp) -> Unit
                    start >= 0 -> {
                        ranges.add(start until index)
                        start = -1
                    }
                }
                index = next
            }
            if (start >= 0) ranges.add(start until text.length)
            return ranges
        }

        /** Case, accents and width removed: "Café" and "ＣＡＦＥ" both fold to "cafe". */
        internal fun fold(word: String): String {
            val decomposed = Normalizer.normalize(word, Normalizer.Form.NFKD)
            val stripped = buildString(decomposed.length) {
                var i = 0
                while (i < decomposed.length) {
                    val cp = decomposed.codePointAt(i)
                    if (!isMark(cp)) appendCodePoint(cp)
                    i += Character.charCount(cp)
                }
            }
            return stripped.uppercase(Locale.ROOT).lowercase(Locale.ROOT)
        }

        /** Every run of whitespace, line breaks included, becomes one space; the ends are trimmed. */
        internal fun flatten(source: String): String {
            val out = StringBuilder(source.length)
            var pendingSpace = false
            for (char in source) {
                if (char.isWhitespace()) {
                    pendingSpace = out.isNotEmpty()
                } else {
                    if (pendingSpace) out.append(' ')
                    pendingSpace = false
                    out.append(char)
                }
            }
            return out.toString()
        }

        private fun clusterAt(bounds: IntArray, offset: Int): Int {
            var low = 0
            var high = bounds.size - 1
            while (low < high) {
                val mid = (low + high + 1) / 2
                if (bounds[mid] <= offset) low = mid else high = mid - 1
            }
            return low
        }

        private fun isWordChar(cp: Int): Boolean = Character.isLetter(cp) || when (Character.getType(cp).toByte()) {
            Character.DECIMAL_DIGIT_NUMBER, Character.LETTER_NUMBER, Character.OTHER_NUMBER -> true
            else -> false
        }

        private fun isMark(cp: Int): Boolean = when (Character.getType(cp).toByte()) {
            Character.NON_SPACING_MARK, Character.ENCLOSING_MARK, Character.COMBINING_SPACING_MARK -> true
            else -> false
        }
    }
}
