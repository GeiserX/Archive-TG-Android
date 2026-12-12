package io.github.geiserx.tgarchive.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.geiserx.tgarchive.api.ArchiveRepository
import io.github.geiserx.tgarchive.session.Hints
import io.github.geiserx.tgarchive.session.Session
import io.github.geiserx.tgarchive.session.SessionStore
import io.github.geiserx.tgarchive.session.SessionVault
import io.github.geiserx.tgarchive.session.StoredSession
import io.github.geiserx.tgarchive.ui.theme.TGArchiveTheme
import java.lang.reflect.Proxy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The root phase switch against a real SessionStore with an in-memory vault and a fake demo. */
@RunWith(AndroidJUnit4::class)
class AppRootTest {
    @get:Rule
    val compose = createComposeRule()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @Volatile private var cleanups = 0

    private val store = SessionStore(
        vault = MemoryVault(),
        scope = scope,
        demoFactory = {
            Proxy.newProxyInstance(
                ArchiveRepository::class.java.classLoader,
                arrayOf(ArchiveRepository::class.java),
            ) { _, method, _ -> error("unused: ${method.name}") } as ArchiveRepository
        },
        cleanup = { _, _ -> cleanups++ },
        cacheDir = null,
    )

    @After
    fun tearDown() = scope.cancel()

    private fun waitFor(tag: String) {
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun restoreWithoutASavedSessionShowsConnect() {
        compose.setContent { TGArchiveTheme(dynamicColor = false) { AppRoot(store, BlankScreens) } }
        waitFor(RootTags.CONNECT)
        compose.onNodeWithTag(RootTags.RESTORING).assertDoesNotExist()
    }

    @Test
    fun theDemoOpensTheShellWithItsBannerAndExitReturnsToConnect() {
        compose.setContent { TGArchiveTheme(dynamicColor = false) { AppRoot(store, BlankScreens) } }
        waitFor(RootTags.CONNECT)
        runBlocking { store.startDemo() }
        waitFor(RootTags.READY)
        compose.onNodeWithTag(ShellTags.DEMO_BANNER).assertIsDisplayed()
        compose.onNodeWithTag(ShellTags.TAB_CHATS).assertIsDisplayed()

        compose.onNodeWithTag(ShellTags.DEMO_EXIT).performClick()
        waitFor(RootTags.CONNECT)
        compose.onNodeWithTag(RootTags.READY).assertDoesNotExist()
        // Leaving the demo runs the session's cleanup once, after the phase changes.
        compose.waitUntil(timeoutMillis = 10_000) { cleanups > 0 }
        assertEquals(1, cleanups)
    }
}

private class MemoryVault : SessionVault {
    private var stored: StoredSession? = null
    private var hints = Hints()
    override suspend fun load() = stored
    override suspend fun save(session: StoredSession) { stored = session }
    override suspend fun clear() { stored = null }
    override suspend fun hints() = hints
    override suspend fun remember(hints: Hints) { this.hints = hints }
}

/** Every signed-in screen as an empty box: these tests look only at the root phases. */
private object BlankScreens : ShellScreens {
    @Composable
    override fun ChatList(
        session: Session,
        archived: Boolean,
        selected: Route.Thread?,
        onOpen: (Route) -> Unit,
        onBack: (() -> Unit)?,
    ) = Box(Modifier.fillMaxSize())

    @Composable
    override fun Topics(
        session: Session,
        ref: String,
        selected: Route.Thread?,
        onOpen: (Route) -> Unit,
        onBack: () -> Unit,
    ) = Box(Modifier.fillMaxSize())

    @Composable
    override fun Thread(
        session: Session,
        route: Route.Thread,
        onOpen: (Route) -> Unit,
        onBack: (() -> Unit)?,
        onClose: () -> Unit,
    ) = Box(Modifier.fillMaxSize())

    @Composable
    override fun Viewer(session: Session, route: Route.Viewer, onBack: () -> Unit) = Box(Modifier.fillMaxSize())

    @Composable
    override fun Search(session: Session, selected: Route.Thread?, onOpen: (Route) -> Unit) =
        Box(Modifier.fillMaxSize())

    @Composable
    override fun Settings(session: Session, onOpen: (Route) -> Unit) = Box(Modifier.fillMaxSize())

    @Composable
    override fun About(session: Session, onBack: () -> Unit) = Box(Modifier.fillMaxSize())
}
