package io.github.geiserx.tgarchive.api

sealed interface ApiError {
    data object InvalidServer : ApiError
    data object WrongServer : ApiError
    data object HttpsRequired : ApiError
    data object LocalNetworkDenied : ApiError
    data object SetupRequired : ApiError
    data object ProxyAuth : ApiError
    data object InvalidRequest : ApiError
    data object WrongCredentials : ApiError
    data object InvalidLink : ApiError
    data object DifferentServer : ApiError
    data object SessionEnded : ApiError
    data object AccessDenied : ApiError
    data object DownloadsDisabled : ApiError
    data object NotFound : ApiError
    data object RateLimited : ApiError
    data object DatabaseUnavailable : ApiError
    data object Timeout : ApiError
    data object Tls : ApiError
    data object Offline : ApiError
    data object Decoding : ApiError
    data object Storage : ApiError
    data class Http(val status: Int) : ApiError
}

// Never retain a response body, exception message, URL or credentials in a diagnostic.
class ArchiveException(val error: ApiError) : Exception(error.toString())
