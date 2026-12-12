package io.github.geiserx.tgarchive.feature.chats

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.geiserx.tgarchive.R
import io.github.geiserx.tgarchive.api.model.Chat
import io.github.geiserx.tgarchive.api.model.Folder
import io.github.geiserx.tgarchive.session.Session
import io.github.geiserx.tgarchive.ui.navigation.Route
import io.github.geiserx.tgarchive.ui.shared.ErrorBanner
import io.github.geiserx.tgarchive.ui.shared.displayTitle
import io.github.geiserx.tgarchive.ui.shared.text
import io.github.geiserx.tgarchive.ui.theme.ArchiveTheme
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter

/** Test tags of the chat list. */
object ChatListTags {
    const val LIST = "chats.list"
    const val SEARCH = "chats.search"
    const val SEARCH_CLEAR = "chats.search.clear"
    const val FOLDERS = "chats.folders"
    const val FOLDER_ALL = "chats.folder.all"
    const val ARCHIVED = "chats.archived"
    const val LOADING = "chats.loading"
    const val LOADING_MORE = "chats.loadingMore"
    const val EMPTY = "chats.empty"
    const val NO_MATCHES = "chats.noMatches"
    const val BACK = "chats.back"
    fun row(ref: String) = "chat.row.$ref"
    fun folder(id: Long) = "chats.folder.$id"
}

/**
 * The Chats tab's list, or the Archived list when [archived] is true. Lane
 * G's shell places it in the list pane; [selected] is the thread open beside
 * it on a wide window, for the selected-row tint. A forum opens its topics in
 * the list pane; any other chat opens its thread. [onBack] null shows no Back
 * button (the tab root).
 *
 * A new [refreshKey] loads the list again, for a chat another screen found
 * gone. The value seen last is saved, so a rotation does not reload.
 */
@Composable
fun ChatList(
    session: Session,
    archived: Boolean,
    selected: Route.Thread?,
    onOpen: (Route) -> Unit,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    refreshKey: Long = 0L,
) {
    val viewModel = viewModel(key = "chats-${session.generation}-$archived") {
        ChatListViewModel(session.repository, archived)
    }
    var seen by rememberSaveable { mutableLongStateOf(refreshKey) }
    LaunchedEffect(viewModel, refreshKey) {
        if (refreshKey != seen) {
            seen = refreshKey
            viewModel.model.refresh()
        }
    }
    ChatListContent(viewModel.model, selected, onOpen, onBack, modifier)
}

/** The list for [model]; split out so tests can drive it with a fake repository. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChatListContent(
    model: ChatListModel,
    selected: Route.Thread?,
    onOpen: (Route) -> Unit,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val state by model.state.collectAsStateWithLifecycle()
    // The search text stays in the model's memory; the folder is not private
    // and is saved, so it also survives process death.
    val search = model.searchText
    var folderId by rememberSaveable { mutableStateOf<Long?>(null) }
    val query = ChatQuery(search, folderId)
    LaunchedEffect(model, query) { model.open(query) }

    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    fun open(route: Route) {
        // The first tap on a row opens it, even with the keyboard up.
        focus.clearFocus()
        keyboard?.hide()
        onOpen(route)
    }

    val unfilteredRoot = !model.archived && search.isBlank() && folderId == null &&
        state.appliedQuery == ChatQuery()
    val showsArchivedRow = unfilteredRoot && state.archivedCount > 0

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Text(stringResource(if (model.archived) R.string.chats_archived_title else R.string.chats_title))
                },
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack, modifier = Modifier.testTag(ChatListTags.BACK)) {
                            Icon(painterResource(R.drawable.ic_chats_back), stringResource(R.string.common_back))
                        }
                    }
                },
                actions = {
                    // A restored folder filter keeps the menu, so All stays
                    // reachable even before (or without) the folder list.
                    if (!model.archived && (state.folders.isNotEmpty() || folderId != null)) {
                        FolderMenu(state.folders, folderId) { folderId = it }
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            SearchField(search, onChange = { model.searchText = it })
            state.error?.let { error ->
                ErrorBanner(error.listMessage(), onRetry = model::retry)
            }
            PullToRefreshBox(
                isRefreshing = state.refreshing,
                onRefresh = model::refresh,
                modifier = Modifier.fillMaxSize(),
            ) {
                val listState = rememberLazyListState()
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().testTag(ChatListTags.LIST),
                ) {
                    if (showsArchivedRow) {
                        item(key = "archived") {
                            ArchivedRow(state.archivedCount) { open(Route.Archived) }
                        }
                    }
                    items(state.chats, key = { "chat:${it.ref}" }) { chat ->
                        val route = routeFor(chat)
                        ChatRow(
                            chat = chat,
                            selected = route is Route.Thread && route.isSameScreen(selected),
                            onClick = { open(route) },
                        )
                    }
                    if (state.hasMore && state.error == null) {
                        item(key = "more") {
                            Box(
                                Modifier.fillMaxWidth().padding(16.dp).testTag(ChatListTags.LOADING_MORE),
                                contentAlignment = Alignment.Center,
                            ) { CircularProgressIndicator(Modifier.size(24.dp)) }
                        }
                    }
                }
                LoadMoreWhenAtEnd(listState, state, model)
                Placeholder(state, model.archived, showsArchivedRow)
            }
        }
    }
}

/** The route a row opens: a forum's topics, or the chat's thread. */
internal fun routeFor(chat: Chat): Route =
    if (chat.isForum) Route.Topics(chat.ref) else Route.Thread(chat.ref)

