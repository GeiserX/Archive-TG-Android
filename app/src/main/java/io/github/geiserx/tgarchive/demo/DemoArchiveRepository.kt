package io.github.geiserx.tgarchive.demo

import android.content.Context
import io.github.geiserx.tgarchive.api.ApiError
import io.github.geiserx.tgarchive.api.ArchiveDecoder
import io.github.geiserx.tgarchive.api.ArchiveException
import io.github.geiserx.tgarchive.api.ArchiveRepository
import io.github.geiserx.tgarchive.api.Cursor
import io.github.geiserx.tgarchive.api.MediaRequest
import io.github.geiserx.tgarchive.api.MediaSource
import io.github.geiserx.tgarchive.api.MessagePage
import io.github.geiserx.tgarchive.api.model.ArchiveStats
import io.github.geiserx.tgarchive.api.model.Chat
import io.github.geiserx.tgarchive.api.model.ChatsPage
import io.github.geiserx.tgarchive.api.model.Folder
import io.github.geiserx.tgarchive.api.model.Message
import io.github.geiserx.tgarchive.api.model.SearchChat
import io.github.geiserx.tgarchive.api.model.SearchPage
import io.github.geiserx.tgarchive.api.model.SearchResult
import io.github.geiserx.tgarchive.api.model.Topic
import io.github.geiserx.tgarchive.api.model.tryDecode
import io.github.geiserx.tgarchive.feature.search.SearchSnippet
import io.github.geiserx.tgarchive.feature.thread.cells.transcriptText
import java.io.IOException
import java.text.Normalizer
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * The invented archive behind "Try the Demo": the demo server's chats,
 * messages and media, bundled in `assets/DemoArchive/` (copied verbatim from
 * the iOS app). It answers every [ArchiveRepository] call the way the server
 * does — paging, cursors, folders, archived chats, topics, search and stats —
 * so every screen works offline. No demo path builds a network client.
 *
 * Media resolves to [MediaSource.Asset] with a path relative to the assets
 * root (for example `DemoArchive/demo-<ref>-203_video.mp4`): Coil reads it as
 * `file:///android_asset/<path>`, Media3 as `asset:///<path>`. A file the
 * bundle lacks (avatars, animated TGS and WebM stickers, the ferry clip the
 * fixture leaves out on purpose) is [MediaSource.Missing], so the app shows
 * its normal fallback.
 *
 * Immutable after construction, so any thread may call it.
 */
