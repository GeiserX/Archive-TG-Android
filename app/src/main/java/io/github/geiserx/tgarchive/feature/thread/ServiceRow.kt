package io.github.geiserx.tgarchive.feature.thread

import android.text.format.DateFormat
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.geiserx.tgarchive.R
import io.github.geiserx.tgarchive.api.model.Message
import io.github.geiserx.tgarchive.ui.theme.ArchiveTheme
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Composable
internal fun DayHeader(day: LocalDate) {
    val today = LocalDate.now()
    val locale = LocalConfiguration.current.locales[0]
    val title = when (day) {
        today -> stringResource(R.string.chat_day_today)
        today.minusDays(1) -> stringResource(R.string.date_yesterday)
        else -> remember(day, today, locale) {
            val skeleton = if (day.year == today.year) "EEEEMMMMd" else "yEEEEMMMMd"
            day.format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale))
        }
    }
    Capsule(title, Modifier.semantics { heading() })
}

@Composable
private fun Capsule(text: String, modifier: Modifier = Modifier, @DrawableRes icon: Int? = null) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier.background(ArchiveTheme.colors.serviceCapsule, RoundedCornerShape(18.dp))
            .padding(horizontal = 12.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(painterResource(icon), contentDescription = null, Modifier.size(16.dp).testTag("service.glyph"), tint = color)
        Text(text, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium, color = color)
    }
}

@Composable
internal fun ServiceRow(message: Message) {
    val sentence = message.text.nonBlank() ?: serviceSentence(message)
    if (sentence != null) Capsule(sentence)
    // An action this version does not know: a neutral glyph, so nothing is invented.
    else Capsule(stringResource(R.string.chat_service), icon = R.drawable.ic_kind_service)
}

// Same action table as the list preview. Replace with shared ServiceText when lane B lands.
@Composable
private fun serviceSentence(message: Message): String? {
    val actor = message.sender
    val title = message.rawData?.newTitle.nonBlank()
    @Composable fun named(withName: Int, anonymous: Int): String =
        if (actor == null) stringResource(anonymous) else stringResource(withName, actor)
    @Composable fun titled(both: Int, onlyTitle: Int, onlyActor: Int, neither: Int): String = when {
        title == null -> named(onlyActor, neither)
        actor == null -> stringResource(onlyTitle, title)
        else -> stringResource(both, actor, title)
    }
    return when (message.rawData?.actionType ?: message.rawData?.serviceType) {
        "chat_joined_by_link" -> named(R.string.service_joined_by_link_actor, R.string.service_joined_by_link)
        "chat_joined_by_request" -> named(R.string.service_joined_by_request_actor, R.string.service_joined_by_request)
        "chat_edit_photo" -> named(R.string.service_edit_photo_actor, R.string.service_edit_photo)
        "chat_delete_photo" -> named(R.string.service_delete_photo_actor, R.string.service_delete_photo)
        "chat_edit_title" -> titled(R.string.service_edit_title_actor, R.string.service_edit_title,
            R.string.service_edit_title_unknown_actor, R.string.service_edit_title_unknown)
        "chat_create" -> titled(R.string.service_chat_create_actor, R.string.service_chat_create,
            R.string.service_chat_create_unknown_actor, R.string.service_chat_create_unknown)
        "channel_create" -> titled(R.string.service_channel_create_actor, R.string.service_channel_create,
            R.string.service_channel_create_unknown_actor, R.string.service_channel_create_unknown)
        "chat_add_user" -> stringResource(R.string.service_add_user)
        "chat_delete_user" -> stringResource(R.string.service_delete_user)
        else -> null
    }
}
