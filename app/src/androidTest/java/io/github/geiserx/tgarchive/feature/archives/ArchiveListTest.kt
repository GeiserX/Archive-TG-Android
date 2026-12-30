package io.github.geiserx.tgarchive.feature.archives

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.WindowSize
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.geiserx.tgarchive.R
import io.github.geiserx.tgarchive.session.Role
import io.github.geiserx.tgarchive.session.SavedArchive
import io.github.geiserx.tgarchive.session.SavedArchives
import io.github.geiserx.tgarchive.ui.theme.TGArchiveTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The list that shows when no archive is open, at the sizes and text sizes that hurt. */
@RunWith(AndroidJUnit4::class)
class ArchiveListTest {
    @get:Rule val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private fun text(id: Int, vararg args: Any) = context.getString(id, *args)

    private class Saved(vararg rows: SavedArchive) : SavedArchives {
        val calls = mutableListOf<String>()
        override val archives = MutableStateFlow(rows.toList())
        override suspend fun open(id: String) { calls += "open $id" }
        override suspend fun add() { calls += "add" }
        override suspend fun signOut(id: String) { calls += "out $id" }
        override suspend fun signOutAll() { calls += "all" }
    }

    private val saved = Saved(
        SavedArchive("1", "https://archive.example", "reader", Role.MASTER),
        SavedArchive("2", "https://a-very-long-name-of-a-server.somewhere.example:8443/archive", "token:Photos of the summer", Role.TOKEN),
        SavedArchive("3", "https://open.example", null, Role.ANONYMOUS),
        SavedArchive("4", "https://old.example", "reader", Role.VIEWER, over = true),
        SavedArchive("5", ""),
    )

