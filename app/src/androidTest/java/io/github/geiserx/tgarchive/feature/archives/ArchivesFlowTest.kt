package io.github.geiserx.tgarchive.feature.archives

import android.app.Activity
import android.content.Intent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.core.net.toUri
import androidx.media3.datasource.DataSpec
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import io.github.geiserx.tgarchive.AppContainer
import io.github.geiserx.tgarchive.MainActivity
import io.github.geiserx.tgarchive.R
import io.github.geiserx.tgarchive.TGArchiveApp
import io.github.geiserx.tgarchive.demo.DemoArchiveRepository
import io.github.geiserx.tgarchive.feature.chats.ChatListTags
import io.github.geiserx.tgarchive.feature.settings.SettingsTags
import io.github.geiserx.tgarchive.media.MediaDataSources
import io.github.geiserx.tgarchive.media.MediaPolicy
import io.github.geiserx.tgarchive.session.FakeArchive
import io.github.geiserx.tgarchive.session.MemoryVault
import io.github.geiserx.tgarchive.session.Phase
import io.github.geiserx.tgarchive.session.SessionStore
import io.github.geiserx.tgarchive.session.signIn
import io.github.geiserx.tgarchive.session.signInWithToken
import io.github.geiserx.tgarchive.ui.navigation.RootTags
import io.github.geiserx.tgarchive.ui.navigation.ShellTags
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import okhttp3.Headers.Companion.headersOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The whole app with several archives, against servers on this device. Rule numbers are those of the shared design. */
@RunWith(AndroidJUnit4::class)
class ArchivesFlowTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val app = ApplicationProvider.getApplicationContext<TGArchiveApp>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val vault = MemoryVault()
    private val one = FakeArchive().apply { chat = "Chat of one" }
    private val two = FakeArchive().apply { chat = "Chat of two" }
    private lateinit var store: SessionStore
    private lateinit var original: AppContainer

    @Before fun swapContainer() {
        original = app.container
        useStore(vault)
    }

    private fun useStore(vault: MemoryVault) {
        store = SessionStore(vault, scope, DemoArchiveRepository.factory(app), { _, _ -> }, null)
        app.container = AppContainer(app, storeOverride = store)
    }

    @After fun restore() {
        finishAll()
        app.container = original
        scope.cancel()
        one.close()
        two.close()
    }

    private fun finishAll() {
        instrumentation.runOnMainSync {
            for (stage in Stage.entries) {
                ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(stage).toList().forEach(Activity::finish)
            }
        }
        instrumentation.waitForIdleSync()
    }

    private fun start(): Activity = instrumentation.startActivitySync(
        Intent(Intent.ACTION_MAIN).setClass(app, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
    )

    private fun resumed(): Activity {
        var activity: Activity? = null
        instrumentation.runOnMainSync {
            activity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).single()
        }
        return checkNotNull(activity)
    }

    private fun rotate() {
        val activity = resumed()
        instrumentation.runOnMainSync { activity.recreate() }
        instrumentation.waitForIdleSync()
        assertTrue(activity.isDestroyed)
    }

    private fun text(id: Int, vararg args: Any) = resumed().getString(id, *args)
    private fun waitFor(tag: String) = compose.waitUntil(10_000) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    private fun waitForText(text: String) = compose.waitUntil(10_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    private fun gone(text: String) = compose.onNodeWithText(text).assertDoesNotExist()
    private fun tap(tag: String) = compose.onNodeWithTag(tag).performClick()
    private fun open() = (store.phase.value as Phase.Ready).session.login

    private fun settings(tag: String) {
        compose.onNodeWithTag(SettingsTags.LIST).performScrollToNode(hasTestTag(tag))
        compose.waitForIdle()
    }

    /** Both are saved, and [two] is open. */
    private fun both(): Pair<String, String> = runBlocking {
        store.restore()
        val ids = listOf(one, two).map { archive ->
            store.add()
            store.connect(archive.base)
            store.signIn("reader", "p")
            checkNotNull(open())
        }
        ids[0] to ids[1]
    }

    @Test fun r6AddingAnArchiveFromSettingsOpensItAndKeepsTheOther() {
        runBlocking { store.restore(); store.connect(one.base); store.signIn("reader", "p") }
        val first = open()
        start()
        waitForText("Chat of one")
        compose.onNodeWithTag(ArchivesTags.SWITCHER).assertDoesNotExist()
        tap(ShellTags.TAB_SETTINGS)
        settings(ArchivesTags.ADD)
        tap(ArchivesTags.ADD)
        waitFor("connect.address")
        compose.onNodeWithTag(RootTags.READY).assertDoesNotExist()
        compose.onNodeWithTag("connect.demo").assertDoesNotExist()
        compose.onNodeWithTag("connect.address").assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, androidx.compose.ui.text.AnnotatedString("")))
        compose.onNodeWithTag("connect.address").performTextInput(two.base)
        compose.onNodeWithTag("connect.submit").performScrollTo().performClick()
        waitFor("signin.username")
        compose.onNodeWithTag("signin.username").assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, androidx.compose.ui.text.AnnotatedString("")))
        assertEquals("the first one is still open", first, open())
        compose.onNodeWithTag("signin.username").performTextInput("reader")
        compose.onNodeWithTag("signin.password").performTextInput("p")
        compose.onNodeWithTag("signin.submit").performClick()
        waitForText("Chat of two")
        gone("Chat of one")
        waitFor(ArchivesTags.SWITCHER)
        assertEquals(2, vault.records.size)
        assertTrue(one.logouts().isEmpty())
    }

    @Test fun r6ACancelledAddComesBackToTheSamePlaceAndForgetsWhatWasTyped() {
        both()
        start()
        waitForText("Chat of two")
        tap(ShellTags.TAB_SETTINGS)
        settings(ArchivesTags.ADD)
        tap(ArchivesTags.ADD)
        waitFor("connect.address")
        compose.onNodeWithTag("connect.address").performTextInput("https://secret.example")
        rotate()
        waitFor("connect.address")
        compose.onNodeWithTag("connect.address").assertTextContains("https://secret.example")
        compose.onNodeWithTag("connect.cancel").performScrollTo().performClick()
        waitFor(SettingsTags.LIST)
        compose.onNodeWithTag(ArchivesTags.ADD).assertIsDisplayed().performClick()
        waitFor("connect.address")
        compose.onNodeWithTag("connect.address").assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, androidx.compose.ui.text.AnnotatedString("")))
        // Back does what Cancel does.
        val activity = resumed()
        instrumentation.runOnMainSync { (activity as MainActivity).onBackPressedDispatcher.onBackPressed() }
        waitFor(SettingsTags.LIST)
        assertTrue(two.logouts().isEmpty() && one.logouts().isEmpty())
    }

    @Test fun r3TheSwitcherSaysWhatIsOpenAndSwitchesInTwoTaps() {
        val (first, second) = both()
        start()
        waitForText("Chat of two")
        val switcher = compose.onNodeWithTag(ArchivesTags.SWITCHER)
        val said = text(R.string.archives_switcher, "${two.address.name}, reader · ${text(R.string.settings_role_viewer)}")
        switcher.assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(said)))
        switcher.performClick()
        compose.onNodeWithTag(ArchivesTags.choice(second)).assertIsSelected()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text(R.string.archives_open)))
        tap(ArchivesTags.choice(first))
        waitForText("Chat of one")
        gone("Chat of two")
        assertEquals(first, open())
        assertTrue(one.logouts().isEmpty() && two.logouts().isEmpty())
    }

    @Test fun r3TheSwitcherStaysOpenThroughARotation() {
        val (first, _) = both()
        start()
        waitForText("Chat of two")
        tap(ArchivesTags.SWITCHER)
        waitFor(ArchivesTags.choice(first))
        rotate()
        waitFor(ArchivesTags.choice(first))
        tap(ArchivesTags.choice(first))
        waitForText("Chat of one")
        compose.onNodeWithTag(ArchivesTags.choice(first)).assertDoesNotExist()
    }

    private fun back() {
        val activity = resumed() as MainActivity
        instrumentation.runOnMainSync { activity.onBackPressedDispatcher.onBackPressed() }
    }

    private fun backStays(): Boolean {
        compose.waitForIdle()
        val activity = resumed() as MainActivity
        var stays = false
        instrumentation.runOnMainSync { stays = activity.onBackPressedDispatcher.hasEnabledCallbacks() }
        return stays
    }

    @Test fun backOnTheFirstSignInGoesToConnectAndThenOut() {
        runBlocking { store.restore() }
        start()
        waitFor("connect.address")
        compose.onNodeWithTag("connect.address").performTextReplacement(one.base)
        compose.onNodeWithTag("connect.submit").performScrollTo().performClick()
        waitFor("signin.username")
        back()
        waitFor("connect.address")
        compose.onNodeWithTag("connect.address").assertTextContains(one.base)
        assertFalse("Back here leaves the app", backStays())
        compose.onNodeWithTag("connect.submit").performScrollTo().performClick()
        waitFor("signin.username")
        compose.onNodeWithTag("signin.username").performTextInput("reader")
        compose.onNodeWithTag("signin.password").performTextInput("p")
        compose.onNodeWithTag("signin.submit").performClick()
        waitForText("Chat of one")
        runBlocking { store.signOut() }
        waitFor("signin.username")
        assertFalse("after a sign-out there is nothing to go back to", backStays())
    }

    @Test fun backOnAnEndedArchiveWithOthersLeavesTheApp() {
        both()
        start()
        waitForText("Chat of two")
        end()
        waitFor("signin.changeServer")
        assertFalse(backStays())
    }

    @Test fun r3ASwitchFromAnOpenChatStartsAtTheChatList() {
        val (first, second) = both()
        start()
        waitForText("Chat of two")
        tap(ChatListTags.row("1"))
        compose.waitUntil(10_000) { two.paths().any { it.startsWith("/api/chats/1") } }
        runBlocking { store.open(first) }
        waitForText("Chat of one")
        waitFor(ArchivesTags.SWITCHER)
        runBlocking { store.open(second) }
        waitForText("Chat of two")
        compose.onNodeWithTag(ArchivesTags.SWITCHER).assertIsDisplayed()
    }

    @Test fun r8SigningOutAnotherRowNamesItAndLeavesTheOpenOne() {
        val (first, second) = both()
        start()
        waitForText("Chat of two")
        tap(ShellTags.TAB_SETTINGS)
        settings(ArchivesTags.more(first))
        tap(ArchivesTags.more(first))
        tap(ArchivesTags.end(first))
        compose.onNodeWithText(text(R.string.settings_sign_out_confirm_title, one.address.name)).assertIsDisplayed()
        compose.onNode(hasText(text(R.string.archives_others_stay), substring = true)).assertIsDisplayed()
        rotate()
        waitFor(ArchivesTags.CONFIRM)
        tap(ArchivesTags.CONFIRM)
        compose.waitUntil(10_000) { one.logouts().isNotEmpty() }
        assertEquals(second, open())
        assertEquals(setOf(second), vault.records.keys)
        assertTrue(two.logouts().isEmpty())
        compose.onNodeWithTag(ArchivesTags.row(first)).assertDoesNotExist()
    }

    @Test fun r8SigningOutTheOpenOneShowsTheListAlsoAfterARelaunch() {
        val (first, _) = both()
        start()
        waitForText("Chat of two")
        tap(ShellTags.TAB_SETTINGS)
        settings(SettingsTags.EXIT)
        tap(SettingsTags.EXIT)
        compose.onNode(hasText(text(R.string.archives_others_stay), substring = true)).assertIsDisplayed()
        tap(SettingsTags.CONFIRM)
        waitFor(RootTags.CHOOSE)
        compose.onNodeWithText(text(R.string.archives_title)).assertIsDisplayed()
        compose.onNodeWithTag(ArchivesTags.ALL).assertDoesNotExist()
        finishAll()
        useStore(MemoryVault(vault.disk()))
        start()
        waitFor(RootTags.CHOOSE)
        tap(ArchivesTags.row(first))
        waitForText("Chat of one")
    }

    @Test fun r9SignOutOfAllAsksOnceWithTheNumberAndNamesTheServersThatStayedSilent() {
        both()
        one.instead = { if (it.path == "/api/logout") FakeArchive.json("", 503) else null }
        start()
        waitForText("Chat of two")
        tap(ShellTags.TAB_SETTINGS)
        settings(ArchivesTags.ALL)
        tap(ArchivesTags.ALL)
        compose.onNodeWithText(resumed().resources.getQuantityString(R.plurals.archives_sign_out_all_title, 2, 2)).assertIsDisplayed()
        tap(ArchivesTags.CONFIRM)
        waitFor(RootTags.UNCONFIRMED)
        compose.onNode(hasText(one.address.name, substring = true)).assertIsDisplayed()
        val single = resumed().resources.getQuantityString(R.plurals.archives_unconfirmed, 1)
        compose.onNode(hasText(single, substring = true)).assertIsDisplayed()
        assertFalse(store.unconfirmed.value.any { it.archive.host == two.address.name })
        compose.onNodeWithText(text(R.string.chat_unavailable_ok)).performClick()
        waitFor(RootTags.CONNECT)
        compose.onNodeWithTag(RootTags.UNCONFIRMED).assertDoesNotExist()
        assertTrue(vault.records.isEmpty())
    }

    @Test fun r5AnEndedArchiveSaysSoAndItsFormOffersTheOthers() {
        val (first, second) = both()
        start()
        waitForText("Chat of two")
        runBlocking { store.sessionEnded((store.phase.value as Phase.Ready).session.generation) }
        waitFor(RootTags.SIGN_IN)
        compose.onNodeWithText(text(R.string.api_error_unauthorized)).assertExists()
        compose.onNodeWithTag(ArchivesTags.row(second)).assertDoesNotExist()
        tap("signin.others")
        compose.onNodeWithTag(ArchivesTags.row(first)).assertIsDisplayed().performClick()
        waitForText("Chat of one")
        // Its mark stays, and a tap on it opens its sign-in over what is open.
        tap(ArchivesTags.SWITCHER)
        compose.onNodeWithTag(ArchivesTags.choice(second))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text(R.string.archives_sign_in_again)))
            .performClick()
        waitFor("signin.username")
        assertEquals(first, open())
        compose.onNodeWithTag("signin.cancel").performScrollTo().performClick()
        waitForText("Chat of one")
    }

    @Test fun r5AShareLinkThatIsOverOpensTheLinkSideAndCanBeRemoved() {
        runBlocking {
            store.restore()
            store.connect(one.base)
            store.signIn("reader", "p")
            store.add()
            store.connect(two.base)
            store.signInWithToken("demo")
        }
        val link = checkNotNull(open())
        start()
        waitForText("Chat of two")
        runBlocking { store.sessionEnded((store.phase.value as Phase.Ready).session.generation) }
        waitFor("signin.token")
        compose.onNodeWithTag("signin.linkTab").assertIsSelected()
        compose.onNodeWithTag("signin.remove").performScrollTo().performClick()
        waitFor(ArchivesTags.CONFIRM)
        tap(ArchivesTags.CONFIRM)
        waitFor(RootTags.CHOOSE)
        assertFalse(link in vault.records)
    }

    /** R17: the source that both players load from sends a cookie only under its own archive's address. */
    @Test fun r17ThePlayerSendsItsCookieOnlyToItsOwnArchive() {
        val host = FakeArchive.FakeServer()
        val alma = FakeArchive("/one", host)
        val bruno = FakeArchive("/two", host)
        try {
            val session = runBlocking {
                store.restore()
                store.connect(alma.base)
                store.signIn("alma", "p")
                (store.phase.value as Phase.Ready).session
            }
            val factory = MediaDataSources.factory(app, MediaPolicy.client(session))
            fun load(url: String) {
                val source = factory.createDataSource()
                try { source.open(DataSpec(url.toUri())) } finally { source.close() }
            }
            load("${alma.base}/media/a/1.mp4")
            assertEquals("alma-1", alma.requests.last().cookie)
            assertThrows(IOException::class.java) { load("${bruno.base}/media/a/1.mp4") }
            assertTrue(bruno.requests.isEmpty())
            // Nor does a redirect take it there.
            alma.instead = { MockResponse(302, headersOf("Location", "${bruno.base}/media/a/1.mp4"), "") }
            assertThrows(IOException::class.java) { load("${alma.base}/media/a/1.mp4") }
            assertTrue(bruno.requests.isEmpty())
        } finally {
            host.close()
        }
    }

    private fun isEmpty(tag: String) = compose.onNodeWithTag(tag)
        .assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, androidx.compose.ui.text.AnnotatedString("")))

    @Test fun r9AfterSignOutOfAllTheConnectScreenKnowsNoAddress() {
        start()
        waitFor("connect.address")
        compose.onNodeWithTag("connect.address").performTextInput(one.base)
        rotate()
        waitFor("connect.address")
        compose.onNodeWithTag("connect.address").assertTextContains(one.base)
        compose.onNodeWithTag("connect.submit").performScrollTo().performClick()
        waitFor("signin.username")
        compose.onNodeWithTag("signin.username").performTextInput("reader")
        compose.onNodeWithTag("signin.password").performTextInput("p")
        compose.onNodeWithTag("signin.submit").performClick()
        waitForText("Chat of one")
        runBlocking {
            store.add()
            store.connect(two.base)
            store.signIn("reader", "p")
        }
        waitForText("Chat of two")
        tap(ShellTags.TAB_SETTINGS)
        settings(ArchivesTags.ALL)
        tap(ArchivesTags.ALL)
        tap(ArchivesTags.CONFIRM)
        waitFor("connect.address")
        isEmpty("connect.address")
    }

    @Test fun r3WhatWasTypedWithNothingOpenGoesWhenAnArchiveOpens() {
        val (first, _) = both()
        start()
        waitForText("Chat of two")
        end()
        waitFor("signin.changeServer")
        compose.onNodeWithTag("signin.changeServer").performScrollTo().performClick()
        waitFor("connect.address")
        compose.onNodeWithTag("connect.address").performTextReplacement("https://secret.example")
        compose.onNodeWithTag(ArchivesTags.row(first)).performScrollTo().performClick()
        waitForText("Chat of one")
        end()
        waitFor("signin.changeServer")
        compose.onNodeWithTag("signin.changeServer").performScrollTo().performClick()
        waitFor("connect.address")
        compose.onNode(hasText("https://secret.example")).assertDoesNotExist()
    }

    private fun end() = runBlocking { store.sessionEnded((store.phase.value as Phase.Ready).session.generation) }

    /** Opens Other Server from the sign-in that shows. */
    private fun otherServer() {
        waitFor("signin.changeServer")
        compose.onNodeWithTag("signin.changeServer").performScrollTo().performClick()
        waitFor("connect.address")
    }

    @Test fun r6WhatWasTypedForAnotherServerGoesWithCancelAndBack() {
        both()
        start()
        waitForText("Chat of two")
        end()
        for (back in listOf(false, true)) {
            otherServer()
            compose.onNode(hasText("https://secret.example")).assertDoesNotExist()
            compose.onNodeWithTag("connect.address").performTextReplacement("https://secret.example")
            val activity = resumed()
            if (back) instrumentation.runOnMainSync { (activity as MainActivity).onBackPressedDispatcher.onBackPressed() }
            else compose.onNodeWithTag("connect.cancel").performScrollTo().performClick()
        }
        otherServer()
        compose.onNode(hasText("https://secret.example")).assertDoesNotExist()
    }

    @Test fun r3WhatWasTypedGoesAlsoWhenItsVisitEndsBehindAStoppedScreen() {
        val (first, _) = both()
        val activity = start()
        waitForText("Chat of two")
        end()
        otherServer()
        compose.onNodeWithTag("connect.address").performTextReplacement("https://secret.example")
        instrumentation.runOnMainSync { activity.moveTaskToBack(true) }
        compose.waitUntil(10_000) {
            var stopped = false
            instrumentation.runOnMainSync {
                stopped = activity in ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.STOPPED)
            }
            stopped
        }
        runBlocking { store.open(first) }
        end()
        app.startActivity(Intent(Intent.ACTION_MAIN).setClass(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        otherServer()
        compose.onNode(hasText("https://secret.example")).assertDoesNotExist()
    }

    private fun share(link: String) = app.startActivity(
        Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, link)
            .setClass(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )

    @Test fun r12ALinkFromOutsideAddsItsArchiveAndTheOpenOneStaysSignedIn() {
        runBlocking { store.restore(); store.connect(one.base); store.signIn("reader", "p") }
        val first = checkNotNull(open())
        start()
        waitForText("Chat of one")
        share("${two.base}/#token=demo")
        waitFor("connect.linkReady")
        compose.onNodeWithTag("connect.address").assertTextContains(two.address.base)
        assertEquals("it is still open", first, open())
        assertTrue("nobody was asked yet", two.requests.isEmpty())
        compose.onNodeWithTag("connect.submit").performScrollTo().performClick()
        waitFor("signin.token")
        compose.onNodeWithTag("signin.submit").performClick()
        waitForText("Chat of two")
        assertEquals(2, vault.records.size)
        assertTrue(one.logouts().isEmpty())
        runBlocking { store.open(first) }
        waitForText("Chat of one")
    }

    @Test fun r12ALinkThatComesOverTheSignInOfAnotherServerNamesItsOwn() {
        both()
        start()
        waitForText("Chat of two")
        runBlocking { store.sessionEnded((store.phase.value as Phase.Ready).session.generation) }
        waitFor(RootTags.SIGN_IN)
        two.requests.clear()
        share("${one.base}/#token=demo")
        waitFor("connect.linkReady")
        compose.onNodeWithTag("connect.address").assertTextContains(one.address.base)
        compose.onNodeWithTag("connect.submit").performScrollTo().performClick()
        waitFor("signin.token")
        compose.onNodeWithTag("signin.submit").performClick()
        waitForText("Chat of one")
        assertTrue("the link went nowhere else", two.requests.isEmpty())
        assertEquals("the ended one keeps its row", 3, store.archives.value.size)
    }

    @Test fun r9TheNoticeTellsTwoArchivesOnOneServerApart() {
        val host = FakeArchive.FakeServer()
        val family = FakeArchive("/family", host)
        val work = FakeArchive("/work", host)
        try {
            runBlocking {
                store.restore()
                for (archive in listOf(family, work)) {
                    archive.instead = { if (it.path == "/api/logout") FakeArchive.json("", 503) else null }
                    store.add()
                    store.connect(archive.base)
                    store.signIn("reader", "p")
                }
            }
            start()
            waitFor(ArchivesTags.SWITCHER)
            runBlocking { store.signOutAll() }
            waitFor(RootTags.UNCONFIRMED)
            for (archive in listOf(family, work)) {
                compose.onNode(hasText(archive.address.base.substringAfter("://") + ",", substring = true)).assertIsDisplayed()
            }
            val many = resumed().resources.getQuantityString(R.plurals.archives_unconfirmed, 2)
            compose.onNode(hasText(many, substring = true)).assertIsDisplayed().assert(hasScrollAction())
        } finally {
            host.close()
        }
    }

    @Test fun aSecondLoginOnAServerSaysThatTheFirstOneStays() {
        runBlocking { store.restore(); store.connect(one.base); store.signIn("reader", "p"); store.add(); store.connect(two.base) }
        start()
        waitFor("signin.username")
        compose.onNodeWithTag("signin.known").assertDoesNotExist()
        runBlocking { store.cancelChange(); store.add(); store.connect(one.base) }
        waitFor("signin.known")
        compose.onNodeWithTag("signin.known").assertIsDisplayed()
            .assertTextEquals(resumed().resources.getQuantityString(R.plurals.signin_known_server, 1))
        compose.onNodeWithTag("signin.username").performTextInput("alma")
        compose.onNodeWithTag("signin.password").performTextInput("p")
        compose.onNodeWithTag("signin.submit").performClick()
        waitFor(ArchivesTags.SWITCHER)
        assertEquals("as it said", listOf("reader", "alma"), store.archives.value.map { it.username })
        // The sign-in of a login that is over renews only that one.
        end()
        waitFor("signin.username")
        compose.onNodeWithTag("signin.known").assertDoesNotExist()
    }
}
