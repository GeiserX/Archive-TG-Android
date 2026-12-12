package io.github.geiserx.tgarchive.feature.signin

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.geiserx.tgarchive.R
import io.github.geiserx.tgarchive.api.ApiError
import io.github.geiserx.tgarchive.api.message
import io.github.geiserx.tgarchive.session.*
import io.github.geiserx.tgarchive.ui.shared.ErrorBanner
import io.github.geiserx.tgarchive.ui.theme.ArchiveDimens
import kotlinx.coroutines.launch

@Composable
fun SignInScreen(store: SessionStore, phase: Phase.SignIn, modifier: Modifier = Modifier) {
    val model: SignInViewModel = viewModel()
    val limited by store.rateLimited.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    key(phase) {
        model.bind(phase, store.lastUsername)
        SignInForm(model, phase, store, limited, modifier) {
            model.clear()
            scope.launch { store.changeServer() }
        }
    }
}

@Composable
internal fun SignInForm(
    model: SignInViewModel,
    phase: Phase.SignIn,
    actions: SessionActions,
    limited: Boolean,
    modifier: Modifier = Modifier,
    changeServer: () -> Unit,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val passwordFocus = remember { FocusRequester() }
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current
    val submit: () -> Unit = {
        if (model.canSubmit(limited)) {
            keyboard?.hide()
            model.submit(actions, limited)
        }
    }
    Box(modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = ArchiveDimens.formMaxWidth).fillMaxSize().padding(horizontal = 16.dp)) {
            Column(
                Modifier.weight(1f).fillMaxWidth().onSizeChanged { viewport = it }
                    .verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(stringResource(R.string.signin_title), style = MaterialTheme.typography.headlineMedium)
                Text(stringResource(R.string.signin_server), style = MaterialTheme.typography.labelLarge)
                Text(phase.server.base, style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.signin_server_footer))
                TextButton(onClick = { keyboard?.hide(); changeServer() }, enabled = !model.busy,
                    modifier = Modifier.testTag("signin.changeServer")) {
                    Text(stringResource(R.string.signin_change_server))
                }
                phase.reason?.let {
                    Text(stringResource(when (it) {
                        EndReason.EXPIRED -> R.string.signin_notice_expired
                        EndReason.ENDED -> R.string.api_error_unauthorized
                        EndReason.LOCAL_ONLY -> R.string.signin_notice_local_sign_out
                    }))
                }
                Text(stringResource(R.string.signin_method), style = MaterialTheme.typography.labelLarge)
                PrimaryTabRow(selectedTabIndex = if (model.share) 1 else 0) {
                    Tab(!model.share, { model.share = false }, Modifier.testTag("signin.accountTab"),
                        enabled = !model.busy, text = { Text(stringResource(R.string.signin_method_account)) })
                    Tab(model.share, { model.share = true }, Modifier.testTag("signin.linkTab"),
                        enabled = !model.busy, text = { Text(stringResource(R.string.signin_method_link)) })
                }
                if (model.share) {
                    val available = with(density) { viewport.height.toDp() }.coerceAtLeast(48.dp)
                    ShareLinkField(model, fieldModifier(viewport), available, submit)
                } else {
                    OutlinedTextField(
                        model.username, { model.username = it },
                        modifier = fieldModifier(viewport).testTag("signin.username"),
                        enabled = !model.busy, singleLine = true,
                        label = { Text(stringResource(R.string.signin_username)) },
                        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false,
                            capitalization = KeyboardCapitalization.None, imeAction = ImeAction.Next),
                        keyboardActions = KeyboardActions(onNext = { passwordFocus.requestFocus() }),
                    )
                    PasswordField(model, fieldModifier(viewport).focusRequester(passwordFocus), submit)
                }
                Text(stringResource(R.string.signin_footer_one_session), style = MaterialTheme.typography.bodySmall)
                val error = if (limited) ApiError.RateLimited else model.error
                if (error != null) {
                    val banner = remember { BringIntoViewRequester() }
                    Box(Modifier.bringIntoViewRequester(banner)) {
                        ErrorBanner(error.message(), onRetry = if (model.canSubmit(limited)) submit else null)
                    }
                    LaunchedEffect(error) { banner.bringIntoView() }
                }
            }
            Button(submit, Modifier.fillMaxWidth().padding(vertical = 4.dp).testTag("signin.submit"),
                enabled = model.canSubmit(limited)) {
                if (model.busy) CircularProgressIndicator(Modifier.size(24.dp))
                else Text(stringResource(R.string.signin_submit))
            }
        }
    }
}

// Scroll only on focus or geometry changes. A manual drag never triggers another request.
@Composable
private fun fieldModifier(viewport: IntSize): Modifier {
    val requester = remember { BringIntoViewRequester() }
    var focused by remember { mutableStateOf(false) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val bottom = WindowInsets.ime.getBottom(LocalDensity.current)
    LaunchedEffect(focused, viewport, size, bottom) {
        if (focused && size.height > 0) {
            withFrameNanos { }
            requester.bringIntoView()
        }
    }
    return Modifier.fillMaxWidth().bringIntoViewRequester(requester)
        .onSizeChanged { size = it }.onFocusChanged { focused = it.isFocused }
}
