package io.github.geiserx.tgarchive.feature.signin

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import io.github.geiserx.tgarchive.R
import io.github.geiserx.tgarchive.feature.connect.pastedText

@Composable
internal fun ShareLinkField(model: SignInViewModel, height: Dp, submit: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    OutlinedTextField(
        value = model.token,
        onValueChange = { model.token = it },
        modifier = modifier.heightIn(max = height).testTag("signin.token"),
        enabled = !model.busy,
        minLines = 1,
        maxLines = 4,
        label = { Text(stringResource(R.string.signin_token)) },
        shape = MaterialTheme.shapes.medium,
        placeholder = { Text(stringResource(R.string.signin_token_prompt)) },
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, capitalization = KeyboardCapitalization.None,
            keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
        keyboardActions = KeyboardActions(onGo = { submit() }),
    )
    TextButton(onClick = { context.pastedText()?.let(model::paste) },
        enabled = !model.busy, modifier = Modifier.testTag("signin.pasteToken")) {
        Text(stringResource(android.R.string.paste))
    }
}

@Composable
internal fun ShareLinkHelp() {
    Text(
        stringResource(R.string.signin_token_footer), style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
