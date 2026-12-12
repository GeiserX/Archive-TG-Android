package io.github.geiserx.tgarchive.feature.chats

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.geiserx.tgarchive.R
import io.github.geiserx.tgarchive.api.ApiError

/**
 * The sentence a list's error banner shows for [this].
 *
 * A stand-in for lane A's `ApiError.message()` (`api/ApiErrorMessage.kt`,
 * PR #12), with the same keys, until that PR lands; then the lists call it
 * and this file goes.
 */
@Composable
internal fun ApiError.listMessage(): String {
    if (this is ApiError.Http) return stringResource(R.string.api_error_server, status)
    return stringResource(
        when (this) {
            ApiError.InvalidServer -> R.string.session_error_invalid_address
            ApiError.WrongServer -> R.string.api_error_not_an_archive_server
            ApiError.HttpsRequired -> R.string.api_error_https_required
            ApiError.LocalNetworkDenied -> R.string.local_network_permission_explanation
            ApiError.SetupRequired -> R.string.api_error_setup_required
            ApiError.ProxyAuth -> R.string.session_error_proxy_auth_unsupported
            ApiError.InvalidRequest -> R.string.api_error_bad_request
            ApiError.WrongCredentials -> R.string.session_error_wrong_credentials
            ApiError.InvalidLink -> R.string.session_error_invalid_link
            ApiError.DifferentServer -> R.string.signin_change_server
            ApiError.SessionEnded -> R.string.api_error_unauthorized
            ApiError.AccessDenied -> R.string.api_error_access_denied
            ApiError.DownloadsDisabled -> R.string.api_error_forbidden
            ApiError.NotFound -> R.string.api_error_not_found
            ApiError.RateLimited -> R.string.api_error_rate_limited
            ApiError.DatabaseUnavailable -> R.string.api_error_server_unavailable
            ApiError.Timeout -> R.string.api_error_timed_out
            ApiError.Tls -> R.string.api_error_certificate
            ApiError.Offline -> R.string.api_error_offline
            ApiError.Decoding, ApiError.Storage -> R.string.api_error_decoding
            is ApiError.Http -> error("Handled above")
        },
    )
}
