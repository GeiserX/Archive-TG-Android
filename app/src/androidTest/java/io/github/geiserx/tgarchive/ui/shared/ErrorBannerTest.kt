package io.github.geiserx.tgarchive.ui.shared

import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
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
}
