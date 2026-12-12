package io.github.geiserx.tgarchive.feature.search

import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import java.time.Instant
import java.time.ZoneOffset
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchSnippetTest {
    private fun snippet(source: String, query: String) = SearchSnippet.of(source, query)

    @Test fun wordsThatStartWithAQueryWordAreMarkedAndNothingInsideAWord() {
        assertEquals(listOf("soldering"), snippet("Who left the soldering iron on? It's off now.", "solder").markedWords)
        assertTrue(snippet("Who left the soldering iron on?", "older").marks.isEmpty())
    }

    @Test fun caseAccentsAndWidthDoNotMatterEitherWayRound() {
        assertEquals(listOf("Café"), snippet("The paid lot by the Café.", "cafe").markedWords)
        assertEquals(listOf("cafe"), snippet("Nos vemos en el cafe", "CAFÉ").markedWords)
        // A decomposed accent (e + combining acute) folds the same, and stays inside the marked word.
        assertEquals(listOf("cafés"), snippet("dos cafés", "cafes").markedWords)
        // Full-width letters fold to their ASCII forms.
        assertEquals(listOf("ＣＡＦＥ"), snippet("ＣＡＦＥ open", "cafe").markedWords)
        assertEquals(listOf("Straße"), snippet("Die Straße", "STRASSE").markedWords)
    }

    @Test fun everyQueryWordMarksItsOwnWordsAndPunctuationSplitsWords() {
        assertEquals(
            listOf("North", "7", "list"),
            snippet("North lot at 7:30, carpool_list in the sheet", "north list 7").markedWords,
        )
        assertEquals(listOf("19"), snippet("covid-19 update", "19").markedWords)
    }

    @Test fun aQueryWithoutAWordMarksNothingAndKeepsTheStartOfTheText() {
        val result = snippet("Same sun from the summit 🌞", "🌞 !!")
        assertTrue(result.marks.isEmpty())
        assertEquals("Same sun from the summit 🌞", result.text)
    }

    @Test fun whitespaceFoldsToSingleSpaces() {
        assertEquals("one two three", snippet("  one\n\n  two\tthree  ", "two").text)
    }

    @Test fun aLateMatchMovesTheWindowSoItShowsWithEllipsesWhereTextWasCut() {
        val filler = "filler ".repeat(30)
        val result = snippet(filler + "target word " + filler, "target")
        assertTrue(result.text.startsWith("…"))
        assertTrue(result.text.endsWith("…"))
        assertEquals(SearchSnippet.WINDOW + 2, result.text.length)
        assertEquals(listOf("target"), result.markedWords)
        assertEquals(SearchSnippet.CONTEXT + 1, result.marks.single().first)
    }

    @Test fun anEarlyMatchKeepsTheStartOfTheText() {
        val result = snippet("target " + "x".repeat(300), "target")
        assertFalse(result.text.startsWith("…"))
        assertTrue(result.text.endsWith("…"))
        assertEquals(listOf("target"), result.markedWords)
    }

    @Test fun aMatchExactlyAtTheLeadKeepsTheStart() {
        val result = snippet("a".repeat(59) + " target", "target")
        assertEquals(60, result.marks.single().first)
        assertFalse(result.text.startsWith("…"))
    }

    @Test fun theWindowCountsCharactersAndNeverSplitsAnEmojiOrItsSurrogates() {
        val family = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67"
        val flag = "\uD83C\uDDEA\uD83C\uDDF8"
        val emoji = (family + flag).repeat(100)

        val start = snippet(emoji, "nothing")
        assertTrue(start.text.endsWith("…"))
        val body = start.text.removeSuffix("…")
        assertEquals(SearchSnippet.WINDOW, Graphemes.count(body))
        // Whole clusters only: the body is the clusters repeated, nothing cut.
        assertTrue(body.replace(family, "").replace(flag, "").isEmpty())

        val late = snippet("$emoji target", "target")
        val mark = late.marks.single()
        assertTrue(late.text.startsWith("…"))
        assertEquals(SearchSnippet.CONTEXT + 1, Graphemes.count(late.text.substring(0, mark.first)))
        assertTrue(late.text.removePrefix("…").replace(family, "").replace(flag, "").trim() == "target")
    }

    @Test fun marksAreUtf16RangesAfterEmoji() {
        val result = snippet("🌞🌞 sunrise", "sun")
        assertEquals(listOf("sunrise"), result.markedWords)
        assertEquals(5, result.marks.single().first)
    }

    @Test fun aWordCutByTheWindowEdgeIsMarkedAsItShows() {
        // "target " + 170 x + " " is 178 characters, so the window keeps "ta" of the last word.
        val result = snippet("target " + "x".repeat(170) + " targeted", "ta")
        assertTrue(result.text.endsWith("ta…"))
        assertEquals(listOf("target", "ta"), result.markedWords)
    }

    @Test fun theRowMarksExactlyTheMatchedWords() {
        val style = SpanStyle(fontWeight = FontWeight.Bold)
        val text = highlighted(snippet("Who left the soldering iron on?", "solder"), style)
        assertEquals("Who left the soldering iron on?", text.text)
        val marked = text.spanStyles.map { text.text.substring(it.start, it.end) }
        assertEquals(listOf("soldering"), marked)
        assertTrue(text.spanStyles.all { it.item == style })
    }

    @Test fun graphemesKeepMarksJoinersFlagsAndCrLfTogether() {
        assertEquals(1, Graphemes.count("é"))
        assertEquals(1, Graphemes.count("👍🏽")) // thumbs up, medium skin tone
        assertEquals(2, Graphemes.count("🇪🇸🇫🇷")) // two flags
        assertEquals(1, Graphemes.count("\r\n"))
        assertEquals(3, Graphemes.count("a❤️b"))
        assertEquals(1, Graphemes.count("각")) // conjoining Hangul jamo
        assertEquals(0, Graphemes.count(""))
    }

    @Test fun displayTitleFallsBackLikeTheChatList() {
        val chat = FakeSearchRepository.hit("p", 1).chat
        assertEquals("Chat p", chat.keptName)
        assertEquals("Mirela Pinecrest", chat.copy(title = null, firstName = "Mirela", lastName = "Pinecrest").keptName)
        assertEquals("@mirela", chat.copy(title = " ", username = "mirela").keptName)
        assertEquals(null, chat.copy(title = null).keptName)
        assertFalse(chat.showsDeletedAccountMarker)
        assertTrue(chat.copy(accountDeletedAt = Instant.EPOCH).showsDeletedAccountMarker)
        // With no name left the title already says "Deleted account": no marker beside it.
        assertFalse(chat.copy(title = null, accountDeletedAt = Instant.EPOCH).showsDeletedAccountMarker)
    }

    @Test fun relativeDateReadsLikeTheChatList() {
        val now = Instant.parse("2026-10-07T15:00:00Z")
        fun format(date: String) = relativeDate(Instant.parse(date), "Yesterday", now, ZoneOffset.UTC, Locale.US)
        assertTrue(format("2026-10-07T10:05:00Z").contains("10:05"))
        assertEquals("Yesterday", format("2026-10-06T23:59:00Z"))
        assertEquals("Saturday", format("2026-10-03T10:00:00Z"))
        assertEquals("Sep 30", format("2026-09-30T10:00:00Z"))
        assertEquals("Sep 30, 2025", format("2025-09-30T10:00:00Z"))
        // A date ahead of this device's clock gets the full date, never "today".
        assertTrue(format("2026-10-09T10:00:00Z").contains("26"))
    }
}
