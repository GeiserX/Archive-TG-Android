package io.github.geiserx.tgarchive.feature.search

import io.github.geiserx.tgarchive.api.ArchiveRepository
import io.github.geiserx.tgarchive.api.Cursor
import io.github.geiserx.tgarchive.api.MediaRequest
import io.github.geiserx.tgarchive.api.MediaSource
import io.github.geiserx.tgarchive.api.MessagePage
import io.github.geiserx.tgarchive.api.model.ArchiveStats
import io.github.geiserx.tgarchive.api.model.Chat
import io.github.geiserx.tgarchive.api.model.ChatsPage
import io.github.geiserx.tgarchive.api.model.Folder
import io.github.geiserx.tgarchive.api.model.SearchChat
import io.github.geiserx.tgarchive.api.model.SearchPage
import io.github.geiserx.tgarchive.api.model.SearchResult
import io.github.geiserx.tgarchive.api.model.Topic
import java.time.Instant

/** One `search` call as the repository received it. */
data class SearchRequest(val query: String, val limit: Int, val offset: Int)

/** A repository that only searches, answering with [respond]. Every request is recorded, in order. */
class FakeSearchRepository(
    var respond: suspend (SearchRequest) -> SearchPage = { page(emptyList(), hasMore = false) },
) : ArchiveRepository {
    val requests = mutableListOf<SearchRequest>()

    override suspend fun search(query: String, limit: Int, offset: Int): SearchPage {
        val request = SearchRequest(query, limit, offset)
        requests += request
        return respond(request)
    }

    override suspend fun chats(limit: Int, offset: Int, search: String?, archived: Boolean?, folderId: Long?): ChatsPage =
        error("not used by search")
    override suspend fun chat(ref: String): Chat = error("not used by search")
    override suspend fun folders(): List<Folder> = error("not used by search")
    override suspend fun archivedCount(): Long = error("not used by search")
    override suspend fun topics(ref: String): List<Topic> = error("not used by search")
    override suspend fun messages(ref: String, limit: Int, cursor: Cursor, topicId: Long?): MessagePage =
        error("not used by search")
    override suspend fun stats(): ArchiveStats = error("not used by search")
    override fun source(request: MediaRequest): MediaSource = MediaSource.Missing

    companion object {
        fun hit(ref: String, id: Long, text: String? = "hit $id") = SearchResult(
            id = id,
            date = Instant.parse("2026-10-01T10:00:00Z"),
            text = text,
            chat = SearchChat(ref = ref, title = "Chat $ref", type = "group"),
        )

        /** A page with one hit per `(ref, id)`. */
        fun page(hits: List<Pair<String, Long>>, hasMore: Boolean, indexed: Boolean = true) = SearchPage(
            hasMore = hasMore,
            indexed = indexed,
            results = hits.map { (ref, id) -> hit(ref, id) },
        )
    }
}
