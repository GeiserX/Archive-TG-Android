package io.github.geiserx.tgarchive.api.model

import java.time.Instant
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class RawData(
    @Serializable(with = Entities::class)
    @SerialName("entities") val entities: List<Entity>? = null,
    @SerialName("forward_from_name") val forwardFromName: String? = null,
    @Serializable(with = OpaqueKey::class)
    @SerialName("grouped_id") val groupedId: String? = null,
    @Serializable(with = OptionalGeoPoint::class)
    @SerialName("geo") val geo: GeoPoint? = null,
    @Serializable(with = OptionalVenue::class)
    @SerialName("venue") val venue: Venue? = null,
    @Serializable(with = OptionalLiveLocation::class)
    @SerialName("geo_live") val geoLive: LiveLocation? = null,
    @Serializable(with = OptionalContact::class)
    @SerialName("contact") val contact: Contact? = null,
    @Serializable(with = OptionalPoll::class)
    @SerialName("poll") val poll: Poll? = null,
    @SerialName("service_type") val serviceType: String? = null,
    @SerialName("action_type") val actionType: String? = null,
    @SerialName("new_title") val newTitle: String? = null,
    @Serializable(with = OptionalSticker::class)
    @SerialName("sticker") val sticker: Sticker? = null,
    @Serializable(with = OptionalForwardOrigin::class)
    @SerialName("forward_origin") val forwardOrigin: ForwardOrigin? = null,
    @SerialName("post_author") val postAuthor: String? = null,
    @Serializable(with = OptionalWebpage::class)
    @SerialName("webpage") val webpage: Webpage? = null,
)

@Serializable
data class ForwardOrigin(
    @Serializable(with = IntegerId::class)
    @SerialName("chat_id") val chatId: Long? = null,
    @Serializable(with = IntegerId::class)
    @SerialName("message_id") val messageId: Long? = null,
)

@Serializable
data class Webpage(
    @SerialName("url") val url: String? = null,
    @SerialName("site_name") val siteName: String? = null,
    @SerialName("title") val title: String? = null,
    @SerialName("description") val description: String? = null,
)

@Serializable
data class Entity(
    @SerialName("type") val type: String,
    @Serializable(with = CheckedInt::class)
    @SerialName("offset") val offset: Int,
    @Serializable(with = CheckedInt::class)
    @SerialName("length") val length: Int,
    @SerialName("url") val url: String? = null,
    @SerialName("language") val language: String? = null,
    @Serializable(with = OpaqueKey::class)
    @SerialName("document_id") val documentId: String? = null,
)

@Serializable
data class GeoPoint(
    @SerialName("lat") val lat: Double? = null,
    @SerialName("long") val long: Double? = null,
    @Serializable(with = IntegerId::class)
    @SerialName("accuracy_radius") val accuracyRadius: Long? = null,
)

@Serializable
data class Venue(
    @SerialName("title") val title: String? = null,
    @SerialName("address") val address: String? = null,
    @SerialName("lat") val lat: Double? = null,
    @SerialName("long") val long: Double? = null,
    @Serializable(with = IntegerId::class)
    @SerialName("accuracy_radius") val accuracyRadius: Long? = null,
    @SerialName("provider") val provider: String? = null,
    @Serializable(with = OpaqueKey::class)
    @SerialName("venue_id") val venueId: String? = null,
    @SerialName("venue_type") val venueType: String? = null,
)

@Serializable
data class LiveLocation(
    @SerialName("lat") val lat: Double? = null,
    @SerialName("long") val long: Double? = null,
    @Serializable(with = IntegerId::class)
    @SerialName("period") val period: Long? = null,
    @Serializable(with = IntegerId::class)
    @SerialName("heading") val heading: Long? = null,
    @Serializable(with = IntegerId::class)
    @SerialName("accuracy_radius") val accuracyRadius: Long? = null,
    @Serializable(with = OptionalTimestamp::class)
    @SerialName("at") val at: Instant? = null,
    @Serializable(with = Positions::class)
    @SerialName("earlier") val earlier: List<Position>? = null,
)

@Serializable
data class Position(
    @SerialName("lat") val lat: Double? = null,
    @SerialName("long") val long: Double? = null,
    @Serializable(with = OptionalTimestamp::class)
    @SerialName("at") val at: Instant? = null,
)

@Serializable
data class Contact(
    @SerialName("first_name") val firstName: String? = null,
    @SerialName("last_name") val lastName: String? = null,
    @SerialName("phone_number") val phoneNumber: String? = null,
    @Serializable(with = IntegerId::class)
    @SerialName("user_id") val userId: Long? = null,
    @SerialName("vcard") val vcard: String? = null,
)

@Serializable
data class Poll(
    @SerialName("question") val question: String? = null,
    @Serializable(with = PollAnswers::class)
    @SerialName("answers") val answers: List<PollAnswer>? = null,
    @Serializable(with = Flag::class)
    @SerialName("closed") val closed: Boolean? = null,
    @Serializable(with = Flag::class)
    @SerialName("public_voters") val publicVoters: Boolean? = null,
    @Serializable(with = Flag::class)
    @SerialName("multiple_choice") val multipleChoice: Boolean? = null,
    @Serializable(with = Flag::class)
    @SerialName("quiz") val quiz: Boolean? = null,
    @Serializable(with = OptionalPollResults::class)
    @SerialName("results") val results: PollResults? = null,
)

@Serializable
data class PollAnswer(
    @SerialName("text") val text: String? = null,
    @SerialName("option") val option: String? = null,
)

@Serializable
data class PollResults(
    @Serializable(with = IntegerId::class)
    @SerialName("total_voters") val totalVoters: Long? = null,
    @Serializable(with = PollOptionResults::class)
    @SerialName("results") val results: List<PollOptionResult>? = null,
)

@Serializable
data class PollOptionResult(
    @SerialName("option") val option: String? = null,
    @Serializable(with = IntegerId::class)
    @SerialName("voters") val voters: Long? = null,
    @Serializable(with = Flag::class)
    @SerialName("correct") val correct: Boolean? = null,
)

@Serializable
data class Sticker(
    @SerialName("emoji") val emoji: String? = null,
)
