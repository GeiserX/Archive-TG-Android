package io.github.geiserx.tgarchive.smoke

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.geiserx.tgarchive.MainActivity
import io.github.geiserx.tgarchive.R
import io.github.geiserx.tgarchive.feature.chats.ChatListTags
import io.github.geiserx.tgarchive.feature.media.MediaViewerTags
import io.github.geiserx.tgarchive.feature.search.SearchTags
import io.github.geiserx.tgarchive.feature.settings.SettingsTags
import io.github.geiserx.tgarchive.ui.navigation.RootTags
import io.github.geiserx.tgarchive.ui.navigation.ShellTags
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The whole app, end to end, on the bundled demo archive (no network): try the
 * demo, open a chat, view a photo, play a voice note, search a word and open
 * the hit at its message, then leave the demo from Settings. Every screen here
 * is the real one, wired by AppScreens.
 */
@RunWith(AndroidJUnit4::class)
class DemoSmokeTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private val strings = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun theDemoWalksFromChatsThroughMediaAndSearchToExit() {
        waitFor(hasTestTag(RootTags.CONNECT))
        // Connect scrolls; on a small screen the demo button starts below the fold.
        compose.onNodeWithTag("connect.demo").performScrollTo().performClick()
        waitFor(hasTestTag(RootTags.READY))
        compose.onNodeWithTag(ShellTags.DEMO_BANNER).assertIsDisplayed()

        // Chat list -> a chat with photos. Its newest photo is message 1274.
        waitFor(hasTestTag(ChatListTags.row(HIKERS)))
        compose.onNodeWithTag(ChatListTags.LIST).performScrollToNode(hasTestTag(ChatListTags.row(HIKERS)))
        compose.onNodeWithTag(ChatListTags.row(HIKERS)).performClick()
        waitFor(hasTestTag(message(PHOTO)))

        // The photo opens the full-screen viewer; Back closes it and the thread is still there.
        val photo = strings.getString(R.string.preview_kind_photo)
        compose.onNode(hasContentDescription(photo) and hasClickAction() and hasAnyAncestor(hasTestTag(message(PHOTO))))
            .performClick()
        waitFor(hasTestTag(MediaViewerTags.VIEWER))
        compose.onNodeWithTag(MediaViewerTags.DONE).performClick()
        waitGone(hasTestTag(MediaViewerTags.VIEWER))
        compose.onNodeWithTag(message(PHOTO)).assertIsDisplayed()

        // A voice note plays in place: its button turns into Pause.
        compose.onNodeWithTag("thread.list").performScrollToKey(VOICE)
        waitFor(hasTestTag(message(VOICE)))
        val play = strings.getString(R.string.chat_play)
        val pause = strings.getString(R.string.chat_pause)
        compose.onNode(
            hasContentDescription(play, substring = true) and hasClickAction() and
                hasAnyAncestor(hasTestTag(message(VOICE))),
        ).performClick()
        waitFor(hasContentDescription(pause, substring = true) and hasAnyAncestor(hasTestTag(message(VOICE))))

        // A thread covers the tabs on a phone; Back brings them back.
        if (phone) compose.onNodeWithTag(ShellTags.TAB_SEARCH).assertDoesNotExist()
        leaveThread()

        // Search a word that only one message has, and open the hit at that message.
        compose.onNodeWithTag(ShellTags.TAB_SEARCH).performClick()
        waitFor(hasTestTag(SearchTags.FIELD))
        compose.onNodeWithTag(SearchTags.FIELD).performTextInput("deer")
        waitFor(hasTestTag(SearchTags.row(HIKERS, HIT)))
        compose.onNodeWithTag(SearchTags.row(HIKERS, HIT)).performClick()
        waitFor(hasTestTag(message(HIT)))
        compose.onNodeWithTag(message(HIT)).assertIsDisplayed()

        // Settings -> leave the demo, back to Connect.
        leaveThread()
        compose.onNodeWithTag(ShellTags.TAB_SETTINGS).performClick()
        waitFor(hasTestTag(SettingsTags.LIST))
        compose.onNodeWithTag(SettingsTags.LIST).performScrollToNode(hasTestTag(SettingsTags.EXIT))
        compose.onNodeWithTag(SettingsTags.EXIT).performClick()
        compose.waitForIdle()
        if (compose.onAllNodesWithTag(SettingsTags.CONFIRM).fetchSemanticsNodes().isNotEmpty()) {
            compose.onNodeWithTag(SettingsTags.CONFIRM).performClick()
        }
        waitFor(hasTestTag(RootTags.CONNECT))
        compose.onNodeWithTag(RootTags.READY).assertDoesNotExist()
    }

    private val phone get() = compose.activity.resources.configuration.screenWidthDp < 600

    private fun leaveThread() {
        if (!phone) return
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    private fun waitFor(matcher: SemanticsMatcher) {
        compose.waitUntil(TIMEOUT) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun waitGone(matcher: SemanticsMatcher) {
        compose.waitUntil(TIMEOUT) { compose.onAllNodes(matcher).fetchSemanticsNodes().isEmpty() }
    }

    private fun message(id: Long) = "message.$id"

    private companion object {
        /** "Weekend Hikers" in the bundled demo archive. */
        const val HIKERS = "C9uWzfb7MCkzaP28_9kOKA"
        const val PHOTO = 1274L
        const val VOICE = 1265L

        /** "Saw two deer near the bridge this morning." */
        const val HIT = 1238L
        const val TIMEOUT = 15_000L
    }
}
