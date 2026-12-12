package io.github.geiserx.tgarchive.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaybackTimeTest {
    @Test fun minutesAndSecondsUnderAnHour() {
        assertEquals("0:00", formatPlaybackTime(0))
        assertEquals("0:00", formatPlaybackTime(499))
        assertEquals("0:01", formatPlaybackTime(500))
        assertEquals("0:59", formatPlaybackTime(59_400))
        assertEquals("1:00", formatPlaybackTime(59_500))
        assertEquals("59:59", formatPlaybackTime(3_599_000))
    }

    @Test fun hoursFromAnHour() {
        assertEquals("1:00:00", formatPlaybackTime(3_599_600))
        assertEquals("1:02:03", formatPlaybackTime(3_723_000))
        assertEquals("12:00:00", formatPlaybackTime(43_200_000))
    }

    @Test fun nothingForAMissingOrNegativeDuration() {
        assertNull(formatPlaybackTime(null))
        assertNull(formatPlaybackTime(-1))
        assertNull(formatPlaybackSeconds(Double.NaN))
        assertNull(formatPlaybackSeconds(-2.0))
        assertEquals("0:13", formatPlaybackSeconds(12.6))
    }
}
