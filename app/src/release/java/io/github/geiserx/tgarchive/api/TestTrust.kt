package io.github.geiserx.tgarchive.api

import okhttp3.OkHttpClient

/** Release builds: certificates are checked against the system trust anchors only (see the debug twin). */
internal object TestTrust {
    @Suppress("UNUSED_PARAMETER")
    fun apply(builder: OkHttpClient.Builder) = Unit
}
