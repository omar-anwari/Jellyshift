package com.omaranwari.jellyshift.ui.parked

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.omaranwari.jellyshift.R
import com.omaranwari.jellyshift.catalog.HomeContent
import com.omaranwari.jellyshift.catalog.ItemType
import com.omaranwari.jellyshift.catalog.LibrarySort
import com.omaranwari.jellyshift.catalog.MediaItem
import com.omaranwari.jellyshift.core.HomeRow

private val GridPadding = PaddingValues(start = EdgePadding, end = EdgePadding, bottom = 24.dp)
private val Posters = GridCells.Adaptive(160.dp)

@Composable
fun HomeScreen(viewModel: ParkedViewModel) {
    val home by viewModel.home.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    when (val state = home) {
        Load.Loading -> LoadingBox()
        is Load.Failed -> Message(state.message, actionLabel = "Try again", onAction = viewModel::refreshHome)
        is Load.Ready -> if (settings.homeRows.isEmpty()) {
            Message("Every Home row is turned off. You can turn them back on in Jellyshift on your phone.")
        } else if (settings.homeRows.all { state.value.items(it).isEmpty() }) {
            Message("Nothing here yet. Movies and shows from your server will appear here.", actionLabel = "Refresh", onAction = viewModel::refreshHome)
        } else {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                settings.homeRows.forEach { shelf(it, state.value, viewModel) }
            }
        }
    }
}

private fun HomeContent.items(row: HomeRow): List<MediaItem> = when (row) {
    HomeRow.CONTINUE -> continueWatching
    HomeRow.NEXT_UP -> nextUp
    HomeRow.NEW_MOVIES -> recentMovies
    HomeRow.NEW_SHOWS -> recentShows
}

/** Things to keep watching get a wide picture, new things get their poster */
private val HomeRow.landscape: Boolean get() = this == HomeRow.CONTINUE || this == HomeRow.NEXT_UP

private fun LazyListScope.shelf(shelf: HomeRow, home: HomeContent, viewModel: ParkedViewModel) {
    val items = home.items(shelf)
    if (items.isEmpty()) return
    item(key = shelf.name) {
        Column {
            SectionTitle(shelf.title, Modifier.padding(horizontal = EdgePadding - 8.dp), onOpen = { viewModel.openShelf(shelf) })
            LazyRow(contentPadding = PaddingValues(horizontal = EdgePadding), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                items(items, key = { it.id }) { item ->
                    val open = { viewModel.openDetails(item) }
                    if (shelf.landscape) LandscapeCard(item, open) else PosterCard(item, open)
                }
            }
        }
    }
}

/** One row of Home with everything in it */
@Composable
fun ShelfScreen(viewModel: ParkedViewModel, shelf: HomeRow) {
    val home by viewModel.home.collectAsStateWithLifecycle()
    val items = (home as? Load.Ready)?.value?.items(shelf).orEmpty()
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(horizontal = EdgePadding - 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconAction(R.drawable.ic_back, "Back", viewModel::back)
            SectionTitle(shelf.title)
        }
        LazyVerticalGrid(
            if (shelf.landscape) GridCells.Adaptive(230.dp) else Posters,
            Modifier.fillMaxSize(),
            contentPadding = GridPadding,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            items(items, key = { it.id }) { item ->
                val open = { viewModel.openDetails(item) }
                if (shelf.landscape) LandscapeCard(item, open, width = null) else PosterCard(item, open, width = null)
            }
        }
    }
}

@Composable
fun LibraryScreen(viewModel: ParkedViewModel, type: ItemType) {
    val libraries by viewModel.libraries.collectAsStateWithLifecycle()
    val state = libraries[type] ?: LibraryState(loading = true)
    val grid = rememberLazyGridState()
    val nearEnd by remember(grid) {
        derivedStateOf {
            val info = grid.layoutInfo
            (info.visibleItemsInfo.lastOrNull()?.index ?: 0) >= info.totalItemsCount - LOAD_AHEAD
        }
    }
    LaunchedEffect(nearEnd, state.items.size, state.canLoadMore) {
        if (nearEnd && state.canLoadMore && state.items.isNotEmpty()) viewModel.loadMore(type)
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = EdgePadding - 8.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            SectionTitle(if (type == ItemType.SERIES) "Shows" else "Movies", Modifier.weight(1f))
            SortMenu(state.sort) { viewModel.sortLibrary(type, it) }
        }
        LibraryContent(viewModel, type, state, grid)
    }
}

