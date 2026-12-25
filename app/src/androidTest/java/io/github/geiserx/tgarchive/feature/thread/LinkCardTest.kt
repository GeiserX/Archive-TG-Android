package io.github.geiserx.tgarchive.feature.thread

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import io.github.geiserx.tgarchive.R
import io.github.geiserx.tgarchive.api.MediaSource
import io.github.geiserx.tgarchive.api.model.*
import io.github.geiserx.tgarchive.feature.thread.cells.CellContext
import io.github.geiserx.tgarchive.ui.theme.TGArchiveTheme
import java.time.Instant
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** The card of the page a message links to. */
class LinkCardTest {
    @get:Rule val compose = createComposeRule()
    private val label = InstrumentationRegistry.getInstrumentation().targetContext.getString(R.string.chat_link_preview)
    private val opened = mutableListOf<String>()
    private val page = Webpage("https://example.org/hours", "Harbor", "Longer hours", "Open until 6pm.")

    private fun show(
        page: Webpage, newest: Webpage? = null, media: MessageMedia? = null, reactions: List<Reaction>? = null,
        direction: LayoutDirection = LayoutDirection.Ltr, fontScale: Float = 1f, browser: Boolean = true,
    ) {
        val message = Message(
            1, Instant.EPOCH, text = "News", rawData = RawData(webpage = page), media = media, reactions = reactions,
            snapshots = newest?.let { Snapshots(preview = Snapshot(it)) },
        )
        val cells = CellContext("ref", false, { MediaSource.Missing }, FakePlayback(), {})
        val links = object : UriHandler {
            override fun openUri(uri: String) {
                require(browser)
                opened += uri
            }
        }
        compose.setContent {
            TGArchiveTheme(dynamicColor = false) {
                CompositionLocalProvider(
                    LocalUriHandler provides links, LocalLayoutDirection provides direction,
                    LocalDensity provides Density(LocalDensity.current.density, fontScale),
                ) {
                    Box(Modifier.width(320.dp)) {
                        MessageRow(listOf(message).threadRows(ZoneOffset.UTC, false).rows.single(), cells, null, false, null) {}
                    }
                }
            }
        }
    }

    private val card get() = compose.onNodeWithTag(LINK_CARD)
    private fun bounds(node: SemanticsNodeInteraction): Rect = node.fetchSemanticsNode().boundsInRoot
    private fun spoken() = card.fetchSemanticsNode().config[SemanticsProperties.ContentDescription].single()
    private fun time() = bounds(compose.onAllNodes(hasText(":", substring = true), useUnmergedTree = true).onLast())

    @Test fun theNewestPreviewIsSpokenAsOneAndATapOpensIt() {
        show(page, newest = page.copy(url = "https://example.org/new", description = "Open until 7pm."))
        card.assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        assertEquals("$label. Harbor. Longer hours. Open until 7pm.", spoken())
        assertEquals("its texts are no elements of their own", 0, card.onChildren().fetchSemanticsNodes().size)
        compose.onNodeWithText("Longer hours").assertDoesNotExist()
        assertTrue("under the text", bounds(card).top >= bounds(compose.onNodeWithText("News")).bottom)
        assertTrue("over the time", bounds(card).bottom <= time().top)
        assertEquals("nothing before a tap", emptyList<String>(), opened)
        card.performClick()
        assertEquals(listOf("https://example.org/new"), opened)
    }

    @Test fun aRefusedAddressDoesNothing() {
        show(page.copy(url = "intent://example.org#Intent;end"))
        card.assertIsDisplayed().assertHasNoClickAction().performTouchInput { click() }
        assertEquals(emptyList<String>(), opened)
    }

    @Test fun withoutABrowserATapDoesNothing() {
        show(page, browser = false)
        card.performClick().assertIsDisplayed()
    }

    @Test fun anEmptyPreviewHasNoCard() {
        show(page, newest = Webpage(url = "https://example.org", siteName = "Harbor"))
        card.assertDoesNotExist()
        compose.onNodeWithText("News").assertIsDisplayed()
    }

    @Test fun aFileKeepsItsCell() {
        show(page, media = MessageMedia(id = "a", type = "document", downloaded = true, fileName = "plan.pdf"))
        card.assertDoesNotExist()
        compose.onNodeWithText("plan.pdf", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test fun reactionsAndOneTimeStandUnderTheCard() {
        show(page, reactions = listOf(Reaction("👍", 6)))
        assertTrue(bounds(compose.onNodeWithText("👍", useUnmergedTree = true)).top >= bounds(card).bottom)
        compose.onAllNodes(hasText(":", substring = true), useUnmergedTree = true).assertCountEquals(1)
    }

    /** How many lines the card gives [text]. */
    private fun lines(text: String): Int {
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(text, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { val _ = it(layouts) }
        return layouts.single().lineCount
    }

    private val site = "site ".repeat(60).trim()
    private val title = "title ".repeat(60).trim()
    private val description = "description ".repeat(60).trim()

    @Test fun longTextsAreCutBelowOneAndAHalfTimesTheSize() {
        show(Webpage("https://example.org", site, title, description), fontScale = 1.4f)
        assertEquals(listOf(1, 2, 4), listOf(site, title, description).map(::lines))
        assertTrue(bounds(card).right <= bounds(compose.onNodeWithTag("message.1")).right)
    }

    @Test fun largeTitleAndDescriptionAreWhole() {
        show(Webpage("https://example.org", site, title, description), fontScale = 1.5f)
        assertEquals(1, lines(site))
        assertTrue("${lines(title)}", lines(title) > 10)
        assertTrue("${lines(description)}", lines(description) > 20)
        // The card holds every line, and the time stays under it.
        val line = with(compose.density) { 20.dp.toPx() } * 1.5f
        assertTrue(bounds(card).height >= line * (lines(title) + lines(description)))
        assertTrue(bounds(card).bottom <= time().top)
        assertTrue(bounds(card).right <= bounds(compose.onNodeWithTag("message.1")).right)
    }

    @Test fun theBarIsAtTheStartInARightToLeftLayout() {
        show(page.copy(siteName = null, title = "שעות", description = null, url = null), direction = LayoutDirection.Rtl)
        val image = card.captureToImage().toPixelMap()
        val y = image.height / 2
        fun dp(value: Float) = (value * compose.density.density).toInt()
        // Between the bar and the words.
        val fill = image[image.width - dp(7f), y]
        assertTrue("bar at the right", image[image.width - dp(1.5f), y] != fill)
        assertEquals("none at the left", fill, image[dp(1.5f), y])
        assertTrue("words beside it", (image.width - dp(16f) until image.width - dp(11f)).any { x ->
            (0 until image.height).any { image[x, it] != fill }
        })
    }
}
