package io.github.geiserx.tgarchive.feature.archives

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role as SemanticsRole
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import io.github.geiserx.tgarchive.R
import io.github.geiserx.tgarchive.session.Role
import io.github.geiserx.tgarchive.session.SavedArchive
import io.github.geiserx.tgarchive.session.SavedArchives
import io.github.geiserx.tgarchive.ui.shared.Group
import io.github.geiserx.tgarchive.ui.shared.GroupTitle
import io.github.geiserx.tgarchive.ui.shared.groupRowColors
import io.github.geiserx.tgarchive.ui.theme.ArchiveDimens
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

object ArchivesTags {
    const val ADD = "archives.add"
    const val ALL = "archives.signOutAll"
    const val CONFIRM = "archives.confirm"
    const val SWITCHER = "archives.switcher"
    fun row(id: String) = "archives.row.$id"
    fun more(id: String) = "archives.more.$id"
    fun end(id: String) = "archives.end.$id"
    fun choice(id: String) = "archives.choice.$id"
}

/** The saved archives, and what a list of them can do. [openId] is the one that is open, if any. */
@Stable
internal class ArchiveActions(
    val archives: List<SavedArchive>,
    val openId: String?,
    val open: (String) -> Unit,
    val add: () -> Unit,
    val signOut: (String) -> Unit,
    val signOutAll: () -> Unit,
    /** The archive the question on the screen is about, [ALL], or null. */
    val asked: String?,
    val ask: (String?) -> Unit,
    /** The time by which a row needs a sign-in again. */
    val now: Long,
    /** Reads the time again, for a menu that is about to show. */
    val look: () -> Unit,
) {
    companion object {
        const val ALL = "*"
    }
}

/** Draw [ArchiveQuestion] beside the list that uses this. */
@Composable
internal fun rememberArchiveActions(
    saved: SavedArchives, openId: String?, clock: () -> Long = System::currentTimeMillis,
): ArchiveActions {
    val archives by saved.archives.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var now by timeOf(archives, clock)
    var asked by rememberSaveable { mutableStateOf<String?>(null) }
    return ArchiveActions(
        archives, openId,
        open = { id -> scope.launch { saved.open(id) } },
        add = { scope.launch { saved.add() } },
        signOut = { id -> scope.launch { saved.signOut(id) } },
        signOutAll = { scope.launch { saved.signOutAll() } },
        asked = asked, ask = { now = clock(); asked = it }, now = now, look = { now = clock() },
    )
}

/** The time, read again when the date of one of [archives] passes and when the app comes back to the front. */
@Composable
internal fun timeOf(archives: List<SavedArchive>, clock: () -> Long): MutableLongState {
    val time = remember { mutableLongStateOf(clock()) }
    var now by time
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(archives, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                now = clock()
                val next = archives.mapNotNull { it.expiresAt }.filter { it > now }.minOrNull() ?: break
                // A reader can set the clock, so it never trusts one long wait.
                delay((next - now).coerceAtMost(LONGEST_WAIT_MS))
            }
        }
    }
    return time
}

private const val LONGEST_WAIT_MS = 60_000L

/** "Your archives": a row for each one, and Add Archive. The question stands outside the list, which drops rows that scroll away. */
internal fun LazyListScope.archives(actions: ArchiveActions) {
    item(key = "archives") {
        GroupTitle(stringResource(R.string.archives_title))
        Group {
            ArchiveRows(actions)
            AddRow(actions)
        }
    }
}

@Composable
internal fun ArchiveRows(actions: ArchiveActions, archives: List<SavedArchive> = actions.archives) {
    // Told apart from all of them, also where a list leaves one out.
    val texts = archiveTexts(actions.archives)
    for (archive in archives) key(archive.id) {
        ArchiveRow(archive, texts.getValue(archive.id), open = archive.id == actions.openId, actions)
    }
}

