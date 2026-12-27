package io.github.geiserx.tgarchive.feature.connect

import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.geiserx.tgarchive.api.ApiError
import io.github.geiserx.tgarchive.api.ArchiveException
import io.github.geiserx.tgarchive.api.showingRetry
import io.github.geiserx.tgarchive.session.ServerAddress
import io.github.geiserx.tgarchive.session.SessionActions
import java.net.InetAddress
import java.net.UnknownHostException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Dns

class ConnectViewModel(
    private val resolve: suspend (String) -> List<InetAddress> = { host ->
        withContext(Dispatchers.IO) { Dns.SYSTEM.lookup(host) }
    },
) : ViewModel() {
    var address by mutableStateOf("")
        private set
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<ApiError?>(null)
        private set
    // A lookup can outlive the activity that started it. Let the current form launch the prompt.
    var permissionPending by mutableStateOf(false)
    private var link by mutableStateOf<String?>(null)
    private var job: Job? = null

    /** The form holds a share link, so Continue goes on with it. */
    val hasLink: Boolean get() = link != null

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
        runBusy {
            if (requestPermission != null && (server.isLocal || resolvesLocally(server.host))) {
                requestPermission()
                return@runBusy
            }
            try {
                actions.connect(input)
            } catch (failure: ArchiveException) {
                // Never tried over http instead: a password would then go unprotected without the reader's choice.
                val guessed = "://" !in input.substringBefore('#').substringBefore('?')
                if (guessed && server.isLocal && (failure.error == ApiError.Offline || failure.error == ApiError.Timeout)) {
                    throw ArchiveException(ApiError.NoHttps)
                }
                throw failure
            }
            address = server.base
            link = null
        }
    }

    /**
     * True when [host] resolves to a local address on this device. A name the
     * device cannot resolve itself (offline, or reachable only through a
     * configured proxy, which https connections use) has no local address to
     * ask for: the connection then runs and reports its own result.
     */
    private suspend fun resolvesLocally(host: String): Boolean = try {
        resolve(host).any { ServerAddress.isLocalAddress(it) }
    } catch (_: UnknownHostException) {
        false
    }

    /** Ends a request that runs. A login it made already is released by the session store. */
    fun stop() { job?.cancel() }

    /** The reader leaves the form: nothing of it may be there, ready to send, the next time it shows. */
    fun clear() {
        stop()
        // What still comes from that request belongs to nobody.
        job = null
        busy = false
        address = ""
        link = null
        error = null
        permissionPending = false
    }

    fun perform(action: suspend () -> Unit) = runBusy {
        action()
        link = null
    }

    private fun runBusy(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        val retry = error != null
        error = null
        // Started after [job] knows it: on the main thread it runs at once.
        val request = viewModelScope.launch(start = CoroutineStart.LAZY) {
            val own = coroutineContext.job
            try {
                showingRetry(retry) { action() }
            } catch (failure: ArchiveException) {
                if (job === own) error = failure.error
            } finally {
                if (job === own) busy = false
            }
        }
        job = request
        request.start()
    }
}
