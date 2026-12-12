package io.github.geiserx.tgarchive.feature.connect

import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.geiserx.tgarchive.api.ApiError
import io.github.geiserx.tgarchive.api.ArchiveException
import io.github.geiserx.tgarchive.session.ServerAddress
import io.github.geiserx.tgarchive.session.SessionActions
import kotlinx.coroutines.launch

class ConnectViewModel : ViewModel() {
    var address by mutableStateOf("")
        private set
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<ApiError?>(null)
        private set
    private var link: String? = null

    fun edit(value: String) {
        if (busy) return
        error = null
        address = value
        link = null
    }

    /** Fills the form from a link. False while a request runs: the link must wait. */
    fun paste(value: String): Boolean {
        if (busy) return false
        edit(value.trim())
        try {
            address = ServerAddress.parse(value).base
            link = value
        } catch (failure: ArchiveException) {
            address = value.substringBefore('#').substringBefore('?')
            error = failure.error
        }
        return true
    }

    fun denied() {
        error = ApiError.LocalNetworkDenied
    }

    fun submit(actions: SessionActions, requestPermission: (() -> Unit)? = null) {
        if (busy || address.isBlank()) return
        val input = link ?: address
        val server = try {
            ServerAddress.parse(input)
        } catch (failure: ArchiveException) {
            error = failure.error
            return
        }
        if (server.isLocal && requestPermission != null) {
            requestPermission()
            return
        }
        perform {
            actions.connect(input)
            address = server.base
        }
    }

    fun perform(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        viewModelScope.launch {
            try {
                action()
                link = null
            } catch (failure: ArchiveException) {
                error = failure.error
            } finally {
                busy = false
            }
        }
    }
}