class DemoArchiveRepository internal constructor(
    root: JsonObject,
    fileNames: Collection<String>,
) : ArchiveRepository {

    private val stats: ArchiveStats = root.decode("stats", ArchiveStats.serializer())
    private val folders: List<Folder> = root.decodeRows("folders", Folder.serializer())
    private val folderMembers: Map<Long, Set<String>> =
        root.decode("folder_members", MapSerializer(String.serializer(), ListSerializer(String.serializer())))
            .mapNotNull { (id, refs) -> id.toLongOrNull()?.let { it to refs.toSet() } }
            .toMap()
    private val active: List<Chat> = root.decodeRows("chats", Chat.serializer())
    private val archived: List<Chat> = root.decodeRows("archived", Chat.serializer())
    private val topics: Map<String, List<Topic>> = root.objectOf("topics")
        .mapValues { (_, rows) -> (rows as? JsonArray).orEmpty().mapNotNull { ArchiveDecoder.json.tryDecode(Topic.serializer(), it) } }

    /** Per chat ref, newest first by date, then ID: the server's order. */
    private val messages: Map<String, List<Message>>

    /** Rows of the bundled JSON the models could not read. The fixture test asserts zero. */
    internal val droppedRows: Int

    /** `demo-{ref}-{key}` (and `-thumb` for a video's still) to the asset path. */
    private val files: Map<String, String> = fileNames
        .filter { it.startsWith(FILE_PREFIX) }
        .associateBy({ it.substringBeforeLast('.') }, { "$DIRECTORY/$it" })

    init {
        var dropped = 0
        messages = root.objectOf("messages").mapValues { (_, rows) ->
            val page = ArchiveDecoder.messages(rows.toString())
            dropped += page.dropped
            page.messages.sortedWith(NEWEST_FIRST)
        }
        droppedRows = dropped
    }

    private val allChats: List<Chat> get() = active + archived

    /** The bundle's stats, with the totals counted from the rows a reader can page through. */
    private val countedStats: ArchiveStats by lazy {
        stats.copy(
            chats = allChats.size.toLong(),
            messages = allChats.sumOf { messages[it.ref].orEmpty().size }.toLong(),
        )
    }

    override suspend fun chats(limit: Int, offset: Int, search: String?, archived: Boolean?, folderId: Long?): ChatsPage {
        // docs/API.md: an omitted (null) archived filter returns both sets, like the server.
        var list = when (archived) {
            true -> this.archived
            false -> active
            null -> allChats
        }
        if (folderId != null) {
            val members = folderMembers[folderId].orEmpty()
            list = list.filter { it.ref in members }
        }
        if (!search.isNullOrEmpty()) {
            val needle = fold(search)
            val handle = fold(search.removePrefix("@"))
            // docs/API.md: titles, names and usernames, with or without @.
            list = list.filter { chat ->
                fold(displayName(chat)).contains(needle) ||
                    chat.username?.let { fold(it).contains(handle) } == true
            }
        }
        val pageLimit = limit.coerceIn(1, 200)
        val start = offset.coerceAtLeast(0)
        val page = list.drop(start).take(pageLimit)
        return ChatsPage(
            chats = page,
            total = list.size.toLong(),
            limit = pageLimit.toLong(),
            offset = start.toLong(),
            hasMore = start + page.size < list.size,
        )
    }

    override suspend fun chat(ref: String): Chat = find(ref)

    override suspend fun folders(): List<Folder> = folders

    override suspend fun archivedCount(): Long = archived.size.toLong()

    override suspend fun topics(ref: String): List<Topic> {
        find(ref)
        return topics[ref].orEmpty()
    }

    /**
     * The server's cursors: [Cursor.After] takes the nearest newer IDs,
     * [Cursor.Before] walks back by date then ID, [Cursor.BeforeId] walks back
     * by ID. Every page is newest first, like the server's.
     */
    override suspend fun messages(ref: String, limit: Int, cursor: Cursor, topicId: Long?): MessagePage {
        find(ref)
        var list = messages[ref].orEmpty()
        // The server's General bucket: a forum message with no topic belongs to topic 1.
        if (topicId != null) list = list.filter { (it.replyToTopId ?: GENERAL_TOPIC) == topicId }
        val pageLimit = limit.coerceIn(1, 500)
        val page = when (cursor) {
            Cursor.Newest -> list.take(pageLimit)
            is Cursor.After -> list.filter { it.id > cursor.id }.sortedBy { it.id }.take(pageLimit).reversed()
            is Cursor.Before -> list.filter {
                it.date < cursor.date || (it.date == cursor.date && it.id < cursor.id)
            }.take(pageLimit)
            is Cursor.BeforeId -> list.filter { it.id < cursor.id }.sortedByDescending { it.id }.take(pageLimit)
        }
        return MessagePage(page, 0)
    }

    /**
     * The server's search over both chat lists, newest first: every query word
     * must start a word of the text (case, accents and width folded, as the
     * result row highlights them). A voice note whose text does not match is
     * found by its finished transcript, as `matched_in = transcript`.
     */
    override suspend fun search(query: String, limit: Int, offset: Int): SearchPage {
        val pageLimit = limit.coerceIn(1, 100)
        val start = offset.coerceAtLeast(0)
        val hits = mutableListOf<Triple<Message, Chat, String>>()
        val terms = SearchSnippet.terms(query)
        if (terms.isNotEmpty()) {
            fun matches(text: String?) =
                text != null && terms.all { SearchSnippet.matches(text, listOf(it)).isNotEmpty() }
            for (chat in allChats) {
                for (message in messages[chat.ref].orEmpty()) {
                    when {
                        matches(message.text) -> hits += Triple(message, chat, "message")
                        matches(message.media?.transcriptText(noDownload = false)) ->
                            hits += Triple(message, chat, "transcript")
                    }
                }
            }
        }
        hits.sortWith { a, b -> NEWEST_FIRST.compare(a.first, b.first) }
        val page = hits.drop(start).take(pageLimit).map { (message, chat, matchedIn) ->
            SearchResult(
                id = message.id,
                date = message.date,
                text = message.text,
                senderName = message.senderName,
                senderAccountId = message.senderAccountId,
                isDeleted = message.isDeleted,
                topicTitle = topicTitle(chat, message),
                matchedIn = matchedIn,
                chat = SearchChat(
                    ref = chat.ref,
                    title = chat.title,
                    firstName = chat.firstName,
                    lastName = chat.lastName,
                    username = chat.username,
                    type = chat.type,
                    isForum = chat.isForum,
                    accountDeletedAt = chat.accountDeletedAt,
                    avatarUrl = null,
                ),
            )
        }
        return SearchPage(
            query = query,
            limit = pageLimit.toLong(),
            offset = start.toLong(),
            hasMore = start + page.size < hits.size,
            indexed = true,
            results = page,
        )
    }

    override suspend fun stats(): ArchiveStats = countedStats

    /**
     * `Original` is the file itself; `Thumb` is a video's still, or the
     * picture itself for an image; `Avatar` is never bundled.
     */
    override fun source(request: MediaRequest): MediaSource {
        val path = when (request) {
            is MediaRequest.Original -> files[name(request.ref, request.key)]
            is MediaRequest.Thumb -> {
                val name = name(request.ref, request.key)
                files["$name$THUMB_SUFFIX"]
                    ?: files[name]?.takeIf { it.substringAfterLast('.').lowercase(Locale.ROOT) in PICTURES }
            }
            is MediaRequest.Avatar -> null
        }
        return path?.let { MediaSource.Asset(it) } ?: MediaSource.Missing
    }

    private fun topicTitle(chat: Chat, message: Message): String? {
        if (!chat.isForum) return null
        val id = message.replyToTopId ?: GENERAL_TOPIC
        return topics[chat.ref]?.firstOrNull { it.id == id }?.title
    }

    private fun name(ref: String, key: String) = "$FILE_PREFIX$ref-$key"

    private fun find(ref: String): Chat =
        allChats.firstOrNull { it.ref == ref } ?: throw ArchiveException(ApiError.NotFound)

    companion object {
        /** The folder under `assets/` that holds the JSON and every media file. */
        const val DIRECTORY = "DemoArchive"
        const val ARCHIVE_FILE = "DemoArchive.json"
        private const val FILE_PREFIX = "demo-"
        private const val THUMB_SUFFIX = "-thumb"
        private const val GENERAL_TOPIC = 1L
        private val PICTURES = setOf("jpg", "jpeg", "png", "webp")

        private val NEWEST_FIRST: Comparator<Message> =
            compareByDescending<Message> { it.date }.thenByDescending { it.id }

        /**
         * The factory `SessionStore` takes as `demoFactory`. It reads the
         * bundle off the main thread; an unreadable bundle is
         * [ApiError.Storage], so Connect shows an error instead of crashing.
         */
        fun factory(context: Context): suspend () -> ArchiveRepository {
            val assets = context.applicationContext.assets
            return {
                load(
                    json = { assets.open("$DIRECTORY/$ARCHIVE_FILE").bufferedReader().use { it.readText() } },
                    fileNames = { assets.list(DIRECTORY)?.toList().orEmpty() },
                )
            }
        }

        /** Reads and decodes the bundle. Shared by [factory] and the unit tests. */
        internal suspend fun load(json: () -> String, fileNames: () -> List<String>): DemoArchiveRepository =
            withContext(Dispatchers.IO) {
                try {
                    val root = ArchiveDecoder.json.parseToJsonElement(json()) as? JsonObject
                        ?: throw ArchiveException(ApiError.Storage)
                    DemoArchiveRepository(root, fileNames())
                } catch (error: CancellationException) {
                    throw error
                } catch (_: ArchiveException) {
                    throw ArchiveException(ApiError.Storage)
                } catch (_: IOException) {
                    throw ArchiveException(ApiError.Storage)
                } catch (_: SerializationException) {
                    throw ArchiveException(ApiError.Storage)
                } catch (_: IllegalArgumentException) {
                    throw ArchiveException(ApiError.Storage)
                }
            }

        /** Title, else first and last name, like the iOS demo's chat filter. */
        internal fun displayName(chat: Chat): String =
            chat.title?.takeIf { it.isNotEmpty() }
                ?: listOfNotNull(chat.firstName, chat.lastName).joinToString(" ")

        /** Folds case, accents and width, as iOS `localizedStandardContains` does. */
        internal fun fold(text: String): String =
            Normalizer.normalize(text, Normalizer.Form.NFKD)
                .replace(MARKS, "")
                .lowercase(Locale.ROOT)

        private val MARKS = Regex("\\p{Mn}+")
    }
}

private fun JsonObject.objectOf(key: String): JsonObject = this[key] as? JsonObject ?: JsonObject(emptyMap())

private fun <T> JsonObject.decode(key: String, type: KSerializer<T>): T =
    ArchiveDecoder.json.decodeFromJsonElement(type, this[key] ?: throw ArchiveException(ApiError.Storage))

private fun <T : Any> JsonObject.decodeRows(key: String, type: KSerializer<T>): List<T> =
    (this[key] as? JsonArray).orEmpty().mapNotNull { row: JsonElement -> ArchiveDecoder.json.tryDecode(type, row) }
