package io.github.geiserx.tgarchive.api

import io.github.geiserx.tgarchive.session.ServerAddress
import okhttp3.HttpUrl

internal class Endpoint(private val server: ServerAddress) {
    fun path(vararg parts: String): HttpUrl {
        val builder = server.url.newBuilder()
        for (part in parts) {
            if (part.isBlank() || part == "." || part == "..") throw ArchiveException(ApiError.InvalidRequest)
            builder.addPathSegment(part)
        }
        return builder.build()
    }

    fun source(request: MediaRequest): MediaSource = try {
        MediaSource.Remote(when (request) {
            is MediaRequest.Original -> path("media", request.ref, request.key)
            is MediaRequest.Thumb -> path("media", "thumb", request.size.toString(), request.ref, request.key)
            is MediaRequest.Avatar -> request.messageId?.let {
                path("media", "avatar", request.ref, it.toString())
            } ?: path("media", "avatar", request.ref)
        })
    } catch (_: ArchiveException) {
        MediaSource.Missing
    }
}

internal fun HttpUrl.query(vararg parameters: Pair<String, Any?>): HttpUrl =
    newBuilder().apply {
        for ((key, value) in parameters) if (value != null) addQueryParameter(key, value.toString())
    }.build()
