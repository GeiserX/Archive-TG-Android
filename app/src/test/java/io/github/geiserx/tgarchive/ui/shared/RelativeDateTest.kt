package io.github.geiserx.tgarchive.ui.shared

import io.github.geiserx.tgarchive.ui.shared.RelativeDate.Skeleton
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class RelativeDateTest {
    private val now = Instant.parse("2026-10-07T15:00:00Z")

    // Fixed US patterns stand in for ICU, which only exists on a device.
    private val patterns = mapOf(
        Skeleton.TIME_12 to "h:mm a",
        Skeleton.TIME_24 to "HH:mm",
        Skeleton.WEEKDAY to "EEEE",
        Skeleton.DAY_MONTH to "MMM d",
        Skeleton.DAY_MONTH_YEAR to "MMM d, y",
        Skeleton.NUMERIC_DATE to "M/d/y",
    )

    private fun string(text: String, zone: ZoneId = ZoneOffset.UTC, is24Hour: Boolean = false) =
        RelativeDate.format(Instant.parse(text), now, zone, "Yesterday", is24Hour) { skeleton, local ->
            DateTimeFormatter.ofPattern(patterns.getValue(skeleton), Locale.US).format(local)
        }

    @Test fun todayIsTheTimeInTheDevicesHourFormat() {
        assertEquals("1:48 PM", string("2026-10-07T13:48:00Z"))
        assertEquals("12:00 AM", string("2026-10-07T00:00:00Z"))
        assertEquals("13:48", string("2026-10-07T13:48:00Z", is24Hour = true))
    }

    @Test fun yesterdayIsAWordAndTheLastWeekIsTheWeekday() {
        assertEquals("Yesterday", string("2026-10-06T23:59:00Z"))
        assertEquals("Sunday", string("2026-10-04T09:00:00Z"))
        assertEquals("Thursday", string("2026-10-01T09:00:00Z"))
    }

    @Test fun olderDatesThisYearShowDayAndMonthAndBeforeThatTheYear() {
        assertEquals("Sep 30", string("2026-09-30T09:00:00Z"))
        assertEquals("Dec 31, 2025", string("2025-12-31T09:00:00Z"))
    }

    @Test fun aDateAheadOfTheClockShowsTheFullDate() {
        assertEquals("10/9/2026", string("2026-10-09T09:00:00Z"))
        // Later today by the clock (server and device disagree) is ahead too.
        assertEquals("10/7/2026", string("2026-10-07T15:05:00Z"))
    }

    @Test fun theDayBoundaryIsTheDevicesNotUtc() {
        // 23:30 UTC on the 6th is already the 7th in Madrid (UTC+2 in October): today, not yesterday.
        val madrid = ZoneId.of("Europe/Madrid")
        assertEquals("1:30 AM", string("2026-10-06T23:30:00Z", zone = madrid))
        assertEquals("Yesterday", string("2026-10-06T23:30:00Z"))
    }
}
