package io.github.geiserx.tgarchive.feature.thread.cells

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.geiserx.tgarchive.R
import io.github.geiserx.tgarchive.api.model.MessageMedia
import io.github.geiserx.tgarchive.feature.thread.*
import io.github.geiserx.tgarchive.media.MediaTarget
import io.github.geiserx.tgarchive.media.Playback
import io.github.geiserx.tgarchive.media.PlaybackState
import io.github.geiserx.tgarchive.media.PlaybackStatus
import io.github.geiserx.tgarchive.ui.theme.ArchiveTheme
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

@Composable
internal fun playbackFor(target: MediaTarget, playback: Playback): PlaybackState? {
    // Only the active cell recomposes on position ticks.
    val changes = remember(target, playback) {
        playback.state.map { it.takeIf { state -> state.target == target } }.distinctUntilChanged()
    }
    val value by changes.collectAsStateWithLifecycle(initialValue = null)
    val activity = LocalActivity.current
    DisposableEffect(target, playback, activity) {
        onDispose { if (activity?.isChangingConfigurations != true && playback.state.value.target == target) playback.stop() }
    }
    return value
}

/** How far it has played, or its length while it stands at the start, as after it has played to the end. */
internal fun timeText(file: MessageMedia, state: PlaybackState?): String? =
    if (state != null && (state.status == PlaybackStatus.PLAYING || state.status == PlaybackStatus.PAUSED && state.elapsedMs > 0)) {
        duration(state.elapsedMs / 1000.0)
    } else duration(file.duration ?: state?.durationMs?.let { it / 1000.0 })

internal fun MessageMedia.transcriptText(noDownload: Boolean): String? {
    if (noDownload || this.noDownload == true) return null
    // The array is newest first (API.md): take its first finished item, then the singular one.
    return (transcripts.orEmpty() + listOfNotNull(transcript))
        .firstOrNull { it.status == "done" && !it.text.isNullOrBlank() }
        ?.text.nonBlank()
}

@Composable
internal fun Transcript(file: MessageMedia, noDownload: Boolean) {
    val text = remember(file, noDownload) { file.transcriptText(noDownload) } ?: return
    var expanded by rememberSaveable(file.id) { mutableStateOf(false) }
    val long = text.codePointCount(0, text.length) > 120
    val label = stringResource(R.string.chat_transcript)
    Column(
        Modifier.width(240.dp).background(ArchiveTheme.colors.bubbleInset, MaterialTheme.shapes.small)
            .padding(10.dp).semantics { contentDescription = label },
    ) {
        SelectionContainer {
            Text(
                text, maxLines = if (long && !expanded) 3 else Int.MAX_VALUE,
                overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium,
            )
        }
        if (long) TextButton({ expanded = !expanded }, contentPadding = PaddingValues(vertical = 8.dp)) {
            Text(
                stringResource(if (expanded) R.string.chat_transcript_less else R.string.chat_transcript_more),
                color = ArchiveTheme.colors.insetAccent,
            )
        }
    }
}

@Composable
internal fun PlaybackProblem(file: MessageMedia, status: PlaybackStatus?) {
    val label = when (status) {
        PlaybackStatus.UNSUPPORTED -> when {
            file.type != "voice" -> R.string.chat_audio_unsupported
            file.transcriptText(false) == null -> R.string.chat_voice_unsupported
            else -> R.string.chat_voice_unsupported_transcript
        }
        PlaybackStatus.FAILED -> R.string.media_failed
        else -> return
    }
    Text(stringResource(label), style = MaterialTheme.typography.bodySmall)
}

@Composable
internal fun VoiceCell(target: MediaTarget, context: CellContext, modifier: Modifier, footer: (@Composable () -> Unit)?) =
    Sound(target, context, voice = true, modifier, footer)

@Composable
internal fun AudioCell(target: MediaTarget, context: CellContext, modifier: Modifier, footer: (@Composable () -> Unit)?) =
    Sound(target, context, voice = false, modifier, footer)

@Composable
private fun Sound(
    target: MediaTarget, context: CellContext, voice: Boolean, modifier: Modifier, footer: (@Composable () -> Unit)?,
) {
    val file = target.media
    val reason = file.unavailable(context.noDownload)
    val state = if (reason == null) playbackFor(target, context.playback) else null
    val active = state?.status == PlaybackStatus.PLAYING
    val length = state?.durationMs?.toDouble() ?: ((file.duration ?: 0.0) * 1000)
    val progress = if (length > 0) ((state?.elapsedMs ?: 0L) / length).toFloat().coerceIn(0f, 1f) else 0f
    val label = stringResource(if (voice) R.string.preview_kind_voice else R.string.preview_kind_audio)
    val action = stringResource(if (active) R.string.chat_pause else R.string.chat_play)
    val problem = reason != null || state?.status == PlaybackStatus.UNSUPPORTED || state?.status == PlaybackStatus.FAILED
    // Something else stands under the controls, so the message's time goes under that.
    val under = problem || file.transcriptText(context.noDownload) != null
    Column(modifier.width(240.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // A tap beside the button works too. TalkBack has the button, so this adds nothing for it to read.
        val tap = if (reason != null) Modifier else Modifier.pointerInput(target, context) {
            detectTapGestures { context.playback.toggle(target) }
        }
        Row(tap, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FilledIconButton(
                onClick = { context.playback.toggle(target) },
                enabled = reason == null,
                modifier = Modifier.size(48.dp).semantics { contentDescription = "$action · $label" },
            ) {
                if (state?.status == PlaybackStatus.LOADING) {
                    CircularProgressIndicator(Modifier.size(24.dp), color = LocalContentColor.current)
                } else Icon(painterResource(if (active) R.drawable.ic_pause else R.drawable.ic_play), contentDescription = null)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (!voice) FileName(file.displayName() ?: label, MaterialTheme.typography.titleSmall)
                if (voice) WaveProgress(progress) else LinearProgressIndicator(
                    progress = { progress }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.24f), drawStopIndicator = {},
                )
                FlowWithFooter(footer.takeIf { !under }, Modifier.fillMaxWidth()) {
                    timeText(file, state)?.let {
                        Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        if (reason != null) Text(stringResource(reason), style = MaterialTheme.typography.bodySmall)
        else PlaybackProblem(file, state?.status)
        Transcript(file, context.noDownload)
        if (under && footer != null) FlowWithFooter(footer, Modifier.fillMaxWidth()) {}
    }
}

// The archive supplies duration only. The bars are a progress indicator, independent of the recording.
@Composable
private fun WaveProgress(progress: Float) {
    val accent = MaterialTheme.colorScheme.primary
    Canvas(
        Modifier.fillMaxWidth().height(24.dp).semantics {
            progressBarRangeInfo = ProgressBarRangeInfo(progress, 0f..1f)
        },
    ) {
        val step = 4.dp.toPx()
        val count = (size.width / step).toInt()
        repeat(count) { i ->
            val x = step * (i + 0.5f)
            val h = size.height * (0.10f + (i * 13 % 17) * 0.02f)
            drawLine(
                if (x <= size.width * progress) accent else accent.copy(alpha = 0.32f),
                Offset(x, center.y - h), Offset(x, center.y + h), step * 0.6f, StrokeCap.Round,
            )
        }
    }
}
