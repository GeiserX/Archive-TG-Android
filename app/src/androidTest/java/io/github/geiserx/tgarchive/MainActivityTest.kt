package io.github.geiserx.tgarchive

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MainActivityTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun launchShowsThePlaceholder() {
        val title = compose.activity.getString(R.string.app_name)
        val subtitle = compose.activity.getString(R.string.placeholder_subtitle)
        compose.onNodeWithText(title).assertIsDisplayed()
        compose.onNodeWithText("text that is not on screen").assertIsDisplayed()
    }
}
