package io.github.geiserx.tgarchive.ui.shared

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.requestFocus
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.geiserx.tgarchive.R
import io.github.geiserx.tgarchive.ui.theme.ArchiveTheme

/**
 * The one search field: filled, with no outline or underline.
 *
 * A text field opens the keyboard whenever it gets the focus, and Android gives
 * the focus to the first field it finds when a window is new or loses its
 * focused view. So on touch the field refuses the focus until the reader asks
 * for it: a press, the X, or TalkBack. Arrow keys reach it as before.
 */
@Composable
fun SearchField(
    value: String,
    onChange: (String) -> Unit,
    prompt: String,
    clearLabel: String,
    clearTag: String,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val view = LocalView.current
    var asked by remember { mutableStateOf(false) }
    TextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
            .focusRequester(focus)
            // The view's own answer at that moment: a value kept in the composition can be old after a recreation.
            .focusProperties { canFocus = asked || !view.isInTouchMode }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val _ = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    asked = true
                }
            }
            .semantics {
                onClick {
                    asked = true
                    focus.requestFocus()
                    keyboard?.show()
                    true
                }
                requestFocus {
                    asked = true
                    focus.requestFocus()
                    true
                }
            }
            .then(modifier),
        placeholder = { Text(prompt, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(painterResource(R.drawable.ic_chats_search), contentDescription = null) },
        trailingIcon = if (value.isEmpty()) null else {
            {
                IconButton(
                    onClick = {
                        onChange("")
                        asked = true
                        // Clearing means typing something else: keep the caret and the keyboard.
                        focus.requestFocus()
                        keyboard?.show()
                    },
                    modifier = Modifier.testTag(clearTag),
                ) {
                    Icon(painterResource(R.drawable.ic_close), clearLabel)
                }
            }
        },
        singleLine = true,
        shape = CircleShape,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = ArchiveTheme.colors.field,
            unfocusedContainerColor = ArchiveTheme.colors.field,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
        ),
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Search,
        ),
        keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
    )
}
