package io.github.geiserx.tgarchive.api

import okhttp3.OkHttpClient

/**
 * Debug builds only: lets an instrumented test make the app's HTTP clients
 * trust its own local HTTPS server, with a certificate made at test time.
 * Release builds compile the no-op twin in `src/release`, so nothing there can
 * change how the app checks certificates.
 */
internal object TestTrust {
    @Volatile var configure: ((OkHttpClient.Builder) -> Unit)? = null

    fun apply(builder: OkHttpClient.Builder) {
        configure?.invoke(builder)
    }
}
