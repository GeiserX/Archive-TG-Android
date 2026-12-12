package io.github.geiserx.tgarchive.feature.search

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.geiserx.tgarchive.R
import io.github.geiserx.tgarchive.api.ApiError
import io.github.geiserx.tgarchive.api.model.SearchChat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

/*
 * Local stand-ins for shared pieces other lanes own and have not published yet
 * (docs/DESIGN.md, "File ownership and merge order"). Each one copies the iOS
 * behaviour so the screen is complete today. When the owner's version lands,
 * the search screen switches to it and the stand-in is deleted:
 * - SearchAvatar     -> lane B `ui/shared/Avatar.kt`
 * - relativeDate     -> lane B `ui/shared/RelativeDate.kt`
 * - keptName/title   -> lane B's chat title helper
 * - errorMessage     -> lane G `api/ApiErrorMessage.kt` (`ApiError.message()`)
 */

/** The name the archive kept for the hit's chat, or null when none is left. */
internal val SearchChat.keptName: String?
    get() {
        title?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        val name = listOfNotNull(firstName?.trim(), lastName?.trim()).filter { it.isNotEmpty() }.joinToString(" ")
        if (name.isNotEmpty()) return name
        username?.trim()?.takeIf { it.isNotEmpty() }?.let { return "@$it" }
        return null
    }

/** Title, else first and last name, else `@username`, else "Deleted account". */
@Composable
internal fun SearchChat.displayTitle(): String = keptName ?: stringResource(R.string.chat_deleted_account)

/** The account behind the chat was deleted and the title is the name the archive kept. */
internal val SearchChat.showsDeletedAccountMarker: Boolean
    get() = accountDeletedAt != null && keptName != null

/**
 * The row date as the chat list writes it: the time today, "Yesterday", the
 * weekday within a week, else the day and month (and year when it differs).
 */
internal fun relativeDate(
    date: Instant,
    yesterday: String,
    now: Instant = Instant.now(),
    zone: ZoneId = ZoneId.systemDefault(),
    locale: Locale = Locale.getDefault(),
): String {
    val day = date.atZone(zone).toLocalDate()
    val today = now.atZone(zone).toLocalDate()
    val days = ChronoUnit.DAYS.between(day, today)
    return when {
        days == 0L -> DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale).format(date.atZone(zone))
        days < 0L -> DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT).withLocale(locale).format(day)
        days == 1L -> yesterday
        days < 7L -> day.dayOfWeek.getDisplayName(TextStyle.FULL, locale)
        day.year == today.year -> DateTimeFormatter.ofPattern(shortPattern(locale, withYear = false), locale).format(day)
        else -> DateTimeFormatter.ofPattern(shortPattern(locale, withYear = true), locale).format(day)
    }
}

private fun shortPattern(locale: Locale, withYear: Boolean): String {
    val dayFirst = LocalDate.of(2001, 2, 3).let {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT).withLocale(locale).format(it).trimStart().startsWith("3")
    }
    val dayMonth = if (dayFirst) "d MMM" else "MMM d"
    return if (withYear) "$dayMonth${if (dayFirst) "" else ","} yyyy" else dayMonth
}

/** Initials on a colour picked from the chat ref, until lane B's avatar with the real picture lands. */
@Composable
internal fun SearchAvatar(ref: String, title: String, modifier: Modifier = Modifier) {
    val palette = listOf(
        Color(0xFFE17076), Color(0xFFF4A64F), Color(0xFFA695E7), Color(0xFF7BC862),
        Color(0xFF6EC9CB), Color(0xFF65AADD), Color(0xFFEE7AAE),
    )
    val seed = ref.fold(0) { acc, c -> (acc * 31 + c.code) and 0x7FFFFFFF }
    val initials = title.split(' ').filter { it.isNotBlank() }.take(2)
        .joinToString("") { word -> word.trimStart('@').take(1).uppercase() }
    Box(
        modifier = modifier
            .size(52.dp)
            .background(palette[seed % palette.size], CircleShape)
            .clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) {
        Text(initials, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 19.sp)
    }
}

