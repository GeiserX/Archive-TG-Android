package io.github.geiserx.tgarchive.media

import androidx.media3.common.PlaybackException
import io.github.geiserx.tgarchive.api.MediaRequest
import io.github.geiserx.tgarchive.api.MediaSource
import io.github.geiserx.tgarchive.api.model.MessageMedia
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaPolicyTest {
    @Test fun downloadsNeedTheSessionTheRowAndAnArchivedFile() {
        assertTrue(MediaPolicy.canDownload(session(), media()))
        assertFalse(MediaPolicy.canDownload(session(noDownload = true), media()))
        assertFalse(MediaPolicy.canDownload(session(), media(noDownload = true)))
        assertFalse(MediaPolicy.canDownload(session(), media(downloaded = false)))
        assertFalse(MediaPolicy.canDownload(session(), media(id = null)))
        assertFalse(MediaPolicy.canDownload(session(), media(id = " ")))
        assertFalse(MediaPolicy.canDownload(session(), MessageMedia(id = "7_voice", type = null, downloaded = true)))
    }

    @Test fun theViewerAndTheCellAgreeOnSkippedFiles() {
        // A skip reason without a URL blocks the original too, not only the cell.
        assertFalse(MediaPolicy.canDownload(session(), media().copy(skipReason = "oversize")))
        assertFalse(MediaPolicy.canDownload(session(), media().copy(skipReason = "filtered")))
        // A URL means the server still serves it: a stale reason does not block.
        assertTrue(MediaPolicy.canDownload(session(), media().copy(skipReason = "oversize", url = "/media/c/7_voice")))
        assertFalse(MediaPolicy.canDownload(session(noDownload = true), media().copy(url = "/media/c/7_voice")))
        // A blank URL is no URL: the reason still holds.
        assertFalse(MediaPolicy.canDownload(session(), media().copy(skipReason = "oversize", url = " ")))
    }

    @Test fun theOriginalUsesTheWholeMediaIdAsKey() {
        val repository = MediaRepository()
        val source = MediaPolicy.original(session(repository = repository), target(id = "7_video_note"))
        assertEquals(listOf(MediaRequest.Original("chat-1", "7_video_note")), repository.requests)
        assertEquals("/media/chat-1/7_video_note", (source as MediaSource.Remote).url.encodedPath)
    }

    @Test fun aBlankRefNeverResolves() {
        val repository = MediaRepository()
        assertEquals(MediaSource.Missing, MediaPolicy.original(session(repository = repository), target(ref = "")))
        assertTrue(repository.requests.isEmpty())
    }

    @Test fun aThumbnailPassesTheSameCheckAsTheOriginal() {
        val repository = MediaRepository()
        val session = session(repository = repository)
        val notDownloaded = MediaTarget("chat-1", 5, media(id = "5_video", type = "video", downloaded = false))
        val noType = MediaTarget("chat-1", 5, MessageMedia(id = "5_video", type = null, downloaded = true))
        val blankType = MediaTarget("chat-1", 5, MessageMedia(id = "5_video", type = " ", downloaded = true))
        for (row in listOf(notDownloaded, noType, blankType)) {
            assertEquals(MediaSource.Missing, MediaPolicy.thumbnail(session, row))
            assertEquals(MediaSource.Missing, MediaPolicy.original(session, row))
            assertFalse(MediaPolicy.canLoad(session, row))
        }
        assertEquals(MediaSource.Missing, MediaPolicy.thumbnail(session(noDownload = true), target()))
        assertEquals(MediaSource.Missing, MediaPolicy.thumbnail(session, target().let { it.copy(media = it.media.copy(noDownload = true)) }))
        assertTrue("no row that fails the check may make a request", repository.requests.isEmpty())

        val video = MediaTarget("chat-1", 5, media(id = "5_video", type = "video"))
        MediaPolicy.thumbnail(session, video)
        assertEquals(listOf(MediaRequest.Thumb("chat-1", "5_video")), repository.requests)
    }

    @Test fun aRepositoryWithoutHttpHasNoClient() {
        assertNull(MediaPolicy.client(session()))
    }

    @Test fun targetsMatchByRefMessageAndKey() {
        val a = target()
        assertTrue(a.sameItem(a.copy(media = a.media.copy(duration = 99.0))))
        assertFalse(a.sameItem(target(messageId = 8)))
        assertFalse(a.sameItem(target(ref = "chat-2")))
        assertFalse(a.sameItem(null))
        assertEquals(12_000L, a.knownDurationMs)
        assertNull(MediaTarget("c", 1, media(duration = Double.NaN)).knownDurationMs)
    }

    @Test fun decoderAndContainerErrorsAreUnsupportedTheRestFailed() {
        assertEquals(PlaybackStatus.UNSUPPORTED, PlaybackErrors.status(PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED))
        assertEquals(PlaybackStatus.UNSUPPORTED, PlaybackErrors.status(PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED))
        assertEquals(PlaybackStatus.UNSUPPORTED, PlaybackErrors.status(PlaybackException.ERROR_CODE_DECODER_INIT_FAILED))
        assertEquals(PlaybackStatus.FAILED, PlaybackErrors.status(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS))
        assertEquals(PlaybackStatus.FAILED, PlaybackErrors.status(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED))
        assertEquals(PlaybackStatus.FAILED, PlaybackErrors.status(PlaybackException.ERROR_CODE_UNSPECIFIED))
    }
}
