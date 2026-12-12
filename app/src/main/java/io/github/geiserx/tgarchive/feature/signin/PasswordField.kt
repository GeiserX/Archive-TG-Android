package io.github.geiserx.tgarchive.feature.signin

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.*
import io.github.geiserx.tgarchive.R
import io.github.geiserx.tgarchive.feature.connect.pastedText

// The String-based field keeps paste and the reveal toggle simple; Compose 1.13 deprecates
// VisualTransformation in favour of SecureTextField + TextFieldState. Moving the sign-in model to
// TextFieldState is tracked as a follow-up; until then the deprecation is accepted here only.
@Suppress("DEPRECATION")
@Composable
internal fun PasswordField(model: SignInViewModel, submit: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    OutlinedTextField(
        value = model.password,
        onValueChange = { model.password = it },
        modifier = modifier.testTag("signin.password"),
        enabled = !model.busy,
        singleLine = true,
        label = { Text(stringResource(R.string.signin_password)) },
        visualTransformation = if (model.reveal) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, capitalization = KeyboardCapitalization.None,
            keyboardType = KeyboardType.Password, imeAction = ImeAction.Go),
        keyboardActions = KeyboardActions(onGo = { submit() }),
    )
    FlowRow(Modifier.fillMaxWidth()) {
        TextButton(onClick = {
            context.pastedText()?.let(model::paste)
        }, enabled = !model.busy, modifier = Modifier.testTag("signin.pastePassword")) {
            Text(stringResource(android.R.string.paste))
        }
        TextButton(onClick = { model.reveal = !model.reveal },
            enabled = !model.busy, modifier = Modifier.testTag("signin.reveal")) {
            Text(stringResource(if (model.reveal) R.string.signin_password_hide else R.string.signin_password_show))
        }
    }
    Text(stringResource(R.string.signin_password_footer), style = MaterialTheme.typography.bodySmall)
}
