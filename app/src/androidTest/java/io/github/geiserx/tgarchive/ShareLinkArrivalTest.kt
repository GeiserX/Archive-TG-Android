package io.github.geiserx.tgarchive

import android.app.Activity
import android.app.ActivityManager
import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import io.github.geiserx.tgarchive.demo.DemoArchiveRepository
import io.github.geiserx.tgarchive.feature.chats.ChatListTags
import io.github.geiserx.tgarchive.feature.settings.SettingsViewModel
import io.github.geiserx.tgarchive.session.Hints
import io.github.geiserx.tgarchive.session.Phase
import io.github.geiserx.tgarchive.session.SessionStore
import io.github.geiserx.tgarchive.session.SessionVault
import io.github.geiserx.tgarchive.session.StoredSession
import io.github.geiserx.tgarchive.ui.navigation.RootTags
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** A share link from another app's share sheet reaches a form, or the reader hears what it needs. */
@RunWith(AndroidJUnit4::class)
class ShareLinkArrivalTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val app = ApplicationProvider.getApplicationContext<TGArchiveApp>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var saved: StoredSession? = null
    private lateinit var store: SessionStore
    private lateinit var original: AppContainer

    @Before
    fun swapContainer() {
        original = app.container
        val vault = object : SessionVault {
            override suspend fun load() = saved
            override suspend fun save(session: StoredSession) = Unit
            override suspend fun clear() { saved = null }
            override suspend fun hints() = if (saved == null) Hints() else Hints("https://archive.example", "reader")
            override suspend fun remember(hints: Hints) = Unit
        }
        store = SessionStore(vault, scope, DemoArchiveRepository.factory(app), { _, _ -> }, null)
        app.container = AppContainer(app, storeOverride = store)
    }

    @After
    fun restore() {
        instrumentation.runOnMainSync {
            for (stage in Stage.entries) {
                ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(stage).toList().forEach(Activity::finish)
            }
        }
        instrumentation.waitForIdleSync()
        app.container = original
        scope.cancel()
    }

    /** The app was signed in once, and the login ended: it starts at Sign In. */
    private fun signedOut() {
        saved = StoredSession("https://archive.example", "reader", "VIEWER", true, "fixture", 1, false, "/")
    }

    private fun send(text: String) = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)

    private fun start(intent: Intent): Activity = instrumentation.startActivitySync(
        intent.setClass(app, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
    )

    private fun waitFor(tag: String) = compose.waitUntil(timeoutMillis = 10_000) {
        compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    }

    private fun noticeSays(text: String) {
        waitFor(RootTags.SHARE_LINK)
        compose.onNode(hasText(text) and hasAnyAncestor(hasTestTag(RootTags.SHARE_LINK))).assertIsDisplayed()
    }

    private fun closeNotice() =
        compose.onNode(hasClickAction() and hasAnyAncestor(hasTestTag(RootTags.SHARE_LINK))).performClick()

    @Test
    fun neverOpenedTheLinkWaitsOnConnect() {
        start(send(LINK))
        waitFor("connect.linkReady")
        compose.onNodeWithTag("connect.address").assertTextContains("archive.example", substring = true)
    }

    @Test
    fun signedOutTheLinkLandsInItsField() {
        signedOut()
        start(send("Here is the archive: $LINK."))
        waitFor("signin.token")
        compose.onNodeWithTag("signin.linkTab").assertIsSelected()
        compose.onNodeWithTag("signin.token").assertTextContains(LINK)
    }

    @Test
    fun signedOutWithTheAppRunningTheLinkLandsInItsField() {
        signedOut()
        val activity = start(Intent(Intent.ACTION_MAIN))
        waitFor(RootTags.SIGN_IN)
        // The running activity gets it.
        instrumentation.runOnMainSync { activity.startActivity(send(LINK).setClass(app, MainActivity::class.java)) }
        waitFor("signin.token")
        compose.onNodeWithTag("signin.token").assertTextContains(LINK)
    }

    @Test
    fun aLinkForAnotherServerOpensConnectWithAWayBack() {
        signedOut()
        start(send("https://other.example/#token=abc"))
        waitFor("connect.linkReady")
        compose.onNodeWithTag("connect.address").assertTextContains("other.example", substring = true)
        assertTrue(store.canCancel)
    }

    @Test
    fun signedInTheReaderHearsWhatTheLinkNeedsAndItWaits() {
        start(Intent(Intent.ACTION_MAIN))
        waitFor(RootTags.CONNECT)
        runBlocking { store.startDemo() }
        waitFor(RootTags.READY)
        val session = (store.phase.value as Phase.Ready).session
        app.startActivity(send(LINK).setClass(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        noticeSays(app.getString(R.string.share_link_signed_in, app.getString(SettingsViewModel.exitAction(session).label)))
        assertEquals("nobody is signed out", session, (store.phase.value as Phase.Ready).session)
        closeNotice()
        compose.waitForIdle()
        compose.onNodeWithTag(RootTags.SHARE_LINK).assertDoesNotExist()
        runBlocking { store.signOut() }
        waitFor("connect.linkReady")
        compose.onNodeWithTag("connect.address").assertTextContains("archive.example", substring = true)
    }

    /** A share sheet asks for a new task each time; the copy that is open takes the link instead. */
    @Test
    fun aShareReusesTheCopyInRecentsAndOpensNoKeyboard() {
        instrumentation.setInTouchMode(true)
        start(Intent(Intent.ACTION_MAIN))
        waitFor(RootTags.CONNECT)
        runBlocking { store.startDemo() }
        waitFor(ChatListTags.SEARCH)
        val recents = app.getSystemService(ActivityManager::class.java)
        val before = recents.appTasks.size
        repeat(2) {
            app.startActivity(
                send(LINK).setClass(app, MainActivity::class.java).addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NEW_DOCUMENT or Intent.FLAG_ACTIVITY_MULTIPLE_TASK,
                ),
            )
            waitFor(RootTags.SHARE_LINK)
            closeNotice()
            compose.waitForIdle()
        }
        assertEquals(before, recents.appTasks.size)
        compose.onNodeWithTag(ChatListTags.SEARCH).assertIsNotFocused()
    }

    @Test
    fun aTextWithoutAShareLinkSaysSo() {
        start(send("Look at https://archive.example/ tonight"))
        noticeSays(app.getString(R.string.share_link_none))
        closeNotice()
        compose.waitForIdle()
        compose.onNodeWithTag(RootTags.CONNECT).assertIsDisplayed()
    }

    private companion object {
        const val LINK = "https://archive.example/#token=abc"
    }
}
