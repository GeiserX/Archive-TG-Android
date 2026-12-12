package io.github.geiserx.tgarchive.feature.thread

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.geiserx.tgarchive.R
import io.github.geiserx.tgarchive.api.model.Message
import io.github.geiserx.tgarchive.feature.thread.cells.CellContext
import io.github.geiserx.tgarchive.feature.thread.cells.MediaCell
import io.github.geiserx.tgarchive.ui.theme.ArchiveDimens
import io.github.geiserx.tgarchive.ui.theme.ArchiveTheme
import java.text.NumberFormat
import java.time.ZoneId
import java.util.Date

@Composable
internal fun MessageRow(
    message: Message,
    previous: Message?,
    context: CellContext,
    topic: Long?,
    showSenders: Boolean,
    highlight: Boolean,
    jump: (Long) -> Unit,
) {
    val zone = ZoneId.systemDefault()
    val day = message.startsDay(previous, zone)
    val run = message.startsRun(previous, day)
    val avatar = showSenders && !message.isOutgoing
    Column(
        Modifier.fillMaxWidth().padding(top = if (run && !day) 6.dp else 0.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (day) {
            Spacer(Modifier.height(6.dp))
            DayHeader(message.date.atZone(zone).toLocalDate())
            Spacer(Modifier.height(12.dp))
        }
        val row = Modifier.testTag("message.${message.id}").semantics { selected = highlight }
        val outline = if (highlight) Modifier.border(2.dp, ArchiveTheme.colors.anchorStroke, RoundedCornerShape(18.dp))
        else Modifier
        if (message.service) {
            Box(row.then(outline).padding(vertical = 2.dp)) { ServiceRow(message) }
        } else {
            Row(
                Modifier.fillMaxWidth().padding(
                    start = if (message.isOutgoing) 40.dp else 0.dp,
                    end = if (message.isOutgoing) 0.dp else 40.dp,
                ),
                horizontalArrangement = if (message.isOutgoing) Arrangement.End else Arrangement.Start,
            ) {
                if (avatar) {
                    if (run) Avatar(
                        context.ref, message.sender.orEmpty(), message.id, !message.senderAvatarUrl.isNullOrBlank(),
                        Modifier.size(32.dp),
                    ) else Spacer(Modifier.width(32.dp))
                    Spacer(Modifier.width(6.dp))
                }
                MessageBubble(message, context, topic, avatar && run, jump, row.then(outline))
            }
        }
    }
}

@Composable
private fun MessageBubble(
    message: Message,
    context: CellContext,
    topic: Long?,
    showSender: Boolean,
    jump: (Long) -> Unit,
    modifier: Modifier,
) {
    val content = remember(message) { message.content() }
    val quote = remember(message, topic) { message.quote(topic) }
    val forwarded = message.rawData?.forwardFromName.nonBlank()
    val text = message.text?.takeIf(String::isNotBlank)
    val bare = !showSender && text == null && quote == null && forwarded == null &&
        (content is MessageContent.Sticker || content is MessageContent.VideoNote)
    val colors = ArchiveTheme.colors
    val background = if (message.isOutgoing) colors.bubbleOutgoing else colors.bubbleIncoming
    val body = if (bare) Modifier else Modifier.background(background, RoundedCornerShape(18.dp))
        .padding(horizontal = 10.dp, vertical = 8.dp)
    Column(
        modifier.widthIn(max = ArchiveDimens.bubbleMaxWidth).alpha(if (message.isDeleted) 0.62f else 1f).then(body),
        verticalArrangement = Arrangement.spacedBy(if (bare) 4.dp else 6.dp),
        horizontalAlignment = if (bare && message.isOutgoing) Alignment.End else Alignment.Start,
    ) {
        if (showSender) SenderHeader(message)
        if (forwarded != null) Text(
            stringResource(R.string.chat_forwarded_from, forwarded),
            style = MaterialTheme.typography.bodySmall, fontStyle = FontStyle.Italic,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (quote != null) ReplyQuote(quote, jump)
        MediaCell(content, message.id, context)
        if (text != null) EntityText(text, message.rawData?.entities)
        if (!bare) ReactionChips(message)
        val footer = if (bare) Modifier.background(colors.serviceCapsule, RoundedCornerShape(16.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp) else Modifier.align(Alignment.End)
        MessageFooter(message, footer)
        if (bare) ReactionChips(message)
    }
}

@Composable
private fun ReplyQuote(quote: Quote, jump: (Long) -> Unit) {
    val text = quote.text ?: stringResource(quote.label ?: R.string.preview_kind_message)
    val label = stringResource(R.string.chat_reply_to, quote.author.orEmpty(), text)
    val bar = ArchiveTheme.colors.quoteBar
    Column(
        Modifier.widthIn(max = 240.dp).heightIn(min = 48.dp).clip(RoundedCornerShape(6.dp))
            .background(ArchiveTheme.colors.quoteBackground)
            .clickable(role = Role.Button) { jump(quote.id) }
            .testTag("reply.${quote.id}").semantics { contentDescription = label }
            .drawBehind { drawRect(bar, size = Size(3.dp.toPx(), size.height)) }
            .padding(horizontal = 9.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        quote.author?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = bar) }
        Text(text, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ReactionChips(message: Message) {
    val chips = message.reactions.orEmpty().filter { it.count > 0 }
    val removed = message.takenBack
    if (chips.isEmpty() && removed == 0L) return
    val locale = LocalConfiguration.current.locales[0]
    val numbers = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    val capsule = RoundedCornerShape(16.dp)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for (chip in chips) {
            Row(
                Modifier.background(MaterialTheme.colorScheme.surface.copy(alpha = .7f), capsule)
                    .padding(horizontal = 7.dp, vertical = 3.dp).semantics(mergeDescendants = true) {},
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                if (chip.emoji.startsWith("custom_")) {
                    val label = stringResource(R.string.chat_reaction_custom)
                    Text("✨", Modifier.clearAndSetSemantics { contentDescription = label }, style = MaterialTheme.typography.bodySmall)
                } else Text(chip.emoji, style = MaterialTheme.typography.bodySmall)
                Text(numbers.format(chip.count), style = MaterialTheme.typography.bodySmall)
            }
        }
        if (removed > 0) Text(
            stringResource(R.string.chat_reactions_taken_back, removed),
            Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, capsule)
                .padding(horizontal = 7.dp, vertical = 3.dp),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun MessageFooter(message: Message, modifier: Modifier) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val time = remember(message.date, context, configuration) {
        android.text.format.DateFormat.getTimeFormat(context).format(Date.from(message.date))
    }
    val style = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    FlowRow(modifier.semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (message.isDeleted) Text("🗑 ${stringResource(R.string.chat_deleted)}", style = style)
        if (message.isPinned) {
            val label = stringResource(R.string.chat_pinned)
            Text("📌", Modifier.clearAndSetSemantics { contentDescription = label }, style = style)
        }
        if (message.edited) Text(stringResource(R.string.chat_edited), style = style)
        Text(time, style = style)
    }
}
