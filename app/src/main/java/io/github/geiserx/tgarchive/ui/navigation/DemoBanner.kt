package io.github.geiserx.tgarchive.ui.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.geiserx.tgarchive.R
import io.github.geiserx.tgarchive.ui.theme.ArchiveDimens
import io.github.geiserx.tgarchive.ui.theme.ArchiveTheme

/** Test tags of the shell's own chrome. */
object ShellTags {
    const val DEMO_BANNER = "demo.banner"
    const val DEMO_EXIT = "demo.exit"
    const val CONNECTION_BANNER = "shell.connection"
    const val LIST_PANE = "shell.list"
    const val DETAIL_PANE = "shell.detail"
    const val CHATS_EMPTY_DETAIL = "chats.detail.empty"
    const val SEARCH_EMPTY_DETAIL = "search.detail.empty"
    const val VIEWER = "shell.viewer"
    const val TAB_CHATS = "tab.chats"
    const val TAB_SEARCH = "tab.search"
    const val TAB_SETTINGS = "tab.settings"
}

/**
 * Says on every screen that this is the bundled demo, with the way out. It
 * sits above the tabs, never over them (iOS #23: a banner in an overlay
 * covered Back and took its taps). Its text stops growing at 1.5× so on a
 * small phone at the largest font it never pushes the screens away, while
 * TalkBack still reads the full sentence.
 */
@Composable
internal fun DemoBanner(onExit: () -> Unit, modifier: Modifier = Modifier) {
    val sentence = stringResource(R.string.demo_banner)
    val density = LocalDensity.current
    val capped = Density(density.density, fontScale = density.fontScale.coerceAtMost(MAX_BANNER_FONT_SCALE))
    CompositionLocalProvider(LocalDensity provides capped) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .background(ArchiveTheme.colors.demoBanner)
                .padding(start = 16.dp, end = 4.dp)
                .heightIn(min = ArchiveDimens.minTouchTarget),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .testTag(ShellTags.DEMO_BANNER)
                    .clearAndSetSemantics { contentDescription = sentence },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_sparkles),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(end = 8.dp).size(16.dp),
                )
                Text(
                    text = sentence,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            TextButton(
                onClick = onExit,
                modifier = Modifier
                    .heightIn(min = ArchiveDimens.minTouchTarget)
                    .testTag(ShellTags.DEMO_EXIT),
            ) {
                Text(stringResource(R.string.demo_exit), fontWeight = FontWeight.Bold)
            }
        }
    }
}

private const val MAX_BANNER_FONT_SCALE = 1.5f
