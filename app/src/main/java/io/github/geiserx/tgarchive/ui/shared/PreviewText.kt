package io.github.geiserx.tgarchive.ui.shared

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import io.github.geiserx.tgarchive.R
import io.github.geiserx.tgarchive.api.model.Chat
import io.github.geiserx.tgarchive.api.model.Preview
import io.github.geiserx.tgarchive.api.model.SearchChat
import java.time.Instant

/**
 * Text that is either the server's own words or one of the app's strings.
 * The rules below return it instead of a String, so they run in plain JVM
 * tests and the language is picked only when a screen shows the text.
 */
sealed interface Words {
    data class Verbatim(val text: String) : Words
    data class Res(@param:StringRes val id: Int, val args: List<String> = emptyList()) : Words
}

/** [this] in the app's language. */
@Composable
@ReadOnlyComposable
fun Words.text(): String = when (this) {
    is Words.Verbatim -> text
    is Words.Res -> if (args.isEmpty()) stringResource(id) else stringResource(id, *args.toTypedArray())
}

/** The text without surrounding whitespace, or null when nothing is left. */
internal fun String?.nonBlank(): String? = this?.trim()?.takeIf { it.isNotEmpty() }

/**
 * A chat's display title: `title`, else first and last name, else
 * `@username`, else "Deleted account". The chat list, search and the thread
 * header all use it, so one chat reads the same everywhere.
 */
object ChatTitle {
    fun make(title: String?, firstName: String?, lastName: String?, username: String?): Words =
        keptName(title, firstName, lastName, username)?.let(Words::Verbatim)
            ?: Words.Res(R.string.chat_deleted_account)

    /** The name the archive kept, or null when none is left. */
    fun keptName(title: String?, firstName: String?, lastName: String?, username: String?): String? {
        title.nonBlank()?.let { return it }
        val name = listOfNotNull(firstName.nonBlank(), lastName.nonBlank()).joinToString(" ")
        if (name.isNotEmpty()) return name
        return username.nonBlank()?.let { "@$it" }
    }

    /**
     * True when the account was seen deleted and a name is still kept: the
     * row shows the name with a "Deleted account" marker. With no name left
     * the title itself already reads "Deleted account".
     */
    fun showsDeletedMarker(accountDeletedAt: Instant?, keptName: String?): Boolean =
        accountDeletedAt != null && keptName != null
}

val Chat.displayTitle: Words
    get() = ChatTitle.make(title, firstName, lastName, username)

val Chat.showsDeletedAccountMarker: Boolean
    get() = ChatTitle.showsDeletedMarker(accountDeletedAt, ChatTitle.keptName(title, firstName, lastName, username))

val SearchChat.displayTitle: Words
    get() = ChatTitle.make(title, firstName, lastName, username)

val SearchChat.showsDeletedAccountMarker: Boolean
    get() = ChatTitle.showsDeletedMarker(accountDeletedAt, ChatTitle.keptName(title, firstName, lastName, username))

/**
 * The second line of a chat row, built from the row's `preview` alone; the
 * app never fetches a message to build it.
 *
 * @property sender "You" or a name, shown before the text. Null for channels,
 *   the other side of a private chat and service rows.
 * @property icon the glyph of a media kind, a poll or a service row.
 * @property iconLabel what the glyph means, read by TalkBack in its place.
 * @property text the message text, or the kind's label when there is none.
 *   An empty [Words.Verbatim] only for a service row whose action this
 *   version cannot word: it shows its glyph alone, as in the thread.
 * @property isService service rows read as one sentence, in italics.
 */
data class PreviewLine(
    val sender: Words?,
    @param:DrawableRes val icon: Int?,
    @param:StringRes val iconLabel: Int?,
    val text: Words,
    val isService: Boolean = false,
) {
    companion object {
        /** The line for [preview], or null when the chat has no preview. */
        fun of(preview: Preview?): PreviewLine? {
            preview ?: return null
            val kind = preview.kind ?: "message"
            val text = preview.text.nonBlank()
            if (kind == "service") {
                val sentence = text?.let(Words::Verbatim)
                    ?: ServiceText.sentence(preview.action, preview.actionTitle, preview.sender.nonBlank())
                return PreviewLine(
                    sender = null,
                    icon = ServiceText.ICON,
                    iconLabel = R.string.chat_service,
                    text = sentence ?: Words.Verbatim(""),
                    isService = true,
                )
            }
            val name = preview.sender.nonBlank()
            val sender = when {
                // The server writes the archive owner's own messages as "You".
                name == "You" && preview.outgoing -> Words.Res(R.string.preview_you)
                name != null -> Words.Verbatim(name)
                else -> null
            }
            val label = MediaKindLabel.of(kind)
            val body = text?.let(Words::Verbatim) ?: label?.title?.let { Words.Res(it) }
                ?: Words.Res(R.string.preview_kind_message)
            return PreviewLine(sender, label?.icon, label?.title, body)
        }
    }
}