/** The sentence for a failed search. */
@Composable
internal fun errorMessage(error: ApiError): String {
    if (error is ApiError.Http) return stringResource(R.string.api_error_server, error.status)
    return stringResource(
        when (error) {
            ApiError.InvalidRequest -> R.string.api_error_bad_request
            ApiError.AccessDenied, ApiError.DownloadsDisabled -> R.string.api_error_forbidden
            ApiError.NotFound -> R.string.api_error_not_found
            ApiError.RateLimited -> R.string.api_error_rate_limited
            ApiError.DatabaseUnavailable -> R.string.api_error_server_unavailable
            ApiError.Timeout -> R.string.api_error_timed_out
            ApiError.Tls -> R.string.api_error_certificate
            ApiError.SessionEnded -> R.string.api_error_unauthorized
            ApiError.WrongServer, ApiError.InvalidServer -> R.string.api_error_not_an_archive_server
            ApiError.HttpsRequired -> R.string.api_error_https_required
            ApiError.SetupRequired -> R.string.api_error_setup_required
            ApiError.Decoding, ApiError.Storage -> R.string.api_error_decoding
            else -> R.string.api_error_offline
        },
    )
}

/** Small line icons drawn in code, so this lane adds no shared drawable resources. */
internal object SearchIcons {
    val Search: ImageVector = icon(
        "M15.5,14h-0.79l-0.28,-0.27C15.41,12.59 16,11.11 16,9.5 16,5.91 13.09,3 9.5,3S3,5.91 3,9.5 " +
            "5.91,16 9.5,16c1.61,0 3.09,-0.59 4.23,-1.57l0.27,0.28v0.79l5,4.99L20.49,19l-4.99,-5zM9.5,14" +
            "C7.01,14 5,11.99 5,9.5S7.01,5 9.5,5 14,7.01 14,9.5 11.99,14 9.5,14z",
    )
    val Clear: ImageVector = icon(
        "M12,2C6.47,2 2,6.47 2,12s4.47,10 10,10 10,-4.47 10,-10S17.53,2 12,2zM17,15.59L15.59,17 12,13.41 " +
            "8.41,17 7,15.59 10.59,12 7,8.41 8.41,7 12,10.59 15.59,7 17,8.41 13.41,12 17,15.59z",
    )
    val Trash: ImageVector = icon(
        "M6,19c0,1.1 0.9,2 2,2h8c1.1,0 2,-0.9 2,-2V7H6v12zM8,9h8v10H8V9zM15.5,4l-1,-1h-5l-1,1H5v2h14V4z",
    )
    val Waveform: ImageVector = icon(
        "M7,18h2V6H7v12zM11,22h2V2h-2v20zM3,14h2v-4H3v4zM15,18h2V6h-2v12zM19,10v4h2v-4h-2z",
    )
    val TextBubble: ImageVector = icon(
        "M20,2H4c-1.1,0 -2,0.9 -2,2v18l4,-4h14c1.1,0 2,-0.9 2,-2V4c0,-1.1 -0.9,-2 -2,-2zM20,16H5.17L4,17.17V4h16v12z" +
            "M6,12h8v2H6zM6,9h12v2H6zM6,6h12v2H6z",
    )
    val Hash: ImageVector = icon(
        "M20,10V8h-4V4h-2v4h-4V4H8v4H4v2h4v4H4v2h4v4h2v-4h4v4h2v-4h4v-2h-4v-4h4zM14,14h-4v-4h4v4z",
    )
    val DeletedAccount: ImageVector = icon(
        "M12,12c2.21,0 4,-1.79 4,-4s-1.79,-4 -4,-4 -4,1.79 -4,4 1.79,4 4,4zM12,14c-2.67,0 -8,1.34 -8,4v2h10.5" +
            "c-0.32,-0.6 -0.5,-1.28 -0.5,-2 0,-1.47 0.72,-2.77 1.82,-3.58C14.4,14.13 13.03,14 12,14zM20.59,15" +
            "L19,16.59 17.41,15 16,16.41 17.59,18 16,19.59 17.41,21 19,19.41 20.59,21 22,19.59 20.41,18 22,16.41z",
    )

    private fun icon(path: String): ImageVector = ImageVector.Builder(
        defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f,
    ).addPath(PathParser().parsePathString(path).toNodes(), fill = SolidColor(Color.Black)).build()
}

/** The theme's secondary text colour, as iOS's `.secondary`. */
internal val secondaryText: Color @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
