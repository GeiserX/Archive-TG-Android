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
    /** The original file of [media] may be fetched, played, opened or shared. */
    fun canDownload(session: Session, media: MessageMedia): Boolean =
        !session.noDownload && media.noDownload != true && media.downloaded && !media.id.isNullOrBlank()

    /** Where the original file of [target] comes from, or [MediaSource.Missing] when it may not load. */
    fun original(session: Session, target: MediaTarget): MediaSource {
        val key = target.key
        if (key == null || target.ref.isBlank() || !canDownload(session, target.media)) return MediaSource.Missing
        return session.repository.source(MediaRequest.Original(target.ref, key))
    }

    /**
     * The 400 px thumbnail of [target]. A thumbnail is a preview, not the file,
     * so only the session's and the row's download flags gate it (a video whose
     * original was never downloaded can still have a still).
     */
    fun thumbnail(session: Session, target: MediaTarget): MediaSource {
        val key = target.key
        if (key == null || target.ref.isBlank() || session.noDownload || target.media.noDownload == true) {
            return MediaSource.Missing
        }
        return session.repository.source(MediaRequest.Thumb(target.ref, key))
    }

    /**
     * The session's own HTTP client, so media requests carry its cookie, its
     * cache and its access rules. Null for the demo, which never touches the network.
     */
    fun client(session: Session): OkHttpClient? = (session.repository as? HttpArchiveApi)?.client
}
