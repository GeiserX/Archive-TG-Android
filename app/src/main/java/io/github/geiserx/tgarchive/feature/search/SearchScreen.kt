package io.github.geiserx.tgarchive.feature.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.geiserx.tgarchive.R
import io.github.geiserx.tgarchive.api.message
import io.github.geiserx.tgarchive.session.Session
import io.github.geiserx.tgarchive.ui.navigation.Route
import io.github.geiserx.tgarchive.ui.shared.ErrorBanner

/**
 * The Search tab, as the shell places it (`ShellScreens.Search`): every
 * message the login sees, searched on the server. A hit opens its chat at the
 * message through [onOpen]; the shell shows it on top of the results on a
 * phone and beside them on a wide window. [selected] is the thread open
 * beside the list, for the selected-row tint; null on a phone.
 *
 * The ViewModel holds the query and the rows, so both survive rotation and
 * tab switches (the shell scopes it to this route). The list position is
 * saved UI state.
 */
@Composable
fun SearchScreen(
    session: Session,
    selected: Route.Thread?,
    onOpen: (Route) -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel = viewModel { SearchViewModel(session.repository) }
    SearchScreen(viewModel, selected, onOpen, modifier)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    viewModel: SearchViewModel,
    selected: Route.Thread?,
    onOpen: (Route) -> Unit,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // A new search starts at its first hit. Only an opaque revision of the
    // list is saved (never the query), so rotation, Back and next pages keep
    // the position.
    var listedRevision by rememberSaveable { mutableLongStateOf(state.listRevision) }
    LaunchedEffect(state.listRevision) {
        if (state.listRevision == listedRevision) return@LaunchedEffect
        listedRevision = state.listRevision
        if (state.appliedQuery != null) listState.scrollToItem(0)
    }
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    Column(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
            // The results end above the keyboard, so it never hides a row.
            .imePadding(),
    ) {
        TopAppBar(
            title = { Text(stringResource(R.string.tab_search)) },
            windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top),
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
        )
        SearchField(
            query = viewModel.query,
            onQueryChange = viewModel::onQueryChange,
            onSubmit = { keyboard?.hide() },
        )
        state.error?.let { error ->
            ErrorBanner(error.message(), onRetry = viewModel::retry)
        }
        if (!state.indexed) {
            ErrorBanner(stringResource(R.string.search_not_indexed), Modifier.testTag(SearchTags.NOT_INDEXED))
        }
        Box(Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().testTag(SearchTags.LIST),
            ) {
                items(state.results, key = { "${it.id}@${it.chat.ref}" }) { hit ->
                    val route = hit.route
                    SearchRow(
                        hit = hit,
                        query = state.appliedQuery.orEmpty(),
                        selected = route == selected,
                        onClick = {
                            // One tap opens the hit; the keyboard goes away with it.
                            keyboard?.hide()
                            focus.clearFocus()
                            onOpen(route)
                        },
                    )
                    HorizontalDivider(Modifier.padding(start = 80.dp))
                }
                if (state.canLoadMore) {
                    item(key = "loading-more") {
                        Box(
                            Modifier.fillMaxWidth().padding(16.dp).testTag(SearchTags.LOADING_MORE),
                            contentAlignment = Alignment.Center,
                        ) { CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp) }
                        // Also when the field returns to the listed query, or a load ends.
                        LaunchedEffect(state.appliedQuery, state.results.size, state.nextOffset, viewModel.query, state.isLoading) {
                            viewModel.loadMore()
                        }
                    }
                }
                if (state.reachedOffsetLimit) {
                    item(key = "limit") {
                        Text(
                            stringResource(R.string.search_limit),
                            style = MaterialTheme.typography.bodySmall,
                            color = secondaryText,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(16.dp).testTag(SearchTags.LIMIT),
                        )
                    }
                }
            }
            EmptyState(state, viewModel.query)
        }
    }
}

@Composable
private fun SearchField(query: String, onQueryChange: (String) -> Unit, onSubmit: () -> Unit) {
    TextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .testTag(SearchTags.FIELD),
        placeholder = { Text(stringResource(R.string.search_prompt)) },
        leadingIcon = { Icon(SearchIcons.Search, contentDescription = null) },
        trailingIcon = if (query.isEmpty()) null else {
            {
                IconButton(onClick = { onQueryChange("") }, modifier = Modifier.testTag(SearchTags.CLEAR)) {
                    Icon(SearchIcons.Clear, contentDescription = stringResource(R.string.search_clear))
                }
            }
        },
        singleLine = true,
        shape = MaterialTheme.shapes.extraLarge,
        colors = TextFieldDefaults.colors(
            focusedIndicatorColor = MaterialTheme.colorScheme.surface.copy(alpha = 0f),
            unfocusedIndicatorColor = MaterialTheme.colorScheme.surface.copy(alpha = 0f),
            disabledIndicatorColor = MaterialTheme.colorScheme.surface.copy(alpha = 0f),
        ),
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.None,
            autoCorrectEnabled = false,
            imeAction = ImeAction.Search,
        ),
        keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
    )
}

/** What shows when there are no rows: loading, no matches, or how to start. Errors show in the banner. */
@Composable
private fun EmptyState(state: SearchState, typed: String) {
    if (state.results.isNotEmpty() || state.error != null) return
    when {
        state.isLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(Modifier.testTag(SearchTags.LOADING))
        }
        // A server without the index answers empty; its banner explains why.
        state.appliedQuery != null -> if (state.indexed) {
            Message(
                title = stringResource(R.string.search_no_results, state.appliedQuery),
                description = stringResource(R.string.search_no_results_hint),
                tag = SearchTags.NO_RESULTS,
            )
        }
        typed.isBlank() -> Message(
            title = stringResource(R.string.search_start_title),
            description = stringResource(R.string.search_start_description),
            tag = SearchTags.START,
        )
    }
}

@Composable
private fun Message(title: String, description: String?, tag: String) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.widthIn(max = 420.dp).testTag(tag),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(SearchIcons.Search, contentDescription = null, tint = secondaryText, modifier = Modifier.size(48.dp))
            Text(
                title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )
            if (description != null) {
                Text(
                    description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = secondaryText,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