/**
 * The glyph and label of a message kind with no text of its own: "Photo",
 * "Voice message", "Location"... The thread uses the same table for reply
 * quotes, so a kind reads the same in both places.
 */
data class MediaKindLabel(@param:DrawableRes val icon: Int, @param:StringRes val title: Int) {
    companion object {
        /** Null for `text` and `message`, which carry no glyph, and for a kind this version does not know. */
        fun of(kind: String?): MediaKindLabel? = when (kind) {
            "photo" -> MediaKindLabel(R.drawable.ic_kind_photo, R.string.preview_kind_photo)
            "video" -> MediaKindLabel(R.drawable.ic_kind_video, R.string.preview_kind_video)
            "video_note" -> MediaKindLabel(R.drawable.ic_kind_video_note, R.string.preview_kind_video_note)
            "voice" -> MediaKindLabel(R.drawable.ic_kind_voice, R.string.preview_kind_voice)
            "audio" -> MediaKindLabel(R.drawable.ic_kind_audio, R.string.preview_kind_audio)
            "animation" -> MediaKindLabel(R.drawable.ic_kind_animation, R.string.preview_kind_animation)
            "sticker" -> MediaKindLabel(R.drawable.ic_kind_sticker, R.string.preview_kind_sticker)
            "document" -> MediaKindLabel(R.drawable.ic_kind_document, R.string.preview_kind_document)
            "geo" -> MediaKindLabel(R.drawable.ic_kind_location, R.string.preview_kind_location)
            "geo_live" -> MediaKindLabel(R.drawable.ic_kind_live_location, R.string.preview_kind_live_location)
            "venue" -> MediaKindLabel(R.drawable.ic_kind_location, R.string.preview_kind_venue)
            "contact" -> MediaKindLabel(R.drawable.ic_kind_contact, R.string.preview_kind_contact)
            "poll" -> MediaKindLabel(R.drawable.ic_kind_poll, R.string.preview_kind_poll)
            "dice" -> MediaKindLabel(R.drawable.ic_kind_dice, R.string.preview_kind_dice)
            "game" -> MediaKindLabel(R.drawable.ic_kind_game, R.string.preview_kind_game)
            "invoice" -> MediaKindLabel(R.drawable.ic_kind_invoice, R.string.preview_kind_invoice)
            "story" -> MediaKindLabel(R.drawable.ic_kind_story, R.string.preview_kind_story)
            "giveaway", "giveaway_results" -> MediaKindLabel(R.drawable.ic_kind_giveaway, R.string.preview_kind_giveaway)
            "webpage" -> MediaKindLabel(R.drawable.ic_kind_link, R.string.preview_kind_link)
            "unsupported" -> MediaKindLabel(R.drawable.ic_kind_unsupported, R.string.preview_kind_unsupported)
            else -> null
        }

        /** Every kind the server documents. Tests check each has a label. */
        val KNOWN_KINDS = listOf(
            "photo", "video", "video_note", "voice", "audio", "animation", "sticker", "document", "geo",
            "geo_live", "venue", "contact", "poll", "dice", "game", "invoice", "story", "giveaway",
            "giveaway_results", "webpage", "unsupported",
        )
    }
}

/**
 * The server's wording of a service row whose sentence the archive did not
 * store, from its `action_type` and `new_title`. The chat list preview and
 * the thread use the same table.
 */
object ServiceText {
    @DrawableRes
    val ICON: Int = R.drawable.ic_kind_service

    /** The sentence, naming [actor] when known, or null for an action this version cannot word. */
    fun sentence(action: String?, title: String?, actor: String?): Words.Res? {
        val named = title.nonBlank()
        fun pick(withActor: Int, without: Int) =
            if (actor != null) Words.Res(withActor, listOf(actor)) else Words.Res(without)
        fun titled(actorTitle: Int, onlyTitle: Int, actorOnly: Int, neither: Int) = when {
            actor != null && named != null -> Words.Res(actorTitle, listOf(actor, named))
            named != null -> Words.Res(onlyTitle, listOf(named))
            actor != null -> Words.Res(actorOnly, listOf(actor))
            else -> Words.Res(neither)
        }
        return when (action) {
            "chat_joined_by_link" -> pick(R.string.service_joined_by_link_actor, R.string.service_joined_by_link)
            "chat_joined_by_request" ->
                pick(R.string.service_joined_by_request_actor, R.string.service_joined_by_request)
            "chat_edit_photo" -> pick(R.string.service_edit_photo_actor, R.string.service_edit_photo)
            "chat_delete_photo" -> pick(R.string.service_delete_photo_actor, R.string.service_delete_photo)
            "chat_edit_title" -> titled(
                R.string.service_edit_title_actor, R.string.service_edit_title,
                R.string.service_edit_title_unknown_actor, R.string.service_edit_title_unknown,
            )
            "chat_create" -> titled(
                R.string.service_chat_create_actor, R.string.service_chat_create,
                R.string.service_chat_create_unknown_actor, R.string.service_chat_create_unknown,
            )
            "channel_create" -> titled(
                R.string.service_channel_create_actor, R.string.service_channel_create,
                R.string.service_channel_create_unknown_actor, R.string.service_channel_create_unknown,
            )
            // The affected user is not stored, so these never name anyone.
            "chat_add_user" -> Words.Res(R.string.service_add_user)
            "chat_delete_user" -> Words.Res(R.string.service_delete_user)
            else -> null
        }
    }

