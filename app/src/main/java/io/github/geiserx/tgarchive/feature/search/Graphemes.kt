package io.github.geiserx.tgarchive.feature.search

/**
 * Splits text into user-perceived characters (grapheme clusters), so search
 * never cuts a query or a snippet inside one: an accent stays on its letter,
 * a family emoji stays whole, a flag keeps both halves.
 *
 * `java.text.BreakIterator` would do this on a device, but the JVM 17 that
 * runs the unit tests splits emoji sequences, so the tests and the app would
 * disagree. This covers the cluster rules search text meets: combining marks,
 * variation selectors, skin tones, joiners, tags, flags, Hangul jamo and CR LF.
 */
internal object Graphemes {
    /**
     * The UTF-16 offset where each cluster of [text] starts, followed by
     * `text.length`. Empty text gives `[0]`.
     */
    fun boundaries(text: String): IntArray {
        val result = ArrayList<Int>(text.length + 1)
        var index = 0
        var previous = -1
        var regionalRun = 0
        while (index < text.length) {
            val cp = text.codePointAt(index)
            if (previous < 0 || breaksBetween(previous, cp, regionalRun)) result.add(index)
            regionalRun = if (isRegionalIndicator(cp)) regionalRun + 1 else 0
            previous = cp
            index += Character.charCount(cp)
        }
        result.add(text.length)
        return result.toIntArray()
    }

    /** How many clusters [text] holds. */
    fun count(text: String): Int = boundaries(text).size - 1

    /** [regionalRun] counts the regional indicators that end at [before]. */
    private fun breaksBetween(before: Int, after: Int, regionalRun: Int): Boolean {
        if (before == CR && after == LF) return false
        if (before == CR || before == LF || after == CR || after == LF) return true
        if (isExtend(after) || after == ZWJ) return false
        if (before == ZWJ) return false
        if (isRegionalIndicator(before) && isRegionalIndicator(after)) return regionalRun % 2 == 0
        return !joinsHangul(before, after)
    }

    private fun isExtend(cp: Int): Boolean {
        when (Character.getType(cp).toByte()) {
            Character.NON_SPACING_MARK, Character.ENCLOSING_MARK, Character.COMBINING_SPACING_MARK -> return true
        }
        return cp in 0xFE00..0xFE0F || cp in 0xE0100..0xE01EF || // variation selectors
            cp in 0x1F3FB..0x1F3FF || // skin tone modifiers
            cp in 0xE0020..0xE007F // tag characters (subdivision flags)
    }

    private fun isRegionalIndicator(cp: Int) = cp in 0x1F1E6..0x1F1FF

    private fun joinsHangul(before: Int, after: Int): Boolean {
        val l = { cp: Int -> cp in 0x1100..0x115F || cp in 0xA960..0xA97F }
        val v = { cp: Int -> cp in 0x1160..0x11A7 || cp in 0xD7B0..0xD7C6 }
        val t = { cp: Int -> cp in 0x11A8..0x11FF || cp in 0xD7CB..0xD7FB }
        val syllable = { cp: Int -> cp in 0xAC00..0xD7A3 }
        val lv = { cp: Int -> syllable(cp) && (cp - 0xAC00) % 28 == 0 }
        val lvt = { cp: Int -> syllable(cp) && (cp - 0xAC00) % 28 != 0 }
        return when {
            l(before) -> l(after) || v(after) || syllable(after)
            lv(before) || v(before) -> v(after) || t(after)
            lvt(before) || t(before) -> t(after)
            else -> false
        }
    }

    private const val CR = 0x0D
    private const val LF = 0x0A
    private const val ZWJ = 0x200D
}
