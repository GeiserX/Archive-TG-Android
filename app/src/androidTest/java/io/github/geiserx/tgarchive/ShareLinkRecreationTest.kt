package io.github.geiserx.tgarchive

import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import io.github.geiserx.tgarchive.session.Hints
import io.github.geiserx.tgarchive.session.SessionStore
import io.github.geiserx.tgarchive.session.SessionVault
import io.github.geiserx.tgarchive.session.StoredSession
import io.github.geiserx.tgarchive.ui.navigation.RootTags
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A share link that arrives while the saved session still restores must
 * reach Connect even when the activity is recreated (rotation) in between.
 */
@RunWith(AndroidJUnit4::class)
class ShareLinkRecreationTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val app = ApplicationProvider.getApplicationContext<TGArchiveApp>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val vault = DelayedVault()
    private lateinit var original: AppContainer

    @Before
    fun swapContainer() {
        original = app.container
        val store = SessionStore(
            vault = vault,
            scope = scope,
            demoFactory = { error("the demo is not used here") },
            cleanup = { _, _ -> },
            cacheDir = null,
        )
        app.container = AppContainer(app, storeOverride = store)
    }

    @After
    fun restoreContainer() {
        app.container = original
        scope.cancel()
    }

    private fun waitFor(tag: String) {
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun linkSurvivesRecreation(intent: Intent) {
        // Started through Instrumentation, not ActivityScenario: the activity
        // strips the link from its intent, and ActivityScenario finds its
        // activity by comparing intents, so it would never see this one.
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val launch = intent.setClass(app, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        val first = instrumentation.startActivitySync(launch) as MainActivity
        try {
            waitFor(RootTags.RESTORING)
            instrumentation.runOnMainSync { first.recreate() }
            instrumentation.waitForIdleSync()
            assertTrue("the activity was not recreated", first.isDestroyed)
            waitFor(RootTags.RESTORING)
            vault.open.complete(Unit)
            waitFor(RootTags.CONNECT)
            compose.onNodeWithTag("connect.address").assertTextContains("archive.example", substring = true)
        } finally {
            instrumentation.runOnMainSync {
                ActivityLifecycleMonitorRegistry.getInstance()
                    .getActivitiesInStage(Stage.RESUMED)
                    .forEach { it.finish() }
            }
        }
    }

    @Test
    fun aViewLinkSurvivesRotationWhileTheSessionRestores() =
        linkSurvivesRecreation(Intent(Intent.ACTION_VIEW, Uri.parse(LINK)))

    @Test
    fun aSentLinkSurvivesRotationWhileTheSessionRestores() =
        linkSurvivesRecreation(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, LINK))

    private companion object {
        const val LINK = "https://archive.example/#token=abc"
    }
}

/** A vault with nothing saved that answers only once the test opens it. */
private class DelayedVault : SessionVault {
    val open = CompletableDeferred<Unit>()
    override suspend fun load(): StoredSession? {
        open.await()
        return null
    }
    override suspend fun save(session: StoredSession) = Unit
    override suspend fun clear() = Unit
    override suspend fun hints(): Hints {
        open.await()
        return Hints()
    }
    override suspend fun remember(hints: Hints) = Unit
}
