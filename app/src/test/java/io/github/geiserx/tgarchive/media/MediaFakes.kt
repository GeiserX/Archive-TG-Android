package io.github.geiserx.tgarchive.media

import androidx.media3.common.Player
import io.github.geiserx.tgarchive.api.ArchiveRepository
import io.github.geiserx.tgarchive.api.Cursor
import io.github.geiserx.tgarchive.api.MediaRequest
import io.github.geiserx.tgarchive.api.MediaSource
import io.github.geiserx.tgarchive.api.MessagePage
import io.github.geiserx.tgarchive.api.model.ArchiveStats
import io.github.geiserx.tgarchive.api.model.Chat
import io.github.geiserx.tgarchive.api.model.ChatsPage
import io.github.geiserx.tgarchive.api.model.Folder
import io.github.geiserx.tgarchive.api.model.MessageMedia
import io.github.geiserx.tgarchive.api.model.SearchPage
import io.github.geiserx.tgarchive.api.model.Topic
import io.github.geiserx.tgarchive.session.Role
import io.github.geiserx.tgarchive.session.Session
import okhttp3.HttpUrl.Companion.toHttpUrl

/** Resolves media to a fixed archive URL and records every request; nothing else is used by media code. */
internal class MediaRepository : ArchiveRepository {
    val requests = mutableListOf<MediaRequest>()

    override fun source(request: MediaRequest): MediaSource {
        requests += request
        return when (request) {
            is MediaRequest.Original -> MediaSource.Remote("https://archive.test/media/${request.ref}/${request.key}".toHttpUrl())
            is MediaRequest.Thumb -> MediaSource.Remote("https://archive.test/media/thumb/${request.size}/${request.ref}/${request.key}".toHttpUrl())
            is MediaRequest.Avatar -> MediaSource.Missing
        }
    }

    override suspend fun chats(limit: Int, offset: Int, search: String?, archived: Boolean?, folderId: Long?): ChatsPage = unused()
    override suspend fun chat(ref: String): Chat = unused()
    override suspend fun folders(): List<Folder> = unused()
    override suspend fun archivedCount(): Long = unused()
    override suspend fun topics(ref: String): List<Topic> = unused()
    override suspend fun messages(ref: String, limit: Int, cursor: Cursor, topicId: Long?): MessagePage = unused()
    override suspend fun search(query: String, limit: Int, offset: Int): SearchPage = unused()
    override suspend fun stats(): ArchiveStats = unused()
    private fun unused(): Nothing = error("Not used by media code")
}

internal fun session(
    generation: Long = 1,
    noDownload: Boolean = false,
    repository: ArchiveRepository = MediaRepository(),
) = Session(generation, repository, "archive.test", "reader", Role.VIEWER, noDownload, isDemo = false)

internal fun media(
    id: String? = "7_voice",
    type: String = "voice",
    downloaded: Boolean = true,
    noDownload: Boolean? = null,
    duration: Double? = 12.0,
    fileName: String? = null,
    mimeType: String? = null,
) = MessageMedia(id = id, type = type, downloaded = downloaded, noDownload = noDownload,
    duration = duration, fileName = fileName, mimeType = mimeType)

internal fun target(id: String? = "7_voice", messageId: Long = 7, ref: String = "chat-1", type: String = "voice") =
    MediaTarget(ref, messageId, media(id = id, type = type))

/** Records what the shared playback asks of its engine and lets a test answer for the player. */
internal class FakeEngine : PlayerEngine {
    val calls = mutableListOf<String>()
    var events: PlayerEngine.Events? = null
    var released = false
    override var positionMs = 0L
    override val player: Player? = null

    override fun load(source: MediaSource, events: PlayerEngine.Events, loop: Boolean, muted: Boolean) {
        calls += "load ${(source as MediaSource.Remote).url.encodedPath}"
        this.events = events
    }

    override fun play() { calls += "play" }
    override fun pause() { calls += "pause" }
    override fun rewind() { calls += "rewind"; positionMs = 0 }
    override fun release() { calls += "release"; released = true }
}
