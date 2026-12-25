package io.github.geiserx.tgarchive.api

import java.io.IOException
import java.io.InterruptedIOException
import java.net.UnknownHostException
import java.security.cert.CertificateException
import javax.net.ssl.SSLException
import javax.net.ssl.SSLPeerUnverifiedException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

internal enum class Operation { GET, CHECK, PASSWORD, TOKEN, LOGOUT }
internal class PublicAddress : UnknownHostException()

internal fun IOException.failure() = when (this) {
    is PublicAddress -> ApiError.HttpsRequired
    is InterruptedIOException -> ApiError.Timeout
    // Only a refused certificate is one. Any other TLS failure means that nothing speaks https there.
    is SSLException -> if (this is SSLPeerUnverifiedException || generateSequence<Throwable>(this) { it.cause }.take(8).any { it is CertificateException }) {
        ApiError.Tls
    } else ApiError.Offline
    else -> ApiError.Offline
}

internal fun statusError(status: Int, operation: Operation, body: String): ApiError = when (status) {
    400, 422 -> ApiError.InvalidRequest
    401 -> when (operation) {
        Operation.PASSWORD -> ApiError.WrongCredentials
        Operation.TOKEN -> ApiError.InvalidLink
        else -> ApiError.SessionEnded
    }
    403 -> ApiError.AccessDenied
    404 -> if (operation == Operation.CHECK) ApiError.WrongServer else ApiError.NotFound
    429 -> ApiError.RateLimited
    500, 503 -> {
        val detail = try {
            val json = ArchiveDecoder.json.parseToJsonElement(body) as? JsonObject
            (json?.get("detail") as? JsonPrimitive)?.content
        } catch (_: IllegalArgumentException) {
            null
        }
        when {
            detail?.contains("not configured", ignoreCase = true) == true -> ApiError.SetupRequired
            status == 503 || detail == "Database not available" -> ApiError.DatabaseUnavailable
            else -> ApiError.Http(status)
        }
    }
    else -> ApiError.Http(status)
}
