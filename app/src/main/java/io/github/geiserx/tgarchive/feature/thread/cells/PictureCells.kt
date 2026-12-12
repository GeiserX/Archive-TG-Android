package io.github.geiserx.tgarchive.feature.thread.cells

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.network.HttpException
import io.github.geiserx.tgarchive.R
import io.github.geiserx.tgarchive.api.MediaRequest
import io.github.geiserx.tgarchive.api.MediaSource
import io.github.geiserx.tgarchive.api.model.MessageMedia
import io.github.geiserx.tgarchive.feature.thread.MediaTarget
import io.github.geiserx.tgarchive.feature.thread.MessageContent
import io.github.geiserx.tgarchive.feature.thread.PlaybackStatus
import io.github.geiserx.tgarchive.ui.navigation.LocalSessionImageLoader

/** Resolve opaque keys only after access checks. Never use a URL from the message. */
@Composable
internal fun ArchivePicture(
    file: MessageMedia,
    context: CellContext,
    thumbnail: Boolean,
    scale: ContentScale = ContentScale.Crop,
    overlay: @Composable () -> Unit = {},
    fallback: @Composable (Int) -> Unit,
) {
    val loader = LocalSessionImageLoader.current
    val model = remember(context, file, thumbnail, loader) {
        if (loader == null || file.unavailable(context.noDownload) != null) return@remember null
        val key = file.id ?: return@remember null
        val request = if (thumbnail) MediaRequest.Thumb(context.ref, key) else MediaRequest.Original(context.ref, key)
        when (val source = context.source(request)) {
            is MediaSource.Remote -> source.url.toString()
            is MediaSource.Asset -> "file:///android_asset/${source.path.removePrefix("/")}"
            MediaSource.Missing -> null
        }
    }
    var loaded by remember(model) { mutableStateOf(false) }
    var failure by remember(model) { mutableIntStateOf(0) }
    when {
        model == null || loader == null -> fallback(R.string.media_missing)
        failure != 0 -> fallback(failure)
        else -> AsyncImage(
            model = model,
            imageLoader = loader,
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = scale,
            onSuccess = { loaded = true },
            onError = { result ->
                failure = when ((result.result.throwable as? HttpException)?.response?.code) {
                    403 -> R.string.media_downloads_off
                    404 -> R.string.media_missing
                    else -> R.string.media_failed
                }
            },
        )
    }
    if (loaded && failure == 0) overlay()
}

@Composable
internal fun PhotoCell(target: MediaTarget, context: CellContext) {
    PictureFrame(target, context, R.string.preview_kind_photo)
}

@Composable
internal fun VideoCell(target: MediaTarget, context: CellContext) {
    PictureFrame(target, context, R.string.preview_kind_video, duration(target.media.duration))
}

@Composable
internal fun AnimationCell(target: MediaTarget, context: CellContext) {
    PictureFrame(target, context, R.string.preview_kind_animation, stringResource(R.string.preview_kind_animation))
}

@Composable
private fun PictureFrame(target: MediaTarget, context: CellContext, label: Int, badge: String? = null) {
    val file = target.media
    val reason = file.unavailable(context.noDownload)
    if (reason != null) {
        MediaPlaceholder(stringResource(reason))
        return
    }
    val name = stringResource(label)
    Box(
        Modifier.width(240.dp).aspectRatio(file.ratio()).clip(RoundedCornerShape(12.dp))
            .background(Color(0xff262626)).clickable(role = Role.Button) { context.onMedia(target) }
            .semantics { contentDescription = name },
        contentAlignment = Alignment.Center,
    ) {
        ArchivePicture(file, context, thumbnail = true) {
            if (label == R.string.preview_kind_photo) Text(stringResource(it), color = Color.White)
        }
        if (label != R.string.preview_kind_photo) {
            PlayGlyph(false)
            if (badge != null) Badge(badge, Modifier.align(Alignment.BottomStart))
        }
    }
}

@Composable
private fun Badge(text: String, modifier: Modifier) {
    Text(
        text, modifier.padding(8.dp).background(Color.Black.copy(alpha = 0.6f), CircleShape)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        color = Color.White, style = MaterialTheme.typography.labelSmall,
    )
}

@Composable
private fun PlayGlyph(playing: Boolean) {
    Box(
        Modifier.size(44.dp).background(Color.Black.copy(alpha = 0.5f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(if (playing) "Ⅱ" else "▶", Modifier.clearAndSetSemantics {}, color = Color.White, fontSize = 22.sp)
    }
}

@Composable
internal fun VideoNoteCell(target: MediaTarget, context: CellContext) {
    val file = target.media
    val reason = file.unavailable(context.noDownload)
    Column(Modifier.widthIn(max = 240.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (reason != null) {
            MediaPlaceholder(stringResource(reason), compact = true)
        } else {
            val state = playbackFor(target, context.playback)
            val playing = state?.status == PlaybackStatus.PLAYING
            val label = stringResource(R.string.preview_kind_video_note)
            val action = stringResource(if (playing) R.string.chat_pause else R.string.chat_play)
            Box(
                Modifier.width(200.dp).aspectRatio(1f).clip(CircleShape).background(Color(0xff262626))
                    .clickable(onClickLabel = action, role = Role.Button) { context.playback.toggle(target) }
                    .semantics { contentDescription = label },
                contentAlignment = Alignment.Center,
            ) {
                if (context.videoSurface != null && (playing || state?.status == PlaybackStatus.PAUSED)) {
                    context.videoSurface(target)
                } else {
                    ArchivePicture(file, context, thumbnail = true) {}
                }
                if (state?.status == PlaybackStatus.LOADING) CircularProgressIndicator(color = Color.White)
                else if (!playing || context.videoSurface == null) PlayGlyph(playing)
                timeText(file, state)?.let { Badge(it, Modifier.align(Alignment.BottomCenter)) }
            }
            androidx.compose.material3.TextButton(onClick = { context.onMedia(target) }) {
                Text("⛶  $label")
            }
            PlaybackProblem(file, state?.status)
        }
        Transcript(file, context.noDownload)
    }
}

internal fun MessageMedia.drawableSticker(): Boolean {
    val name = fileName.orEmpty().lowercase()
    val mime = mimeType.orEmpty().lowercase()
    if (mime == "application/x-tgsticker" || mime == "video/webm" ||
        name.endsWith(".tgs") || name.endsWith(".webm")) return false
    return mime.startsWith("image/") || name.endsWith(".webp") || name.endsWith(".png")
}

@Composable
internal fun StickerCell(sticker: MessageContent.Sticker, context: CellContext) {
    val file = sticker.media
    val reason = file.unavailable(context.noDownload)
    if (file.drawableSticker() && reason != null) {
        MediaPlaceholder(stringResource(reason), compact = true)
        return
    }
    val label = listOfNotNull(stringResource(R.string.preview_kind_sticker), sticker.emoji).joinToString(" ")
    Box(
        Modifier.width(160.dp).aspectRatio(1f).clearAndSetSemantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        val fallback: @Composable () -> Unit = {
            Text(sticker.emoji ?: "☺", fontSize = 64.sp, lineHeight = 72.sp, maxLines = 1)
        }
        if (file.drawableSticker()) {
            // The session loader supplies AnimatedImageDecoder on API 28+.
            ArchivePicture(file, context, thumbnail = false, ContentScale.Fit) { fallback() }
        } else fallback()
    }
}
