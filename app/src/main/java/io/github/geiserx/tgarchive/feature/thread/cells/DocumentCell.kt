package io.github.geiserx.tgarchive.feature.thread.cells

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import io.github.geiserx.tgarchive.R
import io.github.geiserx.tgarchive.media.MediaTarget

internal fun documentSymbol(mimeType: String?): String {
    val mime = mimeType.orEmpty().lowercase()
    return when {
        mime.startsWith("image/") -> "▧"
        mime.startsWith("video/") -> "▶"
        mime.startsWith("audio/") -> "♫"
        mime == "application/pdf" -> "📑"
        "zip" in mime || "compressed" in mime -> "🗜"
        else -> "📄"
    }
}

/** Test tags of [DocumentCell]. */
internal object DocumentCellTags {
    const val MENU = "thread.document.menu"
    const val SAVE_AS = "thread.document.saveAs"
}

/**
 * A file: tap opens it in another app. A long press, or TalkBack's actions,
 * offers Save As to a folder the reader picks, when [CellContext.onSaveAs] is set.
 */
@Composable
internal fun DocumentCell(target: MediaTarget, context: CellContext) {
    val file = target.media
    val reason = file.unavailable(context.noDownload)
    val busy = context.openingDocument == target
    val current by rememberUpdatedState(context)
    DisposableEffect(target) {
        onDispose { if (current.openingDocument == target) current.onDocumentDismiss(target) }
    }
    val saveAs = context.onSaveAs?.takeIf { reason == null }
    val saveLabel = stringResource(R.string.media_save_as)
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier.width(240.dp).heightIn(min = 48.dp)
            .combinedClickable(
                enabled = reason == null && context.openingDocument == null,
                role = Role.Button,
                onLongClick = saveAs?.let { { menu = true } },
            ) {
                context.onMedia(target)
            }
            .semantics {
                if (saveAs != null && context.openingDocument == null) {
                    customActions = listOf(CustomAccessibilityAction(saveLabel) { saveAs(target); true })
                }
            },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier.size(44.dp).background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (busy) CircularProgressIndicator(Modifier.size(24.dp))
            else Text(documentSymbol(file.mimeType), Modifier.clearAndSetSemantics {})
        }
        Column(Modifier.weight(1f)) {
            Text(
                file.displayName() ?: stringResource(R.string.preview_kind_document),
                maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall,
            )
            file.fileSize?.takeIf { it > 0 }?.let {
                Text(Formatter.formatFileSize(LocalContext.current, it), style = MaterialTheme.typography.bodySmall)
            }
            if (reason != null) Text(stringResource(reason), style = MaterialTheme.typography.bodySmall)
        }
        if (saveAs != null) {
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, modifier = Modifier.testTag(DocumentCellTags.MENU)) {
                DropdownMenuItem(
                    text = { Text(saveLabel) },
                    onClick = {
                        menu = false
                        saveAs(target)
                    },
                    modifier = Modifier.testTag(DocumentCellTags.SAVE_AS),
                )
            }
        }
    }
}
