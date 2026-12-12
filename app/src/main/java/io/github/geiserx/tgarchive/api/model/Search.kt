package io.github.geiserx.tgarchive.api.model

import java.time.Instant
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class SearchPage(
    @SerialName("query") val query: String? = null,
    @Serializable(with = IntegerId::class)
    @SerialName("limit") val limit: Long? = null,
    @Serializable(with = IntegerId::class)
    @SerialName("offset") val offset: Long? = null,
    @Serializable(with = Flag::class)
    @SerialName("has_more") val hasMore: Boolean = false,
    @Serializable(with = Flag::class)
    @SerialName("indexed") val indexed: Boolean = false,
    @SerialName("results") val results: List<SearchResult>,
)

@Serializable
data class SearchResult(
    @Serializable(with = IntegerId::class)
    @SerialName("id") val id: Long,
    @Serializable(with = Timestamp::class)
    @SerialName("date") val date: Instant,
    @SerialName("text") val text: String? = null,
    @SerialName("sender_name") val senderName: String? = null,
    @Serializable(with = IntegerId::class)
    @SerialName("sender_account_id") val senderAccountId: Long? = null,
    @Serializable(with = Flag::class)
    @SerialName("is_deleted") val isDeleted: Boolean = false,
    @SerialName("topic_title") val topicTitle: String? = null,
    @SerialName("matched_in") val matchedIn: String? = null,
    @SerialName("chat") val chat: SearchChat,
)

@Serializable
data class SearchChat(
    @Serializable(with = OpaqueKey::class)
    @SerialName("ref") val ref: String,
    @SerialName("title") val title: String? = null,
    @SerialName("first_name") val firstName: String? = null,
    @SerialName("last_name") val lastName: String? = null,
    @SerialName("username") val username: String? = null,
    @SerialName("type") val type: String? = null,
    @Serializable(with = Flag::class)
    @SerialName("is_forum") val isForum: Boolean = false,
    @Serializable(with = OptionalTimestamp::class)
    @SerialName("account_deleted_at") val accountDeletedAt: Instant? = null,
    @SerialName("avatar_url") val avatarUrl: String? = null,
)

@Serializable
data class ArchiveStats(
    @Serializable(with = IntegerId::class)
    @SerialName("chats") val chats: Long? = null,
    @Serializable(with = IntegerId::class)
    @SerialName("messages") val messages: Long? = null,
    @Serializable(with = IntegerId::class)
    @SerialName("media_files") val mediaFiles: Long? = null,
    @Serializable(with = OptionalTimestamp::class)
    @SerialName("last_backup_time") val lastBackupTime: Instant? = null,
    @Serializable(with = Flag::class)
    @SerialName("show_stats") val showStats: Boolean? = null,
    @SerialName("total_size_mb") val totalSizeMb: Double? = null,
    @Serializable(with = OptionalTimestamp::class)
    @SerialName("stats_calculated_at") val statsCalculatedAt: Instant? = null,
    @SerialName("last_backup_time_source") val lastBackupTimeSource: String? = null,
    @SerialName("timezone") val timezone: String? = null,
    @Serializable(with = IntegerId::class)
    @SerialName("stats_calculation_hour") val statsCalculationHour: Long? = null,
    @Serializable(with = Flag::class)
    @SerialName("listener_active") val listenerActive: Boolean? = null,
    @Serializable(with = OptionalTimestamp::class)
    @SerialName("listener_active_since") val listenerActiveSince: Instant? = null,
    @Serializable(with = Flag::class)
    @SerialName("backup_in_progress") val backupInProgress: Boolean? = null,
    @SerialName("push_notifications") val pushNotifications: String? = null,
    @Serializable(with = Flag::class)
    @SerialName("push_enabled") val pushEnabled: Boolean? = null,
    @Serializable(with = Flag::class)
    @SerialName("enable_notifications") val enableNotifications: Boolean? = null,
)