    /** Every action the server's table words. Tests check each one. */
    val KNOWN_ACTIONS = listOf(
        "chat_joined_by_link", "chat_joined_by_request", "chat_edit_photo", "chat_delete_photo",
        "chat_edit_title", "chat_create", "channel_create", "chat_add_user", "chat_delete_user",
    )
}

/** Test tags of [PreviewText] and [DeletedAccountMarker]. */
object PreviewTextTags {
    const val PREVIEW = "preview.text"
    const val DELETED_MARKER = "chat.deletedMarker"
}

private const val GLYPH = "glyph"
private const val SENDER_MARK = "\u0001"
private const val GLYPH_MARK = "\u0002"
private const val BODY_MARK = "\u0003"

/** iOS moves to its accessibility text sizes around here; rows then give the preview more lines. */
private const val PREVIEW_LARGE_FONT_SCALE = 1.5f

/**
 * The preview line of a chat row: the sender in the primary text colour, then
 * the kind's glyph, then the text, all on one line (three at large font
 * scales). A service row is one italic sentence. No preview reads "No
 * messages".
 */
@Composable
fun PreviewText(line: PreviewLine?, modifier: Modifier = Modifier) {
    val large = LocalDensity.current.fontScale >= PREVIEW_LARGE_FONT_SCALE
    val secondary = MaterialTheme.colorScheme.onSurfaceVariant
    val primary = MaterialTheme.colorScheme.onSurface
    val empty = stringResource(R.string.chats_preview_empty)
    val body = line?.text?.text()
    val sender = line?.sender?.text()
    val format = stringResource(R.string.chats_preview_sender, SENDER_MARK, GLYPH_MARK, BODY_MARK)
    // Where the text is the kind itself, the glyph says nothing more.
    val glyphLabel = line?.iconLabel?.takeIf { line.text != Words.Res(it) }?.let { stringResource(it) }
    val text: AnnotatedString = when {
        line == null -> AnnotatedString(empty)
        line.isService -> buildAnnotatedString {
            appendGlyph(line.icon, glyphLabel)
            withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(body.orEmpty()) }
        }
        sender != null -> buildAnnotatedString {
            // The translated "%1$s: %2$s%3$s" decides where the name goes.
            var rest = format
            while (rest.isNotEmpty()) {
                val next = listOf(SENDER_MARK, GLYPH_MARK, BODY_MARK)
                    .map { it to rest.indexOf(it) }.filter { it.second >= 0 }.minByOrNull { it.second }
                if (next == null) { append(rest); break }
                append(rest.substring(0, next.second))
                when (next.first) {
                    SENDER_MARK -> withStyle(SpanStyle(color = primary)) { append(sender) }
                    GLYPH_MARK -> appendGlyph(line.icon, glyphLabel)
                    else -> append(body.orEmpty())
                }
                rest = rest.substring(next.second + 1)
            }
        }
        else -> buildAnnotatedString {
            appendGlyph(line.icon, glyphLabel)
            append(body.orEmpty())
        }
    }
    val glyph = line?.icon
    Text(
        text = text,
        modifier = modifier.testTag(PreviewTextTags.PREVIEW),
        style = MaterialTheme.typography.bodyMedium,
        color = secondary,
        maxLines = if (large) 3 else 1,
        overflow = TextOverflow.Ellipsis,
        inlineContent = if (glyph == null) emptyMap() else mapOf(
            GLYPH to InlineTextContent(Placeholder(1.1.em, 1.em, PlaceholderVerticalAlign.TextCenter)) {
                Icon(
                    painter = painterResource(glyph),
                    contentDescription = null,
                    tint = secondary,
                    modifier = Modifier.fillMaxSize(),
                )
            },
        ),
    )
}

/**
 * The glyph, then a space. Its alternate text is the kind's label, so
 * TalkBack reads "Video" where the eye sees the camera. No [label]: it is only for the eye.
 */
private fun AnnotatedString.Builder.appendGlyph(icon: Int?, label: String?) {
    if (icon == null) return
    appendInlineContent(GLYPH, label?.takeIf { it.isNotEmpty() } ?: " ")
    append(" ")
}

/**
 * The tag beside the kept name of a deleted account, in the chat list, search,
 * the chat's header and over a group message. Not a chip: it is text, read
 * together with the name.
 */
@Composable
fun DeletedAccountMarker(modifier: Modifier = Modifier) {
    val label = stringResource(R.string.chat_deleted_account)
    Row(
        modifier = modifier
            .testTag(PreviewTextTags.DELETED_MARKER)
            .semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_deleted_account),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(14.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
