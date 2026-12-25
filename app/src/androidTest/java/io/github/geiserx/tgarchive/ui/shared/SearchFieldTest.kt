package io.github.geiserx.tgarchive.ui.shared

import android.view.View
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.test.platform.app.InstrumentationRegistry
import io.github.geiserx.tgarchive.ui.theme.TGArchiveTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** The field both searches use. */
class SearchFieldTest {
    @get:Rule val compose = createComposeRule()

    /** Android hands the focus to a window's first field; only the reader may open the keyboard. */
    @Test fun onlyTheReaderPutsTheCaretInTheField() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(true)
        lateinit var view: View
        compose.setContent {
            view = LocalView.current
            TGArchiveTheme(dynamicColor = false) {
                SearchField("", {}, "Search", "Clear", "clear", onSubmit = {}, modifier = Modifier.testTag("field"))
            }
        }
        val field = compose.onNodeWithTag("field")
        compose.runOnIdle {
            view.clearFocus()
            view.requestFocus()
        }
        field.assertIsNotFocused()
        // What TalkBack's double tap does.
        field.performSemanticsAction(SemanticsActions.OnClick)
        field.assertIsFocused()
    }

    @Test fun aTapPutsTheCaretInTheField() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(true)
        compose.setContent {
            TGArchiveTheme(dynamicColor = false) {
                SearchField("", {}, "Search", "Clear", "clear", onSubmit = {}, modifier = Modifier.testTag("field"))
            }
        }
        compose.onNodeWithTag("field").assertIsNotFocused()
        compose.onNodeWithTag("field").performClick()
        compose.onNodeWithTag("field").assertIsFocused()
    }

    /** A tap counts once: after the reader left the field, a closed dialog or a returning window opens no keyboard. */
    @Test fun afterTheReaderLeftNothingBringsTheCaretBack() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(true)
        lateinit var view: View
        lateinit var focus: FocusManager
        var dialog by mutableStateOf(false)
        compose.setContent {
            view = LocalView.current
            focus = LocalFocusManager.current
            TGArchiveTheme(dynamicColor = false) {
                SearchField("walk", {}, "Search", "Clear", "clear", onSubmit = {}, modifier = Modifier.testTag("field"))
                if (dialog) Dialog(onDismissRequest = {}) { Box(Modifier.size(48.dp).testTag("dialog")) }
            }
        }
        val field = compose.onNodeWithTag("field")
        field.performClick()
        field.assertIsFocused()
        compose.runOnIdle { focus.clearFocus() }
        field.assertIsNotFocused()
        compose.runOnIdle { dialog = true }
        compose.onNodeWithTag("dialog").assertExists()
        compose.runOnIdle { dialog = false }
        compose.onNodeWithTag("dialog").assertDoesNotExist()
        compose.runOnIdle {
            view.clearFocus()
            view.requestFocus()
        }
        field.assertIsNotFocused()
        // The next tap works again.
        field.performClick()
        field.assertIsFocused()
    }

    @Test fun aScrollThatStartsOnTheFieldIsNoTap() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(true)
        lateinit var view: View
        compose.setContent {
            view = LocalView.current
            TGArchiveTheme(dynamicColor = false) {
                Box(Modifier.size(320.dp, 480.dp)) {
                    SearchField("", {}, "Search", "Clear", "clear", onSubmit = {}, modifier = Modifier.testTag("field"))
                }
            }
        }
        val field = compose.onNodeWithTag("field")
        field.performTouchInput { swipe(center, center + Offset(0f, 200.dp.toPx())) }
        field.assertIsNotFocused()
        compose.runOnIdle {
            view.clearFocus()
            view.requestFocus()
        }
        field.assertIsNotFocused()
    }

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
