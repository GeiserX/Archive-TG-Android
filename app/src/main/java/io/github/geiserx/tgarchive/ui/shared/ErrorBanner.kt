package io.github.geiserx.tgarchive.ui.shared

import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.github.geiserx.tgarchive.R
import io.github.geiserx.tgarchive.api.ApiError
import io.github.geiserx.tgarchive.api.canRetry
import io.github.geiserx.tgarchive.api.message
import io.github.geiserx.tgarchive.media.formatPlaybackTime
import io.github.geiserx.tgarchive.ui.theme.ArchiveDimens
import io.github.geiserx.tgarchive.ui.theme.ArchiveTheme
import io.github.geiserx.tgarchive.ui.theme.TGArchiveTheme
import kotlinx.coroutines.delay

/**
 * One error sentence at the top of a screen, with an optional Retry and an
 * optional close button. Every screen shows its errors this way, and the shell
 * shows the connection problem with it.
 *
 * A screen places the banner itself, above its content (never as an overlay
 * over the first row): `Column { message?.let { ErrorBanner(it, onRetry = ...) }; content() }`.
 * Pass null for an action the screen does not offer. A cancelled request is
 * not an error: the caller shows no banner for it. With [good] it says that
 * something worked, with a check mark instead of the warning sign. While
 * [retrying], progress takes the place of Retry. For [wait] seconds, Retry only
 * counts down: the server asked for that pause.
 *
 * At large font scales the actions move under the sentence, so the sentence
 * keeps the full width and Retry stays a full-size target.
 */
@Composable
fun ErrorBanner(
    message: String,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null,
    onDismiss: (() -> Unit)? = null,
    good: Boolean = false,
    retrying: Boolean = false,
    wait: Long = 0,
) {
    val stacked = LocalDensity.current.fontScale >= LARGE_FONT_SCALE
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .testTag(ErrorBannerTags.BANNER),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        if (stacked) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BannerMessage(message, good, Modifier.fillMaxWidth())
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BannerActions(onRetry, onDismiss, retrying, wait)
                }
            }
        } else {
            Row(
                modifier = Modifier.padding(start = 12.dp, top = 4.dp, bottom = 4.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BannerMessage(message, good, Modifier.weight(1f).padding(vertical = 8.dp))
                BannerActions(onRetry, onDismiss, retrying, wait)
            }
        }
    }
}

/** The banner of [error], with a Retry only where the same try can work, and only once the server takes it. */
@Composable
fun ErrorBanner(
    error: ApiError,
    onRetry: (() -> Unit)?,
    modifier: Modifier = Modifier,
    message: String = error.message(),
    onDismiss: (() -> Unit)? = null,
    retrying: Boolean = false,
    elapsed: () -> Long = SystemClock::elapsedRealtime,
) = ErrorBanner(
    message, modifier, onRetry.takeIf { error.canRetry }, onDismiss, retrying = retrying, wait = error.waitSeconds(elapsed),
)

/** The seconds left of the pause the server asked for with this error, counting down to 0. */
@Composable
private fun ApiError.waitSeconds(elapsed: () -> Long): Long {
    val until = (this as? ApiError.TooManyRequests)?.until ?: return 0
    var now by remember(until) { mutableLongStateOf(elapsed()) }
    LaunchedEffect(until) {
        while (now < until) {
            delay(minOf(until - now, 1_000))
            now = elapsed()
        }
    }
    return (until - now + 999).coerceAtLeast(0) / 1_000
}

/** Test tags, so every lane's tests find the banner the same way. */
object ErrorBannerTags {
    const val BANNER = "banner"
    const val MESSAGE = "banner.message"
    const val RETRY = "banner.retry"
    const val RETRYING = "banner.retrying"
    const val DISMISS = "banner.dismiss"
}

/** From this font scale on, the actions stack under the sentence. */
private const val LARGE_FONT_SCALE = 1.5f

@Composable
private fun BannerMessage(message: String, good: Boolean, modifier: Modifier) {
    Row(modifier = modifier, verticalAlignment = Alignment.Top) {
        Icon(
            painter = painterResource(if (good) R.drawable.ic_chats_check else R.drawable.ic_warning),
            // Decorative: the sentence says what went wrong.
            contentDescription = null,
            tint = if (good) MaterialTheme.colorScheme.primary else ArchiveTheme.colors.warning,
            modifier = Modifier.padding(top = 2.dp, end = 8.dp).size(18.dp),
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier
                .testTag(ErrorBannerTags.MESSAGE)
                .semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
}

@Composable
private fun BannerActions(onRetry: (() -> Unit)?, onDismiss: (() -> Unit)?, retrying: Boolean, wait: Long) {
    if (retrying) {
        Box(Modifier.size(ArchiveDimens.minTouchTarget).testTag(ErrorBannerTags.RETRYING), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(Modifier.size(24.dp))
        }
    } else if (onRetry != null) {
        TextButton(
            onClick = onRetry,
            enabled = wait == 0L,
            modifier = Modifier
                .widthIn(min = ArchiveDimens.minTouchTarget)
                .testTag(ErrorBannerTags.RETRY),
        ) {
            Text(
                if (wait == 0L) stringResource(R.string.banner_retry)
                else stringResource(R.string.banner_retry_in, formatPlaybackTime(wait * 1_000).orEmpty()),
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
    if (onDismiss != null) {
        IconButton(onClick = onDismiss, modifier = Modifier.testTag(ErrorBannerTags.DISMISS)) {
            Icon(
                painter = painterResource(R.drawable.ic_close),
                contentDescription = stringResource(R.string.banner_dismiss),
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun ErrorBannerPreview() {
    TGArchiveTheme(dynamicColor = false) {
        ErrorBanner(message = "The server could not be reached.", onRetry = {}, onDismiss = {})
    }
}
