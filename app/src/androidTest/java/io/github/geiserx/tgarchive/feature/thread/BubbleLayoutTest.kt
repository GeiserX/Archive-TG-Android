package io.github.geiserx.tgarchive.feature.thread

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.geiserx.tgarchive.ui.theme.TGArchiveTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Where the time stands under a message's words. */
class BubbleLayoutTest {
    @get:Rule val compose = createComposeRule()

    private fun show(words: String, direction: LayoutDirection = LayoutDirection.Ltr, footer: String = "10:00") {
        compose.setContent {
            TGArchiveTheme(dynamicColor = false) {
                CompositionLocalProvider(LocalLayoutDirection provides direction) {
                    Box(Modifier.width(300.dp)) {
                        TextWithFooter({ Text(footer, Modifier.testTag("time")) }, Modifier.testTag("bubble")) { line ->
                            EntityText(words, null) { line.result = it }
                        }
                    }
                }
            }
        }
    }

    private fun bounds(tag: String): Rect = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    private fun words(text: String): Rect = compose.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    @Test fun shortWordsShareTheLineWithTheTime() {
        show("Hello")
        assertTrue(bounds("time").left > words("Hello").right)
        assertTrue(bounds("time").top < words("Hello").bottom)
        assertEquals("no empty band", words("Hello").height, bounds("bubble").height, 2f)
    }

    @Test fun aFullLastLinePutsTheTimeUnderIt() {
        val full = "wwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwww".take(24)
        show(full)
        val time = bounds("time")
        assertTrue(time.top >= words(full).bottom - 1 || time.left > words(full).right)
        assertEquals(bounds("bubble").right, time.right, 1f)
    }

    @Test fun aFooterTallerThanTheLastLineStandsUnderIt() {
        show("A longer first line of words\nok", footer = "10\n00")
        assertTrue(bounds("time").top >= words("A longer first line of words\nok").bottom - 1)
    }

    @Test fun wordsOfTheOtherDirectionNeverMeetTheTime() {
        val hebrew = "שלום"
        show(hebrew)
        assertTrue("words ${words(hebrew)}, time ${bounds("time")}", !bounds("time").overlaps(words(hebrew)))
    }

    @Test fun rightToLeftPutsTheTimeAtTheLeft() {
        val hebrew = "שלום"
        show(hebrew, LayoutDirection.Rtl)
        assertTrue(bounds("time").right < words(hebrew).left)
        assertTrue(bounds("time").top < words(hebrew).bottom)
    }
}
