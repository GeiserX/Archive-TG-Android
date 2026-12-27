package io.github.geiserx.tgarchive.feature.signin

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.*
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.geiserx.tgarchive.api.ApiError
import io.github.geiserx.tgarchive.api.ArchiveException
import io.github.geiserx.tgarchive.api.showingRetry
import io.github.geiserx.tgarchive.session.Phase
import io.github.geiserx.tgarchive.session.Role
import io.github.geiserx.tgarchive.session.SessionActions
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal fun atEnd(text: String) = TextFieldValue(text, TextRange(text.length))

class SignInViewModel : ViewModel() {
    /** What this was filled in for. It goes with a submit, so it can reach no other server. */
    private var form: Phase.SignIn? = null
    private var job: Job? = null
    var username by mutableStateOf("")
    val password = TextFieldState()
    var token by mutableStateOf(TextFieldValue())
    var lastPaste by mutableIntStateOf(0)
        private set

    fun paste(value: String) {
        if (share) token = atEnd(value) else password.setTextAndPlaceCursorAtEnd(value)
        lastPaste++
    }

    var reveal by mutableStateOf(false)
    var share by mutableStateOf(false)
        private set

    /** Switches between Account and Share link. An error belongs to the way that failed; too many attempts count for both. */
    fun choose(link: Boolean) {
        if (link != share && error != ApiError.RateLimited) error = null
        share = link
    }

    /** Fills in a share link from another app. */
    fun open(link: String) {
        choose(link = true)
        paste(link)
    }

    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<ApiError?>(null)
        private set

    fun bind(phase: Phase.SignIn, lastUsername: String?) {
        if (phase.form === form?.form) return
        clear()
        form = phase
        // A login that has to sign in again is the one to fill in, by its own way in.
        val link = phase.entry?.role == Role.TOKEN
        username = (if (phase.entry == null) lastUsername else phase.entry.username.takeIf { !link }).orEmpty()
        share = phase.prefilledToken != null || link
        token = atEnd(phase.prefilledToken.orEmpty())
        error = null
    }

    fun canSubmit(limited: Boolean) = !busy && !limited &&
        if (share) token.text.isNotBlank() else username.isNotBlank() && password.text.isNotEmpty()

    fun submit(actions: SessionActions, limited: Boolean) {
        val form = form ?: return
        if (!canSubmit(limited)) return
        val retry = error != null
        error = null
        busy = true
        job = viewModelScope.launch {
            try {
                showingRetry(retry) {
                    if (share) actions.signInWithToken(form, token.text.trim())
                    else actions.signIn(form, username.trim(), password.text.toString())
                }
                clear()
            } catch (failure: ArchiveException) {
                error = failure.error
            } finally {
                busy = false
            }
        }
    }

    /** Ends a sign-in that runs. A login it made already is released by the session store. */
    fun stop() { job?.cancel() }

    fun clear() {
        form = null
        reveal = false
        password.clearText()
        token = TextFieldValue()
    }

    override fun onCleared() = clear()
}
