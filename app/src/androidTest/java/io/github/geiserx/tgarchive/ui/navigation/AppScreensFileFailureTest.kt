package io.github.geiserx.tgarchive.ui.navigation

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.geiserx.tgarchive.R
import io.github.geiserx.tgarchive.api.model.MessageMedia
import io.github.geiserx.tgarchive.demo.DemoArchiveRepository
import io.github.geiserx.tgarchive.media.FileFailure
import io.github.geiserx.tgarchive.media.MediaFiles
import io.github.geiserx.tgarchive.media.MediaTarget
import io.github.geiserx.tgarchive.media.SharedPlayback
import io.github.geiserx.tgarchive.session.Phase
import io.github.geiserx.tgarchive.session.Role
import io.github.geiserx.tgarchive.session.Session
import io.github.geiserx.tgarchive.session.SessionActions
import io.github.geiserx.tgarchive.ui.shared.ErrorBannerTags
import io.github.geiserx.tgarchive.ui.theme.TGArchiveTheme
import java.io.ByteArrayOutputStream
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

/** The real screens in the real shell: a Save As reports on whichever screen is open, and the report does not stay. */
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

    private lateinit var files: MediaFiles
    private val rotation by lazy { StateRestorationTester(compose) }

    /** Opens Settings, where a Save As that the thread started ends, and waits for its report. */
    private fun saveAsEnds(fails: Boolean, name: String? = "voice (1).ogg") {
        val session = Session(
            generation = 1,
            repository = runBlocking { DemoArchiveRepository.factory(context)() },
            host = null,
            username = null,
            role = Role.ANONYMOUS,
            noDownload = false,
            isDemo = true,
        )
        files = MediaFiles(root, { context.assets.open(it) }, { null })
        val screens = AppScreens(NoActions, SharedPlayback(scope, { error("nothing plays here") }), files)
        rotation.setContent {
            TGArchiveTheme(dynamicColor = false) { ArchiveShell(session, "file-failure", screens) }
        }
        compose.onNodeWithTag(ShellTags.TAB_SETTINGS).performClick()
        compose.waitForIdle()

        // A Save As the thread started: its copy fails while Settings is open.
        val target = MediaTarget("1-io-biJT6DorLiWQi7_mQ", 3000, MessageMedia(id = "3000_photo", type = "document", downloaded = true, fileName = "voice.ogg"))
        val save = files.takeSave(files.holdSave(session.generation, target))!!
        files.startExport(
            save, current = { session.takeUnless { fails } }, output = { ByteArrayOutputStream() }, discard = {}, name = { name },
        )

        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithTag(AppScreensTags.FILE_FAILURE).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag(AppScreensTags.FILE_FAILURE).assertIsDisplayed()
    }

    @Test fun aSaveAsThatFailsAfterLeavingTheThreadShowsOnSettings() {
        saveAsEnds(fails = true)
        compose.onNodeWithTag(ErrorBannerTags.DISMISS).performClick()
        compose.onNodeWithTag(AppScreensTags.FILE_FAILURE).assertDoesNotExist()
    }

    @Test fun aFailureLeavesWithItsScreen() {
        saveAsEnds(fails = true)
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag(ShellTags.TAB_CHATS).performClick()
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithTag(AppScreensTags.FILE_FAILURE).assertDoesNotExist()
        compose.onNodeWithTag(ShellTags.TAB_SETTINGS).performClick()
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithTag(AppScreensTags.FILE_FAILURE).assertDoesNotExist()
    }

    @Test fun aFailureClosesByItself() {
        saveAsEnds(fails = true)
        compose.mainClock.advanceTimeBy(5_000)
        compose.onNodeWithTag(AppScreensTags.FILE_FAILURE).assertIsDisplayed()
        compose.mainClock.advanceTimeBy(6_000)
        compose.onNodeWithTag(AppScreensTags.FILE_FAILURE).assertDoesNotExist()
    }

    @Test fun aSavedFileIsNamedForAShortWhile() {
        saveAsEnds(fails = false)
        compose.onNodeWithTag(ErrorBannerTags.MESSAGE).assertTextEquals(context.getString(R.string.media_saved, "voice (1).ogg"))
        compose.mainClock.advanceTimeBy(5_000)
        compose.onNodeWithTag(AppScreensTags.FILE_FAILURE).assertDoesNotExist()
    }

    @Test fun aSavedFileWithoutAKnownNameIsOnlySaved() {
        saveAsEnds(fails = false, name = null)
        compose.onNodeWithTag(ErrorBannerTags.MESSAGE).assertTextEquals(context.getString(R.string.media_saved_unnamed))
    }

    @Test fun aRotationDoesNotStartTheTimeAgain() {
        saveAsEnds(fails = false)
        compose.mainClock.advanceTimeBy(2_500)
        rotation.emulateSavedInstanceStateRestore()
        compose.onNodeWithTag(AppScreensTags.FILE_FAILURE).assertIsDisplayed()
        compose.mainClock.advanceTimeBy(2_500)
        compose.onNodeWithTag(AppScreensTags.FILE_FAILURE).assertDoesNotExist()
    }

    @Test fun aSavedNoticeDoesNotComeBackAfterAFailure() {
        saveAsEnds(fails = false)
        compose.runOnIdle { files.fail(1, FileFailure.NO_APP) }
        compose.onNodeWithTag(ErrorBannerTags.DISMISS).performClick()
        compose.onNodeWithTag(AppScreensTags.FILE_FAILURE).assertDoesNotExist()
    }
}

internal object NoActions : SessionActions {
    override suspend fun restore() = Unit
    override suspend fun connect(input: String) = Unit
    override suspend fun signIn(form: Phase.SignIn, username: String, password: String) = Unit
    override suspend fun signInWithToken(form: Phase.SignIn, token: String) = Unit
    override suspend fun startDemo() = Unit
    override suspend fun signOut(generation: Long?) = Unit
    override suspend fun sessionEnded(generation: Long) = Unit
    override suspend fun clearCache() = Unit
}
