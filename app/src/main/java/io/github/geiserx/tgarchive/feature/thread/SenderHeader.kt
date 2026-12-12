package io.github.geiserx.tgarchive.feature.thread

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.geiserx.tgarchive.R
import io.github.geiserx.tgarchive.api.MediaRequest
import io.github.geiserx.tgarchive.api.model.Message
import io.github.geiserx.tgarchive.ui.navigation.LocalSessionImageLoader

// Local implementation of the shared avatar signature until the list package lands.
@Composable
internal fun Avatar(ref: String, title: String, messageId: Long?, enabled: Boolean, modifier: Modifier = Modifier) {
    val loader = LocalSessionImageLoader.current
    Box(
        modifier.clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer).clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        val initials = title.split(' ').filter(String::isNotBlank).take(2).joinToString("") {
            it.substring(0, it.offsetByCodePoints(0, 1)).uppercase()
        }
        Text(initials, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
        if (enabled && loader != null) AsyncImage(
            model = MediaRequest.Avatar(ref, messageId), imageLoader = loader,
            contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
        )
    }
}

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
