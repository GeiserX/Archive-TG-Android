package io.github.geiserx.tgarchive.feature.thread.cells

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.github.geiserx.tgarchive.R
import io.github.geiserx.tgarchive.api.model.*
import io.github.geiserx.tgarchive.feature.thread.FlowWithFooter
import io.github.geiserx.tgarchive.feature.thread.nonBlank
import io.github.geiserx.tgarchive.ui.shared.Avatar
import io.github.geiserx.tgarchive.ui.theme.TGArchiveTheme
import java.text.NumberFormat

internal fun phoneNumber(value: String?) = value.nonBlank()?.let {
    if (it.all(Char::isDigit)) "+$it" else it
}

@Composable
internal fun ContactCell(contact: Contact?) {
    val name = listOfNotNull(contact?.firstName.nonBlank(), contact?.lastName.nonBlank()).joinToString(" ")
    Row(
        Modifier.widthIn(min = 180.dp, max = 240.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(name, name, messageId = null, enabled = false, Modifier.size(44.dp))
        Column {
            Text(name.ifEmpty { stringResource(R.string.preview_kind_contact) }, style = MaterialTheme.typography.titleSmall)
            phoneNumber(contact?.phoneNumber)?.let {
                SelectionContainer { Text(it, style = MaterialTheme.typography.bodyMedium) }
            }
        }
    }
}

internal data class AnswerRow(val text: String, val fraction: Float?, val correct: Boolean)

internal fun Poll.rows(): List<AnswerRow> {
    val counts = results?.results.orEmpty()
    val total = maxOf(
        results?.totalVoters?.toDouble() ?: 0.0,
        counts.sumOf { (it.voters ?: 0L).coerceAtLeast(0).toDouble() },
    )
    return answers.orEmpty().map { answer ->
        val result = counts.firstOrNull { it.option != null && it.option == answer.option }
        val fraction = result?.voters?.let { if (total == 0.0) 0f else (it.coerceAtLeast(0) / total).toFloat() }
        AnswerRow(answer.text.orEmpty(), fraction, result?.correct == true)
    }
}

@Composable
internal fun PollCell(poll: Poll?, modifier: Modifier = Modifier, footer: (@Composable () -> Unit)? = null) {
    val locale = LocalConfiguration.current.locales[0]
    val percent = remember(locale) { NumberFormat.getPercentInstance(locale) }
    val rows = remember(poll) { poll?.rows().orEmpty() }
    Column(modifier.width(260.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            stringResource(if (poll?.quiz == true) R.string.chat_poll_quiz else R.string.preview_kind_poll),
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
        )
        val question = poll?.question.nonBlank()
        val body = MaterialTheme.typography.bodyMedium
        if (question == null && rows.all { it.text.isBlank() }) {
            Text(stringResource(R.string.chat_media_details_not_archived), style = body)
        }
        if (question != null) Text(question, style = MaterialTheme.typography.titleMedium)
        for (answer in rows) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(answer.text, Modifier.weight(1f), style = body)
                    if (answer.correct) {
                        val correct = stringResource(R.string.chat_poll_correct)
                        Icon(
                            painterResource(R.drawable.ic_chats_check), correct, Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                    answer.fraction?.let {
                        Text(percent.format(it), style = MaterialTheme.typography.labelLarge)
                    }
                }
                LinearProgressIndicator(
                    progress = { answer.fraction ?: 0f }, modifier = Modifier.fillMaxWidth().clearAndSetSemantics {},
                    trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.24f), drawStopIndicator = {},
                )
            }
        }
        val count = poll?.results?.totalVoters?.coerceAtLeast(0)?.let {
            val votes = pluralStringResource(R.plurals.chat_poll_voters, it.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
            "${NumberFormat.getIntegerInstance(locale).format(it)} $votes"
        }
        val facts = listOfNotNull(
            count,
            if (poll?.multipleChoice == true) stringResource(R.string.chat_poll_multiple) else null,
            if (poll?.closed == true) stringResource(R.string.chat_poll_closed) else null,
        )
        FlowWithFooter(footer, Modifier.fillMaxWidth()) {
            if (facts.isNotEmpty()) Text(
                facts.joinToString(" · "), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Preview
@Composable
private fun StructuredPreview() {
    TGArchiveTheme(dynamicColor = false) {
        Surface {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                ContactCell(Contact("A", "B", "123456"))
                PollCell(Poll(
                    question = "☀️ / 🌙", answers = listOf(PollAnswer("☀️", "a"), PollAnswer("🌙", "b")),
                    results = PollResults(4, listOf(PollOptionResult("a", 3), PollOptionResult("b", 1))),
                ))
                UnsupportedCellForPreview()
            }
        }
    }
}

@Composable
private fun UnsupportedCellForPreview() {
    MediaPlaceholder(stringResource(R.string.preview_kind_unsupported), compact = true)
}
