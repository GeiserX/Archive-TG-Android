package io.github.geiserx.tgarchive.api.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// Consume the whole element before trying a fallible child. A failure on a streaming
// decoder would otherwise leave its parent partway through a nested object.
internal fun <T : Any> Json.tryDecode(type: KSerializer<T>, value: JsonElement): T? =
    try {
        decodeFromJsonElement(type, value)
    } catch (_: IllegalArgumentException) {
        null
    }

internal open class OptionalField<T : Any>(private val type: KSerializer<T>) :
    KSerializer<T?> by type.nullable {
    override fun deserialize(decoder: Decoder): T? {
        val input = decoder as JsonDecoder
        return input.json.tryDecode(type, input.decodeJsonElement())
    }
}

internal open class OptionalList<T : Any>(private val item: KSerializer<T>) :
    KSerializer<List<T>?> by ListSerializer(item).nullable {
    override fun deserialize(decoder: Decoder): List<T>? {
        val input = decoder as JsonDecoder
        val rows = input.decodeJsonElement() as? JsonArray ?: return null
        return rows.mapNotNull { input.json.tryDecode(item, it) }
    }
}

internal object OptionalTimestamp : OptionalField<java.time.Instant>(Timestamp)
internal object OptionalPreview : OptionalField<Preview>(Preview.serializer())
internal object OptionalRaw : OptionalField<RawData>(RawData.serializer())
internal object OptionalGeoPoint : OptionalField<GeoPoint>(GeoPoint.serializer())
internal object OptionalVenue : OptionalField<Venue>(Venue.serializer())
internal object OptionalLiveLocation : OptionalField<LiveLocation>(LiveLocation.serializer())
internal object OptionalContact : OptionalField<Contact>(Contact.serializer())
internal object OptionalPoll : OptionalField<Poll>(Poll.serializer())
internal object OptionalSticker : OptionalField<Sticker>(Sticker.serializer())
internal object OptionalForwardOrigin : OptionalField<ForwardOrigin>(ForwardOrigin.serializer())
internal object OptionalWebpage : OptionalField<Webpage>(Webpage.serializer())
internal object OptionalSnapshots : OptionalField<Snapshots>(Snapshots.serializer())
internal object OptionalPollSnapshot : OptionalField<Snapshot<Poll>>(Snapshot.serializer(Poll.serializer()))
internal object OptionalWebSnapshot : OptionalField<Snapshot<Webpage>>(Snapshot.serializer(Webpage.serializer()))
internal object OptionalTranscript : OptionalField<Transcript>(Transcript.serializer())
internal object Transcripts : OptionalList<Transcript>(Transcript.serializer())
internal object Entities : OptionalList<Entity>(Entity.serializer())
internal object Reactions : OptionalList<Reaction>(Reaction.serializer())
internal object RemovedReactions : OptionalList<RemovedReaction>(RemovedReaction.serializer())
internal object ReactionHistory : OptionalList<ReactionState>(ReactionState.serializer())
internal object Positions : OptionalList<Position>(Position.serializer())
internal object PollAnswers : OptionalList<PollAnswer>(PollAnswer.serializer())
internal object OptionalPollResults : OptionalField<PollResults>(PollResults.serializer())
internal object PollOptionResults : OptionalList<PollOptionResult>(PollOptionResult.serializer())

/**
 * An attachment with a field that does not decode keeps its message (iOS
 * decodes the whole media branch with try?). The kind and file name still
 * show, but nothing else the row says is trusted: no key and not downloaded,
 * so the attachment shows as unavailable and makes no request.
 */
internal object OptionalMedia : KSerializer<MessageMedia?> by MessageMedia.serializer().nullable {
    override fun deserialize(decoder: Decoder): MessageMedia? {
        val input = decoder as JsonDecoder
        val value = input.decodeJsonElement()
        input.json.tryDecode(MessageMedia.serializer(), value)?.let { return it }
        val row = value as? JsonObject ?: return null
        fun text(name: String) = (row[name] as? JsonPrimitive)?.takeIf { it.isString }?.content
        val type = text("type")
        val name = text("file_name")
        // Nothing to show: no attachment at all, so a raw_data card (poll, place, contact) can draw instead.
        if (type == null && name == null) return null
        return MessageMedia(type = type, fileName = name)
    }
}
