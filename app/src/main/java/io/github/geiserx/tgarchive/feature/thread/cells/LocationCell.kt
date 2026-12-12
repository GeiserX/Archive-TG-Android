package io.github.geiserx.tgarchive.feature.thread.cells

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import io.github.geiserx.tgarchive.R
import io.github.geiserx.tgarchive.feature.thread.MessageContent
import io.github.geiserx.tgarchive.feature.thread.nonBlank
import java.util.Locale

internal val mapName = Regex("""map_[0-9a-f]{16}\.(jpg|png)""", RegexOption.IGNORE_CASE)

internal class LocationDetails(location: MessageContent.Location) {
    private val geo = location.raw?.geo
    val venue = location.raw?.venue.takeIf { location.kind == "venue" }
    private val live = location.raw?.geoLive.takeIf { location.kind == "geo_live" }
    val hasDetails = venue != null || live != null || geo != null
    // Take latitude and longitude from one source, never one from each.
    private val pair = listOf(venue?.lat to venue?.long, live?.lat to live?.long, geo?.lat to geo?.long)
        .firstOrNull { (a, b) -> a != null && b != null }
    private val lat = pair?.first
    private val lon = pair?.second
    val coordinates = if (lat != null && lon != null && lat in -90.0..90.0 && lon in -180.0..180.0) {
        String.format(Locale.ROOT, "%.6f, %.6f", lat, lon)
    } else null
    val uri = coordinates?.replace(", ", ",")?.let { "geo:$it?q=$it" }
}

@Composable
internal fun LocationCell(location: MessageContent.Location, context: CellContext) {
    val details = remember(location) { LocationDetails(location) }
    val android = LocalContext.current
    var missingApp by remember(location) { mutableStateOf(false) }
    val label = stringResource(R.string.chat_location_open_in_maps)
    val file = location.media?.takeIf {
        it.unavailable(context.noDownload) == null && mapName.matches(it.fileName.orEmpty())
    }
    val action = if (details.uri == null) Modifier else Modifier.clickable(onClickLabel = label, role = Role.Button) {
        try {
            android.startActivity(Intent(Intent.ACTION_VIEW, details.uri.toUri()))
        } catch (_: ActivityNotFoundException) {
            missingApp = true
        } catch (_: SecurityException) {
            missingApp = true
        }
    }
    Column(Modifier.width(240.dp).then(action), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            Modifier.fillMaxWidth().heightIn(min = 150.dp).clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer),
            contentAlignment = Alignment.Center,
        ) {
            val fallback: @Composable () -> Unit = {
                Text(
                    details.coordinates ?: stringResource(
                        if (details.hasDetails) R.string.chat_location_unavailable
                        else R.string.chat_media_details_not_archived,
                    ),
                    Modifier.padding(8.dp), style = MaterialTheme.typography.bodySmall,
                )
            }
            if (file != null) {
                Box(Modifier.fillMaxWidth().height(150.dp), contentAlignment = Alignment.Center) {
                    ArchivePicture(file, context, thumbnail = false, overlay = {
                        if (details.uri != null) MapPin()
                    }) { fallback() }
                }
            } else fallback()
        }
        if (location.kind == "geo_live") {
            Text(stringResource(R.string.preview_kind_live_location), style = MaterialTheme.typography.labelMedium)
        }
        details.venue?.title.nonBlank()?.let { Text(it, style = MaterialTheme.typography.titleSmall) }
        val address = details.venue?.address.nonBlank()
        if (address != null) Text(address, style = MaterialTheme.typography.bodySmall)
        if (file != null && details.coordinates != null) {
            Text(details.coordinates, style = MaterialTheme.typography.bodySmall)
        }
        if (missingApp) Text(stringResource(R.string.chat_location_unavailable))
    }
}

@Composable
private fun MapPin() {
    Canvas(Modifier.size(48.dp)) {
        val red = Color(0xffbb2323)
        val r = 9.dp.toPx()
        val top = Offset(center.x, center.y - r * 1.6f)
        drawPath(Path().apply {
            moveTo(top.x - r, top.y)
            lineTo(top.x + r, top.y)
            lineTo(center.x, center.y)
            close()
        }, red)
        drawCircle(red, r, top)
        drawCircle(Color.White, r * 0.4f, top)
    }
}
