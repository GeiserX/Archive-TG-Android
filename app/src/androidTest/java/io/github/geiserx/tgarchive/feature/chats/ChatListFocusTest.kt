package io.github.geiserx.tgarchive.feature.chats

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.geiserx.tgarchive.MainActivity
import io.github.geiserx.tgarchive.feature.search.SearchTags
import io.github.geiserx.tgarchive.feature.settings.SettingsTags
import io.github.geiserx.tgarchive.ui.navigation.RootTags
import io.github.geiserx.tgarchive.ui.navigation.ShellTags
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The chat list opens with nothing focused, as on iOS: no caret in Search chats
 * and no keyboard until the person taps the field. Runs the whole app on the
 * bundled demo, because the focus came from the window, not from any screen.
 */
@RunWith(AndroidJUnit4::class)
class ChatListFocusTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun theChatListOpensAndComesBackWithoutFocusingSearch() {
        waitFor(hasTestTag(RootTags.CONNECT))
        compose.onNodeWithTag("connect.demo").performScrollTo().performClick()
        waitFor(hasTestTag(ChatListTags.row(HIKERS)))
        compose.waitForIdle()
        assertSearchNotFocused("when the chat list opens")

        compose.onNodeWithTag(ChatListTags.LIST).performScrollToNode(hasTestTag(ChatListTags.row(HIKERS)))
        compose.onNodeWithTag(ChatListTags.row(HIKERS)).performClick()
        waitFor(hasTestTag("thread.list"))
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        waitFor(hasTestTag(ChatListTags.SEARCH))
        compose.waitForIdle()
        assertSearchNotFocused("after Back from a chat")
    }

    @Test
    fun backAfterATurnOpensNoKeyboardOnEitherTab() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(true)
        waitFor(hasTestTag(RootTags.CONNECT))
        compose.onNodeWithTag("connect.demo").performScrollTo().performClick()
        waitFor(hasTestTag(ChatListTags.row(HIKERS)))
        compose.onNodeWithTag(ChatListTags.LIST).performScrollToNode(hasTestTag(ChatListTags.row(HIKERS)))
        compose.onNodeWithTag(ChatListTags.row(HIKERS)).performClick()
        turnAndGoBack(ChatListTags.SEARCH)
        assertSearchNotFocused("after a turn in a chat and Back")

        compose.onNodeWithTag(ShellTags.TAB_SEARCH).performClick()
        waitFor(hasTestTag(SearchTags.FIELD))
        compose.onNodeWithTag(SearchTags.FIELD).performTextInput("deer")
        waitFor(hasTestTag(SearchTags.row(HIKERS, HIT)))
        compose.onNodeWithTag(SearchTags.row(HIKERS, HIT)).performClick()
        turnAndGoBack(SearchTags.FIELD)
        assertSearchNotFocused("after a turn in a hit and Back", SearchTags.FIELD)
    }

    /** A turn makes a new activity, and the open chat covers the list until Back. */
    private fun turnAndGoBack(field: String) {
        waitFor(hasTestTag("thread.list"))
        compose.activityRule.scenario.recreate()
        waitFor(hasTestTag("thread.list"))
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        waitFor(hasTestTag(field))
        compose.waitForIdle()
    }

    /** Leave the demo, so the next test starts on Connect like a fresh install. */
    @After
    fun exitTheDemo() {
        if (compose.onAllNodes(hasTestTag(RootTags.READY)).fetchSemanticsNodes().isEmpty()) return
        compose.onNodeWithTag(ShellTags.TAB_SETTINGS).performClick()
        waitFor(hasTestTag(SettingsTags.LIST))
        compose.onNodeWithTag(SettingsTags.LIST).performScrollToNode(hasTestTag(SettingsTags.EXIT))
        compose.onNodeWithTag(SettingsTags.EXIT).performClick()
        compose.waitForIdle()
        if (compose.onAllNodesWithTag(SettingsTags.CONFIRM).fetchSemanticsNodes().isNotEmpty()) {
            compose.onNodeWithTag(SettingsTags.CONFIRM).performClick()
        }
        waitFor(hasTestTag(RootTags.CONNECT))
    }

    private fun assertSearchNotFocused(moment: String, field: String = ChatListTags.SEARCH) {
        val focused = compose.onNodeWithTag(field).fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.Focused)
        assertFalse("$field took focus $moment", focused == true)
    }

    private fun waitFor(matcher: SemanticsMatcher) {
        compose.waitUntil(TIMEOUT) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
    }

    private companion object {
        /** "Weekend Hikers" in the bundled demo archive. */
        const val HIKERS = "C9uWzfb7MCkzaP28_9kOKA"

        /** "Saw two deer near the bridge this morning." */
        const val HIT = 1238L
        const val TIMEOUT = 15_000L
    }
}
