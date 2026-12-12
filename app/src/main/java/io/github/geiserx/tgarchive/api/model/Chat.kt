package io.github.geiserx.tgarchive.api.model

import java.time.Instant
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class ChatsPage(
    @SerialName("chats") val chats: List<Chat>,
    @Serializable(with = IntegerId::class)
    @SerialName("total") val total: Long? = null,
    @Serializable(with = IntegerId::class)
    @SerialName("limit") val limit: Long? = null,
    @Serializable(with = IntegerId::class)
    @SerialName("offset") val offset: Long? = null,
    @Serializable(with = Flag::class)
    @SerialName("has_more") val hasMore: Boolean = false,
)

@Serializable
data class Chat(
    @Serializable(with = OpaqueKey::class)
    @SerialName("ref") val ref: String,
    @SerialName("type") val type: String? = null,
    @SerialName("title") val title: String? = null,
    @SerialName("first_name") val firstName: String? = null,
    @SerialName("last_name") val lastName: String? = null,
    @SerialName("username") val username: String? = null,
    @Serializable(with = DisplayFlag::class)
    @SerialName("is_forum") val isForum: Boolean = false,
    @Serializable(with = DisplayFlag::class)
    @SerialName("is_archived") val isArchived: Boolean = false,
    @Serializable(with = IdList::class)
    @SerialName("accounts") val accounts: List<Long>? = null,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @Serializable(with = OptionalTimestamp::class)
    @SerialName("account_deleted_at") val accountDeletedAt: Instant? = null,
    @Serializable(with = OptionalPreview::class)
    @SerialName("preview") val preview: Preview? = null,
    @Serializable(with = IntegerId::class)
    @SerialName("id") val id: Long? = null,
    @Serializable(with = IntegerId::class)
    @SerialName("account_id") val accountId: Long? = null,
    @SerialName("phone") val phone: String? = null,
    @SerialName("description") val description: String? = null,
    @Serializable(with = IntegerId::class)
    @SerialName("participants_count") val participantsCount: Long? = null,
    @Serializable(with = IntegerId::class)
    @SerialName("avatar_photo_id") val avatarPhotoId: Long? = null,
    @Serializable(with = IntegerId::class)
    @SerialName("last_synced_message_id") val lastSyncedMessageId: Long? = null,
    @Serializable(with = OptionalTimestamp::class)
    @SerialName("created_at") val createdAt: Instant? = null,
    @Serializable(with = OptionalTimestamp::class)
    @SerialName("updated_at") val updatedAt: Instant? = null,
    @Serializable(with = OptionalTimestamp::class)
    @SerialName("last_message_date") val lastMessageDate: Instant? = null,
)

@Serializable
data class Preview(
    @Serializable(with = IntegerId::class)
    @SerialName("message_id") val messageId: Long,
    @Serializable(with = Timestamp::class)
    @SerialName("date") val date: Instant,
    @SerialName("text") val text: String? = null,
    @SerialName("sender") val sender: String? = null,
    @SerialName("kind") val kind: String? = null,
    @Serializable(with = Flag::class)
    @SerialName("outgoing") val outgoing: Boolean = false,
    @SerialName("action") val action: String? = null,
    @SerialName("action_title") val actionTitle: String? = null,
)

@Serializable
data class Folder(
    @Serializable(with = IntegerId::class)
    @SerialName("id") val id: Long,
    @SerialName("title") val title: String? = null,
    @SerialName("emoticon") val emoticon: String? = null,
    @Serializable(with = IntegerId::class)
    @SerialName("sort_order") val sortOrder: Long? = null,
    @Serializable(with = IntegerId::class)
    @SerialName("chat_count") val chatCount: Long? = null,
)

@Serializable
data class Topic(
    @Serializable(with = IntegerId::class)
    @SerialName("id") val id: Long,
    @Serializable(with = IntegerId::class)
    @SerialName("chat_id") val chatId: Long? = null,
    @SerialName("title") val title: String? = null,
    @SerialName("icon_emoji") val iconEmoji: String? = null,
    @Serializable(with = IntegerId::class)
    @SerialName("icon_color") val iconColor: Long? = null,
    @Serializable(with = OpaqueKey::class)
    @SerialName("icon_emoji_id") val iconEmojiId: String? = null,
    @Serializable(with = DisplayFlag::class)
    @SerialName("is_closed") val isClosed: Boolean = false,
    @Serializable(with = DisplayFlag::class)
    @SerialName("is_pinned") val isPinned: Boolean = false,
    @Serializable(with = DisplayFlag::class)
    @SerialName("is_hidden") val isHidden: Boolean = false,
    @Serializable(with = OptionalTimestamp::class)
    @SerialName("date") val date: Instant? = null,
    @Serializable(with = IntegerId::class)
    @SerialName("message_count") val messageCount: Long? = null,
    @Serializable(with = OptionalTimestamp::class)
    @SerialName("last_message_date") val lastMessageDate: Instant? = null,
)
