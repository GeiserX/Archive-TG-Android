package io.github.geiserx.tgarchive.feature.search

/**
 * Splits text into user-perceived characters (grapheme clusters), so search
 * never cuts a query or a snippet inside one: an accent stays on its letter,
 * a family emoji stays whole, a flag keeps both halves.
 *
 * `java.text.BreakIterator` would do this on a device, but the JVM 17 that
 * runs the unit tests splits emoji sequences, so the tests and the app would
 * disagree. This covers the cluster rules search text meets (UAX #29):
 * CR LF, combining marks, variation selectors, skin tones, tags, flags, Hangul
 * jamo, Prepend (GB9b), Indic conjuncts (GB9c) and emoji joiners (GB11, which
 * joins after a zero-width joiner only between emoji).
 */
internal object Graphemes {
    /**
     * The UTF-16 offset where each cluster of [text] starts, followed by
     * `text.length`. Empty text gives `[0]`.
     */
    fun boundaries(text: String): IntArray {
        val result = ArrayList<Int>(text.length + 1)
        val state = State()
        var index = 0
        var previous = -1
        while (index < text.length) {
            val cp = text.codePointAt(index)
            if (previous < 0 || breaksBetween(previous, cp, state)) result.add(index)
            state.advance(cp)
            previous = cp
            index += Character.charCount(cp)
        }
        result.add(text.length)
        return result.toIntArray()
    }

    /** How many clusters [text] holds. */
    fun count(text: String): Int = boundaries(text).size - 1

    /** What the code points up to the current position say about the next break. */
    private class State {
        /** Regional indicators that end here. */
        var regionalRun = 0

        /** The text ends in an emoji and its Extend marks (GB11's left side, before the joiner). */
        var emoji = false

        /** The text ends in emoji, Extend marks and one zero-width joiner. */
        var emojiJoiner = false

        /** 0: no conjunct; 1: a consonant and Extend marks; 2: the same with a virama (GB9c). */
        var conjunct = 0

        fun advance(cp: Int) {
            regionalRun = if (isRegionalIndicator(cp)) regionalRun + 1 else 0
            emojiJoiner = cp == ZWJ && emoji
            emoji = isPictographic(cp) || (emoji && isExtend(cp))
            conjunct = when {
                isConsonant(cp) -> 1
                conjunct > 0 && isLinker(cp) -> 2
                // ZWNJ is Extend for clusters but not for conjuncts: it ends one (InCB=None).
                conjunct > 0 && cp != ZWNJ && (isExtend(cp) || cp == ZWJ) -> conjunct
                else -> 0
            }
        }
    }

    private fun breaksBetween(before: Int, after: Int, state: State): Boolean {
        if (before == CR && after == LF) return false
        if (isControl(before) || isControl(after)) return true
        if (isExtend(after) || after == ZWJ) return false
        if (isPrepend(before)) return false
        if (state.conjunct == 2 && isConsonant(after)) return false
        if (before == ZWJ) return !(state.emojiJoiner && isPictographic(after))
        if (isRegionalIndicator(before) && isRegionalIndicator(after)) return state.regionalRun % 2 == 0
        return !joinsHangul(before, after)
    }

    private fun isExtend(cp: Int): Boolean {
        when (Character.getType(cp).toByte()) {
            Character.NON_SPACING_MARK, Character.ENCLOSING_MARK, Character.COMBINING_SPACING_MARK -> return true
        }
        return cp == ZWNJ ||
            cp in 0xFE00..0xFE0F || cp in 0xE0100..0xE01EF || // variation selectors
            cp in 0x1F3FB..0x1F3FF || // skin tone modifiers
            cp in 0xE0020..0xE007F // tag characters (subdivision flags)
    }

    private fun isRegionalIndicator(cp: Int) = cp in 0x1F1E6..0x1F1FF

    /**
     * Grapheme_Cluster_Break=Control: a cluster always ends at it (GB4, GB5).
     * Control, line and paragraph separators, and format characters such as
     * U+200E, except the joiners, Prepend signs and the Extend tags.
     */
    private fun isControl(cp: Int): Boolean {
        when (Character.getType(cp).toByte()) {
            Character.CONTROL, Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR -> return true
            Character.FORMAT -> return cp != ZWJ && cp != ZWNJ && !isPrepend(cp) && !isExtend(cp)
        }
        return false
    }

    /** Grapheme_Cluster_Break=Prepend: signs that join the character after them (GB9b). */
    private fun isPrepend(cp: Int) = PREPEND.any { cp in it }

    /** Extended_Pictographic: the emoji a zero-width joiner may join (GB11). */
    private fun isPictographic(cp: Int) = PICTOGRAPHIC.any { cp in it }

