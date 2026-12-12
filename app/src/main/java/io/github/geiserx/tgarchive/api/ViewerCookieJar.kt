package io.github.geiserx.tgarchive.api

import io.github.geiserx.tgarchive.session.ServerAddress
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl

// SessionStore persists the verified cookie atomically with its server and permissions.
internal class ViewerCookieJar(
    private val server: ServerAddress,
    initial: Cookie? = null,
    private val now: () -> Long = System::currentTimeMillis,
) : CookieJar {
    @Volatile private var current: Cookie? = initial
    @Volatile var requiresHttps: Boolean = false
        private set
    @Volatile private var enabled = true

    val cookie: Cookie? get() = current?.takeIf { it.expiresAt > now() }

    @Synchronized
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (!enabled || !server.contains(url)) return
        val incoming = cookies.lastOrNull { it.name == "viewer_auth" } ?: return
        requiresHttps = incoming.secure && !server.url.isHttps
        current = incoming.takeIf { !requiresHttps && it.value.isNotEmpty() && it.expiresAt > now() }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> =
        listOfNotNull(cookie?.takeIf { server.contains(url) && it.matches(url) })

    @Synchronized
    fun disable() {
        enabled = false
        current = null
    }
}
