package io.github.geiserx.tgarchive.feature.signin

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import io.github.geiserx.tgarchive.R
import io.github.geiserx.tgarchive.api.ApiError
import io.github.geiserx.tgarchive.api.ArchiveException
import io.github.geiserx.tgarchive.feature.connect.FormActions
import io.github.geiserx.tgarchive.session.EndReason
import io.github.geiserx.tgarchive.session.Phase
import io.github.geiserx.tgarchive.session.Role
import io.github.geiserx.tgarchive.session.SavedArchive
import io.github.geiserx.tgarchive.session.ServerAddress
import io.github.geiserx.tgarchive.ui.shared.ErrorBannerTags
import io.github.geiserx.tgarchive.ui.theme.TGArchiveTheme
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class SignInScreenTest {
    @get:Rule val compose = createComposeRule()
    private val phase = Phase.SignIn(ServerAddress.parse("archive.example"))
    private val model = SignInViewModel()
    private fun node(key: String) = compose.onNodeWithTag("signin.$key")

    @Test fun passwordPasteTrimsOneClipboardItemAndRevealKeepsFocusAndSelection() {
        model.bind(phase, null)
        compose.setContent { TGArchiveTheme { SignInForm(model, phase, FormActions(), false) {} } }
        node("submit").assertIsNotEnabled()
        node("username").performScrollTo().performTextInput("reader")
        node("username").performImeAction()
        node("password").assertIsFocused()
        compose.runOnIdle {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val clip = ClipData.newPlainText("test", "  ").apply { addItem(ClipData.Item("  p a  \n")) }
            checkNotNull(context.getSystemService(ClipboardManager::class.java)).setPrimaryClip(clip)
        }
        fun assertPastedPassword() = compose.runOnIdle {
            assertEquals("p a", model.password.text.toString())
            assertEquals(TextRange(3), model.password.selection)
        }
        // The help names both buttons by what they say.
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        for (button in listOf(android.R.string.paste, R.string.signin_password_show)) {
            compose.onNodeWithText(context.getString(button)).assertHasClickAction()
            node("passwordHelp").assertTextContains(context.getString(button), substring = true)
        }
        node("pastePassword").performScrollTo().performClick()
        assertPastedPassword()
        node("reveal").performScrollTo().performClick()
        node("password").assertIsFocused().assertTextContains("p a")
        assertPastedPassword()
        node("submit").assertIsEnabled()
    }

    @Test fun typedPasswordIsVerbatimAndSingleSubmissionClearsBothDraftsOnSuccess() {
        model.bind(phase, " reader ")
        val pending = CompletableDeferred<Unit>()
        val attempts = mutableListOf<Pair<String, String>>()
        val actions = object : FormActions() {
            override suspend fun signIn(form: Phase.SignIn, username: String, password: String) {
                attempts += username to password
                pending.await()
                if (attempts.size == 1) throw ArchiveException(ApiError.WrongCredentials)
            }
        }
        compose.setContent { TGArchiveTheme { SignInForm(model, phase, actions, false) {} } }
        node("password").performScrollTo().performTextInput(" p ")
        node("password").performImeAction()
        node("submit").assertIsNotEnabled()
        compose.runOnIdle { pending.complete(Unit) }
        compose.waitUntil { model.error == ApiError.WrongCredentials }
        node("submit").performClick()
        compose.waitUntil { attempts.size == 2 && !model.busy }
        compose.runOnIdle {
            assertEquals(listOf("reader" to " p ", "reader" to " p "), attempts)
            assertTrue(model.password.text.isEmpty())
            assertTrue(model.token.text.isEmpty())
        }
    }

    @Test fun longLinkAndSecondPasteRemainVisibleAfterRepeatedHeightChanges() {
        val linkPhase = Phase.SignIn(phase.server, "a")
        model.bind(linkPhase, null)
        val tall = mutableStateOf(true)
        val limited = mutableStateOf(false)
        var sent: String? = null
        val actions = object : FormActions() {
            override suspend fun signInWithToken(form: Phase.SignIn, token: String) { sent = token }
        }
        compose.setContent {
            TGArchiveTheme {
                DeviceConfigurationOverride(DeviceConfigurationOverride.FontScale(1.4f)) {
                    SignInForm(model, linkPhase, actions, limited.value,
                        Modifier.imePadding().height(if (tall.value) 480.dp else 240.dp)) {}
                }
            }
        }
        node("token").performScrollTo().performClick()
        fun pasteLink(value: String) {
            compose.runOnIdle {
                val context = InstrumentationRegistry.getInstrumentation().targetContext
                checkNotNull(context.getSystemService(ClipboardManager::class.java))
                    .setPrimaryClip(ClipData.newPlainText("test", value))
            }
            node("pasteToken").performScrollTo().performClick()
            compose.runOnIdle { assertEquals(atEnd(value), model.token) }
        }
        pasteLink("x".repeat(240))
        repeat(12) { index ->
            compose.runOnIdle { tall.value = !tall.value }
            if (index == 0) pasteLink("A+b%2F".repeat(80))
            compose.waitForIdle()
            val field = node("token").assertIsFocused().assertIsDisplayed().fetchSemanticsNode()
            val submit = node("submit").assertIsDisplayed().fetchSemanticsNode()
            assertTrue(field.boundsInRoot.bottom <= submit.boundsInRoot.top + 1f)
            assertTrue(field.boundsInRoot.height >= field.size.height - 1f)
        }
        compose.runOnIdle { limited.value = true }
        node("submit").assertIsNotEnabled()
        node("accountTab").performScrollTo().performClick()
        node("submit").assertIsNotEnabled()
        compose.runOnIdle { limited.value = false }
        node("linkTab").performScrollTo().performClick()
        node("submit").performClick()
        compose.runOnIdle { assertEquals("A+b%2F".repeat(80), sent) }
    }

    @Test fun theButtonsUnderAFocusedFieldStayAboveSignIn() {
        model.bind(phase, "reader")
        val height = mutableStateOf(700.dp)
        compose.setContent {
            TGArchiveTheme { SignInForm(model, phase, FormActions(), false, Modifier.height(height.value)) {} }
        }
        fun assertAbove(vararg buttons: String) {
            // The keyboard takes the lower part of the window.
            for (window in listOf(340.dp, 380.dp, 420.dp)) {
                compose.runOnIdle { height.value = window }
                compose.waitForIdle()
                val submit = node("submit").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
                for (button in buttons) {
                    val shown = node(button).assertIsDisplayed().fetchSemanticsNode()
                    assertTrue("$button at $window", shown.boundsInRoot.bottom <= submit.top + 1f)
                    assertEquals("$button is cut at $window", shown.size.height.toFloat(), shown.boundsInRoot.height, 1f)
                }
                compose.runOnIdle { height.value = 700.dp }
                compose.waitForIdle()
            }
        }
        node("username").performScrollTo().performClick()
        assertAbove("username", "password", "pastePassword", "reveal")
        node("password").performScrollTo().performClick()
        assertAbove("password", "pastePassword", "reveal", "passwordHelp")
        node("linkTab").performScrollTo().performClick()
        node("token").performScrollTo().performClick()
        assertAbove("pasteToken")
    }

    @Test fun aRefusedSignInSaysSoRightUnderTheField() {
        model.bind(phase, "reader")
        val limited = mutableStateOf(false)
        val actions = object : FormActions() {
            override suspend fun signIn(form: Phase.SignIn, username: String, password: String) = throw ArchiveException(ApiError.WrongCredentials)
        }
        compose.setContent { TGArchiveTheme { SignInForm(model, phase, actions, limited.value) {} } }
        fun assertUnder(above: String) {
            val banner = compose.onNodeWithTag(ErrorBannerTags.BANNER).assertIsDisplayed().fetchSemanticsNode()
            val gap = banner.positionInRoot.y - node(above).fetchSemanticsNode().let { it.positionInRoot.y + it.size.height }
            val room = 24 * banner.layoutInfo.density.density
            assertTrue("the answer stands $gap px under $above", gap in 0f..room)
            compose.onNodeWithTag(ErrorBannerTags.MESSAGE, useUnmergedTree = true)
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        }
        node("password").performScrollTo().performTextInput("p")
        node("submit").performClick()
        compose.waitUntil { model.error == ApiError.WrongCredentials }
        assertUnder("pastePassword")
        compose.runOnIdle { limited.value = true }
        node("linkTab").performScrollTo().performClick()
        assertUnder("pasteToken")
    }

    private fun text(id: Int, vararg args: Any) = InstrumentationRegistry.getInstrumentation().targetContext.getString(id, *args)

    /** All of the node [key] shows, above Sign In. */
    private fun assertWhole(key: String, at: Any) {
        val shown = compose.onNodeWithTag("signin.$key", useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode()
        val submit = node("submit").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue("$key at $at", shown.boundsInRoot.bottom <= submit.top + 1f)
        assertEquals("$key is cut at $at", shown.size.height.toFloat(), shown.boundsInRoot.height, 1f)
    }

    @Test fun theWayToTheOtherArchivesShowsBeforeAnyScroll() {
        val ended = Phase.SignIn(phase.server, reason = EndReason.ENDED, entry = SavedArchive("1", phase.server.base, "reader", over = true))
        val size = mutableStateOf(DpSize(320.dp, 568.dp) to 1f)
        model.bind(ended, null)
        compose.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.WindowSize(size.value.first)) {
                DeviceConfigurationOverride(DeviceConfigurationOverride.FontScale(size.value.second)) {
                    TGArchiveTheme {
                        // A new size starts at the top again.
                        androidx.compose.runtime.key(size.value) {
                            SignInForm(model, ended, FormActions(), false, saved = {
                                Column { for (row in 1..3) Text("Archive $row", Modifier.height(64.dp).testTag("signin.row$row")) }
                            }) {}
                        }
                    }
                }
            }
        }
        for (window in listOf(DpSize(320.dp, 568.dp) to 1f, DpSize(320.dp, 568.dp) to 2f, DpSize(360.dp, 640.dp) to 1f, DpSize(740.dp, 360.dp) to 1f)) {
            compose.runOnIdle { size.value = window }
            compose.waitForIdle()
            assertWhole("others", window)
            node("row1").assertIsNotDisplayed()
            // Also from a field, which stays in view while it has the focus.
            node("password").performScrollTo().performClick()
            node("others").performScrollTo().performClick()
            compose.waitForIdle()
            node("password").assertIsNotFocused()
            for (row in 1..3) assertWhole("row$row", window)
        }
    }

    @Test fun aRotationAfterTheWayToTheOthersDoesNotGoBackToTheField() {
        model.bind(phase, "reader")
        val screen = StateRestorationTester(compose)
        screen.setContent { TGArchiveTheme { SignInForm(model, phase, FormActions(), false, saved = { Text("Archive 1") }) {} } }
        node("password").performScrollTo().performClick()
        screen.emulateSavedInstanceStateRestore()
        node("password").assertIsFocused()
        node("others").performScrollTo().performClick()
        screen.emulateSavedInstanceStateRestore()
        compose.waitForIdle()
        node("password").assertIsNotFocused()
    }

    @Test fun withoutOtherArchivesNothingPointsToThem() {
        model.bind(phase, null)
        compose.setContent { TGArchiveTheme { SignInForm(model, phase, FormActions(), false) {} } }
        node("others").assertDoesNotExist()
        node("known").assertDoesNotExist()
    }

    @Test fun theServerStaysInViewWhileThePasswordIsTyped() {
        model.bind(phase, "reader")
        val height = mutableStateOf(700.dp)
        val scale = mutableStateOf(1f)
        compose.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.FontScale(scale.value)) {
                TGArchiveTheme { SignInForm(model, phase, FormActions(), false, Modifier.height(height.value)) {} }
            }
        }
        node("password").performScrollTo().performClick()
        // The keyboard takes the lower part of the window.
        for ((window, font) in listOf(340.dp to 1f, 420.dp to 1f, 340.dp to 2f)) {
            compose.runOnIdle { height.value = window; scale.value = font }
            compose.waitForIdle()
            node("password").performTextInput("p")
            compose.waitForIdle()
            assertWhole("password", window)
            assertWhole("passwordServer", window)
            compose.onNodeWithTag("signin.passwordServer", useUnmergedTree = true)
                .assertTextEquals(text(R.string.signin_password_server, phase.server.base))
            compose.runOnIdle { height.value = 700.dp }
            compose.waitForIdle()
        }
    }

    @Test fun anEndedSessionSpeaksOfALinkOnlyToAnArchiveOfALink() {
        fun over(role: Role) = Phase.SignIn(phase.server, reason = EndReason.ENDED, entry = SavedArchive("1", phase.server.base, "reader", role, over = true))
        val shown = mutableStateOf(over(Role.VIEWER))
        compose.setContent { TGArchiveTheme { SignInForm(model, shown.value, FormActions(), false) {} } }
        for ((role, says) in listOf(Role.VIEWER to R.string.api_error_unauthorized, Role.MASTER to R.string.api_error_unauthorized, Role.TOKEN to R.string.signin_notice_link_ended)) {
            compose.runOnIdle { shown.value = over(role) }
            for (message in listOf(R.string.api_error_unauthorized, R.string.signin_notice_link_ended)) {
                compose.onAllNodesWithText(text(message)).assertCountEquals(if (message == says) 1 else 0)
            }
        }
    }
}
