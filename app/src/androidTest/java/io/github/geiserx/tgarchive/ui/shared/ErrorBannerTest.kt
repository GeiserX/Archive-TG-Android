package io.github.geiserx.tgarchive.ui.shared

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.geiserx.tgarchive.R
import io.github.geiserx.tgarchive.api.ApiError
import io.github.geiserx.tgarchive.api.message
import io.github.geiserx.tgarchive.ui.theme.TGArchiveTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ErrorBannerTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun showsTheMessageAndRunsEachAction() {
        var retries = 0
        var dismissals = 0
        compose.setContent {
            TGArchiveTheme(dynamicColor = false) {
                ErrorBanner("Offline", onRetry = { retries++ }, onDismiss = { dismissals++ })
            }
        }
        compose.onNodeWithTag(ErrorBannerTags.MESSAGE).assertTextEquals("Offline")
        compose.onNodeWithTag(ErrorBannerTags.RETRY).assertHasClickAction().performClick()
        compose.onNodeWithTag(ErrorBannerTags.DISMISS).assertHasClickAction().performClick()
        assertEquals(1, retries)
        assertEquals(1, dismissals)
    }

    @Test
    fun offersNoActionTheCallerDidNotPass() {
        compose.setContent {
            TGArchiveTheme(dynamicColor = false) { ErrorBanner("Offline") }
        }
        compose.onNodeWithTag(ErrorBannerTags.MESSAGE).assertIsDisplayed()
        compose.onNodeWithTag(ErrorBannerTags.RETRY).assertDoesNotExist()
        compose.onNodeWithTag(ErrorBannerTags.DISMISS).assertDoesNotExist()
    }

    @Test
    fun atTwiceTheFontSizeRetryMovesUnderTheSentenceAndStaysTappable() {
        compose.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.FontScale(2f)) {
                TGArchiveTheme(dynamicColor = false) {
                    ErrorBanner("The archive server did not answer in time.", onRetry = {}, onDismiss = {})
                }
            }
        }
        val message = compose.onNodeWithTag(ErrorBannerTags.MESSAGE).fetchSemanticsNode().boundsInRoot
        val retry = compose.onNodeWithTag(ErrorBannerTags.RETRY).assertIsDisplayed().fetchSemanticsNode()
        // Stacked: the action row starts below the sentence ends.
        assertTrue("retry ${retry.boundsInRoot} is not under $message", retry.boundsInRoot.top >= message.bottom)
        val minTarget = with(compose.density) { 48.dp.toPx() }
        assertTrue(retry.boundsInRoot.height >= minTarget)
    }

    @Test
    fun aRetryOnlyWhereItCanWorkAndProgressWhileItTries() {
        val error = mutableStateOf<ApiError>(ApiError.Offline)
        val retrying = mutableStateOf(false)
        compose.setContent {
            TGArchiveTheme(dynamicColor = false) {
                Column {
                    ErrorBanner(error.value, onRetry = {})
                    ErrorBanner("Saved login", Modifier.testTag("second"), onRetry = {}, retrying = retrying.value)
                }
            }
        }
        compose.onAllNodesWithTag(ErrorBannerTags.RETRY).assertCountEquals(2)
        compose.runOnIdle { error.value = ApiError.WrongCredentials; retrying.value = true }
        compose.onNodeWithTag(ErrorBannerTags.RETRY).assertDoesNotExist()
        compose.onNodeWithTag(ErrorBannerTags.RETRYING).assertIsDisplayed()
    }

    @Test
    fun aRetryWaitsForAsLongAsTheServerAsked() {
        // The clock of the test, so nothing here waits for real.
        val clock = compose.mainClock
        val error = ApiError.TooManyRequests(until = clock.currentTime + 90_000)
        var retries = 0
        var dismissals = 0
        compose.setContent {
            TGArchiveTheme(dynamicColor = false) {
                ErrorBanner(error, onRetry = { retries++ }, onDismiss = { dismissals++ }, elapsed = { clock.currentTime })
            }
        }
        val retry = compose.onNodeWithTag(ErrorBannerTags.RETRY)
        retry.assertIsNotEnabled().performClick()
        clock.advanceTimeBy(80_000)
        retry.assertIsNotEnabled().performClick()
        assertEquals("the server asked for a pause", 0, retries)
        compose.onNodeWithTag(ErrorBannerTags.DISMISS).performClick()
        assertEquals(1, dismissals)
        // The wait ends by itself, with no other change on the screen.
        clock.advanceTimeBy(11_000)
        retry.assertIsEnabled().performClick()
        assertEquals(1, retries)
    }

    @Test
    fun theServerPageAndTheRestNameTheirOwnCause() {
        val seen = mutableMapOf<String, String>()
        compose.setContent {
            seen["page offline"] = ApiError.Offline.message(connecting = true)
            seen["page slow"] = ApiError.Timeout.message(connecting = true)
            seen["no https"] = ApiError.NoHttps.message(connecting = true)
            seen["offline"] = ApiError.Offline.message()
            seen["server"] = ApiError.Http(502).message()
            seen["other"] = ApiError.Http(418).message()
        }
        compose.waitForIdle()
        val text = InstrumentationRegistry.getInstrumentation().targetContext
        assertEquals(mapOf(
            "page offline" to text.getString(R.string.connect_error_offline),
            "page slow" to text.getString(R.string.connect_error_timed_out),
            "no https" to text.getString(R.string.connect_error_no_https),
            "offline" to text.getString(R.string.api_error_offline),
            "server" to text.getString(R.string.api_error_server, 502),
            "other" to text.getString(R.string.api_error_status, 418),
        ), seen)
    }
}