/**
 * True when both lead to the same thread. A list row opens the thread at its
 * newest message with no topic, so a search hit's anchor is a different screen.
 */
internal fun Route.Thread.isSameScreen(other: Route.Thread?): Boolean =
    other != null && ref == other.ref && topicId == other.topicId && anchor == other.anchor

/**
 * Asks for the next page while the end of the list shows. It reads [state]
 * through Compose state, so a page that adds no new rows (all repeats) still
 * moves [ChatListState.nextOffset] and ends a load, and the next page goes out.
 */
@Composable
private fun LoadMoreWhenAtEnd(listState: LazyListState, state: ChatListState, model: ChatListModel) {
    val current by rememberUpdatedState(state)
    val atEnd by remember(listState) {
        derivedStateOf {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            info.totalItemsCount > 0 && last >= info.totalItemsCount - 1
        }
    }
    LaunchedEffect(listState, model) {
        snapshotFlow { Triple(atEnd, current.nextOffset, current.loading) }
            .distinctUntilChanged()
            .filter { (end, _, loading) -> end && !loading }
            .collect { model.loadMore() }
    }
}

@Composable
private fun SearchField(value: String, onChange: (String) -> Unit) {
    val focus = LocalFocusManager.current
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .testTag(ChatListTags.SEARCH),
        placeholder = { Text(stringResource(R.string.chats_search_prompt)) },
        leadingIcon = { Icon(painterResource(R.drawable.ic_chats_search), contentDescription = null) },
        trailingIcon = {
            if (value.isNotEmpty()) {
                IconButton(onClick = { onChange("") }, modifier = Modifier.testTag(ChatListTags.SEARCH_CLEAR)) {
                    Icon(painterResource(R.drawable.ic_close), stringResource(R.string.chats_search_clear))
                }
            }
        },
        singleLine = true,
        shape = MaterialTheme.shapes.extraLarge,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
    )
}

@Composable
private fun FolderMenu(folders: List<Folder>, folderId: Long?, onSelect: (Long?) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(
            onClick = { expanded = true },
            modifier = Modifier.testTag(ChatListTags.FOLDERS).semantics { selected = folderId != null },
        ) {
            Icon(
                painterResource(R.drawable.ic_chats_folders),
                contentDescription = stringResource(R.string.chats_folders),
                tint = if (folderId != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            FolderItem(stringResource(R.string.chats_folder_all), folderId == null, ChatListTags.FOLDER_ALL) {
                expanded = false
                onSelect(null)
            }
            for (folder in folders) {
                FolderItem(folderLabel(folder), folderId == folder.id, ChatListTags.folder(folder.id)) {
                    expanded = false
                    onSelect(folder.id)
                }
            }
        }
    }
}

/** A folder's emoticon and title, as the iOS menu shows them. */
internal fun folderLabel(folder: Folder): String =
    listOfNotNull(folder.emoticon?.trim()?.ifEmpty { null }, folder.title?.trim()?.ifEmpty { null })
        .joinToString(" ")

@Composable
private fun FolderItem(label: String, checked: Boolean, tag: String, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(label) },
        onClick = onClick,
        modifier = Modifier.testTag(tag).semantics { selected = checked },
        leadingIcon = {
            if (checked) Icon(painterResource(R.drawable.ic_chats_check), contentDescription = null)
            else Box(Modifier.size(24.dp))
        },
    )
}

@Composable
private fun ArchivedRow(count: Long, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .testTag(ChatListTags.ARCHIVED),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(
            painterResource(R.drawable.ic_chats_archived),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
        )
        Text(
            stringResource(R.string.chats_archived, count.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()),
            style = MaterialTheme.typography.bodyLarge,
        )
    }
    HorizontalDivider()
}

/** First load, empty, no matches: one centred placeholder over the list. */
@Composable
private fun Placeholder(state: ChatListState, archived: Boolean, showsArchivedRow: Boolean) {
    val applied = state.appliedQuery
    when {
        state.chats.isNotEmpty() || showsArchivedRow || state.error != null -> Unit
        state.loading && !state.refreshing ->
            Box(Modifier.fillMaxSize().testTag(ChatListTags.LOADING), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        applied == null || state.loading -> Unit
        applied.search.isNotEmpty() -> EmptyMessage(
            icon = R.drawable.ic_chats_search,
            text = stringResource(R.string.list_no_results, applied.search),
            hint = stringResource(R.string.list_no_results_hint),
            tag = ChatListTags.NO_MATCHES,
        )
        else -> EmptyMessage(
            icon = R.drawable.ic_chats_empty,
            text = stringResource(if (archived) R.string.chats_archived_empty else R.string.chats_empty),
            tag = ChatListTags.EMPTY,
        )
    }
}

@Composable
private fun EmptyMessage(icon: Int, text: String, tag: String, hint: String? = null) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp).testTag(tag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            painterResource(icon),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(48.dp),
        )
        Text(
            text,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 12.dp).widthIn(max = 320.dp),
        )
        if (hint != null) {
            Text(
                hint,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 4.dp).widthIn(max = 320.dp),
            )
        }
    }
}

/** Background of a selected row: the accent tint iOS gives the chat open beside the list. */
@Composable
internal fun Modifier.selectedRowBackground(selected: Boolean): Modifier =
    if (selected) background(ArchiveTheme.colors.selectedRow) else this

/** A chat's title for TalkBack and tests, in the app's language. */
@Composable
internal fun Chat.titleText(): String = displayTitle.text()
