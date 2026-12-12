package io.github.geiserx.tgarchive.feature.search

import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import io.github.geiserx.tgarchive.R
import io.github.geiserx.tgarchive.ui.shared.Words
import io.github.geiserx.tgarchive.ui.shared.displayTitle
import io.github.geiserx.tgarchive.ui.shared.showsDeletedAccountMarker
import java.time.Instant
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

    @Test fun aJoinerJoinsOnlyEmoji() {
        assertEquals(1, Graphemes.count("👨\u200D👩\u200D👧")) // family
        assertEquals(1, Graphemes.count("🏳️\u200D🌈")) // rainbow flag: emoji, variation selector, joiner, emoji
        assertEquals(2, Graphemes.count("a\u200Db")) // a joiner keeps to the letter before it
        assertEquals(2, Graphemes.count("👍\u200Db"))
        // Past the server's cap, a long run of letter-joiner pairs is still a nonblank query.
        val query = "a\u200D".repeat(250) + "b"
        assertEquals("a\u200D".repeat(250), SearchViewModel.normalized(query))
    }

    @Test fun aPrependSignStaysWithTheCharacterAfterIt() {
        assertEquals(1, Graphemes.count("\u0600\u0661")) // Arabic number sign and its digit
        // At the cap, the sign goes with its digit or not at all.
        val query = "a".repeat(499) + "\u0600\u0661"
        assertEquals("a".repeat(499), SearchViewModel.normalized(query))
    }

    @Test fun anIndicConjunctStaysWhole() {
        assertEquals(1, Graphemes.count("\u0915\u094D\u0937")) // क्ष: ka, virama, ssa
        assertEquals(2, Graphemes.count("\u0915\u0937")) // no virama, two letters
        assertEquals(1, Graphemes.count("\u0D15\u0D4D\u0D15")) // Malayalam kka
        val query = "a".repeat(498) + "\u0915\u094D\u0937"
        assertEquals("a".repeat(498), SearchViewModel.normalized(query))
    }

    @Test fun aControlCharacterEndsACluster() {
        assertEquals(2, Graphemes.count("\u0600\t"))
        assertEquals(2, Graphemes.count("\t\u0301"))
        // Format characters such as the left-to-right mark are controls too.
        assertEquals(2, Graphemes.count("\u0600\u200E"))
        // Past the cap, only the mark goes: the old rules dropped the sign with it.
        val query = "a".repeat(499) + "\u0600\u200E"
        assertEquals("a".repeat(499) + "\u0600", SearchViewModel.normalized(query))
    }

    @Test fun aNonJoinerEndsAConjunct() {
        assertEquals(2, Graphemes.count("\u0915\u094D\u200C\u0937")) // half form, then a new letter
        // Past the cap, only the last letter goes: the old rules dropped the whole conjunct.
        val query = "a".repeat(497) + "\u0915\u094D\u200C\u0937"
        assertEquals("a".repeat(497) + "\u0915\u094D\u200C", SearchViewModel.normalized(query))
    }

    @Test fun displayTitleFallsBackLikeTheChatList() {
        val chat = FakeSearchRepository.hit("p", 1).chat
        assertEquals(Words.Verbatim("Chat p"), chat.displayTitle)
        assertEquals(Words.Verbatim("Mirela Pinecrest"),
            chat.copy(title = null, firstName = "Mirela", lastName = "Pinecrest").displayTitle)
        assertEquals(Words.Verbatim("@mirela"), chat.copy(title = " ", username = "mirela").displayTitle)
        assertEquals(Words.Res(R.string.chat_deleted_account), chat.copy(title = null).displayTitle)
        assertFalse(chat.showsDeletedAccountMarker)
        assertTrue(chat.copy(accountDeletedAt = Instant.EPOCH).showsDeletedAccountMarker)
        // With no name left the title already says "Deleted account": no marker beside it.
        assertFalse(chat.copy(title = null, accountDeletedAt = Instant.EPOCH).showsDeletedAccountMarker)
    }
}
