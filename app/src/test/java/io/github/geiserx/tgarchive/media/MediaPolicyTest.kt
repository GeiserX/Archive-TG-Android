package io.github.geiserx.tgarchive.media

import androidx.media3.common.PlaybackException
import io.github.geiserx.tgarchive.api.MediaRequest
import io.github.geiserx.tgarchive.api.MediaSource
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

    @Test fun aThumbnailNeedsNoArchivedOriginal() {
        val repository = MediaRepository()
        val video = MediaTarget("chat-1", 5, media(id = "5_video", type = "video", downloaded = false))
        MediaPolicy.thumbnail(session(repository = repository), video)
        assertEquals(listOf(MediaRequest.Thumb("chat-1", "5_video")), repository.requests)
        assertEquals(MediaSource.Missing, MediaPolicy.thumbnail(session(noDownload = true), video))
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
