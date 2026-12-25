package io.github.geiserx.tgarchive.session

import io.github.geiserx.tgarchive.api.ApiError
import io.github.geiserx.tgarchive.api.ArchiveException
import java.net.InetAddress
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

class ServerAddress private constructor(val url: HttpUrl) {
    val base: String = url.toString().trimEnd('/')
    val host: String = url.host

    /** The host as a reader knows it, with a port that is not the usual one. */
    val name: String = base.substringAfter("://").substringBefore('/')
    val prefix: String = url.encodedPath.trimEnd('/')
    val isLocal: Boolean = localHost(host)

    fun contains(other: HttpUrl): Boolean =
        other.scheme == url.scheme && other.host == host && other.port == url.port &&
            other.username.isEmpty() && other.password.isEmpty() &&
            other.encodedPath.startsWith("$prefix/")

    companion object {
        private val scheme = Regex("(?i)^https?://")
        private val literal = Regex("[0-9.]+")
        private fun invalid(): Nothing = throw ArchiveException(ApiError.InvalidServer)

        fun parse(input: String): ServerAddress {
            val text = input.trim()
            if (text.isEmpty() || text.any { it.isWhitespace() || it.isISOControl() || it == '\\' }) invalid()
            val address = text.substringBefore('#').substringBefore('?')
            val rest = when {
                scheme.containsMatchIn(address) -> address.replaceFirst(scheme, "")
                "://" in address -> invalid()
                else -> address
            }
            val authority = rest.substringBefore('/').substringAfterLast('@')
            if (authority.isEmpty() || authority.endsWith(':')) invalid()
            val url = (if (scheme.containsMatchIn(address)) address else "https://$address")
                .toHttpUrlOrNull() ?: invalid()
            val server = ServerAddress(url.newBuilder().username("").password("")
                .encodedPath(url.encodedPath.trimEnd('/').ifEmpty { "/" }).build())
            if (!url.isHttps && !server.isLocal) throw ArchiveException(ApiError.HttpsRequired)
            return server
        }

        private fun localHost(host: String): Boolean {
            val name = host.removeSuffix(".")
            if (':' in name || literal.matches(name)) {
                return try {
                    isLocalAddress(InetAddress.getByName(name))
                } catch (_: java.net.UnknownHostException) {
                    false
                }
            }
            return '.' !in name || name.endsWith(".local") || name.endsWith(".lan") ||
                name.endsWith(".home.arpa")
        }

        internal fun isLocalAddress(address: InetAddress): Boolean =
            address.isLoopbackAddress || address.isSiteLocalAddress || address.isLinkLocalAddress ||
                (address.address.size == 16 && (address.address[0].toInt() and 0xfe) == 0xfc)
    }
}
