package io.github.geiserx.tgarchive.feature.search

import android.icu.text.BreakIterator
import android.icu.util.VersionInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.Locale
import org.junit.Assert.assertArrayEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Our cluster rules against the device's ICU, for the cases search meets. The
 * JVM unit tests cannot ask ICU, so this is where the two must agree.
 */
@RunWith(AndroidJUnit4::class)
class GraphemesIcuTest {
    private fun icu(text: String): IntArray {
        val iterator = BreakIterator.getCharacterInstance(Locale.ROOT)
        iterator.setText(text)
        val result = mutableListOf(iterator.first())
        while (true) {
            val next = iterator.next()
            if (next == BreakIterator.DONE) break
            result += next
        }
        return result.toIntArray()
    }

    private fun agree(text: String) =
        assertArrayEquals("boundaries of ${text.map { "%04X".format(it.code) }}", icu(text), Graphemes.boundaries(text))

    @Test fun emojiJoinersMatchIcu() {
        agree("\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67 family")
        agree("\uD83C\uDFF3\uFE0F\u200D\uD83C\uDF08 flag")
        agree("a\u200Db")
        agree("\uD83D\uDC4D\u200Db")
        agree("a\u200D".repeat(5) + "b")
        agree("\uD83D\uDC4D\uD83C\uDFFD \uD83C\uDDEA\uD83C\uDDF8\uD83C\uDDEB\uD83C\uDDF7 a\u2764\uFE0Fb")
    }

    @Test fun prependMatchesIcu() {
        agree("\u0600\u0661 \u06DD\u0662")
        agree("x\u0600\u0661y")
    }

    @Test fun indicConjunctsMatchIcu() {
        // Conjunct clusters (GB9c) arrived in ICU 74; an older device ICU splits them.
        assumeTrue(VersionInfo.ICU_VERSION.major >= 74)
        agree("\u0915\u094D\u0937")
        agree("\u0915\u0937")
        agree("\u0915\u094D\u200D\u0937")
        agree("\u0995\u09CD\u09B7 \u0D15\u0D4D\u0D15 \u0C15\u0C4D\u0C37")
        agree("\u0928\u092E\u0938\u094D\u0924\u0947 \u0926\u0941\u0928\u093F\u092F\u093E")
        agree("\u0915\u094D\u200C\u0937")
    }

    @Test fun controlsMarksAndHangulMatchIcu() {
        agree("e\u0301 \r\n \t\u0301 \u1100\u1161\u11A8 \u0600\t")
        agree("\u0600\u200E a\u200Fb \u00ADx \uFEFFy")
    }
}
