package io.github.geiserx.tgarchive.ui.shared

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import io.github.geiserx.tgarchive.ui.theme.TGArchiveTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** The field both searches use. */
class SearchFieldTest {
    @get:Rule val compose = createComposeRule()

    @Test fun clearingKeepsTheCaretAndTheKeyboard() {
        var text by mutableStateOf("walk")
        var shown = 0
        val elsewhere = FocusRequester()
        val keyboard = object : SoftwareKeyboardController {
            override fun show() { shown++ }
            override fun hide() = Unit
        }
        compose.setContent {
            CompositionLocalProvider(LocalSoftwareKeyboardController provides keyboard) {
                TGArchiveTheme(dynamicColor = false) {
                    Column {
                        Box(Modifier.size(48.dp).focusRequester(elsewhere).focusable())
                        SearchField(text, { text = it }, "Search", "Clear", "clear", onSubmit = {}, modifier = Modifier.testTag("field"))
                    }
                }
            }
        }
        // After a search: the words are there, the focus is elsewhere. Android 8 gives a cleared focus back to the first field.
        compose.runOnIdle { elsewhere.requestFocus(); shown = 0 }
        compose.onNodeWithTag("field").assertIsNotFocused()
        compose.onNodeWithTag("clear").performClick()
        compose.onNodeWithTag("field").assertIsFocused()
        compose.runOnIdle {
            assertEquals("", text)
            assertEquals(1, shown)
        }
    }
}
