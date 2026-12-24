package io.github.geiserx.tgarchive.feature.thread

import io.github.geiserx.tgarchive.R
import io.github.geiserx.tgarchive.api.model.*
import io.github.geiserx.tgarchive.feature.thread.cells.*
import io.github.geiserx.tgarchive.media.MediaTarget
import io.github.geiserx.tgarchive.media.PlaybackState
import io.github.geiserx.tgarchive.media.PlaybackStatus
import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class CellRulesTest {
    private val file = MessageMedia(id = "001", downloaded = true)

    @Test fun permissionsWinOverFileHints() {
        assertNull(file.unavailable(false))
        assertEquals(R.string.media_downloads_off, file.unavailable(true))
        assertEquals(R.string.media_downloads_off, file.copy(noDownload = true).unavailable(false))
        assertEquals(R.string.chat_media_filtered, file.copy(skipReason = "filtered").unavailable(false))
        assertEquals(R.string.chat_media_too_large, file.copy(skipReason = "oversize").unavailable(false))
        assertEquals(R.string.chat_media_not_downloaded, file.copy(id = "").unavailable(false))
        assertEquals(R.string.chat_media_not_downloaded, file.copy(downloaded = false).unavailable(false))
    }

    @Test fun aServedFileBeatsAStaleSkipReason() {
        // The server keeps an old "oversize" on a file it still has and serves (adapter.py).
        val served = file.copy(url = "/media/ref/001")
        assertNull(served.copy(skipReason = "oversize").unavailable(false))
        assertNull(served.copy(skipReason = "filtered").unavailable(false))
        // Downloads off still wins over a URL.
        assertEquals(R.string.media_downloads_off, served.copy(skipReason = "oversize").unavailable(true))
        assertEquals(R.string.media_downloads_off, served.copy(noDownload = true).unavailable(false))
        // Without a URL the reason stands.
        assertEquals(R.string.chat_media_too_large, file.copy(skipReason = "oversize").unavailable(false))
    }

    @Test fun aSoundShowsItsLengthAgainAfterItPlayedToTheEnd() {
        val voice = file.copy(type = "voice", duration = 14.0)
        fun text(status: PlaybackStatus, elapsed: Long, file: MessageMedia = voice) =
            timeText(file, PlaybackState(MediaTarget("ref", 1, file), status, elapsed, 14_000))
        assertEquals("0:06", text(PlaybackStatus.PLAYING, 6_000))
        assertEquals("0:06", text(PlaybackStatus.PAUSED, 6_000))
        assertEquals("0:00", text(PlaybackStatus.PLAYING, 0))
        assertEquals("0:14", text(PlaybackStatus.PAUSED, 0))
        // The archive did not say how long it is; the player did.
        assertEquals("0:14", text(PlaybackStatus.PAUSED, 0, voice.copy(duration = null)))
    }

    @Test fun newestFinishedTranscriptOnlyForAllowedSessions() {
        val older = Transcript(status = "done", text = "a", completedAt = Instant.EPOCH)
        val latest = older.copy(text = " b ", completedAt = Instant.ofEpochSecond(5))
        // Newest first: skip the failed and blank ones, then take array order, not timestamps.
        val audio = file.copy(transcripts = listOf(
            latest.copy(status = "error", text = "x", completedAt = Instant.ofEpochSecond(9)),
            latest.copy(text = " ", completedAt = Instant.ofEpochSecond(8)),
            latest.copy(completedAt = null, requestedAt = null), older,
        ), transcript = older)
        assertEquals("b", audio.transcriptText(false))
        assertNull(audio.transcriptText(true))
        assertNull(audio.copy(noDownload = true).transcriptText(false))
        assertEquals("a", file.copy(transcript = older).transcriptText(false))
    }

    @Test fun geometryAndDurationStayBounded() {
        assertEquals(4f / 3, file.ratio())
        assertEquals(0.5f, file.copy(width = 1, height = 500).ratio())
        assertEquals(2.2f, file.copy(width = 500, height = 1).ratio())
        assertEquals("1:00", duration(59.5))
        assertEquals("1:00:01", duration(3601.4))
        assertNull(duration(-1.0))
        assertNull(duration(Double.NaN))
    }

    @Test fun stickersNamesAndPhone() {
        assertEquals("a_b", file.copy(fileName = "123_a_b").displayName())
        assertEquals("a_1", file.copy(fileName = "a_1").displayName())
        assertTrue(file.copy(fileName = "a.WEBP").drawableSticker())
        assertFalse(file.copy(fileName = "a.tgs", mimeType = "image/png").drawableSticker())
        assertFalse(file.copy(mimeType = "video/webm").drawableSticker())
        assertEquals("+123", phoneNumber(" 123"))
        assertEquals("12 3", phoneNumber("12 3"))
    }

    @Test fun locationValidatesFilenameAndCoordinates() {
        assertTrue(mapName.matches("MAP_abcdef1234567890.PNG"))
        assertFalse(mapName.matches("dir/map_abcdef1234567890.jpg"))
        val location = MessageContent.Location("venue", RawData(venue = Venue("A"), geo = GeoPoint(4.0, -5.0)), null)
        assertEquals("4.000000, -5.000000", LocationDetails(location).coordinates)
        assertEquals("geo:4.000000,-5.000000?q=4.000000,-5.000000", LocationDetails(location).uri)
        assertFalse(LocationDetails(location.copy(raw = null)).hasDetails)
        val half = location.copy(raw = RawData(venue = Venue("A", lat = 10.0), geo = GeoPoint(20.0, 30.0)))
        assertEquals("20.000000, 30.000000", LocationDetails(half).coordinates)
        val invalid = LocationDetails(location.copy(raw = RawData(geo = GeoPoint(91.0, 5.0))))
        assertTrue(invalid.hasDetails)
        assertNull(invalid.uri)
    }

    @Test fun votesMatchOptionsInAnswerOrder() {
        val poll = Poll(
            answers = listOf(PollAnswer("A", "1"), PollAnswer("B", "2"), PollAnswer("C")),
            results = PollResults(0, listOf(PollOptionResult("2", 3, true), PollOptionResult("1", 1))),
        )
        assertEquals(listOf(AnswerRow("A", .25f, false), AnswerRow("B", .75f, true), AnswerRow("C", null, false)), poll.rows())
        assertEquals(0f, poll.copy(results = PollResults(0, listOf(PollOptionResult("1", 0)))).rows().first().fraction)
    }
}
