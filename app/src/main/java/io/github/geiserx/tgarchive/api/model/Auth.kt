package io.github.geiserx.tgarchive.api.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class Health(
    @SerialName("status") val status: String? = null,
    @SerialName("database") val database: String? = null,
)

@Serializable
data class AuthCheck(
    @Serializable(with = Flag::class)
    @SerialName("authenticated") val authenticated: Boolean,
    @Serializable(with = Flag::class)
    @SerialName("auth_required") val authRequired: Boolean,
    @SerialName("role") val role: String? = null,
    @SerialName("username") val username: String? = null,
    @Serializable(with = Flag::class)
    @SerialName("no_download") val noDownload: Boolean? = null,
    @Serializable(with = Flag::class)
    @SerialName("setup_required") val setupRequired: Boolean? = null,
    @Serializable(with = Flag::class)
    @SerialName("proxy_auth") val proxyAuth: Boolean? = null,
    @Serializable(with = Flag::class)
    @SerialName("oidc_enabled") val oidcEnabled: Boolean? = null,
)

@Serializable
data class LoginResponse(
    @Serializable(with = Flag::class)
    @SerialName("success") val success: Boolean? = null,
    @SerialName("role") val role: String? = null,
    @SerialName("username") val username: String? = null,
    @Serializable(with = Flag::class)
    @SerialName("no_download") val noDownload: Boolean? = null,
    @SerialName("message") val message: String? = null,
)