@Composable
internal fun AddRow(actions: ArchiveActions) = ListItem(
    content = { Text(stringResource(R.string.archives_add), color = MaterialTheme.colorScheme.primary) },
    leadingContent = { Icon(painterResource(R.drawable.ic_add), contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
    colors = groupRowColors(),
    modifier = Modifier.clickable(role = SemanticsRole.Button, onClick = actions.add)
        .heightIn(min = ArchiveDimens.minTouchTarget).testTag(ArchivesTags.ADD),
)

@Composable
internal fun SignOutOfAllRow(actions: ArchiveActions) = ListItem(
    content = { Text(stringResource(R.string.archives_sign_out_all), color = MaterialTheme.colorScheme.error) },
    colors = groupRowColors(),
    modifier = Modifier.clickable(role = SemanticsRole.Button) { actions.ask(ArchiveActions.ALL) }
        .heightIn(min = ArchiveDimens.minTouchTarget).testTag(ArchivesTags.ALL),
)

/** The state of a row for TalkBack, or null for one that just waits to be opened. */
@Composable
private fun stateOf(archive: SavedArchive, open: Boolean, now: Long): String? = when {
    open -> stringResource(R.string.archives_open)
    archive.needsSignIn(now) -> stringResource(R.string.archives_sign_in_again)
    else -> null
}

@Composable
private fun ArchiveRow(archive: SavedArchive, text: ArchiveText, open: Boolean, actions: ArchiveActions) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        val state = stateOf(archive, open, actions.now)
        Row(
            Modifier.weight(1f).clickable(role = SemanticsRole.Button) { actions.open(archive.id) }
                .heightIn(min = 56.dp).padding(start = 16.dp, top = 8.dp, bottom = 8.dp)
                .testTag(ArchivesTags.row(archive.id))
                .semantics {
                    selected = open
                    state?.let { stateDescription = it }
                },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(24.dp)) {
                if (open) Icon(painterResource(R.drawable.ic_settings_check), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            }
            Column(Modifier.padding(start = 16.dp)) {
                Text(text.host, style = MaterialTheme.typography.bodyLarge)
                if (text.who.isNotEmpty()) {
                    Text(text.who, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (state != null && !open) Text(state, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            }
        }
        Box {
            var expanded by remember { mutableStateOf(false) }
            IconButton({ actions.look(); expanded = true }, Modifier.size(ArchiveDimens.minTouchTarget).testTag(ArchivesTags.more(archive.id))) {
                Icon(
                    painterResource(R.drawable.ic_more), stringResource(R.string.archives_more, text.full),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            // Lighter than the group below it, or its edge would not show in the dark.
            DropdownMenu(expanded, onDismissRequest = { expanded = false }, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
                DropdownMenuItem(
                    text = {
                        // The menu covers rows, so it says itself which archive it is about.
                        Column(Modifier.padding(vertical = 8.dp)) {
                            Text(stringResource(archive.exit(actions.now)))
                            Text(text.full, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    },
                    onClick = { expanded = false; actions.ask(archive.id) },
                    modifier = Modifier.testTag(ArchivesTags.end(archive.id)),
                )
            }
        }
    }
}

/** What ends [this] one: a login that is over has nothing to sign out of. */
private fun SavedArchive.exit(now: Long): Int = when {
    needsSignIn(now) || !readable -> R.string.archives_remove
    role == Role.ANONYMOUS -> R.string.settings_disconnect
    else -> R.string.settings_sign_out
}

/** What the forms can still fill in once [this] one is gone. The app keeps the usernames of a few servers only. */
private fun SavedArchive.mayStay(): Int =
    if (role == Role.TOKEN || readable && username == null) R.string.archives_address_may_stay else R.string.archives_account_may_stay

/** Asks before [ArchiveActions.asked] ends, and names it. */
@Composable
internal fun ArchiveQuestion(actions: ArchiveActions) {
    val asked = actions.asked ?: return
    val all = asked == ArchiveActions.ALL
    val archive = actions.archives.find { it.id == asked }
    // It can end while the question stands.
    if (!all && archive == null || all && actions.archives.size < 2) return
    val exit = archive?.exit(actions.now) ?: R.string.archives_sign_out_all
    val text = archive?.let { archiveTexts(actions.archives).getValue(it.id) }
    AlertDialog(
        onDismissRequest = { actions.ask(null) },
        title = {
            Text(when (exit) {
                R.string.archives_sign_out_all -> pluralStringResource(R.plurals.archives_sign_out_all_title, actions.archives.size, actions.archives.size)
                R.string.archives_remove -> stringResource(R.string.archives_remove_title, text?.host.orEmpty())
                R.string.settings_disconnect -> stringResource(R.string.settings_disconnect_confirm_title, text?.host.orEmpty())
                else -> stringResource(R.string.settings_sign_out_confirm_title, text?.host.orEmpty())
            })
        },
        text = {
            // With the largest text it can be taller than the screen.
            Text(listOfNotNull(
                text?.who?.ifEmpty { null },
                stringResource(when {
                    exit == R.string.archives_sign_out_all -> R.string.archives_sign_out_all_message
                    archive?.id == actions.openId && exit == R.string.settings_disconnect -> R.string.settings_disconnect_confirm_message
                    archive?.id == actions.openId && archive?.role == Role.TOKEN -> R.string.settings_sign_out_link_confirm_message
                    archive?.id == actions.openId -> R.string.settings_sign_out_confirm_message
                    exit == R.string.settings_sign_out -> R.string.archives_sign_out_message
                    archive?.readable == false -> R.string.archives_remove_unreadable_message
                    else -> R.string.archives_remove_message
                }),
                // The messages of the open one say it themselves.
                archive?.takeIf { it.id != actions.openId }?.let { stringResource(it.mayStay()) },
                stringResource(R.string.archives_others_stay).takeIf { !all && actions.archives.size > 1 },
            ).joinToString("\n\n"), Modifier.verticalScroll(rememberScrollState()))
        },
        confirmButton = {
            TextButton(
                onClick = {
                    actions.ask(null)
                    if (all) actions.signOutAll() else actions.signOut(asked)
                },
                modifier = Modifier.testTag(ArchivesTags.CONFIRM),
            ) { Text(stringResource(exit), color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton({ actions.ask(null) }) { Text(stringResource(R.string.common_cancel)) } },
    )
}

/** In the bar of Chats, with two or more saved: which archive is open, and a list to open another one. */
@Composable
internal fun ArchiveSwitcher(saved: SavedArchives, openId: String?, clock: () -> Long = System::currentTimeMillis) {
    val actions = rememberArchiveActions(saved, openId, clock)
    if (actions.archives.size < 2) return
    val texts = archiveTexts(actions.archives)
    val demo = stringResource(R.string.demo_server)
    val name = shortNames(actions.archives)[openId] ?: ShortName(demo)
    val label = stringResource(R.string.archives_switcher, texts[openId]?.full ?: demo)
    var expanded by rememberSaveable { mutableStateOf(false) }
    Box {
        TextButton(
            { actions.look(); expanded = true },
            Modifier.widthIn(max = 168.dp).heightIn(min = ArchiveDimens.minTouchTarget).testTag(ArchivesTags.SWITCHER)
                .semantics { contentDescription = label },
        ) {
            // The part that tells it apart takes its room first, and the name gets the rest.
            Row(Modifier.weight(1f, fill = false)) {
                Text(name.name, Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (name.apart.isNotEmpty()) Text(name.apart, maxLines = 1, overflow = TextOverflow.StartEllipsis)
            }
            Icon(painterResource(R.drawable.ic_expand), contentDescription = null, Modifier.size(20.dp))
        }
        DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            Text(
                stringResource(R.string.archives_switch), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp).semantics { heading() },
            )
            for (archive in actions.archives) key(archive.id) {
                val text = texts.getValue(archive.id)
                val open = archive.id == openId
                val state = stateOf(archive, open, actions.now)
                DropdownMenuItem(
                    text = {
                        Column(Modifier.padding(vertical = 8.dp)) {
                            Text(text.host)
                            if (text.who.isNotEmpty()) {
                                Text(text.who, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (state != null && !open) Text(state, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                        }
                    },
                    onClick = { expanded = false; actions.open(archive.id) },
                    leadingIcon = {
                        if (open) Icon(painterResource(R.drawable.ic_chats_check), contentDescription = null) else Box(Modifier.size(24.dp))
                    },
                    modifier = Modifier.testTag(ArchivesTags.choice(archive.id)).semantics {
                        selected = open
                        state?.let { stateDescription = it }
                    },
                )
            }
        }
    }
}
