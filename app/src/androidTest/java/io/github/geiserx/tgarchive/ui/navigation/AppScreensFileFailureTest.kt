package io.github.geiserx.tgarchive.ui.navigation

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.geiserx.tgarchive.api.model.MessageMedia
import io.github.geiserx.tgarchive.demo.DemoArchiveRepository
import io.github.geiserx.tgarchive.media.MediaFiles
import io.github.geiserx.tgarchive.media.MediaTarget
import io.github.geiserx.tgarchive.media.SharedPlayback
import io.github.geiserx.tgarchive.session.Role
import io.github.geiserx.tgarchive.session.Session
import io.github.geiserx.tgarchive.session.SessionActions
import io.github.geiserx.tgarchive.ui.shared.ErrorBannerTags
import io.github.geiserx.tgarchive.ui.theme.TGArchiveTheme
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The real screens in the real shell: a failed Save As reports on whichever screen is open. */
@RunWith(AndroidJUnit4::class)
class AppScreensFileFailureTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val context get() = compose.activity
    private val root by lazy { File(context.cacheDir, "app-screens-file-failure-test") }

    @After fun clean() {
        scope.cancel()
        root.deleteRecursively()
    }

    @Test fun aSaveAsThatFailsAfterLeavingTheThreadShowsOnSettings() {
        val session = Session(
            generation = 1,
            repository = runBlocking { DemoArchiveRepository.factory(context)() },
            host = null,
            username = null,
            role = Role.ANONYMOUS,
            noDownload = false,
            isDemo = true,
        )
        val files = MediaFiles(root, { context.assets.open(it) }, { null })
        val screens = AppScreens(NoActions, SharedPlayback(scope, { error("nothing plays here") }), files)
        compose.setContent {
            TGArchiveTheme(dynamicColor = false) { ArchiveShell(session, "file-failure", screens) }
        }
        compose.onNodeWithTag(ShellTags.TAB_SETTINGS).performClick()
        compose.waitForIdle()

        // A Save As the thread started: its copy fails while Settings is open.
        val target = MediaTarget("chat", 4, MessageMedia(id = "voice.ogg", type = "document", fileName = "voice.ogg"))
        val save = files.takeSave(files.holdSave(session.generation, target))!!
        files.startExport(save, current = { null }, output = { null }, discard = {})

        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithTag(AppScreensTags.FILE_FAILURE).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag(AppScreensTags.FILE_FAILURE).assertIsDisplayed()
        compose.onNodeWithTag(ErrorBannerTags.DISMISS).performClick()
        compose.onNodeWithTag(AppScreensTags.FILE_FAILURE).assertDoesNotExist()
    }
}

private object NoActions : SessionActions {
    override suspend fun restore() = Unit
    override suspend fun connect(input: String) = Unit
    override suspend fun signIn(username: String, password: String) = Unit
    override suspend fun signInWithToken(token: String) = Unit
    override suspend fun startDemo() = Unit
    override suspend fun signOut() = Unit
    override suspend fun sessionEnded(generation: Long) = Unit
    override suspend fun clearCache() = Unit
}
