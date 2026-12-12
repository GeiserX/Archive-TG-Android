package io.github.geiserx.tgarchive

import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.geiserx.tgarchive.ui.navigation.RootTags
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MainActivityTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun aFreshInstallRestoresNothingAndShowsConnect() {
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithTag(RootTags.CONNECT).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag(RootTags.CONNECT).assertIsDisplayed()
        compose.onNodeWithTag(RootTags.READY).assertDoesNotExist()
    }
}
