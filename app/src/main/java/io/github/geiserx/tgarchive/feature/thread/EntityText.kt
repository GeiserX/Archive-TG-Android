package io.github.geiserx.tgarchive.feature.thread

import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import io.github.geiserx.tgarchive.api.model.Entity
import java.net.URI

internal fun safeLink(value: String): String? {
    val text = value.trim()
    if (text.isEmpty() || text.any { it.isWhitespace() || it.isISOControl() }) return null
    val candidate = when {
        text.startsWith("mailto:", true) || "://" in text -> text
        else -> "https://$text"
    }
    val uri = try {
        URI(candidate)
    } catch (_: java.net.URISyntaxException) {
        return null
    }
    return when (uri.scheme?.lowercase()) {
        "http", "https" -> candidate.takeIf {
            !uri.host.isNullOrBlank() && uri.userInfo == null && uri.port in -1..65535
        }
        "mailto" -> candidate.takeIf { uri.schemeSpecificPart.substringBefore('?').contains('@') }
        else -> null
    }
}

private fun String.splitsPair(index: Int) =
    index > 0 && index < length && this[index - 1].isHighSurrogate() && this[index].isLowSurrogate()

private fun Entity.validFor(text: String) =
    offset >= 0 && length > 0 && offset <= text.length - length &&
        !text.splitsPair(offset) && !text.splitsPair(offset + length)

internal fun entityText(
    text: String,
    entities: List<Entity>,
    accent: Color,
    reveal: (() -> Unit)? = null,
): AnnotatedString = buildAnnotatedString {
    // Mask the characters themselves so selection and accessibility cannot leak a spoiler.
    val valid = entities.filter { it.validFor(text) }
    val hidden = if (reveal == null) emptyList() else valid.filter { it.type == "spoiler" }
    if (hidden.isEmpty()) append(text) else {
        val masked = text.toCharArray()
        hidden.forEach { masked.fill('█', it.offset, it.offset + it.length) }
        append(masked.concatToString())
    }
    val linkStyle = TextLinkStyles(SpanStyle(color = accent, textDecoration = TextDecoration.Underline))
    for (entity in valid) {
        val start = entity.offset
        val end = start + entity.length
        val style = when (entity.type) {
            "bold" -> SpanStyle(fontWeight = FontWeight.Bold)
            "italic" -> SpanStyle(fontStyle = FontStyle.Italic)
            "underline" -> SpanStyle(textDecoration = TextDecoration.Underline)
            "strikethrough" -> SpanStyle(textDecoration = TextDecoration.LineThrough)
            "pre", "code" -> SpanStyle(fontFamily = FontFamily.Monospace)
            "mention", "mention_name", "hashtag", "cashtag", "bot_command" -> SpanStyle(color = accent)
            "url", "text_url", "email" -> {
                if (hidden.any { it.offset < end && it.offset + it.length > start }) continue
                val target = when (entity.type) {
                    "text_url" -> entity.url ?: continue
                    "email" -> "mailto:" + text.substring(start, end)
                    else -> text.substring(start, end)
                }
                safeLink(target)?.let { addLink(LinkAnnotation.Url(it, linkStyle), start, end) }
                continue
            }
            else -> continue
        }
        addStyle(style, start, end)
    }
    if (reveal != null) hidden.forEach {
        addLink(LinkAnnotation.Clickable("spoiler") { reveal() }, it.offset, it.offset + it.length)
    }
}

@Composable
internal fun EntityText(text: String, entities: List<Entity>?, onTextLayout: (TextLayoutResult) -> Unit = {}) {
    val accent = MaterialTheme.colorScheme.primary
    var revealed by remember(text, entities) { mutableStateOf(false) }
    val richText = remember(text, entities, accent, revealed) {
        entityText(text, entities.orEmpty(), accent, if (revealed) null else ({ revealed = true }))
    }
    SelectionContainer { Text(richText, onTextLayout = onTextLayout, style = MaterialTheme.typography.bodyLarge) }
}
