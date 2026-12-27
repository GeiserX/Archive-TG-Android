package io.github.geiserx.tgarchive.feature.archives

import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.WindowSize
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
            TGArchiveTheme(dynamicColor = false) { Surface { androidx.compose.foundation.layout.Column { ArchiveRows(rememberArchiveActions(saved, "1")) } } }
        }
        compose.onNodeWithTag(ArchivesTags.row("1")).assertIsSelected()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text(R.string.archives_open)))
    }

    @Test fun r5ARowSaysSignInAgainAsSoonAsItsDatePasses() {
        saved.archives.value = listOf(SavedArchive("1", "https://archive.example", "reader", expiresAt = System.currentTimeMillis() + 10_000))
        show(DpSize(411.dp, 891.dp))
        val again = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text(R.string.archives_sign_in_again))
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
            CompositionLocalProvider(LocalLifecycleOwner provides owner) { seen = timeOf(rows) { clock } }
        }
        compose.runOnIdle { assertEquals(1_000L, seen) }
        compose.runOnUiThread {
            owner.lifecycle.currentState = Lifecycle.State.CREATED
            clock = 1_000_001
            owner.lifecycle.currentState = Lifecycle.State.RESUMED
        }
        compose.waitUntil(5_000) { seen == 1_000_001L }
    }
}
