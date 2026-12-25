package io.github.geiserx.tgarchive.feature.thread

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.geiserx.tgarchive.R
import io.github.geiserx.tgarchive.api.model.Message

@Composable
internal fun SenderHeader(message: Message) {
    val name = message.sender
    val deleted = message.senderAccountDeletedAt != null
    if (name == null && !deleted) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (name != null) Text(
            name, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        if (deleted) Text(
            stringResource(R.string.chat_deleted_account), style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