    private fun show(window: DpSize, fontScale: Float = 1f) = compose.setContent {
        DeviceConfigurationOverride(DeviceConfigurationOverride.WindowSize(window)) {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                TGArchiveTheme(darkTheme = true, dynamicColor = false) { Surface { ChooseScreen(saved, onDemo = { saved.calls += "demo" }) } }
            }
        }
    }

    private fun everythingCanBeReached() {
        for (id in listOf("1", "2", "3", "4", "5")) {
            compose.onNodeWithTag(ArchivesTags.row(id)).performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(48.dp)
            compose.onNodeWithTag(ArchivesTags.more(id)).performScrollTo().assertIsDisplayed()
                .assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
        }
        compose.onNodeWithTag(ArchivesTags.row("2")).performScrollTo().performClick()
        compose.onNodeWithTag(ArchivesTags.ADD).performScrollTo().assertHeightIsAtLeast(48.dp).performClick()
        compose.onNodeWithTag("choose.demo").performScrollTo().assertHeightIsAtLeast(48.dp).performClick()
        compose.onNodeWithTag(ArchivesTags.ALL).performScrollTo().assertHeightIsAtLeast(48.dp).performClick()
        compose.onNodeWithText(text(R.string.archives_sign_out_all_message)).assertIsDisplayed().assert(hasScrollAction())
        compose.onNodeWithTag(ArchivesTags.CONFIRM).performClick()
        compose.runOnIdle { assertEquals(listOf("open 2", "add", "demo", "all"), saved.calls) }
    }

    @Test fun aSmallPhoneWithTheLargestTextReachesEverything() { show(DpSize(320.dp, 568.dp), 2f); everythingCanBeReached() }
    @Test fun aPhoneOnItsSideReachesEverything() { show(DpSize(740.dp, 360.dp)); everythingCanBeReached() }
    @Test fun aTabletReachesEverything() { show(DpSize(1280.dp, 800.dp)); everythingCanBeReached() }
    @Test fun aTabletUprightReachesEverything() { show(DpSize(800.dp, 1280.dp)); everythingCanBeReached() }

    @Test fun eachRowOffersTheWayOutThatFitsIt() {
        show(DpSize(411.dp, 891.dp))
        val expected = mapOf(
            "1" to R.string.settings_sign_out, "2" to R.string.settings_sign_out, "3" to R.string.settings_disconnect,
            "4" to R.string.archives_remove, "5" to R.string.archives_remove,
        )
        for ((id, label) in expected) {
            compose.onNodeWithTag(ArchivesTags.more(id)).performScrollTo().performClick()
            compose.onNodeWithText(text(label)).assertIsDisplayed().performClick()
            compose.onNodeWithTag(ArchivesTags.CONFIRM).assertIsDisplayed()
            compose.onNodeWithText(text(R.string.common_cancel)).performClick()
        }
        compose.runOnIdle { assertEquals("Cancel ends nothing", emptyList<String>(), saved.calls) }
        compose.onNodeWithTag(ArchivesTags.row("4")).performScrollTo()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text(R.string.archives_sign_in_again)))
        compose.onNodeWithTag(ArchivesTags.more("1"))
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Role))
        compose.onNode(hasContentDescription(text(R.string.archives_more, "archive.example, reader · ${text(R.string.settings_role_master)}")))
            .assertExists()
    }

    @Test fun theOpenOneIsMarkedForTheEyeAndTheScreenReader() {
        compose.setContent {
            TGArchiveTheme(dynamicColor = false) { Surface { Column { ArchiveRows(rememberArchiveActions(saved, "1")) } } }
        }
        compose.onNodeWithTag(ArchivesTags.row("1")).assertIsSelected()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text(R.string.archives_open)))
    }

    @Test fun r5ARowSaysSignInAgainAsSoonAsItsDatePasses() {
        saved.archives.value = listOf(SavedArchive("1", "https://archive.example", "reader", expiresAt = System.currentTimeMillis() + 10_000))
        show(DpSize(411.dp, 891.dp))
        val row = compose.onNodeWithTag(ArchivesTags.row("1")).assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription))
        compose.waitUntil(20_000) { again.matches(row.fetchSemanticsNode()) }
        compose.onNodeWithTag(ArchivesTags.more("1")).performClick()
        compose.onNodeWithText(text(R.string.archives_remove)).assertIsDisplayed()
    }

    @Test fun r5TheTimeIsReadAgainWhenTheAppComesBack() {
        val owner = object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry(this)
        }
        val rows = listOf(SavedArchive("1", "https://archive.example", "reader", expiresAt = 1_000_000))
        var clock = 1_000L
        var seen = 0L
        compose.runOnUiThread { owner.lifecycle.currentState = Lifecycle.State.RESUMED }
        compose.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) { seen = timeOf(rows) { clock }.longValue }
        }
        compose.runOnIdle { assertEquals(1_000L, seen) }
        compose.runOnUiThread {
            owner.lifecycle.currentState = Lifecycle.State.CREATED
            clock = 1_000_001
            owner.lifecycle.currentState = Lifecycle.State.RESUMED
        }
        compose.waitUntil(5_000) { seen == 1_000_001L }
    }

    /** The button in the bar of Chats, as it stands in a window of 360 dp, and the texts on it. */
    private fun switcher(fontScale: Float, clock: () -> Long = System::currentTimeMillis) = compose.setContent {
        DeviceConfigurationOverride(DeviceConfigurationOverride.WindowSize(DpSize(360.dp, 640.dp))) {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                TGArchiveTheme(dynamicColor = false) {
                    @OptIn(ExperimentalMaterial3Api::class)
                    TopAppBar(title = { Text(text(R.string.chats_title)) }, actions = {
                        ArchiveSwitcher(saved, "2", clock)
                        Box(Modifier.size(48.dp))
                    })
                }
            }
        }
    }

    private fun whole(text: String) {
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(text, useUnmergedTree = true).assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { val _ = it(layouts) }
        // Not hasVisualOverflow: with a limit on the width it is also true for a text that fits.
        assertFalse("$text is cut off", layouts.single().isLineEllipsized(0))
    }

    private fun twoOf(first: String, second: String) {
        saved.archives.value = listOf(SavedArchive("1", first, "family"), SavedArchive("2", second, "family"))
    }

    @Test fun r17TheButtonShowsThePathThatTellsItApart() {
        twoOf("http://10.0.2.2:8920/amber", "http://10.0.2.2:8920/blue")
        switcher(1f)
        whole("family")
        whole(", /blue")
    }

    @Test fun r17TheButtonShowsThePathWithTheLargestText() {
        twoOf("http://10.0.2.2:8920/amber", "http://10.0.2.2:8920/blue")
        switcher(2f)
        whole(", /blue")
    }

    @Test fun r17TheButtonShowsThePortWithTheLargestText() {
        twoOf("http://10.0.2.2:8920", "http://10.0.2.2:8921")
        switcher(2f)
        whole(", :8921")
    }

    private val again = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text(R.string.archives_sign_in_again))

    /** Two rows, of which the first is over at 1,000,000. The clock then jumps, as when a person sets it. */
    private fun datedRows() {
        saved.archives.value = listOf(
            SavedArchive("1", "https://one.example", "reader", expiresAt = 1_000_000), SavedArchive("2", "https://two.example", "reader"),
        )
    }

    @Test fun r5TheSwitcherReadsTheTimeEachTimeItOpens() {
        datedRows()
        var clock = 1_000L
        switcher(1f) { clock }
        compose.onNodeWithTag(ArchivesTags.SWITCHER).performClick()
        compose.onNodeWithTag(ArchivesTags.choice("1")).assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription))
        compose.onNodeWithTag(ArchivesTags.choice("1")).performClick()
        compose.runOnIdle { clock = 1_000_001 }
        compose.onNodeWithTag(ArchivesTags.SWITCHER).performClick()
        compose.onNodeWithTag(ArchivesTags.choice("1")).assert(again)
    }

    @Test fun r5TheMenuOfARowReadsTheTimeEachTimeItOpens() {
        datedRows()
        var clock = 1_000L
        compose.setContent {
            TGArchiveTheme(dynamicColor = false) { Surface { Column { ArchiveRows(rememberArchiveActions(saved, "2") { clock }) } } }
        }
        compose.onNodeWithTag(ArchivesTags.row("1")).assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription))
        compose.runOnIdle { clock = 1_000_001 }
        compose.onNodeWithTag(ArchivesTags.more("1")).performClick()
        compose.onNodeWithText(text(R.string.archives_remove)).assertIsDisplayed()
        compose.onNodeWithTag(ArchivesTags.row("1")).assert(again)
    }

    @Test fun theMenuOfARowNamesItsArchive() {
        saved.archives.value = listOf(
            SavedArchive("1", "https://archive.example", "alma"), SavedArchive("2", "https://archive.example", "bruno"),
        )
        show(DpSize(320.dp, 568.dp), 2f)
        for ((id, user) in listOf("1" to "alma", "2" to "bruno")) {
            compose.onNodeWithTag(ArchivesTags.more(id)).performScrollTo().performClick()
            compose.onNodeWithTag(ArchivesTags.end(id)).assertIsDisplayed().assertTextContains(text(R.string.settings_sign_out))
                .assertTextContains("archive.example, $user · ${text(R.string.settings_role_viewer)}").performClick()
            compose.onNodeWithText(text(R.string.common_cancel)).performClick()
        }
    }

    private fun asks(id: String, vararg says: Int) {
        compose.onNodeWithTag(ArchivesTags.more(id)).performScrollTo().performClick()
        compose.onNodeWithTag(ArchivesTags.end(id)).performClick()
        val all = listOf(
            R.string.archives_sign_out_message, R.string.archives_remove_message, R.string.archives_remove_unreadable_message,
            R.string.settings_sign_out_confirm_message,
            R.string.archives_account_may_stay, R.string.archives_address_may_stay,
        )
        for (message in all) {
            val shown = compose.onNode(hasText(text(message), substring = true))
            if (message in says) shown.assertExists() else shown.assertDoesNotExist()
        }
        compose.onNodeWithText(text(R.string.common_cancel)).performClick()
    }

    @Test fun theQuestionSaysWhatStaysOfAnArchiveThatIsNotOpen() {
        show(DpSize(411.dp, 891.dp))
        asks("1", R.string.archives_sign_out_message, R.string.archives_account_may_stay)
        asks("2", R.string.archives_sign_out_message, R.string.archives_address_may_stay)
        asks("3", R.string.archives_remove_message, R.string.archives_address_may_stay)
        asks("4", R.string.archives_remove_message, R.string.archives_account_may_stay)
        asks("5", R.string.archives_remove_unreadable_message, R.string.archives_account_may_stay)
    }

    @Test fun theQuestionAboutTheOpenOneSaysItOnce() {
        saved.archives.value = saved.archives.value.take(2)
        compose.setContent {
            TGArchiveTheme(dynamicColor = false) {
                Surface {
                    val actions = rememberArchiveActions(saved, "1")
                    Column(Modifier.verticalScroll(rememberScrollState())) { ArchiveRows(actions) }
                    ArchiveQuestion(actions)
                }
            }
        }
        asks("1", R.string.settings_sign_out_confirm_message)
    }
}
