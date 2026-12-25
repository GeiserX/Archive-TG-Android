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
import io.github.geiserx.tgarchive.session.EndReason
import io.github.geiserx.tgarchive.session.Hints
import io.github.geiserx.tgarchive.session.Phase
import io.github.geiserx.tgarchive.session.SessionStore
import io.github.geiserx.tgarchive.session.SessionVault
import io.github.geiserx.tgarchive.session.StoredSession
import io.github.geiserx.tgarchive.ui.navigation.RootTags
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.Headers.Companion.headersOf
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

    /** Sign In shows while the server still thinks about the sign-out. Its late failure must not empty the form. */
    @Test
    fun aLinkForTheServerJustLeftStaysWhenTheSignOutFailsLate() {
        val fail = CountDownLatch(1)
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val login = headersOf("Set-Cookie", "viewer_auth=fixture; HttpOnly; Path=/")
                val signedIn = request.headers["Cookie"] != null
                return when (request.url.encodedPath) {
                    "/api/auth/check" -> MockResponse(200, headersOf(), """{"auth_required":true,"authenticated":$signedIn,"role":"viewer"}""")
                    "/api/login" -> MockResponse(200, login, """{"success":true,"role":"viewer"}""")
                    "/api/logout" -> {
                        // No limit of its own: the app gives up after its five seconds, and that is a late failure too.
                        fail.await(30, TimeUnit.SECONDS)
                        MockResponse(500, headersOf(), "")
                    }
                    else -> MockResponse(503, headersOf(), "")
                }
            }
        }
        server.start()
        try {
            val link = server.url("/").toString() + "#token=abc"
            start(Intent(Intent.ACTION_MAIN))
            waitFor(RootTags.CONNECT)
            runBlocking {
                store.connect(link.substringBefore('#'))
                store.signIn("reader", "p")
            }
            waitFor(RootTags.READY)
            app.startActivity(send(link).setClass(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            waitFor(RootTags.SHARE_LINK)
            closeNotice()
            scope.launch { store.signOut() }
            waitFor("signin.token")
            compose.onNodeWithTag("signin.token").assertTextContains(link)
            fail.countDown()
            compose.waitUntil(10_000) { (store.phase.value as? Phase.SignIn)?.reason == EndReason.LOCAL_ONLY }
            compose.waitForIdle()
            compose.onNodeWithTag("signin.linkTab").assertIsSelected()
            compose.onNodeWithTag("signin.token").assertTextContains(link)
        } finally {
            fail.countDown()
            server.close()
        }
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