    /** Indic_Conjunct_Break=Linker: the viramas that form conjuncts (GB9c). */
    private fun isLinker(cp: Int) = cp == 0x094D || cp == 0x09CD || cp == 0x0ACD || cp == 0x0B4D ||
        cp == 0x0C4D || cp == 0x0D4D

    /** Indic_Conjunct_Break=Consonant, in the scripts that have a linker. */
    private fun isConsonant(cp: Int) = CONSONANTS.any { cp in it }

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

    private val PREPEND = listOf(
        0x0600..0x0605, 0x06DD..0x06DD, 0x070F..0x070F, 0x0890..0x0891, 0x08E2..0x08E2,
        0x0D4E..0x0D4E, 0x110BD..0x110BD, 0x110CD..0x110CD, 0x111C2..0x111C3, 0x1193F..0x1193F,
        0x11941..0x11941, 0x11A3A..0x11A3A, 0x11A84..0x11A89, 0x11D46..0x11D46, 0x11F02..0x11F02,
    )

    private val CONSONANTS = listOf(
        // Devanagari
        0x0915..0x0939, 0x0958..0x095F, 0x0978..0x097F,
        // Bengali
        0x0995..0x09A8, 0x09AA..0x09B0, 0x09B2..0x09B2, 0x09B6..0x09B9, 0x09DC..0x09DD, 0x09DF..0x09DF,
        0x09F0..0x09F1,
        // Gujarati
        0x0A95..0x0AA8, 0x0AAA..0x0AB0, 0x0AB2..0x0AB3, 0x0AB5..0x0AB9, 0x0AF9..0x0AF9,
        // Oriya
        0x0B15..0x0B28, 0x0B2A..0x0B30, 0x0B32..0x0B33, 0x0B35..0x0B39, 0x0B5C..0x0B5D, 0x0B5F..0x0B5F,
        0x0B71..0x0B71,
        // Telugu
        0x0C15..0x0C28, 0x0C2A..0x0C39, 0x0C58..0x0C5A,
        // Malayalam
        0x0D15..0x0D3A,
    )

    private val PICTOGRAPHIC = listOf(
        0x00A9..0x00A9, 0x00AE..0x00AE, 0x203C..0x203C, 0x2049..0x2049, 0x2122..0x2122,
        0x2139..0x2139, 0x2194..0x2199, 0x21A9..0x21AA, 0x231A..0x231B, 0x2328..0x2328,
        0x2388..0x2388, 0x23CF..0x23CF, 0x23E9..0x23F3, 0x23F8..0x23FA, 0x24C2..0x24C2,
        0x25AA..0x25AB, 0x25B6..0x25B6, 0x25C0..0x25C0, 0x25FB..0x25FE, 0x2600..0x2605,
        0x2607..0x2612, 0x2614..0x2685, 0x2690..0x2705, 0x2708..0x2712, 0x2714..0x2714,
        0x2716..0x2716, 0x271D..0x271D, 0x2721..0x2721, 0x2728..0x2728, 0x2733..0x2734,
        0x2744..0x2744, 0x2747..0x2747, 0x274C..0x274C, 0x274E..0x274E, 0x2753..0x2755,
        0x2757..0x2757, 0x2763..0x2767, 0x2795..0x2797, 0x27A1..0x27A1, 0x27B0..0x27B0,
        0x27BF..0x27BF, 0x2934..0x2935, 0x2B05..0x2B07, 0x2B1B..0x2B1C, 0x2B50..0x2B50,
        0x2B55..0x2B55, 0x3030..0x3030, 0x303D..0x303D, 0x3297..0x3297, 0x3299..0x3299,
        0x1F000..0x1F0FF, 0x1F10D..0x1F10F, 0x1F12F..0x1F12F, 0x1F16C..0x1F171, 0x1F17E..0x1F17F,
        0x1F18E..0x1F18E, 0x1F191..0x1F19A, 0x1F1AD..0x1F1E5, 0x1F201..0x1F20F, 0x1F21A..0x1F21A,
        0x1F22F..0x1F22F, 0x1F232..0x1F23A, 0x1F23C..0x1F23F, 0x1F249..0x1F3FA, 0x1F400..0x1F53D,
        0x1F546..0x1F64F, 0x1F680..0x1F6FF, 0x1F774..0x1F77F, 0x1F7D5..0x1F7FF, 0x1F80C..0x1F80F,
        0x1F848..0x1F84F, 0x1F85A..0x1F85F, 0x1F888..0x1F88F, 0x1F8AE..0x1F8FF, 0x1F90C..0x1F93A,
        0x1F93C..0x1F945, 0x1F947..0x1FAFF, 0x1FC00..0x1FFFD,
    )

    private const val CR = 0x0D
    private const val LF = 0x0A
    private const val ZWJ = 0x200D
    private const val ZWNJ = 0x200C
}
