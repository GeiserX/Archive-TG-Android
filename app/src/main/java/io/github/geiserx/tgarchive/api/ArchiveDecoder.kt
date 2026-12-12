package io.github.geiserx.tgarchive.api

import io.github.geiserx.tgarchive.api.model.Message
import io.github.geiserx.tgarchive.api.model.tryDecode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray

object ArchiveDecoder {
    val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        coerceInputValues = true
    }

    inline fun <reified T> decode(body: String): T = try {
        json.decodeFromString<T>(body)
    } catch (_: IllegalArgumentException) {
        throw ArchiveException(ApiError.Decoding)
    }

    fun messages(body: String): MessagePage {
        val array = decode<JsonArray>(body)
        val messages = array.mapNotNull { json.tryDecode(Message.serializer(), it) }
        return MessagePage(messages, array.size - messages.size)
    }
}
