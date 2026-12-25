package io.github.geiserx.tgarchive.feature.thread

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.geiserx.tgarchive.R
import io.github.geiserx.tgarchive.feature.settings.openLink
import io.github.geiserx.tgarchive.ui.theme.ArchiveShape
import io.github.geiserx.tgarchive.ui.theme.ArchiveTheme

/**
 * The page a message links to, in the words the archive holds. Text only: the
 * page's site learns nothing of the reader before a tap.
 */
@Composable
internal fun LinkCard(preview: LinkPreview, modifier: Modifier = Modifier) {
    val handler = LocalUriHandler.current
    val url = preview.url
    val spoken = listOfNotNull(stringResource(R.string.chat_link_preview), preview.site, preview.title, preview.description)
        .joinToString(". ")
    // Large words fill two lines with half a title. The card then grows instead.
    val whole = LocalDensity.current.fontScale >= WHOLE_FROM
    Column(
        modifier.heightIn(min = 48.dp).clip(ArchiveShape.quote)
            .background(ArchiveTheme.colors.bubbleInset)
            // With no app for it nothing happens, like a link in the text.
            .then(if (url == null) Modifier else Modifier.clickable { val _ = openLink(handler, url) })
            .clearAndSetSemantics {
                contentDescription = spoken
                testTag = LINK_CARD
            }
            .quoteBar(),
        verticalArrangement = Arrangement.Center,
    ) {
        preview.site?.let { Words(it, MaterialTheme.typography.labelMedium, 1, ArchiveTheme.colors.insetAccent) }
        preview.title?.let { Words(it, MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), if (whole) Int.MAX_VALUE else 2) }
        preview.description?.let { Words(it, MaterialTheme.typography.bodyMedium, if (whole) Int.MAX_VALUE else 4) }
    }
}

internal const val LINK_CARD = "message.link"

/** The font scale from which a card shows its title and description whole. */
private const val WHOLE_FROM = 1.5f

/** Reads in the direction of its own language, and starts beside the bar in either one. */
@Composable
private fun Words(text: String, style: TextStyle, lines: Int, color: Color = Color.Unspecified) = Text(
    text, color = color, maxLines = lines, overflow = TextOverflow.Ellipsis,
    style = style.copy(
        textDirection = TextDirection.Content,
        textAlign = if (LocalLayoutDirection.current == LayoutDirection.Rtl) TextAlign.Right else TextAlign.Left,
    ),
)
