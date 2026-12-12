package io.github.geiserx.tgarchive.feature.media

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.geiserx.tgarchive.R
import io.github.geiserx.tgarchive.api.ArchiveRepository
import io.github.geiserx.tgarchive.api.MediaSource
import io.github.geiserx.tgarchive.api.model.MessageMedia
import io.github.geiserx.tgarchive.media.MediaTarget
import io.github.geiserx.tgarchive.session.Role
import io.github.geiserx.tgarchive.session.Session
import io.github.geiserx.tgarchive.ui.navigation.Route
import io.github.geiserx.tgarchive.ui.theme.TGArchiveTheme
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The viewer's chrome, gating, paging and dismissal. Every source resolves to
 * Missing, so no test touches the network or decodes an image: the photo pages
 * show their status, which is enough to see which page is on screen.
 */
@RunWith(AndroidJUnit4::class)
class MediaViewerTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private fun session(noDownload: Boolean = false) = Session(
        generation = 1,
        repository = Proxy.newProxyInstance(
            ArchiveRepository::class.java.classLoader,
            arrayOf(ArchiveRepository::class.java),
        ) { _, method, _ ->
            if (method.name == "source") MediaSource.Missing else error("the viewer must not call ${method.name}")
        } as ArchiveRepository,
        host = "archive.example",
        username = "reader",
        role = Role.VIEWER,
        noDownload = noDownload,
        isDemo = false,
    )

    private fun photo(id: Long, downloaded: Boolean = true, noDownload: Boolean? = null) =
        MediaTarget("chat", id, MessageMedia(id = "${id}_photo", type = "photo", downloaded = downloaded, noDownload = noDownload))

    private fun string(id: Int) = compose.activity.getString(id)

    @Composable
    private fun Viewer(
        session: Session,
        items: List<MediaTarget>,
        selected: MediaTarget = items.first(),
        onSelect: (MediaTarget) -> Unit = {},
        onShare: ((MediaTarget) -> Unit)? = {},
        onDismiss: () -> Unit = {},
    ) {
        TGArchiveTheme(dynamicColor = false) {
            MediaViewer(session, items, selected, onSelect, onShare, onDismiss)
        }
    }

    private fun pressBack() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    @Test fun doneAndBackClose() {
        var dismissed = 0
        compose.setContent { Viewer(session(), listOf(photo(1)), onDismiss = { dismissed++ }) }
        compose.onNodeWithTag(MediaViewerTags.DONE).assertIsDisplayed().performClick()
        assertEquals(1, dismissed)
        pressBack()
        assertEquals(2, dismissed)
    }

    @Test fun shareGoesToTheItemOnScreen() {
        var shared: MediaTarget? = null
        val item = photo(1)
        compose.setContent { Viewer(session(), listOf(item), onShare = { shared = it }) }
        compose.onNodeWithTag(MediaViewerTags.SHARE).assertIsDisplayed().performClick()
        assertEquals(item, shared)
    }

    @Test fun noShareWhenThisLoginCannotDownload() {
        compose.setContent { Viewer(session(noDownload = true), listOf(photo(1))) }
        compose.onNodeWithTag(MediaViewerTags.SHARE).assertDoesNotExist()
        compose.onNodeWithTag(MediaViewerTags.STATUS, useUnmergedTree = true).assertTextEquals(string(R.string.media_downloads_off))
    }

    @Test fun noShareForARowThatForbidsDownloadOrWasNeverArchived() {
        compose.setContent { Viewer(session(), listOf(photo(1, noDownload = true))) }
        compose.onNodeWithTag(MediaViewerTags.SHARE).assertDoesNotExist()
        compose.onNodeWithTag(MediaViewerTags.STATUS, useUnmergedTree = true).assertTextEquals(string(R.string.media_downloads_off))
    }

    @Test fun noShareWithoutAShareAction() {
        compose.setContent { Viewer(session(), listOf(photo(1)), onShare = null) }
        compose.onNodeWithTag(MediaViewerTags.SHARE).assertDoesNotExist()
        compose.onNodeWithTag(MediaViewerTags.DONE).assertIsDisplayed()
    }

    @Test fun aTapHidesAndShowsTheBars() {
        compose.setContent { Viewer(session(), listOf(photo(1, downloaded = false))) }
        compose.onNodeWithTag(MediaViewerTags.STATUS, useUnmergedTree = true).assertTextEquals(string(R.string.media_missing))
        compose.onNodeWithTag(MediaViewerTags.STATUS, useUnmergedTree = true).performClick()
        compose.onNodeWithTag(MediaViewerTags.DONE).assertDoesNotExist()
        compose.onNodeWithTag(MediaViewerTags.STATUS, useUnmergedTree = true).performClick()
        compose.onNodeWithTag(MediaViewerTags.DONE).assertIsDisplayed()
    }

    @Test fun aSwipeMovesToTheNextItem() {
        val selections = mutableListOf<Long>()
        val items = listOf(photo(1), photo(2), photo(3))
        compose.setContent { Viewer(session(), items, onSelect = { selections += it.messageId }) }
        compose.onNodeWithTag(MediaViewerTags.PAGER).performTouchInput { swipeLeft() }
        compose.waitForIdle()
        assertEquals(2L, selections.last())
    }

    @Test fun theScreenKeepsTheSwipedItemThroughRecreation() {
        val targets = ViewerTargets()
        val items = listOf(photo(1), photo(2))
        targets.open(items[0], items)
        val route = Route.Viewer("chat", 1, "1_photo")
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            TGArchiveTheme(dynamicColor = false) {
                MediaViewerScreen(session(), route, targets, playback = null, onShare = null, onBack = {})
            }
        }
        compose.onNodeWithTag(MediaViewerTags.PAGER).performTouchInput { swipeLeft() }
        compose.waitForIdle()
        assertEquals(2L, targets.items("chat", 1, "1_photo")!!.selected.messageId)
        restoration.emulateSavedInstanceStateRestore()
        compose.waitForIdle()
        assertEquals(2L, targets.items("chat", 1, "1_photo")!!.selected.messageId)
        compose.onNodeWithTag(MediaViewerTags.DONE).assertIsDisplayed()
    }

    @Test fun anUnknownRouteCloses() {
        var closed = 0
        compose.setContent {
            TGArchiveTheme(dynamicColor = false) {
                MediaViewerScreen(session(), Route.Viewer("chat", 4, "4_photo"), ViewerTargets(), null, null) { closed++ }
            }
        }
        compose.waitForIdle()
        assertEquals(1, closed)
        compose.onNodeWithTag(MediaViewerTags.VIEWER).assertDoesNotExist()
    }

    @Test fun doneForgetsTheItems() {
        val targets = ViewerTargets()
        targets.open(photo(1))
        var closed = 0
        compose.setContent {
            TGArchiveTheme(dynamicColor = false) {
                MediaViewerScreen(session(), Route.Viewer("chat", 1, "1_photo"), targets, null, null) { closed++ }
            }
        }
        compose.onNodeWithTag(MediaViewerTags.DONE).performClick()
        assertEquals(1, closed)
        assertNull(targets.items("chat", 1, "1_photo"))
    }
}
