package io.github.geiserx.tgarchive.media

import io.github.geiserx.tgarchive.api.HttpArchiveApi
import io.github.geiserx.tgarchive.api.MediaRequest
import io.github.geiserx.tgarchive.api.MediaSource
import io.github.geiserx.tgarchive.api.model.MessageMedia
import io.github.geiserx.tgarchive.session.Session
import okhttp3.OkHttpClient

/**
 * Which media files a session may fetch, and where they come from.
 *
 * Every check runs before a request: a login with downloads off, a row the
 * server marks no_download, a file the archive never downloaded or a row
 * without a key makes no request at all (docs/DESIGN.md "Cells and playback").
 * The server still decides: a 403 for an old row that allowed downloads wins.
 */
object MediaPolicy {
    /**
     * The original file of [media] may be fetched, played, opened or shared.
     * A row without an ID or a type cannot address a file (docs/API.md).
     */
    fun canDownload(session: Session, media: MessageMedia): Boolean =
        unavailable(session.noDownload, media) == null && !media.type.isNullOrBlank()

    /** Why the file of [media] may not be fetched, or null when it may. Cells, viewer, playback and exports share it. */
    enum class Unavailable { DOWNLOADS_OFF, TOO_LARGE, FILTERED, NOT_DOWNLOADED }

    /**
     * Downloads off wins: such a login gets no URL for anything. Then a row
     * the server still serves (it has a URL) is available, even when it keeps
     * an old skip reason, as iOS decides (MessageContent.swift). Requests are
     * still built from the trusted base and the opaque key, never from the URL.
     */
    fun unavailable(sessionNoDownload: Boolean, media: MessageMedia): Unavailable? {
        val archived = media.downloaded && !media.id.isNullOrBlank()
        return when {
            sessionNoDownload || media.noDownload == true -> Unavailable.DOWNLOADS_OFF
            !media.url.isNullOrBlank() && archived -> null
            media.skipReason == "oversize" -> Unavailable.TOO_LARGE
            media.skipReason == "filtered" -> Unavailable.FILTERED
            !archived -> Unavailable.NOT_DOWNLOADED
            else -> null
        }
    }

    /** [target] may make a media request at all: the one check both the original and the thumbnail pass first. */
    fun canLoad(session: Session, target: MediaTarget): Boolean =
        target.key != null && target.ref.isNotBlank() && canDownload(session, target.media)

    /** Where the original file of [target] comes from, or [MediaSource.Missing] when it may not load. */
    fun original(session: Session, target: MediaTarget): MediaSource {
        val key = target.key
        if (key == null || !canLoad(session, target)) return MediaSource.Missing
        return session.repository.source(MediaRequest.Original(target.ref, key))
    }

    /**
     * The 400 px thumbnail of [target]. It passes the same check as the
     * original: the server sets downloaded false on rows it restricts, and a
     * row without a type cannot address a file.
     */
    fun thumbnail(session: Session, target: MediaTarget): MediaSource {
        val key = target.key
        if (key == null || !canLoad(session, target)) return MediaSource.Missing
        return session.repository.source(MediaRequest.Thumb(target.ref, key))
    }

    /**
     * The session's own HTTP client, so media requests carry its cookie, its
     * cache and its access rules. Null for the demo, which never touches the network.
     */
    fun client(session: Session): OkHttpClient? = (session.repository as? HttpArchiveApi)?.client
}
