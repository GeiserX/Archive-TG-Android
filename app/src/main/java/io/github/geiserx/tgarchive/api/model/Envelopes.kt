package io.github.geiserx.tgarchive.api.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class FoldersResponse(@SerialName("folders") val folders: List<Folder>)

@Serializable
data class TopicsResponse(@SerialName("topics") val topics: List<Topic>)

@Serializable
data class ArchivedCount(
    @Serializable(with = IntegerId::class)
    @SerialName("count") val count: Long,
)

@Serializable
internal data class LogoutResponse(
    @Serializable(with = Flag::class)
    @SerialName("success") val success: Boolean,
)
