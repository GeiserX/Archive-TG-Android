package io.github.geiserx.tgarchive.feature.archives

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.geiserx.tgarchive.R
import io.github.geiserx.tgarchive.session.SavedArchive
import io.github.geiserx.tgarchive.session.SavedArchives
import io.github.geiserx.tgarchive.ui.shared.AppMark
import io.github.geiserx.tgarchive.ui.shared.FormCard
import io.github.geiserx.tgarchive.ui.shared.Group
import io.github.geiserx.tgarchive.ui.theme.ArchiveDimens
import io.github.geiserx.tgarchive.ui.theme.ArchiveTheme

/** No archive is open and some are saved: the reader opens one, adds one or signs out. */
@Composable
internal fun ChooseScreen(saved: SavedArchives, onDemo: () -> Unit, modifier: Modifier = Modifier) {
    val actions = rememberArchiveActions(saved, openId = null)
    Box(
        modifier.fillMaxSize().background(ArchiveTheme.colors.page).systemBarsPadding().displayCutoutPadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            Modifier.widthIn(max = ArchiveDimens.formMaxWidth).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(Modifier.padding(horizontal = 20.dp)) {
                AppMark(64.dp)
                Text(
                    stringResource(R.string.archives_title), Modifier.padding(top = 16.dp, bottom = 8.dp).semantics { heading() },
                    style = MaterialTheme.typography.headlineMedium,
                )
                Text(
                    stringResource(R.string.archives_none_open), style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Group {
                ArchiveRows(actions)
                AddRow(actions)
            }
            if (actions.archives.size > 1) Group { SignOutOfAllRow(actions) }
            TextButton(onDemo, Modifier.padding(horizontal = 16.dp).heightIn(min = 48.dp).testTag("choose.demo")) {
                Text(stringResource(R.string.connect_demo))
            }
        }
    }
    ArchiveQuestion(actions)
}

/** The other archives below a form that stands in the way of one: [without] is the login the form is for. */
@Composable
internal fun OtherArchives(actions: ArchiveActions, without: SavedArchive? = null) {
    val others = actions.archives.filter { it.id != without?.id }
    if (others.isEmpty()) return
    FormCard {
        Text(stringResource(R.string.archives_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        Column { ArchiveRows(actions, others) }
    }
}