@Composable
private fun SortMenu(sort: LibrarySort, onSelect: (LibrarySort) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.heightIn(min = 56.dp).clip(CardShape).focusOutline(CardShape)
                .clickable(role = Role.DropdownList, onClickLabel = "Change the order") { open = true }.padding(horizontal = 10.dp),
            Arrangement.spacedBy(10.dp),
            Alignment.CenterVertically,
        ) {
            val color = MaterialTheme.colorScheme.onSurfaceVariant
            Text(sort.label, color = color, style = MaterialTheme.typography.titleSmall)
            Icon(painterResource(R.drawable.ic_chevron_down), null, Modifier.size(20.dp), tint = color)
        }
        // A popup starts over with the device's own text size, so pass ours along
        val density = LocalDensity.current
        DropdownMenu(open, { open = false }, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
            CompositionLocalProvider(LocalDensity provides density) {
                LibrarySort.entries.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(option.label, style = MaterialTheme.typography.bodyLarge) },
                        onClick = {
                            open = false
                            onSelect(option)
                        },
                        modifier = Modifier.heightIn(min = TouchTarget).semantics { selected = option == sort },
                        trailingIcon = if (option != sort) null else {
                            { Icon(painterResource(R.drawable.ic_check), null, tint = MaterialTheme.colorScheme.primary) }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun LibraryContent(viewModel: ParkedViewModel, type: ItemType, state: LibraryState, grid: LazyGridState) {
    val error = state.error
    when {
        state.items.isEmpty() && error != null ->
            Message(error, actionLabel = "Try again", onAction = { viewModel.loadMore(type, retry = true) })
        state.items.isEmpty() && state.loading -> LoadingBox()
        state.items.isEmpty() -> Message(if (type == ItemType.SERIES) "No shows in your libraries." else "No movies in your libraries.")
        else -> LazyVerticalGrid(
            Posters,
            Modifier.fillMaxSize(),
            state = grid,
            contentPadding = GridPadding,
            horizontalArrangement = Arrangement.spacedBy(15.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            items(state.items, key = { it.id }) { PosterCard(it, { viewModel.openDetails(it) }, width = null) }
            if (error != null) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    ParkedButton("Couldn't load more. Try again", { viewModel.loadMore(type, retry = true) }, primary = false)
                }
            }
        }
    }
}

@Composable
fun SearchScreen(viewModel: ParkedViewModel) {
    val state by viewModel.search.collectAsStateWithLifecycle()
    val focus = LocalFocusManager.current
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = state.query,
            onValueChange = viewModel::search,
            placeholder = { Text("Search movies and shows") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
            leadingIcon = { Icon(painterResource(R.drawable.ic_search), null, Modifier.size(22.dp)) },
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            ),
            modifier = Modifier.fillMaxWidth().padding(start = EdgePadding, end = EdgePadding, top = 8.dp, bottom = 16.dp).heightIn(min = TouchTarget),
        )
        when (val results = state.results) {
            null -> Unit
            Load.Loading -> LoadingBox()
            is Load.Failed -> Message(results.message, actionLabel = "Try again", onAction = { viewModel.search(state.query) })
            is Load.Ready -> if (results.value.isEmpty()) {
                Message("No results for “${state.query.trim()}”.")
            } else {
                LazyVerticalGrid(
                    Posters,
                    Modifier.fillMaxSize(),
                    contentPadding = GridPadding,
                    horizontalArrangement = Arrangement.spacedBy(15.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    items(results.value, key = { it.id }) { PosterCard(it, { viewModel.openDetails(it) }, width = null) }
                }
            }
        }
    }
}

private const val LOAD_AHEAD = 12
